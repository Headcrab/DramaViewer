package kz.shortdrama.viewer;

import android.net.Uri;
import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.json.JSONTokener;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URLEncoder;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Public, already indexed selections from Narto Drama. Network calls run off the UI thread. */
public final class NartoSource {
    private static final String BASE = "https://edge.narto-drama.com";
    private static final int MAX_RESPONSE = 8 * 1024 * 1024;
    private NartoSource() { }

    public static List<VibeSource.Drama> catalog(String source, String query) throws IOException {
        if (!source.equals("dramawave") && !source.equals("dramabox") && !source.equals("moboreels")) throw new IOException("Неизвестный источник");
        try {
            JSONObject data = new JSONObject(get(BASE + "/home/providers/sections?provider=" + source + "&lang=ru-RU&target_lang=ru-RU"));
            if (!data.optBoolean("ok") || !source.equals(data.optString("active_provider"))) throw new IOException("Источник недоступен");
            JSONArray sections = data.getJSONArray("sections");
            LinkedHashMap<String, VibeSource.Drama> items = new LinkedHashMap<>();
            for (int i = 0; i < sections.length(); i++) {
                JSONArray rows = sections.getJSONObject(i).optJSONArray("items");
                if (rows == null) continue;
                for (int j = 0; j < rows.length(); j++) {
                    JSONObject row = rows.optJSONObject(j);
                    if (row == null || !"local".equals(row.optString("source_type"))) continue;
                    String id = row.optString("book_id");
                    String title = row.optString("title");
                    String url = row.optString("watch_url");
                    Uri uri = Uri.parse(url);
                    if (!id.matches("[a-zA-Z0-9_-]{1,100}") || title.isEmpty() || !safeHost(uri, "edge.narto-drama.com")
                            || !"/search/import".equals(uri.getPath()) || !source.equals(uri.getQueryParameter("provider"))
                            || !id.equals(uri.getQueryParameter("book_id"))) continue;
                    String normalizedTitle = title.toLowerCase(Locale.ROOT);
                    if (!normalizedTitle.matches(".*[а-яё].*")
                            || (!source.equals("moboreels") && !(normalizedTitle.contains("дубляж") || normalizedTitle.contains("озвучка")))) continue;
                    if (!normalizedTitle.contains(query.trim().toLowerCase(Locale.ROOT))) continue;
                    String cover = row.optString("poster_url");
                    if (cover.startsWith("/")) cover = BASE + cover;
                    items.put(id, new VibeSource.Drama(id, url, title, cover, row.optString("description"), "ru", source));
                }
            }
            return new ArrayList<>(items.values());
        } catch (JSONException e) { throw new IOException("Некорректный ответ каталога", e); }
    }

    public static List<VibeSource.Episode> episodes(VibeSource.Drama drama) throws IOException {
        String page = get(detailUrl(drama));
        Matcher links = Pattern.compile("class=\"episode-item\"[^>]*title=\"Episode ([0-9]+)\"").matcher(page);
        LinkedHashMap<Integer, VibeSource.Episode> episodes = new LinkedHashMap<>();
        while (links.find()) {
            int number = Integer.parseInt(links.group(1));
            if (number > 0 && number <= 1000) episodes.put(number, new VibeSource.Episode(number, false));
        }
        if (episodes.isEmpty()) throw new IOException("Список серий недоступен");
        return new ArrayList<>(episodes.values());
    }

    public static String stream(VibeSource.Drama drama, int number) throws IOException {
        return stream(drama, number, false);
    }

    static String stream(VibeSource.Drama drama, int number, boolean refresh) throws IOException {
        if (number < 1 || number > 1000) throw new IOException("Некорректный номер серии");
        String detail = detailUrl(drama);
        String page = get(detail + "/" + number + "?lang=ru-RU");
        if (!page.contains("const initialEpisodeNumber = " + number + ";")
                || !page.contains("const movieSourceAppName = \"" + drama.source + "\";")) throw new IOException("Источник вернул другую серию");
        Matcher found = Pattern.compile("const initialSourceUrl = (\"(?:\\\\.|[^\"\\\\])*\")\\s*;").matcher(page);
        try {
            String url = found.find() ? (String) new JSONTokener(found.group(1)).nextValue() : "";
            if (drama.source.equals("moboreels")) {
                Matcher context = Pattern.compile("const refreshSourceContextToken = (\"(?:\\\\.|[^\"\\\\])*\")\\s*;").matcher(page);
                if (!context.find()) throw new IOException("Данные сериала недоступны");
                String[] parts = ((String) new JSONTokener(context.group(1)).nextValue()).split("\\.");
                if (parts.length != 2) throw new IOException("Некорректные данные сериала");
                JSONObject metadata = new JSONObject(new String(Base64.decode(parts[0], Base64.URL_SAFE | Base64.NO_WRAP), StandardCharsets.UTF_8));
                if (!drama.id.equals(metadata.optString("source_book_id")) || !drama.source.equals(metadata.optString("source_app_name")))
                    throw new IOException("Источник вернул другой сериал");
            }
            if ((url.isEmpty() || refresh) && (drama.source.equals("dramawave") || drama.source.equals("moboreels"))) {
                Matcher context = Pattern.compile("const refreshSourceContextToken = (\"(?:\\\\.|[^\"\\\\])*\")\\s*;").matcher(page);
                if (!context.find()) throw new IOException("Обновление видео недоступно");
                String token = (String) new JSONTokener(context.group(1)).nextValue();
                String[] parts = token.split("\\.");
                if (parts.length != 2) throw new IOException("Некорректные данные сериала");
                JSONObject metadata = new JSONObject(new String(Base64.decode(parts[0], Base64.URL_SAFE | Base64.NO_WRAP), StandardCharsets.UTF_8));
                if (metadata.optLong("movie_id") <= 0 || !drama.id.equals(metadata.optString("source_book_id"))
                        || !drama.source.equals(metadata.optString("source_app_name"))) throw new IOException("Источник вернул другой сериал");
                String path = Uri.parse(detail).getPath();
                JSONObject updated = new JSONObject(get("https://nartodrama.com/e/rs" + path + "/" + number
                        + "/refresh-source?lang=ru-RU&force=1&rs_ctx=" + URLEncoder.encode(token, "UTF-8")));
                if (!updated.optBoolean("ok") || updated.optInt("episode_number") != number
                        || updated.optLong("movie_id") != metadata.optLong("movie_id")) throw new IOException("Видео недоступно");
                url = updated.optString("play_url", "");
            }
            Uri uri = Uri.parse(url);
            if (!(drama.source.equals("dramawave") && safeHost(uri, "stream.narto-drama.com"))
                    && !(drama.source.equals("dramabox") && safeHost(uri, "dramabox-stream.narto-drama.com"))
                    && !(drama.source.equals("dramawave") && uri.getHost() != null
                    && uri.getHost().matches("video-v[0-9]+\\.mydramawave\\.com") && safeHost(uri, uri.getHost()))
                    && !(drama.source.equals("moboreels") && uri.getHost() != null
                    && uri.getHost().matches("moboreels-e[0-9]+\\.(?:narto-drama\\.com|nartodrama-api\\.online)")
                    && safeHost(uri, uri.getHost())))
                throw new IOException("Неизвестный адрес видео");
            return url;
        } catch (JSONException | ClassCastException | IllegalArgumentException e) { throw new IOException("Некорректный адрес видео", e); }
    }

    static boolean matches(VibeSource.Drama drama) {
        if (drama == null || !("dramawave".equals(drama.source) || "dramabox".equals(drama.source)
                || "moboreels".equals(drama.source)) || !drama.id.matches("[a-zA-Z0-9_-]{1,100}")) return false;
        Uri uri = Uri.parse(drama.slug);
        return safeHost(uri, "edge.narto-drama.com") && "/search/import".equals(uri.getPath())
                && uri.getQueryParameters("provider").size() == 1 && uri.getQueryParameters("book_id").size() == 1
                && drama.source.equals(uri.getQueryParameter("provider"))
                && drama.id.equals(uri.getQueryParameter("book_id"));
    }

    static String catalogUrl(VibeSource.Drama drama) throws IOException {
        if (matches(drama)) return drama.slug;
        // 0.21.4 saved official MoboReels pages in bookmarks, history and the catalog cache.
        if (drama != null && "moboreels".equals(drama.source) && "ru".equals(drama.language)
                && drama.id.matches("[0-9]{1,32}")) {
            Uri series = OfficialCatalog.watchUri(drama.source, drama.slug);
            String slug = series == null ? null : series.getLastPathSegment();
            if (slug != null && (slug.equals(drama.id) || slug.endsWith("-" + drama.id))) {
                for (VibeSource.Drama row : catalog(drama.source, "")) {
                    if (drama.id.equals(row.id) && drama.language.equals(row.language) && matches(row)) return row.slug;
                }
            }
        }
        throw new IOException("Некорректный сериал");
    }

    private static String detailUrl(VibeSource.Drama drama) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(catalogUrl(drama)).openConnection();
        c.setInstanceFollowRedirects(false);
        c.setConnectTimeout(15000); c.setReadTimeout(20000);
        try {
            if (c.getResponseCode() != 302) throw new IOException("Сериал недоступен");
            Uri target = Uri.parse(c.getHeaderField("Location"));
            if (!safeHost(target, "edge.narto-drama.com") || target.getPath() == null
                    || !target.getPath().matches("/detail/watch/[a-zA-Z0-9-]+")) throw new IOException("Некорректный адрес сериала");
            return BASE + target.getPath();
        } finally { c.disconnect(); }
    }

    private static boolean safeHost(Uri uri, String host) {
        return "https".equals(uri.getScheme()) && host.equals(uri.getHost()) && uri.getUserInfo() == null
                && (uri.getPort() == -1 || uri.getPort() == 443);
    }

    private static String get(String url) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setInstanceFollowRedirects(false);
        c.setConnectTimeout(15000); c.setReadTimeout(30000);
        c.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 Chrome/120.0 Mobile Safari/537.36");
        if (url.startsWith("https://nartodrama.com/e/rs/")) c.setRequestProperty("Accept", "application/json");
        try {
            if (c.getResponseCode() != 200) throw new IOException("Источник вернул HTTP " + c.getResponseCode());
            try (InputStream in = c.getInputStream(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
                byte[] buffer = new byte[8192]; int n;
                while ((n = in.read(buffer)) != -1) {
                    if (out.size() + n > MAX_RESPONSE) throw new IOException("Слишком большой ответ");
                    out.write(buffer, 0, n);
                }
                return new String(out.toByteArray(), StandardCharsets.UTF_8);
            }
        } finally { c.disconnect(); }
    }
}
