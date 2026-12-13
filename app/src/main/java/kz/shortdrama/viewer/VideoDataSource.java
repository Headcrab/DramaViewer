package kz.shortdrama.viewer;

import android.net.Uri;

import androidx.media3.common.C;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.datasource.DataSource;
import androidx.media3.datasource.DataSourceException;
import androidx.media3.datasource.DataSpec;
import androidx.media3.datasource.DefaultHttpDataSource;
import androidx.media3.datasource.TransferListener;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import javax.crypto.Cipher;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/** Reads the publicly available segment format used by the VibeShort web player. */
@UnstableApi
public final class VideoDataSource implements DataSource {
    private static final int HEADER_LENGTH = 1024;
    private static final int MAX_SEGMENT_LENGTH = 32 * 1024 * 1024;
    private static final byte[] IV = "shortmax00000000".getBytes(StandardCharsets.US_ASCII);

    private final DataSource upstream;
    private byte[] segment;
    private int position;
    private int remaining;

    private VideoDataSource(DataSource upstream) {
        this.upstream = upstream;
    }

    public static DataSource.Factory factory() {
        DefaultHttpDataSource.Factory http = new DefaultHttpDataSource.Factory()
                .setConnectTimeoutMs(15000)
                .setReadTimeoutMs(20000);
        return () -> new VideoDataSource(http.createDataSource());
    }

    @Override public void addTransferListener(TransferListener listener) {
        upstream.addTransferListener(listener);
    }

    @Override public long open(DataSpec spec) throws IOException {
        segment = null;
        DataSpec requestSpec = withRequiredHeaders(spec);
        if (!isEncryptedSegment(requestSpec)) return upstream.open(requestSpec);

        // The requested byte range refers to decoded data, not the encrypted transfer.
        DataSpec full = requestSpec.buildUpon().setPosition(0).setLength(C.LENGTH_UNSET).build();
        try {
            long contentLength = upstream.open(full);
            if (contentLength > MAX_SEGMENT_LENGTH) throw new IOException("Видеосегмент слишком велик");
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int count;
            while ((count = upstream.read(buffer, 0, buffer.length)) != C.RESULT_END_OF_INPUT) {
                if (count == 0) throw new IOException("Не удалось прочитать видеосегмент");
                if (output.size() > MAX_SEGMENT_LENGTH - count) {
                    throw new IOException("Видеосегмент слишком велик");
                }
                output.write(buffer, 0, count);
            }
            segment = decode(output.toByteArray(), requestSpec.uri.getPath().contains("/hls-encrypted-full/"));
            if (requestSpec.position > segment.length) {
                throw new DataSourceException(PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE);
            }
            position = (int) requestSpec.position;
            remaining = segment.length - position;
            if (requestSpec.length != C.LENGTH_UNSET) remaining = (int) Math.min(remaining, requestSpec.length);
            return requestSpec.length == C.LENGTH_UNSET ? remaining : requestSpec.length;
        } catch (IOException | RuntimeException error) {
            try {
                upstream.close();
            } catch (IOException closeError) {
                error.addSuppressed(closeError);
            }
            segment = null;
            throw error;
        }
    }

    @Override public int read(byte[] buffer, int offset, int length) throws IOException {
        if (segment == null) return upstream.read(buffer, offset, length);
        if (length == 0) return 0;
        if (remaining == 0) return C.RESULT_END_OF_INPUT;
        int count = Math.min(length, remaining);
        System.arraycopy(segment, position, buffer, offset, count);
        position += count;
        remaining -= count;
        return count;
    }

    @Override public Uri getUri() {
        return upstream.getUri();
    }

    @Override public Map<String, List<String>> getResponseHeaders() {
        return upstream.getResponseHeaders();
    }

    @Override public void close() throws IOException {
        segment = null;
        position = 0;
        remaining = 0;
        upstream.close();
    }

    private static boolean isShortMaxEncrypted(DataSpec spec) {
        Uri uri = spec.uri;
        String host = uri.getHost();
        String path = uri.getPath();
        if (host == null || path == null || !"https".equalsIgnoreCase(uri.getScheme())
                || spec.httpMethod != DataSpec.HTTP_METHOD_GET) return false;
        host = host.toLowerCase(Locale.ROOT);
        return (host.equals("shorttv.live") || host.endsWith(".shorttv.live"))
                && (path.contains("/hls-encrypted/") || path.contains("/hls-encrypted-full/"));
    }

    private static DataSpec withRequiredHeaders(DataSpec spec) {
        if (!isShortMaxEncrypted(spec) || spec.httpRequestHeaders.containsKey("Referer")) return spec;
        Map<String, String> headers = new HashMap<>(spec.httpRequestHeaders);
        headers.put("Referer", "https://www.shorttv.live/");
        return spec.buildUpon().setHttpRequestHeaders(headers).build();
    }

    private static boolean isEncryptedSegment(DataSpec spec) {
        Uri uri = spec.uri;
        String host = uri.getHost();
        String path = uri.getPath();
        if (host == null || path == null || !"https".equalsIgnoreCase(uri.getScheme())
                || spec.httpMethod != DataSpec.HTTP_METHOD_GET) return false;
        host = host.toLowerCase(Locale.ROOT);
        return path.endsWith(".ts")
                && (path.contains("/hls-encrypted/") || path.contains("/hls-encrypted-full/"))
                && (host.equals("vibeshort.live") || host.endsWith(".vibeshort.live")
                || host.equals("shorttv.live") || host.endsWith(".shorttv.live"));
    }

    private static byte[] decode(byte[] input, boolean full) throws IOException {
        if (input.length < HEADER_LENGTH) throw new IOException("Повреждён заголовок видеосегмента");
        try {
            int keyOffset = parseNumber(input, 16);
            int encryptedLength = full ? input.length - HEADER_LENGTH : parseNumber(input, 20);
            String header = new String(input, 0, HEADER_LENGTH, StandardCharsets.UTF_8);
            if (keyOffset < 0 || keyOffset > header.length() - 16
                    || encryptedLength <= 0 || encryptedLength % 16 != 0
                    || encryptedLength > input.length - HEADER_LENGTH) {
                throw new IOException("Некорректный формат видеосегмента");
            }
            byte[] key = header.substring(keyOffset, keyOffset + 16).getBytes(StandardCharsets.UTF_8);
            if (key.length != 16) throw new IOException("Некорректный ключ видеосегмента");
            Cipher cipher = Cipher.getInstance("AES/CBC/PKCS5Padding");
            cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key, "AES"), new IvParameterSpec(IV));
            byte[] decoded = cipher.doFinal(input, HEADER_LENGTH, encryptedLength);
            int tailLength = full ? 0 : input.length - HEADER_LENGTH - encryptedLength;
            byte[] result = new byte[decoded.length + tailLength];
            System.arraycopy(decoded, 0, result, 0, decoded.length);
            System.arraycopy(input, HEADER_LENGTH + encryptedLength, result, decoded.length, tailLength);
            return result;
        } catch (GeneralSecurityException | IndexOutOfBoundsException error) {
            throw new IOException("Не удалось обработать видеосегмент", error);
        }
    }

    private static int parseNumber(byte[] bytes, int offset) throws IOException {
        int value = 0;
        for (int i = offset; i < offset + 4; i++) {
            int digit = bytes[i] - '0';
            if (digit < 0 || digit > 9) throw new IOException("Некорректный заголовок видеосегмента");
            value = value * 10 + digit;
        }
        return value;
    }
}
