package kz.shortdrama.viewer;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** ReelShort's public Russian-dubbed selection and publicly available episodes. */
public final class ReelSource {
    private static final String BASE = "https://www.reelshort.com";
    private static final String EPISODE_API = "https://api.sansekai.my.id/api/reelshort/get-episode";
    private static final int MAX_RESPONSE = 8 * 1024 * 1024;
    static final int PAGE_SIZE = 12;
    private static final Pattern NEXT = Pattern.compile(
            "<script\\s+id=\"__NEXT_DATA__\"[^>]*>(.*?)</script>", Pattern.DOTALL);
    private static final Pattern HREF = Pattern.compile("href=\"([^\"]+)\"");

    private ReelSource() {}

    public static List<VibeSource.Drama> catalog(int page) throws IOException {
        if (page < 1) throw new IOException("Некорректный номер страницы");
        return page(loadCatalog(), page);
    }

    static List<VibeSource.Drama> loadCatalog() throws IOException {
        String html = get("/ru");
        String shelfPath = null;
        Matcher shelves = Pattern.compile("href=\"([^\"]+)\"[^>]*>Русская озвучка</a>").matcher(html);
        if (shelves.find()) shelfPath = shelves.group(1).replace("&amp;", "&");
        if (shelfPath == null || !shelfPath.startsWith("/ru/shelf/")) {
            throw new IOException("Русская подборка ReelShort недоступна");
        }
        List<VibeSource.Drama> result = new ArrayList<>();
        try {
            JSONArray books = props(get(shelfPath)).getJSONArray("list");
            for (int j = 0; j < books.length(); j++) {
                JSONObject book = books.optJSONObject(j);
                if (book == null) continue;
                String id = book.optString("book_id", "");
                String chapter = book.optString("chapter_id", "");
                String title = book.optString("book_title", "");
                if (id.matches("[a-fA-F0-9]{24}") && chapter.matches("[a-zA-Z0-9]+")
                        && !title.isEmpty() && "ru".equals(book.optString("lang"))) {
                    String path = "/ru/episodes/episode-1-x-" + id + "-" + chapter;
                    result.add(new VibeSource.Drama(id, path, title, book.optString("book_pic", ""),
                            book.optString("special_desc", ""), "ru", "reelshort"));
                }
            }
        } catch (JSONException e) {
            throw new IOException("Не удалось прочитать русскую подборку ReelShort", e);
        }
        if (result.isEmpty()) throw new IOException("Русская подборка ReelShort недоступна");
        return result;
    }

    public static List<VibeSource.Drama> search(String query, int page) throws IOException {
        if (query == null || query.trim().isEmpty()) return new ArrayList<>();
        if (query.length() > 256) throw new IOException("Поисковый запрос слишком длинный");
        String wanted = query.trim().toLowerCase(Locale.ROOT);
        List<VibeSource.Drama> result = new ArrayList<>();
        if (page < 1) throw new IOException("Некорректный номер страницы");
        for (VibeSource.Drama drama : loadCatalog()) {
            if (drama.title.toLowerCase(Locale.ROOT).contains(wanted)) result.add(drama);
        }
        return page(result, page);
    }

    private static List<VibeSource.Drama> page(List<VibeSource.Drama> all, int page) {
        long first = (long) (page - 1) * PAGE_SIZE;
        if (first >= all.size()) return new ArrayList<>();
        return new ArrayList<>(all.subList((int) first, Math.min((int) first + PAGE_SIZE, all.size())));
    }

    public static List<VibeSource.Episode> episodes(VibeSource.Drama drama) throws IOException {
        Movie movie;
        try { movie = movie(drama); }
        catch (IOException unavailable) {
            try {
                String directPage = nartoDirectPage(drama, 1);
                Matcher found = Pattern.compile("const episodeItemsRaw = (\\[.*?\\]);", Pattern.DOTALL).matcher(directPage);
                if (!found.find()) throw new IOException("Список серий недоступен");
                JSONArray items = new JSONArray(found.group(1));
                List<VibeSource.Episode> direct = new ArrayList<>();
                List<Integer> seen = new ArrayList<>();
                for (int i = 0; i < items.length(); i++) {
                    JSONObject item = items.optJSONObject(i);
                    int number = item == null ? 0 : item.optInt("route_episode_number");
                    if (number > 0 && number <= 1000 && !seen.contains(number)) {
                        seen.add(number);
                        direct.add(new VibeSource.Episode(number, false));
                    }
                }
                if (direct.isEmpty()) throw new IOException("Список серий недоступен");
                return direct;
            } catch (IOException | JSONException unavailableDirect) { /* Try the indexed copy. */ }
            String path = nartoPath(drama);
            String first = getUrl("https://edge.narto-drama.com" + path + "/1?lang=ru-RU");
            if (!first.contains("const movieSourceAppName = \"reelshort\";")
                    || !first.contains("\"episodeNumber\":1,")) throw new IOException("Источник вернул другой сериал");
            String page = getUrl("https://edge.narto-drama.com" + path + "?lang=ru-RU");
            Matcher links = Pattern.compile("class=\"episode-item\"[^>]*title=\"Episode ([0-9]+)\"").matcher(page);
            List<VibeSource.Episode> result = new ArrayList<>();
            while (links.find()) {
                int number = Integer.parseInt(links.group(1));
                if (number > 0 && number <= 1000) result.add(new VibeSource.Episode(number, false));
            }
            if (result.isEmpty()) throw new IOException("Список серий недоступен");
            return result;
        }
        List<VibeSource.Episode> result = new ArrayList<>();
        for (int i = 1; i <= movie.count; i++) {
            if (episodePath(movie.html, drama.id, i) != null) {
                result.add(new VibeSource.Episode(i, movie.free(i)));
            }
        }
        return result;
    }

    public static String stream(VibeSource.Drama drama, int number) throws IOException {
        if (number < 1) throw new IOException("Некорректный номер серии");
        Movie movie;
        try { movie = movie(drama); }
        catch (IOException unavailable) { return nartoStream(drama, number); }
        if (!movie.free(number)) {
            try { return alternativeStream(drama.id, number); }
            catch (IOException unavailable) { return nartoStream(drama, number); }
        }
        try {
            String path = episodePath(movie.html, drama.id, number);
            if (path == null) throw new IOException("Серия не найдена");
            JSONObject data = props(get(path)).getJSONObject("data");
            if (!drama.id.equals(data.optString("book_id")) || data.optInt("serial_number") != number) {
                throw new IOException("Источник вернул другую серию");
            }
            String url = data.optString("video_url", "");
            URI uri = URI.create(url);
            if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null || uri.getUserInfo() != null) {
                throw new IllegalArgumentException();
            }
            return url;
        } catch (JSONException | IllegalArgumentException | IOException unavailable) {
            return nartoStream(drama, number);
        }
    }

    private static String alternativeStream(String id, int number) throws IOException {
        try {
            JSONObject response = new JSONObject(getUrl(EPISODE_API + "?bookId=" + id + "&episodeNumber=" + number));
            if (!response.optBoolean("success") || response.optBoolean("isLocked", true)) {
                throw new IOException("Источник не предоставил эту серию");
            }
            JSONArray videos = response.optJSONArray("videoList");
            String best = null;
            int bestScore = -1;
            for (int i = 0; videos != null && i < videos.length(); i++) {
                JSONObject video = videos.optJSONObject(i);
                if (video == null) continue;
                String candidate = video.optString("url", "");
                URI uri;
                try { uri = URI.create(candidate); } catch (IllegalArgumentException e) { continue; }
                String host = uri.getHost();
                if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getUserInfo() != null
                        || host == null || !(host.equals("crazymaplestudios.com")
                        || host.endsWith(".crazymaplestudios.com"))) continue;
                int score = Math.max(0, video.optInt("quality", 0))
                        + ("H264".equalsIgnoreCase(video.optString("encode")) ? 10000 : 0);
                if (score > bestScore) {
                    best = candidate;
                    bestScore = score;
                }
            }
            if (best == null) throw new IOException("Источник не предоставил адрес видео");
            return best;
        } catch (JSONException e) {
            throw new IOException("Не удалось прочитать ответ источника серий", e);
        }
    }

    static String nartoStream(VibeSource.Drama drama, int number) throws IOException {
        return nartoStream(drama, number, false);
    }

    static String nartoStream(VibeSource.Drama drama, int number, boolean skipDirect) throws IOException {
        if (number < 1 || number > 1000) throw new IOException("Некорректный номер серии");
        if (!skipDirect) {
            try {
                String page = nartoDirectPage(drama, number);
                Matcher source = Pattern.compile("const initialSourceUrl = (\"(?:\\\\.|[^\"\\\\])*\")\\s*;").matcher(page);
                if (!source.find()) throw new IOException("Видео недоступно");
                String url = new org.json.JSONTokener(source.group(1)).nextValue().toString();
                URI uri = URI.create(url);
                String host = uri.getHost();
                if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getUserInfo() != null || host == null
                        || !(host.equals("crazymaplestudios.com") || host.endsWith(".crazymaplestudios.com"))
                        || (uri.getPort() != -1 && uri.getPort() != 443)) throw new IOException("Неизвестный адрес видео");
                return url;
            } catch (IOException | JSONException | IllegalArgumentException unavailable) { /* Try the indexed copy. */ }
        }
        try {
            String path = nartoPath(drama);
            String page = getUrl("https://edge.narto-drama.com" + path + "/" + number + "?lang=ru-RU");
            if (!page.contains("const movieSourceAppName = \"reelshort\";")
                    || !page.contains("\"episodeNumber\":" + number + ",")) throw new IOException("Источник вернул другую серию");
            Matcher match = Pattern.compile("const initialSourceUrl = (\"(?:\\\\.|[^\"\\\\])*\")\\s*;").matcher(page);
            if (!match.find()) throw new IOException("Видео недоступно");
            String url = new org.json.JSONTokener(match.group(1)).nextValue().toString();
            URI uri = URI.create(url);
            String host = uri.getHost();
            if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getUserInfo() != null || host == null
                    || !(host.equals("crazymaplestudios.com") || host.endsWith(".crazymaplestudios.com"))
                    || (uri.getPort() != -1 && uri.getPort() != 443)) throw new IOException("Неизвестный адрес видео");
            return url;
        } catch (JSONException | IllegalArgumentException e) {
            throw new IOException("Не удалось прочитать ответ источника", e);
        }
    }

    private static String nartoDirectPage(VibeSource.Drama drama, int number) throws IOException {
        if (drama == null || drama.id == null || !drama.id.matches("[a-fA-F0-9]{24}")
                || !"ru".equalsIgnoreCase(drama.language) || number < 1 || number > 1000) throw new IOException("Некорректный сериал или серия");
        String path = "/detail/dummy/reelshort/" + drama.id + "/" + number;
        String page = getUrl("https://edge.narto-drama.com" + path + "?target_lang=ru-RU&lang=ru-RU");
        try {
            if (!page.contains("const movieSourceAppName = \"reelshort\";")
                    || !page.contains("const initialEpisodeNumber = " + number + ";")) throw new IOException("Источник вернул другую серию");
            Matcher watch = Pattern.compile("const initialWatchUrl = (\"(?:\\\\.|[^\"\\\\])*\")\\s*;").matcher(page);
            if (!watch.find()) throw new IOException("Адрес серии недоступен");
            android.net.Uri uri = android.net.Uri.parse(new org.json.JSONTokener(watch.group(1)).nextValue().toString());
            if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getUserInfo() != null
                    || (uri.getPort() != -1 && uri.getPort() != 443)) throw new IOException("Источник вернул другой сериал или язык");
            boolean direct = "edge.narto-drama.com".equalsIgnoreCase(uri.getHost()) && path.equals(uri.getPath())
                    && "ru-RU".equals(uri.getQueryParameter("target_lang"));
            if (!direct) {
                if (!("narto-drama.com".equalsIgnoreCase(uri.getHost()) || "edge.narto-drama.com".equalsIgnoreCase(uri.getHost()))
                        || uri.getPath() == null || !uri.getPath().matches("/detail/watch/[a-zA-Z0-9-]+/" + number)) {
                    throw new IOException("Источник вернул другой сериал или язык");
                }
                Matcher context = Pattern.compile("const refreshSourceContextToken = (\"(?:\\\\.|[^\"\\\\])*\")\\s*;").matcher(page);
                if (!context.find()) throw new IOException("Идентификатор сериала недоступен");
                String token = new org.json.JSONTokener(context.group(1)).nextValue().toString();
                String[] parts = token.split("\\.");
                if (parts.length != 2) throw new IOException("Некорректные данные сериала");
                JSONObject metadata = new JSONObject(new String(android.util.Base64.decode(parts[0], android.util.Base64.URL_SAFE | android.util.Base64.NO_WRAP), StandardCharsets.UTF_8));
                if (!drama.id.equalsIgnoreCase(metadata.optString("source_book_id"))
                        || !"reelshort".equals(metadata.optString("source_app_name"))
                        || !"ru-RU".equals(metadata.optString("language"))) throw new IOException("Источник вернул другой сериал или язык");
            }
            return page;
        } catch (JSONException | IllegalArgumentException e) {
            throw new IOException("Не удалось прочитать ответ источника", e);
        }
    }

    private static String nartoPath(VibeSource.Drama drama) throws IOException {
        if (drama == null || drama.title == null || drama.title.trim().isEmpty() || drama.description == null) throw new IOException("Не удалось сопоставить сериал");
        try {
            String query = URLEncoder.encode(drama.title, "UTF-8");
            JSONObject result = new JSONObject(getUrl("https://edge.narto-drama.com/search?q=" + query + "&limit=50&lang=ru-RU"));
            JSONArray items = result.optJSONArray("items");
            String description = drama.description.trim().replaceAll("\\s+", " ");
            if (!result.optBoolean("ok") || description.length() < 50 || items == null) throw new IOException("Не удалось сопоставить сериал");
            String prefix = description.substring(0, 50);
            String path = null;
            for (int i = 0; i < items.length(); i++) {
                JSONObject item = items.optJSONObject(i);
                if (item == null || !"local".equals(item.optString("source_type"))
                        || !"ru-RU".equals(item.optString("language_code"))
                        || !item.optString("title").equalsIgnoreCase("(Dubbing) " + drama.title.trim())
                        || !item.optString("description").trim().replaceAll("\\s+", " ").startsWith(prefix)) continue;
                URI uri = URI.create(item.optString("url"));
                if (uri.isAbsolute() || uri.getRawAuthority() != null || uri.getPath() == null
                        || !uri.getPath().matches("/detail/watch/[a-zA-Z0-9-]+")) continue;
                if (path != null) throw new IOException("Неоднозначное совпадение сериала");
                path = uri.getPath();
            }
            if (path == null) throw new IOException("Русская версия серии не найдена");
            return path;
        } catch (JSONException | IllegalArgumentException e) {
            throw new IOException("Не удалось прочитать ответ источника", e);
        }
    }

    static String cardPath(String slug, String id) {
        if (slug == null || id == null || !id.matches("[a-fA-F0-9]{24}")) return null;
        try {
            URI uri = URI.create(slug);
            if (slug.startsWith(BASE + "/ru/movie/") && uri.getPath().matches("/ru/movie/[^/?#\\\\]+-" + id)) {
                return uri.getRawPath();
            }
            if (slug.startsWith("/ru/episodes/")
                    && uri.getPath().matches("/ru/episodes/[^/?#\\\\]+-" + id + "-[a-zA-Z0-9]+")) {
                return uri.getRawPath();
            }
        } catch (IllegalArgumentException invalid) { return null; }
        return null;
    }

    private static Movie movie(VibeSource.Drama drama) throws IOException {
        String path = drama == null ? null : cardPath(drama.slug, drama.id);
        if (path == null) throw new IOException("Некорректный адрес сериала ReelShort");
        if (path.startsWith("/ru/episodes/")) {
            Matcher hrefs = HREF.matcher(get(path));
            path = null;
            while (hrefs.find()) {
                String href = hrefs.group(1).replace("&amp;", "&");
                if (!href.startsWith("/ru/movie/")) continue;
                path = cardPath(BASE + href, drama.id);
                if (path != null) break;
            }
            if (path == null) throw new IOException("Страница сериала ReelShort не найдена");
        }
        String html = get(path);
        try {
            JSONObject data = props(html).getJSONObject("data");
            if (!drama.id.equals(data.optString("book_id"))) throw new IOException("Источник вернул другой сериал");
            return new Movie(html, data.optInt("total", 0), data.optInt("paid_start", 0), data.optInt("is_paid", -1));
        } catch (JSONException e) {
            throw new IOException("Не удалось прочитать список серий ReelShort", e);
        }
    }

    private static String episodePath(String html, String id, int number) {
        if (id == null || !id.matches("[a-fA-F0-9]{24}")) return null;
        Matcher matcher = HREF.matcher(html);
        String prefix = "/episodes/episode-" + number + "-";
        while (matcher.find()) {
            String href = matcher.group(1).replace("&amp;", "&");
            if (href.startsWith("/ru/")) href = href.substring(3);
            if (!href.startsWith(prefix) || !href.contains("-" + id + "-")) continue;
            int query = href.indexOf('?');
            if (query >= 0) href = href.substring(0, query);
            return "/ru" + href;
        }
        return null;
    }

    private static JSONObject props(String html) throws IOException {
        Matcher matcher = NEXT.matcher(html);
        if (!matcher.find()) throw new IOException("Данные ReelShort отсутствуют");
        try {
            return new JSONObject(matcher.group(1)).getJSONObject("props").getJSONObject("pageProps");
        } catch (JSONException e) {
            throw new IOException("Не удалось прочитать данные ReelShort", e);
        }
    }

    private static String get(String path) throws IOException {
        if (path == null || !path.startsWith("/") || path.startsWith("//")) throw new IOException("Некорректный путь");
        return getUrl(BASE + path);
    }

    private static String getUrl(String url) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(20000);
        c.setUseCaches(false);
        if (url.startsWith("https://edge.narto-drama.com/search?")) c.setRequestProperty("X-Requested-With", "XMLHttpRequest");
        c.setRequestProperty("User-Agent", url.startsWith(EPISODE_API) ? "curl/8.7.1"
                : "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 Chrome/120.0 Mobile Safari/537.36");
        try {
            int status = c.getResponseCode();
            if (status < 200 || status >= 300) throw new IOException("ReelShort вернул ошибку HTTP " + status);
            try (InputStream in = c.getInputStream(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
                byte[] bytes = new byte[8192];
                int n;
                while ((n = in.read(bytes)) != -1) {
                    if (out.size() + n > MAX_RESPONSE) throw new IOException("Ответ ReelShort слишком большой");
                    out.write(bytes, 0, n);
                }
                return new String(out.toByteArray(), StandardCharsets.UTF_8);
            }
        } finally {
            c.disconnect();
        }
    }

    private static final String[][] REFERENCES = {
            {"Переродилась, чтобы полюбить того самого", "6981b17ac2c3f98da80d11ba", "91", "переродилась-чтобы-полюбить-того-самого-6981b17ac2c3f98da80d11ba"},
            {"Добро пожаловать в ад, Данте", "6a42343f0a4c032682026d94", "68", "добро-пожаловать-в-ад-данте-6a42343f0a4c032682026d94"},
            {"Как разбить сердце моего обидчика", "6a7d3e04869bd90fe60fb169", "67", "как-разбить-сердце-моего-обидчика-6a7d3e04869bd90fe60fb169"},
            {"Супер-крёстный: бывшая просит пощады", "6a3b765a33b979f44307fe01", "63", "супер-крёстный-бывшая-просит-пощады-6a3b765a33b979f44307fe01"},
            {"Расплата взлетает", "6981b1869fd3c33ab307b999", "41", "расплата-взлетает-6981b1869fd3c33ab307b999"},
            {"Скандальная тайна", "69e9d9bfae32abe97200475b", "70", "скандальная-тайна-69e9d9bfae32abe97200475b"},
            {"Обед, Обман и Опустошение", "69d4aa6874172c5ebb038916", "69", "обед-обман-и-опустошение-69d4aa6874172c5ebb038916"},
            {"Признайся или Разбейся", "6ae2e123a5a298ab0f0b897e", "50", "признайся-или-разбейся-6ae2e123a5a298ab0f0b897e"},
            {"Джинн по контракту", "6a3e44e89c09f596b00e2579", "67", "джинн-по-контракту-6a3e44e89c09f596b00e2579"}
    };

    static List<VibeSource.Drama> referenceTitles() {
        List<VibeSource.Drama> result = new ArrayList<>();
        for (String[] row : REFERENCES) {
            result.add(new VibeSource.Drama(row[1], "https://www.reelshort.com/ru/movie/" + row[3],
                    row[0], "", "Русский дубляж", "ru", "reelshort"));
        }
        return result;
    }

    static int total(VibeSource.Drama drama) {
        for (String[] row : REFERENCES) if (row[1].equals(drama.id)) return Integer.parseInt(row[2]);
        return 0;
    }

    private static final class Movie {
        final String html;
        final int count;
        final int paidStart;
        final int isPaid;

        Movie(String html, int count, int paidStart, int isPaid) {
            this.html = html;
            this.count = Math.max(0, Math.min(count, 1000));
            this.paidStart = paidStart;
            this.isPaid = isPaid;
        }

        boolean free(int number) {
            return number > 0 && number <= count && (paidStart > 0 ? number < paidStart : isPaid == 0);
        }
    }
}
