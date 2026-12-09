package kz.shortdrama.viewer;

import android.net.Uri;
import android.text.Html;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/** Public catalog and episode metadata for ShortMax. */
final class OfficialCatalog {
    private static final int MAX_RESPONSE_BYTES = 4 * 1024 * 1024;
    private static final Pattern CYRILLIC = Pattern.compile("[А-Яа-яЁё]");

    private OfficialCatalog() { }

    static boolean supports(String source) {
        return "shortmax".equals(source);
    }

    static String languageNote(String source) {
        return supports(source) ? "Русская подборка. Часть сериалов помечена как дубляж." : "";
    }

    static List<VibeSource.Drama> load(String source) throws IOException {
        if (!supports(source)) throw new IOException("Неизвестный источник");
        Map<String, VibeSource.Drama> items = new LinkedHashMap<>();
        LocalizedCatalog.loadShortMax(items);
        if (items.isEmpty()) throw new IOException("Русская подборка недоступна");
        return new ArrayList<>(items.values());
    }

    static void add(Map<String, VibeSource.Drama> items, String source, String id, String url,
                    String title, String cover, String description) {
        Uri destination = watchUri(source, url);
        if (destination == null || id.isEmpty() || !CYRILLIC.matcher(title).find()) return;
        Uri image = Uri.parse(cover);
        String coverUrl = safeHttps(image) ? image.toString() : "";
        items.putIfAbsent(id, new VibeSource.Drama(id, destination.toString(), title,
                coverUrl, description, "ru", source));
    }

    static Uri watchUri(String source, String url) {
        if (!supports(source)) return null;
        Uri uri = Uri.parse(url);
        if (!safeHttps(uri)) return null;
        String path = uri.getPath();
        String host = uri.getHost();
        if (!"www.shorttv.live".equals(host) && !"website.shorttv.live".equals(host)) return null;
        if (path == null || !path.matches("/ru/drama/[^/]+-[0-9]+/?")) return null;
        String canonicalPath = path.endsWith("/") ? path.substring(0, path.length() - 1) : path;
        return uri.buildUpon().path(canonicalPath).clearQuery().fragment(null).build();
    }

    static List<VibeSource.Episode> episodes(VibeSource.Drama drama) throws IOException {
        Uri series = watchUri(drama.source, drama.slug);
        if (series == null) throw new IOException("Карточка сериала недоступна");
        return LocalizedEpisodes.load(drama.source, series);
    }

    static String stream(VibeSource.Drama drama, int number, boolean reserve) throws IOException {
        return stream(drama, number, reserve, false);
    }

    static String stream(VibeSource.Drama drama, int number, boolean reserve, boolean confirmedRussian) throws IOException {
        if (drama == null || number < 1 || number > 1000) throw new IOException("Некорректный сериал или серия");
        Uri series = watchUri(drama.source, drama.slug);
        if (series == null) throw new IOException("Карточка сериала недоступна");
        return LocalizedEpisodes.streamShortMax(drama, series, number, reserve, confirmedRussian);
    }

    static boolean safeHttps(Uri uri) {
        return "https".equals(uri.getScheme()) && uri.getHost() != null && uri.getUserInfo() == null
                && (uri.getPort() == -1 || uri.getPort() == 443);
    }

    static boolean allowedHost(Uri uri, String domain) {
        if (!safeHttps(uri)) return false;
        String host = uri.getHost().toLowerCase(Locale.ROOT);
        String target = domain.toLowerCase(Locale.ROOT);
        return host.equals(target) || host.endsWith("." + target);
    }

    static String text(String html) {
        return Html.fromHtml(html, Html.FROM_HTML_MODE_LEGACY).toString().replace('\u00a0', ' ').trim();
    }

    static String get(String url) throws IOException {
        if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException();
        HttpURLConnection connection = (HttpURLConnection) new URL(url).openConnection();
        connection.setInstanceFollowRedirects(false);
        connection.setConnectTimeout(15_000);
        connection.setReadTimeout(20_000);
        connection.setRequestProperty("User-Agent", "DramaViewer/0.20.0");
        connection.setRequestProperty("Accept", "text/html,application/xhtml+xml");
        try {
            int status = connection.getResponseCode();
            if (status != HttpURLConnection.HTTP_OK) throw new IOException("Каталог вернул HTTP " + status);
            try (InputStream input = connection.getInputStream();
                 ByteArrayOutputStream bytes = new ByteArrayOutputStream()) {
                byte[] buffer = new byte[8192];
                for (int count; (count = input.read(buffer)) != -1; ) {
                    if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException();
                    if (bytes.size() + count > MAX_RESPONSE_BYTES) throw new IOException("Каталог слишком большой");
                    bytes.write(buffer, 0, count);
                }
                return new String(bytes.toByteArray(), StandardCharsets.UTF_8);
            }
        } finally {
            connection.disconnect();
        }
    }
}
