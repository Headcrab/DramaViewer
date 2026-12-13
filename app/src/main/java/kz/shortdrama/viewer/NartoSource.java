package kz.shortdrama.viewer;

import android.net.Uri;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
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
        Matcher links = Pattern.compile("class=\"episode-item\"[^>]*title=\"Episode ([0-9]{1,4})\"").matcher(page);
        LinkedHashMap<Integer, VibeSource.Episode> episodes = new LinkedHashMap<>();
        while (links.find()) {
            int number = Integer.parseInt(links.group(1));
            if (number > 0 && number <= EpisodeIndex.MAX) episodes.put(number, new VibeSource.Episode(number, false));
        }
        if (episodes.isEmpty()) throw new IOException("Список серий недоступен");
        return new ArrayList<>(episodes.values());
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

    private static String detailUrl(VibeSource.Drama drama) throws IOException {
        if (!matches(drama)) throw new IOException("Некорректный сериал");
        HttpURLConnection c = (HttpURLConnection) new URL(drama.slug).openConnection();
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
