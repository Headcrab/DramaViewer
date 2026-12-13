package kz.shortdrama.viewer;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Locale;

/** Bounded, resumable HTTPS transfer. Only a verified partial may be published as .mp4. */
final class FilmTransfer {
    private static final long HEADROOM = 16L * 1024 * 1024;
    private static final int BUFFER = 64 * 1024;

    interface Client {
        HttpURLConnection open(URL url) throws IOException;
    }

    static final class InvalidMedia extends IOException {
        InvalidMedia(String message) { super(message); }
    }

    private static final class RateLimited extends IOException { }

    private FilmTransfer() { }

    static boolean allowed(URL url) {
        String host = url.getHost().toLowerCase(Locale.ROOT);
        return "https".equals(url.getProtocol()) && url.getUserInfo() == null
                && (url.getPort() == -1 || url.getPort() == 443)
                && (host.equals("archive.org") || host.endsWith(".archive.org"));
    }

    static boolean enoughSpace(long available, long total, long partial) {
        return available >= HEADROOM && total >= 0 && partial >= 0 && partial <= total
                && available - HEADROOM >= total - partial;
    }

    static void fetch(OpenFilms.Film film, File part) throws IOException {
        fetchMirrored(new URL(film.url), new URL(film.canonical), film.bytes, film.sha256, part,
                url -> (HttpURLConnection) url.openConnection());
    }

    static void fetchMirrored(URL node, URL original, long bytes, String hash, File part, Client client)
            throws IOException {
        if (!allowed(node) || !allowed(original) || !"archive.org".equals(original.getHost())
                || !original.getPath().startsWith("/download/")
                || !node.getPath().equals("/0/items/" + original.getPath().substring("/download/".length()))) {
            throw new InvalidMedia("Адреса относятся к разным файлам");
        }
        try {
            fetch(node, bytes, hash, part, client);
        } catch (InvalidMedia | RateLimited invalid) {
            throw invalid;
        } catch (IOException unavailable) {
            checkInterrupted();
            // Only accept the exact next range of this same pinned item. HTTP 200 restarts from
            // byte zero. Both routes must verify the complete file against the same SHA-256.
            fetch(original, bytes, hash, part, client);
        }
    }

    // Only use free space that already exists; a video must not evict another app's cache.
    @android.annotation.SuppressLint("UsableSpace")
    static long availableBytes(File directory) {
        return directory.getUsableSpace();
    }

    static void fetch(URL url, long total, String hash, File part, Client client) throws IOException {
        long offset = part.length();
        if (offset > total) {
            discard(part);
            offset = 0;
        }
        if (offset == total) {
            verify(part, total, hash);
            return;
        }
        for (int redirects = 0; redirects <= 5; redirects++) {
            checkInterrupted();
            if (!allowed(url)) throw new InvalidMedia("Источник переадресовал за пределы Internet Archive");
            HttpURLConnection connection = client.open(url);
            try {
                connection.setInstanceFollowRedirects(false);
                connection.setConnectTimeout(15_000);
                connection.setReadTimeout(25_000);
                connection.setRequestProperty("Accept-Encoding", "identity");
                if (offset > 0) connection.setRequestProperty("Range", "bytes=" + offset + "-");
                int code = connection.getResponseCode();
                if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
                    String location = connection.getHeaderField("Location");
                    if (location == null) throw new InvalidMedia("Некорректное перенаправление");
                    url = new URL(url, location);
                    continue;
                }
                if (code == HttpURLConnection.HTTP_OK) {
                    offset = 0; // Server ignored Range. Never append a second whole movie.
                } else if (code == HttpURLConnection.HTTP_PARTIAL) {
                    String expected = "bytes " + offset + "-" + (total - 1) + "/" + total;
                    if (!expected.equals(connection.getHeaderField("Content-Range"))) {
                        discard(part);
                        throw new InvalidMedia("Источник вернул другую часть файла");
                    }
                } else if (code == 416) {
                    discard(part);
                    throw new IOException("Загрузка начнётся заново");
                } else if (code == 429) {
                    throw new RateLimited();
                } else if (code == 404 || code == 410 || code == 408 || code >= 500) {
                    throw new IOException("Источник временно недоступен");
                } else {
                    throw new InvalidMedia("Источник не отдал видео (HTTP " + code + ")");
                }
                long advertised = connection.getContentLengthLong();
                if (advertised >= 0 && advertised != total - offset) {
                    throw new InvalidMedia("Размер видео изменился");
                }
                if (!enoughSpace(availableBytes(part.getParentFile()) + part.length(), total, 0)) {
                    throw new InvalidMedia("Недостаточно места на устройстве");
                }
                checkInterrupted();
                try (InputStream in = new BufferedInputStream(connection.getInputStream());
                     FileOutputStream out = new FileOutputStream(part, offset > 0)) {
                    byte[] buffer = new byte[BUFFER];
                    long written = offset;
                    for (int n; (n = in.read(buffer)) != -1; ) {
                        checkInterrupted();
                        if (n == 0 || n > total - written) throw new InvalidMedia("Неверный объём данных");
                        out.write(buffer, 0, n);
                        written += n;
                    }
                    out.getFD().sync();
                }
                verify(part, total, hash);
                return;
            } finally {
                connection.disconnect();
            }
        }
        throw new InvalidMedia("Слишком много перенаправлений");
    }

    static void verify(File file, long bytes, String expected) throws IOException {
        if (file.length() != bytes) throw new IOException("Загрузка прервана");
        MessageDigest digest;
        try { digest = MessageDigest.getInstance("SHA-256"); }
        catch (NoSuchAlgorithmException impossible) { throw new AssertionError(impossible); }
        try (InputStream in = new FileInputStream(file)) {
            byte[] buffer = new byte[BUFFER];
            for (int n; (n = in.read(buffer)) != -1; ) {
                checkInterrupted();
                digest.update(buffer, 0, n);
            }
        }
        StringBuilder actual = new StringBuilder(64);
        for (byte b : digest.digest()) actual.append(String.format(Locale.ROOT, "%02x", b & 0xff));
        if (!expected.equals(actual.toString())) {
            discard(file);
            throw new InvalidMedia("Проверка файла не пройдена");
        }
    }

    private static void checkInterrupted() throws InterruptedIOException {
        if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException();
    }

    private static void discard(File file) throws IOException {
        if (file.exists() && !file.delete()) throw new IOException("Не удалось очистить неполный файл");
    }
}
