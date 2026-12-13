package kz.shortdrama.viewer;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.file.Files;

import static org.junit.Assert.*;

public class FilmTransferTest {
    @Rule public TemporaryFolder temp = new TemporaryFolder();
    private static final String SHA_ABC = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad";
    private static final String ORIGIN = "https://archive.org/download/test.mp4";

    private static final class Response extends HttpURLConnection {
        final String bytes;
        final String range;
        final String redirect;
        Response(int status, String bytes, String range, String redirect) throws IOException {
            super(new URL(ORIGIN));
            responseCode = status;
            this.bytes = bytes;
            this.range = range;
            this.redirect = redirect;
        }
        @Override public int getResponseCode() { return responseCode; }
        @Override public String getHeaderField(String name) {
            if ("Content-Range".equals(name)) return range;
            if ("Location".equals(name)) return redirect;
            return null;
        }
        @Override public InputStream getInputStream() { return new ByteArrayInputStream(bytes.getBytes()); }
        @Override public long getContentLengthLong() { return -1; }
        @Override public void disconnect() { }
        @Override public boolean usingProxy() { return false; }
        @Override public void connect() { }
    }

    @Test public void retriesUseRangeWithoutDuplicatingBytes() throws Exception {
        File part = temp.newFile();
        assertThrows(IOException.class, () -> FilmTransfer.fetch(new URL(ORIGIN), 3, SHA_ABC, part,
                url -> new Response(200, "a", null, null)));
        assertEquals(1, part.length());
        Response resumed = new Response(206, "bc", "bytes 1-2/3", null);
        FilmTransfer.fetch(new URL(ORIGIN), 3, SHA_ABC, part, url -> resumed);
        assertEquals("bytes=1-", resumed.getRequestProperty("Range"));
        assertArrayEquals("abc".getBytes(), Files.readAllBytes(part.toPath()));
        FilmTransfer.fetch(new URL(ORIGIN), 3, SHA_ABC, part, url -> { throw new AssertionError("No network expected"); });
    }

    @Test public void serverIgnoringRangeRestartsSafely() throws Exception {
        File part = temp.newFile();
        Files.write(part.toPath(), "x".getBytes());
        FilmTransfer.fetch(new URL(ORIGIN), 3, SHA_ABC, part, url -> new Response(200, "abc", null, null));
        assertArrayEquals("abc".getBytes(), Files.readAllBytes(part.toPath()));
    }

    @Test public void rejectsBadRangesAndHashMismatch() throws Exception {
        File part = temp.newFile();
        Files.write(part.toPath(), "a".getBytes());
        assertThrows(FilmTransfer.InvalidMedia.class, () -> FilmTransfer.fetch(new URL(ORIGIN), 3, SHA_ABC, part,
                url -> new Response(206, "bc", "bytes 0-1/3", null)));
        assertFalse(part.exists());
        assertThrows(FilmTransfer.InvalidMedia.class, () -> FilmTransfer.fetch(new URL(ORIGIN), 3, SHA_ABC, part,
                url -> new Response(200, "bad", null, null)));
        assertFalse(part.exists());
        assertThrows(FilmTransfer.InvalidMedia.class, () -> FilmTransfer.fetch(new URL(ORIGIN), 3, SHA_ABC, part,
                url -> new Response(200, "abcxxx", null, null)));
        assertTrue(part.length() <= 3);
    }

    @Test public void redirectsAreConstrainedBeforeConnecting() throws Exception {
        for (String bad : new String[]{"https://archive.org.evil.test/x", "http://archive.org/x",
                "https://someone@archive.org/x", "https://archive.org:8443/x"}) {
            assertFalse(FilmTransfer.allowed(new URL(bad)));
            File file = temp.newFile();
            assertThrows(FilmTransfer.InvalidMedia.class, () -> FilmTransfer.fetch(new URL(ORIGIN), 3, SHA_ABC, file,
                    url -> { assertEquals(ORIGIN, url.toString()); return new Response(302, "", null, bad); }));
        }
        assertTrue(FilmTransfer.allowed(new URL("https://dn1234.ca.archive.org/video.mp4")));
    }

    @Test public void confirmedNodeFallbackContinuesOnlyTheExactRangeAndVerifiesHash() throws Exception {
        URL node = new URL("https://dn000001.us.archive.org/0/items/test.mp4");
        URL canonical = new URL(ORIGIN);
        File part = temp.newFile();
        Response tail = new Response(206, "bc", "bytes 1-2/3", null);
        FilmTransfer.fetchMirrored(node, canonical, 3, SHA_ABC, part, url -> {
            if (url.toString().equals(node.toString())) return new Response(200, "a", null, null);
            assertEquals(ORIGIN, url.toString());
            return tail;
        });
        assertEquals("bytes=1-", tail.getRequestProperty("Range"));
        assertArrayEquals("abc".getBytes(), Files.readAllBytes(part.toPath()));
        Files.write(part.toPath(), new byte[]{'x'});
        assertThrows(FilmTransfer.InvalidMedia.class, () -> FilmTransfer.fetchMirrored(
                node, canonical, 3, SHA_ABC, part, url -> {
                    if (url.toString().equals(node.toString())) throw new java.net.SocketTimeoutException();
                    return new Response(206, "bc", "bytes 1-2/3", null);
                }));
        assertFalse(part.exists());
    }

    @Test public void failoverCannotCrossAnItemIgnoreAccessOrRelaxRanges() throws Exception {
        URL node = new URL("https://dn000001.us.archive.org/0/items/test.mp4");
        URL canonical = new URL(ORIGIN);
        File part = temp.newFile();
        assertThrows(FilmTransfer.InvalidMedia.class, () -> FilmTransfer.fetchMirrored(
                node, new URL("https://archive.org/download/other.mp4"), 3, SHA_ABC, part,
                url -> { throw new AssertionError("must fail before connecting"); }));
        for (int code : new int[]{401, 403, 429}) {
            assertThrows(IOException.class, () -> FilmTransfer.fetchMirrored(
                    node, canonical, 3, SHA_ABC, part, url -> {
                        assertEquals(node.toString(), url.toString());
                        return new Response(code, "", null, null);
                    }));
        }
        Files.write(part.toPath(), new byte[]{'a'});
        assertThrows(FilmTransfer.InvalidMedia.class, () -> FilmTransfer.fetchMirrored(
                node, canonical, 3, SHA_ABC, part, url -> url.toString().equals(node.toString())
                        ? new Response(404, "", null, null) : new Response(206, "bc", "bytes 0-1/3", null)));
        assertFalse(part.exists());
    }

    @Test public void entireManifestKeepsOneIdentityPerPairOfOrigins() throws Exception {
        for (OpenFilms.Film film : OpenFilms.ALL) {
            URL node = new URL(film.url);
            URL canonical = new URL(film.canonical);
            assertTrue(FilmTransfer.allowed(node));
            assertTrue(FilmTransfer.allowed(canonical));
            assertTrue(node.getHost().matches("dn[0-9]+\\.us\\.archive\\.org"));
            assertEquals("archive.org", canonical.getHost());
            assertEquals(node.getPath(), canonical.getPath().replace("/download/", "/0/items/"));
        }
    }

    @Test public void interruptedWorkerCannotFinish() throws Exception {
        File part = temp.newFile();
        Thread.currentThread().interrupt();
        try {
            assertThrows(InterruptedIOException.class, () -> FilmTransfer.fetch(new URL(ORIGIN), 3, SHA_ABC, part,
                    url -> new Response(200, "abc", null, null)));
        } finally { Thread.interrupted(); }
        assertEquals(0, part.length());
    }

    @Test public void onlyExplicitLicensedTitlesCanBeDownloaded() {
        assertNull(OpenFilms.find(new VibeSource.Drama("caminandes", "x", "other", "", ""), 1));
        assertNull(OpenFilms.find(OpenFilms.TITLES.get(0), 4));
        assertEquals(3, OpenFilms.episodes(OpenFilms.TITLES.get(0)).size());
        assertEquals(6, OpenFilms.ALL.stream().map(f -> f.jobId).distinct().count());
        for (OpenFilms.Film film : OpenFilms.ALL) {
            assertSame(film, OpenFilms.find(film.drama, film.number));
            assertTrue(film.sha256.matches("[0-9a-f]{64}"));
        }
    }

    @Test public void reservesHeadroomAndAccountsForPartialBytes() {
        long room = 16L * 1024 * 1024;
        assertFalse(FilmTransfer.enoughSpace(room + 999, 1000, 0));
        assertTrue(FilmTransfer.enoughSpace(room + 900, 1000, 100));
        assertFalse(FilmTransfer.enoughSpace(Long.MAX_VALUE, 1000, 1001));
    }
}
