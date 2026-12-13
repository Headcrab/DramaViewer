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
import java.net.URI;
import java.net.URLEncoder;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Locale;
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
            this.number = number;
            this.isFree = isFree;
            this.page = page;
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
        JSONArray data = loadEpisodes(drama);
        List<Episode> result = new ArrayList<>();
        for (int i = 0; i < data.length(); i++) {
            JSONObject item = data.optJSONObject(i);
            if (item == null) continue;
            int number = item.optInt("number", 0);
            if (number > 0) result.add(new Episode(number, Boolean.TRUE.equals(item.opt("is_free"))));
        }
        return result;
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

    static boolean compatible(String url) {
        try {
            URI uri = URI.create(url);
            String host = uri.getHost() == null ? "" : uri.getHost().toLowerCase(Locale.ROOT);
            String path = uri.getPath() == null ? "" : uri.getPath().toLowerCase(Locale.ROOT);
            return "https".equals(uri.getScheme()) && uri.getUserInfo() == null
                    && (uri.getPort() == -1 || uri.getPort() == 443)
                    && (host.equals("vibeshort.live") || host.endsWith(".vibeshort.live")
                        || host.equals("shorttv.live") || host.endsWith(".shorttv.live"))
                    && !path.contains("encrypted") && (path.endsWith(".mp4") || path.endsWith(".m3u8"));
        } catch (IllegalArgumentException invalid) { return false; }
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

    public static String stream(Drama drama, int number) throws IOException {
        return stream(drama, number, false);
    }

    static String stream(Drama drama, int number, boolean russianConfirmed) throws IOException {
        if (number < 1 || number > EpisodeIndex.MAX) throw new IOException("Некорректный номер серии");
        JSONArray data;
        try {
            data = loadEpisodes(drama);
        } catch (IOException unavailable) {
            try {
                return alternativeStream(drama.id, number);
            } catch (IOException fallbackUnavailable) {
                return nartoStream(drama, number, false, russianConfirmed);
            }
        }
        for (int i = 0; i < data.length(); i++) {
            JSONObject item = data.optJSONObject(i);
            if (item == null || item.optInt("number", 0) != number) continue;
            if (!Boolean.TRUE.equals(item.opt("is_free"))) {
                try { return nartoStream(drama, number, false, russianConfirmed); }
                catch (IOException unavailable) { return alternativeStream(drama.id, number); }
            }
            String url = item.optString("play_url", "");
            try {
                URI uri = URI.create(url);
                if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null
                        || uri.getUserInfo() != null) {
                    throw new IllegalArgumentException();
                }
                return url;
            } catch (IllegalArgumentException error) {
                throw new IOException("Источник не предоставил адрес видео", error);
            }
        }
        throw new IOException("Серия не найдена");
    }

    static String nartoStream(Drama drama, int number) throws IOException {
        return nartoStream(drama, number, false);
    }

    static String nartoStream(Drama drama, int number, boolean skipDirect) throws IOException {
        return nartoStream(drama, number, skipDirect, false);
    }

    static String nartoStream(Drama drama, int number, boolean skipDirect, boolean russianConfirmed) throws IOException {
        if (drama == null || drama.id == null || !drama.id.matches("[0-9]+") || number < 1 || number > 1000
                || drama.title == null || drama.title.isEmpty()) throw new IOException("Некорректный сериал или серия");
        try {
            String code = drama.code;
            if (code.isEmpty()) {
                JSONObject original = new JSONObject(get("/api/search?q=" + encode(drama.title) + "&page=1&lang=ru"));
                JSONArray originalItems = original.optJSONArray("list");
                for (int i = 0; originalItems != null && i < originalItems.length(); i++) {
                    JSONObject item = originalItems.optJSONObject(i);
                    if (item != null && drama.id.equals(item.optString("id"))) {
                        code = item.optString("code", "");
                        break;
                    }
                }
                if (!code.matches("[0-9]+")) {
                    for (Drama item : catalog(1)) {
                        if (drama.id.equals(item.id)) { code = item.code; break; }
                    }
                }
            }
            if (!code.matches("[0-9]+")) throw new IOException("Идентификатор сериала недоступен");
            String title = drama.title.toLowerCase(Locale.ROOT);
            if (!skipDirect && (russianConfirmed || title.contains("дубляж") || title.contains("озвучка"))) {
                try { return nartoDirectStream(code, number); }
                catch (IOException unavailable) { /* Try an indexed copy. */ }
            }
            JSONObject response = new JSONObject(getUrl("https://edge.narto-drama.com/search?q=" + encode(drama.title)
                    + "&limit=50&lang=ru-RU"));
            JSONArray items = response.optJSONArray("items");
            if (!response.optBoolean("ok") || items == null) throw new IOException("Резервный поиск недоступен");
            String path = null;
            for (int i = 0; i < items.length(); i++) {
                JSONObject item = items.optJSONObject(i);
                if (item == null || !"local".equals(item.optString("source_type"))
                        || !"ru-RU".equals(item.optString("language_code"))
                        || !drama.title.equalsIgnoreCase(item.optString("title"))) continue;
                URI uri = URI.create(item.optString("url"));
                if (uri.isAbsolute() || uri.getRawAuthority() != null || uri.getPath() == null
                        || !uri.getPath().matches("/detail/watch/[a-zA-Z0-9-]+")) continue;
                if (path != null) throw new IOException("Неоднозначное совпадение сериала");
                path = uri.getPath();
            }
            if (path == null) throw new IOException("Русская версия серии не найдена");
            String page = getUrl("https://edge.narto-drama.com" + path + "/" + number + "?lang=ru-RU");
            if (!page.contains("const movieSourceAppName = \"shortmax\";")
                    || !page.contains("\"episodeNumber\":" + number + ",")) throw new IOException("Источник вернул другую серию");
            Matcher match = Pattern.compile("const refreshSourceContextToken = (\"(?:\\\\.|[^\"\\\\])*\")\\s*;").matcher(page);
            if (!match.find()) throw new IOException("Обновление видео недоступно");
            String token = new JSONTokener(match.group(1)).nextValue().toString();
            String[] parts = token.split("\\.");
            if (parts.length != 2) throw new IOException("Некорректные данные сериала");
            JSONObject metadata = new JSONObject(new String(Base64.decode(parts[0], Base64.URL_SAFE | Base64.NO_WRAP), StandardCharsets.UTF_8));
            if (!code.equals(metadata.optString("source_book_id")) || !"shortmax".equals(metadata.optString("source_app_name"))
                    || !"ru-RU".equals(metadata.optString("language"))) throw new IOException("Источник вернул другой сериал");
            JSONObject fresh = new JSONObject(getUrl("https://nartodrama.com/e/rs" + path + "/" + number
                    + "/refresh-source?lang=ru-RU&force=1&rs_ctx=" + encode(token)));
            if (!fresh.optBoolean("ok") || fresh.optInt("episode_number") != number) throw new IOException("Видео недоступно");
            String url = fresh.optString("play_url", "");
            URI stream = URI.create(url);
            if (!"https".equalsIgnoreCase(stream.getScheme()) || stream.getUserInfo() != null
                    || !"shortmax-stream.narto-drama.com".equalsIgnoreCase(stream.getHost())
                    || (stream.getPort() != -1 && stream.getPort() != 443)) throw new IOException("Неизвестный адрес видео");
            return url;
        } catch (JSONException | IllegalArgumentException error) {
            throw new IOException("Не удалось прочитать ответ источника серий", error);
        }
    }

    private static String nartoDirectStream(String code, int number) throws IOException {
        String path = "/detail/dummy/shortmax/" + code + "/" + number;
        String page = getUrl("https://edge.narto-drama.com" + path + "?target_lang=ru-RU&lang=ru-RU");
        try {
            if (!page.contains("const movieSourceAppName = \"shortmax\";")
                    || !page.contains("const initialEpisodeNumber = " + number + ";")) throw new IOException("Источник вернул другую серию");
            Matcher watchMatch = Pattern.compile("const initialWatchUrl = (\"(?:\\\\.|[^\"\\\\])*\")\\s*;").matcher(page);
            Matcher sourceMatch = Pattern.compile("const initialSourceUrl = (\"(?:\\\\.|[^\"\\\\])*\")\\s*;").matcher(page);
            if (!watchMatch.find() || !sourceMatch.find()) throw new IOException("Видео недоступно");
            String watch = new JSONTokener(watchMatch.group(1)).nextValue().toString();
            URI watchUri = URI.create(watch);
            if (!"https".equalsIgnoreCase(watchUri.getScheme()) || watchUri.getUserInfo() != null
                    || !"edge.narto-drama.com".equalsIgnoreCase(watchUri.getHost()) || !path.equals(watchUri.getPath())
                    || (watchUri.getPort() != -1 && watchUri.getPort() != 443)) throw new IOException("Источник вернул другой сериал");
            String url = new JSONTokener(sourceMatch.group(1)).nextValue().toString();
            URI stream = URI.create(url);
            if (!"https".equalsIgnoreCase(stream.getScheme()) || stream.getUserInfo() != null
                    || !"shortmax-stream.narto-drama.com".equalsIgnoreCase(stream.getHost())
                    || (stream.getPort() != -1 && stream.getPort() != 443)) throw new IOException("Неизвестный адрес видео");
            return url;
        } catch (JSONException | IllegalArgumentException error) {
            throw new IOException("Не удалось прочитать ответ источника серий", error);
        }
    }

    static String alternativeStream(String id, int number) throws IOException {
        return alternativeStream("vibeshort", id, number);
    }

    static String alternativeStream(String platform, String id, int number) throws IOException {
        if (!"vibeshort".equals(platform) && !"shortmax".equals(platform)) {
            throw new IOException("Неизвестный источник");
        }
        try {
            JSONObject response = new JSONObject(getUrl(
                    "https://vibeshort.org/api/" + platform + "/watch/" + id + "/" + number + "?lang=ru"));
            if (response.optInt("code") != 200) throw new IOException("Источник не предоставил эту серию");
            JSONObject data = response.optJSONObject("data");
            Uri wrapper = Uri.parse(data == null ? "" : data.optString("url", ""));
            if (!"https".equalsIgnoreCase(wrapper.getScheme())
                    || !"shortmax.dramakuy.id".equalsIgnoreCase(wrapper.getHost())
                    || !"/api/proxy/stream.m3u8".equals(wrapper.getPath())
                    || wrapper.getUserInfo() != null) {
                throw new IOException("Источник вернул неподдерживаемый адрес видео");
            }
            String url = wrapper.getQueryParameter("url");
            URI stream = URI.create(url == null ? "" : url);
            String host = stream.getHost();
            if (!"https".equalsIgnoreCase(stream.getScheme()) || stream.getUserInfo() != null
                    || host == null || !(host.equals("shorttv.live") || host.endsWith(".shorttv.live"))) {
                throw new IOException("Источник вернул неподдерживаемый адрес видео");
            }
            return url;
        } catch (JSONException | IllegalArgumentException error) {
            throw new IOException("Не удалось прочитать ответ источника серий", error);
        }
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
        if (url.startsWith("https://edge.narto-drama.com/search?")) connection.setRequestProperty("X-Requested-With", "XMLHttpRequest");
        connection.setRequestProperty("User-Agent", url.startsWith("https://edge.narto-drama.com/") || url.startsWith("https://nartodrama.com/")
                ? "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 Chrome/120.0 Mobile Safari/537.36" : "DramaViewer/0.2 (Android)");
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
