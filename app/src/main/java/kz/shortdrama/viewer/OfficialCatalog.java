package kz.shortdrama.viewer;

import android.net.Uri;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/** First-party public catalog metadata. Never resolves protected streams or forwards credentials. */
final class OfficialCatalog {
    private static final int MAX_RESPONSE_BYTES = 6 * 1024 * 1024;
    private static final Pattern CYRILLIC = Pattern.compile("[А-Яа-яЁё]");
    private OfficialCatalog() { }

    static String normalize(String input) {
        return input.trim().toLowerCase(Locale.ROOT).replace('ё', 'е').replaceAll("\\s+", " ");
    }

    static boolean supports(String source) {
        return "shortmax".equals(source) || "ivi".equals(source) || "stories".equals(source)
                || "moboreels".equals(source) || OpenFilms.SOURCE.equals(source);
    }

    static String languageNote(String source) {
        switch (source) {
            case "ivi": return "Мини-драмы Иви · доступ зависит от региона и подписки";
            case "stories": return "Подборка «Теперь бесплатно» · просмотр на Сторис";
            case "moboreels": return "Русские названия · язык озвучки зависит от сериала";
            case OpenFilms.SOURCE: return "Короткий метр · можно скачать в приложение";
            default: return "Русская подборка · дубляж отмечен в названии";
        }
    }

    static List<VibeSource.Drama> load(String source) throws IOException {
        if (!supports(source)) throw new IOException("Неизвестный источник");
        if (OpenFilms.SOURCE.equals(source)) return OpenFilms.TITLES;
        Map<String, VibeSource.Drama> items = new LinkedHashMap<>();
        LocalizedCatalog.load(source, items);
        if (items.isEmpty()) throw new IOException("Русская подборка недоступна");
        return new ArrayList<>(items.values());
    }

    static void add(Map<String, VibeSource.Drama> items, String source, String id, String url,
                    String title, String cover, String description, String code) {
        Uri destination = watchUri(source, url);
        if (destination == null || id.isEmpty() || !CYRILLIC.matcher(title).find()) return;
        Uri image = Uri.parse(cover);
        String coverUrl = safeHttps(image) ? image.toString() : "";
        items.putIfAbsent(id, new VibeSource.Drama(id, destination.toString(), title.trim(),
                coverUrl, description, "ru", source, code));
    }

    static Uri watchUri(String source, String url) {
        if (url == null || source == null) return null;
        Uri uri = Uri.parse(url);
        if (!safeHttps(uri)) return null;
        String path = uri.getPath();
        if (path == null) return null;
        if (path.endsWith("/")) path = path.substring(0, path.length() - 1);
        String host = uri.getHost();
        switch (source) {
            case "shortmax":
                if (!("www.shorttv.live".equals(host) || "website.shorttv.live".equals(host)
                        || "shorttv.live".equals(host)) || !path.matches("/ru/drama/[^/?#\\\\]+-[0-9]+")) return null;
                host = "shorttv.live";
                break;
            case "ivi":
                if (!("www.ivi.tv".equals(host) || "www.ivi.ru".equals(host))
                        || !path.matches("/watch/[a-zA-Z0-9_-]+")) return null;
                host = "www.ivi.tv";
                break;
            case "stories":
                if (!"stories.show".equals(host) || !path.matches("/(?:app/)?projects/[a-zA-Z0-9_-]+")) return null;
                break;
            case "moboreels":
                if (!"www.moboreels.com".equals(host)
                        || !path.matches("/drama/(?:[^/?#\\\\]+-)?[0-9]+")) return null;
                break;
            default: return null;
        }
        return new Uri.Builder().scheme("https").authority(host).path(path).build();
    }

    static Uri storiesPlayer(VibeSource.Drama drama) {
        if (!"stories".equals(drama.source) || !drama.code.matches("[1-9][0-9]*")) return null;
        Uri series = watchUri(drama.source, drama.slug);
        if (series == null || !drama.id.equals(series.getLastPathSegment())) return null;
        return Uri.parse("https://stories.show/app/project?projectId=" + drama.code);
    }

    static Uri seriesUri(VibeSource.Drama drama) throws IOException {
        Uri series = watchUri(drama.source, drama.slug);
        if ("shortmax".equals(drama.source) && drama.slug.isEmpty() && "ru".equals(drama.language)
                && drama.id.matches("[0-9]{1,32}")) {
            for (VibeSource.Drama card : load(drama.source)) {
                if (card.id.equals(drama.id) && card.language.equals(drama.language)) {
                    series = watchUri(drama.source, card.slug);
                    break;
                }
            }
        }
        if ("moboreels".equals(drama.source) && series == null && drama.id.matches("[0-9]+")) {
            // A bookmark from 0.20.x uses the old intermediary URL, not the new official slug.
            series = watchUri(drama.source, "https://www.moboreels.com/drama/" + drama.id);
        }
        if (series == null) throw new IOException("Карточка сериала недоступна");
        String path = series.getLastPathSegment();
        boolean numeric = drama.source.equals("shortmax") || drama.source.equals("moboreels");
        if (path == null || !(numeric ? path.endsWith("-" + drama.id) || path.equals(drama.id) : path.equals(drama.id))) {
            throw new IOException("Источник вернул другой сериал");
        }
        return series;
    }

    static List<VibeSource.Episode> episodes(VibeSource.Drama drama) throws IOException {
        if (OpenFilms.SOURCE.equals(drama.source)) return OpenFilms.episodes(drama);
        return LocalizedEpisodes.load(drama.source, seriesUri(drama), OfficialCatalog::get);
    }

    static boolean safeHttps(Uri uri) {
        if (uri == null || !"https".equals(uri.getScheme()) || uri.getHost() == null
                || uri.getUserInfo() != null || (uri.getPort() != -1 && uri.getPort() != 443)) return false;
        try {
            URI strict = URI.create(uri.toString());
            return strict.getHost() != null && strict.getHost().equalsIgnoreCase(uri.getHost())
                    && strict.getRawUserInfo() == null && strict.getPort() == uri.getPort();
        } catch (IllegalArgumentException invalid) { return false; }
    }

    static boolean allowedHost(Uri uri, String domain) {
        if (!safeHttps(uri)) return false;
        String host = uri.getHost().toLowerCase(Locale.ROOT);
        String target = domain.toLowerCase(Locale.ROOT);
        return host.equals(target) || host.endsWith("." + target);
    }

    static String get(String address) throws IOException {
        URL url = new URL(address);
        String expectedHost = url.getHost();
        for (int redirects = 0; redirects <= 3; redirects++) {
            if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException();
            boolean sameSite = url.getHost().equals(expectedHost)
                    || ("www.ivi.tv".equals(expectedHost) && "www.ivi.ru".equals(url.getHost()));
            if (!safeHttps(Uri.parse(url.toString())) || !sameSite) {
                throw new IOException("Переадресация на другой сайт");
            }
            HttpURLConnection connection = (HttpURLConnection) url.openConnection();
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(12_000);
            connection.setReadTimeout(15_000);
            connection.setRequestProperty("User-Agent", "DramaViewer/" + BuildConfig.VERSION_NAME + " (Android)");
            connection.setRequestProperty("Accept", "text/html,application/xhtml+xml");
            connection.setRequestProperty("Accept-Language", "ru");
            try {
                int status = connection.getResponseCode();
                if (status == 301 || status == 302 || status == 303 || status == 307 || status == 308) {
                    String location = connection.getHeaderField("Location");
                    if (location == null) break;
                    url = new URL(url, location);
                    continue;
                }
                if (status != HttpURLConnection.HTTP_OK) throw new IOException("Каталог вернул HTTP " + status);
                try (InputStream input = connection.getInputStream();
                     ByteArrayOutputStream bytes = new ByteArrayOutputStream()) {
                    byte[] buffer = new byte[8192];
                    for (int count; (count = input.read(buffer)) != -1; ) {
                        if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException();
                        if (bytes.size() + count > MAX_RESPONSE_BYTES) throw new IOException("Каталог слишком большой");
                        bytes.write(buffer, 0, count);
                    }
                    return bytes.toString(StandardCharsets.UTF_8.name());
                }
            } finally {
                connection.disconnect();
            }
        }
        throw new IOException("Не удалось открыть каталог");
    }
}
