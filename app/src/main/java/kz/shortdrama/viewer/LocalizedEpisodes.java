package kz.shortdrama.viewer;

import android.net.Uri;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class LocalizedEpisodes {
    private static final Pattern SERIES_ID = Pattern.compile("-([1-9][0-9]*)$");
    private static final Pattern SHORT_MAX_GRID = Pattern.compile(
            "<a\\b([^>]*\\sclass=\"(?:episode|all-episodes-list-item)( locked)?\"[^>]*)>(.*?)</a>",
            Pattern.DOTALL);
    private static final Pattern SHORT_MAX_NUMBER = Pattern.compile(
            "<span\\b[^>]*\\sclass=\"episode-number\"[^>]*>\\s*([1-9][0-9]*)\\s*</span>");
    private static final Pattern NUXT_DATA = Pattern.compile(
            "<script\\b[^>]*\\bid=\"__NUXT_DATA__\"[^>]*>(.*?)</script>", Pattern.DOTALL);

    private LocalizedEpisodes() {}

    static List<VibeSource.Episode> load(String source, Uri series) throws IOException {
        String id = seriesId(series);
        if (id.isEmpty() || !"shortmax".equals(source)) return Collections.emptyList();
        String html = OfficialCatalog.get(series.toString());
        Map<Integer, Boolean> entries = new TreeMap<>();
        readShortMax(html, id, entries);
        List<VibeSource.Episode> episodes = new ArrayList<>(entries.size());
        for (Map.Entry<Integer, Boolean> entry : entries.entrySet()) {
            episodes.add(new VibeSource.Episode(entry.getKey(), entry.getValue()));
        }
        return episodes;
    }

    private static void readShortMax(String html, String id, Map<Integer, Boolean> entries) {
        Pattern episodeLink = Pattern.compile(
                "\\shref=\"/ru/episode/[^\"/?#]+-" + id + "-([1-9][0-9]{0,8})\"\\s*");
        Matcher row = SHORT_MAX_GRID.matcher(html);
        while (row.find()) {
            Matcher href = episodeLink.matcher(row.group(1));
            Matcher label = SHORT_MAX_NUMBER.matcher(row.group(3));
            if (href.find() && label.find() && href.group(1).equals(label.group(1))) {
                int number = Integer.parseInt(label.group(1));
                boolean free = row.group(2) == null && !row.group(3).contains("lock-icon");
                entries.merge(number, free, (previous, next) -> previous && next);
            }
        }
    }

    static String streamShortMax(VibeSource.Drama drama, Uri series, int number, boolean reserve,
                                 boolean confirmedRussian) throws IOException {
        String id = seriesId(series);
        String path = series.getPath();
        if (!id.matches("[0-9]+") || !id.equals(drama.id) || path == null || !path.startsWith("/ru/drama/")) {
            throw new IOException("Некорректная карточка ShortMax");
        }
        String ep1Path = "/ru/episode/" + path.substring("/ru/drama/".length()) + "-1";
        Uri ep1 = series.buildUpon().path(ep1Path).clearQuery().fragment(null).build();
        String shortPlayCode = drama.code;
        String officialUrl = null;
        try {
            String html = OfficialCatalog.get(ep1.toString());
            Matcher payload = NUXT_DATA.matcher(html);
            if (payload.find()) {
                JSONArray data = new JSONArray(payload.group(1));
                boolean idMismatch = false;
                for (int i = 0; i < data.length(); i++) {
                    JSONObject row = data.optJSONObject(i);
                    if (row == null) continue;
                    if (row.has("shortPlayId") && row.has("shortPlayCode")) {
                        Object rawId = resolveNuxt(data, row, "shortPlayId");
                        if (rawId != null && !id.equals(String.valueOf(rawId))) {
                            idMismatch = true;
                            break;
                        }
                        String code = resolveNuxtString(data, row, "shortPlayCode");
                        if (code.matches("[0-9]+")) shortPlayCode = code;
                    }
                }
                if (!reserve && !idMismatch) {
                    for (int i = 0; i < data.length(); i++) {
                        JSONObject row = data.optJSONObject(i);
                        if (row == null || !row.has("episodeNum") || !row.has("encryptedVideoUrl")) continue;
                        Object rawEp = resolveNuxt(data, row, "episodeNum");
                        if (rawEp instanceof Number && ((Number) rawEp).intValue() == number) {
                            String candidate = pickShortMaxUrl(
                                    resolveNuxtString(data, row, "encryptedVideoUrl"),
                                    resolveNuxtString(data, row, "videoUrlOld"));
                            if (candidate != null) {
                                officialUrl = candidate;
                                break;
                            }
                        }
                    }
                }
            }
        } catch (IOException | JSONException ignored) {
        }
        if (!reserve && officialUrl != null) return officialUrl;
        VibeSource.Drama withCode = new VibeSource.Drama(drama.id, drama.slug, drama.title, drama.coverUrl,
                drama.description, drama.language, "vibeshort", shortPlayCode);
        try {
            return VibeSource.nartoStream(withCode, number, reserve, confirmedRussian);
        } catch (IOException unavailable) {
            try {
                return VibeSource.alternativeStream("shortmax", drama.id, number);
            } catch (IOException fallbackUnavailable) {
                return VibeSource.alternativeStream("vibeshort", drama.id, number);
            }
        }
    }

    private static String seriesId(Uri series) {
        String path = series.getEncodedPath();
        Matcher seriesId = SERIES_ID.matcher(path == null ? "" : path);
        return seriesId.find() ? seriesId.group(1) : "";
    }

    private static Object resolveNuxt(JSONArray data, JSONObject row, String key) {
        if (!row.has(key)) return null;
        int idx = row.optInt(key, -1);
        return idx >= 0 && idx < data.length() ? data.opt(idx) : null;
    }

    private static String resolveNuxtString(JSONArray data, JSONObject row, String key) {
        Object value = resolveNuxt(data, row, key);
        return value instanceof String ? (String) value : "";
    }

    private static String pickShortMaxUrl(String enc, String old) {
        String candidate = "";
        if (!enc.isEmpty()) {
            try {
                JSONObject obj = new JSONObject(enc);
                candidate = obj.optString("video_720", "");
                if (candidate.isEmpty()) candidate = obj.optString("video_480", "");
                if (candidate.isEmpty()) candidate = obj.optString("video_1080", "");
                if (candidate.isEmpty()) candidate = old;
            } catch (JSONException ignored) {
                candidate = enc;
            }
        } else {
            candidate = old;
        }
        if (candidate.isEmpty()) return null;
        if (candidate.startsWith("/")) candidate = "https://akamai-static.shorttv.live" + candidate;
        return OfficialCatalog.allowedHost(Uri.parse(candidate), "shorttv.live") ? candidate : null;
    }
}
