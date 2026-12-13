package kz.shortdrama.viewer;


import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.json.JSONTokener;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URLEncoder;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Public VibeShort catalog and free episodes. Call all network methods off the UI thread. */
public final class VibeSource {
    private static final String BASE = "https://www.vibeshort.live";
    private static final int MAX_RESPONSE_BYTES = 8 * 1024 * 1024;

    private VibeSource() {}

    public static final class Drama {
        public final String id;
        public final String slug;
        public final String title;
        public final String coverUrl;
        public final String description;
        public final String language;
        public final String source;
        public final String code;

        public Drama(String id, String slug, String title, String coverUrl, String description) {
            this(id, slug, title, coverUrl, description, "ru");
        }

        public Drama(String id, String slug, String title, String coverUrl, String description,
                     String language) {
            this(id, slug, title, coverUrl, description, language, "vibeshort");
        }

        public Drama(String id, String slug, String title, String coverUrl, String description,
                     String language, String source) {
            this(id, slug, title, coverUrl, description, language, source, "");
        }

        public Drama(String id, String slug, String title, String coverUrl, String description,
                     String language, String source, String code) {
            this.id = id;
            this.slug = slug;
            this.title = title;
            this.coverUrl = coverUrl;
            this.description = description;
            this.language = language == null || language.isEmpty() ? "ru" : language;
            this.source = source == null || source.isEmpty() || source.equals("null") ? "vibeshort" : source;
            this.code = code != null && code.matches("[0-9]+") ? code : "";
        }
    }

    public static final class Episode {
        public final int number;
        public final boolean isFree;
        public final String page;

        public Episode(int number, boolean isFree) {
            this(number, isFree, null);
        }

        Episode(int number, boolean isFree, String page) {
            this.page = page;
            this.number = number;
            this.isFree = isFree;
        }
    }

    public static List<Drama> catalog(int page) throws IOException {
        checkPage(page);
        if (page > 1) return new ArrayList<>();
        String html = get("/ru");
        Matcher scripts = Pattern.compile("<script[^>]*>self\\.__next_f\\.push\\((\\[.*?\\])\\)</script>", Pattern.DOTALL).matcher(html);
        StringBuilder flight = new StringBuilder();
        while (scripts.find()) {
            try {
                JSONArray chunk = new JSONArray(scripts.group(1));
                if (chunk.length() > 1 && chunk.opt(1) instanceof String) flight.append(chunk.getString(1));
            } catch (JSONException ignored) { }
        }
        LinkedHashMap<String, Drama> unique = new LinkedHashMap<>();
        String data = flight.toString();
        String marker = "\"dramas\":";
        for (int pos = data.indexOf(marker); pos >= 0; pos = data.indexOf(marker, pos + marker.length())) {
            try {
                Object value = new JSONTokener(data.substring(pos + marker.length())).nextValue();
                if (!(value instanceof JSONArray)) continue;
                JSONArray list = (JSONArray) value;
                for (int i = 0; i < list.length(); i++) {
                    JSONObject item = list.optJSONObject(i);
                    Drama drama = item == null ? null : parseDrama(item);
                    if (drama != null) unique.put(drama.id, drama);
                }
            } catch (JSONException ignored) { }
        }
        if (unique.isEmpty()) throw new IOException("Не удалось загрузить русскую подборку VibeShort");
        return new ArrayList<>(unique.values());
    }

    public static List<Drama> search(String query, int page) throws IOException {
        checkPage(page);
        if (query == null || query.trim().isEmpty()) return new ArrayList<>();
        if (query.length() > 256) throw new IOException("Поисковый запрос слишком длинный");
        return dramas("/api/search?q=" + encode(query.trim()) + "&page=" + page + "&lang=ru");
    }

    public static List<Episode> episodes(Drama drama) throws IOException {
        return parseEpisodes(loadEpisodes(drama));
    }

    static List<Episode> parseEpisodes(JSONArray data) {
        EpisodeIndex result = new EpisodeIndex();
        for (int i = 0; i < data.length(); i++) {
            JSONObject item = data.optJSONObject(i);
            if (item != null) result.add(item.optInt("number"), Boolean.TRUE.equals(item.opt("is_free"))
                    && compatible(item.optString("play_url", "")), null);
        }
        return result.build();
    }

    // A free label alone is not a playback address. Accept only unprotected standard
    // media on first-party HTTPS hosts; no partner endpoints, custom encryption or player emulation.
    static boolean compatible(String url) {
        try {
            URI uri = URI.create(url);
            String host = uri.getHost() == null ? "" : uri.getHost().toLowerCase(java.util.Locale.ROOT);
            String path = uri.getPath() == null ? "" : uri.getPath().toLowerCase(java.util.Locale.ROOT);
            return "https".equals(uri.getScheme()) && uri.getUserInfo() == null
                    && (uri.getPort() == -1 || uri.getPort() == 443)
                    && (host.equals("vibeshort.live") || host.endsWith(".vibeshort.live")
                        || host.equals("shorttv.live") || host.endsWith(".shorttv.live"))
                    && !path.contains("encrypted") && (path.endsWith(".mp4") || path.endsWith(".m3u8"));
        } catch (IllegalArgumentException invalid) { return false; }
    }

    public static String stream(Drama drama, int number) throws IOException {
        if (number < 1 || number > EpisodeIndex.MAX) throw new IOException("Некорректный номер серии");
        return freeStream(loadEpisodes(drama), number);
    }

    static String freeStream(JSONArray data, int number) throws IOException {
        boolean free = false;
        for (Episode entry : parseEpisodes(data)) if (entry.number == number) free = entry.isFree;
        if (!free) throw new IOException("Доступ к этой серии определяет VibeShort");
        for (int i = 0; i < data.length(); i++) {
            JSONObject item = data.optJSONObject(i);
            if (item == null || item.optInt("number", 0) != number) continue;
            String url = item.optString("play_url", "");
            if (compatible(url)) return url;
            throw new IOException("Источник не предоставил совместимое видео");
        }
        throw new IOException("Серия не найдена");
    }

    private static List<Drama> dramas(String path) throws IOException {
        try {
            JSONObject response = new JSONObject(get(path));
            JSONArray list = response.getJSONArray("list");
            List<Drama> result = new ArrayList<>();
            for (int i = 0; i < list.length(); i++) {
                JSONObject item = list.optJSONObject(i);
                if (item == null) continue;
                Drama drama = parseDrama(item);
                if (drama != null) result.add(drama);
            }
            return result;
        } catch (JSONException error) {
            throw new IOException("Не удалось прочитать каталог VibeShort", error);
        }
    }

    private static Drama parseDrama(JSONObject item) {
        String id = item.optString("id", "");
        String title = item.optString("title", "");
        if (!id.matches("[0-9]+") || !Pattern.compile("[А-Яа-яЁё]").matcher(title).find()) return null;
        return new Drama(id, item.optString("slug", ""), title, item.optString("cover_url", ""),
                item.optString("description", ""), "ru", "vibeshort", item.optString("code", ""));
    }

    private static JSONArray loadEpisodes(Drama drama) throws IOException {
        if (drama == null || drama.id == null || !drama.id.matches("[0-9]+")) {
            throw new IOException("Некорректный идентификатор сериала");
        }
        return episodeRequest(drama.id, "ru");
    }

    private static JSONArray episodeRequest(String id, String language) throws IOException {
        try {
            return new JSONArray(get("/api/episodes?dramaId=" + id + "&lang=" + encode(language)));
        } catch (JSONException error) {
            throw new IOException("Не удалось прочитать список серий VibeShort", error);
        }
    }

    private static void checkPage(int page) throws IOException {
        if (page < 1) throw new IOException("Некорректный номер страницы");
    }

    private static String encode(String value) throws IOException {
        return URLEncoder.encode(value, "UTF-8");
    }

    private static String get(String path) throws IOException {
        return getUrl(BASE + path);
    }

    private static String getUrl(String url) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) new URL(url).openConnection();
        connection.setConnectTimeout(15000);
        connection.setReadTimeout(20000);
        connection.setRequestProperty("Accept", "application/json");
        connection.setInstanceFollowRedirects(false);
        connection.setRequestProperty("User-Agent", "DramaViewer/" + BuildConfig.VERSION_NAME + " (Android)");
        connection.setUseCaches(false);
        try {
            int status = connection.getResponseCode();
            if (status < 200 || status >= 300) {
                throw new IOException("VibeShort вернул ошибку HTTP " + status);
            }
            try (InputStream input = connection.getInputStream();
                 ByteArrayOutputStream output = new ByteArrayOutputStream()) {
                byte[] buffer = new byte[8192];
                int size;
                while ((size = input.read(buffer)) != -1) {
                    if (output.size() + size > MAX_RESPONSE_BYTES) {
                        throw new IOException("Ответ VibeShort слишком большой");
                    }
                    output.write(buffer, 0, size);
                }
                return new String(output.toByteArray(), StandardCharsets.UTF_8);
            }
        } finally {
            connection.disconnect();
        }
    }
}
