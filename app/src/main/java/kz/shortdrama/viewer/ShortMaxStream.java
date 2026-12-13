package kz.shortdrama.viewer;

import android.net.Uri;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class ShortMaxStream {
    private static final Pattern SERIES_ID = Pattern.compile("-([1-9][0-9]*)$");
    private static final Pattern NUXT_DATA = Pattern.compile(
            "<script\\b[^>]*\\bid=\"__NUXT_DATA__\"[^>]*>(.*?)</script>", Pattern.DOTALL);

    private ShortMaxStream() { }

    static String stream(VibeSource.Drama drama, int number, boolean reserve,
                         boolean confirmedRussian) throws IOException {
        if (!"shortmax".equals(drama.source) || number < 1 || number > EpisodeIndex.MAX) {
            throw new IOException("Некорректный сериал или серия");
        }
        Uri series = OfficialCatalog.seriesUri(drama);
        String id = seriesId(series);
        String path = series.getPath();
        if (!id.matches("[0-9]+") || !id.equals(drama.id) || path == null || !path.startsWith("/ru/drama/")) {
            throw new IOException("Некорректная карточка ShortMax");
        }
        String ep1Path = "/ru/episode/" + path.substring("/ru/drama/".length()) + "-1";
        Uri ep1 = series.buildUpon().path(ep1Path).build();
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
                            String candidate = pickShortMaxUrl(resolveNuxtString(data, row, "encryptedVideoUrl"),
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
        Matcher matcher = SERIES_ID.matcher(path == null ? "" : path);
        return matcher.find() ? matcher.group(1) : "";
    }

    private static Object resolveNuxt(JSONArray data, JSONObject row, String key) {
        if (!row.has(key)) return null;
        int index = row.optInt(key, -1);
        return index >= 0 && index < data.length() ? data.opt(index) : null;
    }

    private static String resolveNuxtString(JSONArray data, JSONObject row, String key) {
        Object value = resolveNuxt(data, row, key);
        return value instanceof String ? (String) value : "";
    }

    private static String pickShortMaxUrl(String encrypted, String old) {
        String candidate = "";
        if (!encrypted.isEmpty()) {
            try {
                JSONObject object = new JSONObject(encrypted);
                candidate = object.optString("video_720", "");
                if (candidate.isEmpty()) candidate = object.optString("video_480", "");
                if (candidate.isEmpty()) candidate = object.optString("video_1080", "");
                if (candidate.isEmpty()) candidate = old;
            } catch (JSONException ignored) {
                candidate = encrypted;
            }
        } else {
            candidate = old;
        }
        if (candidate.isEmpty()) return null;
        if (candidate.startsWith("/")) candidate = "https://akamai-static.shorttv.live" + candidate;
        return OfficialCatalog.allowedHost(Uri.parse(candidate), "shorttv.live") ? candidate : null;
    }
}
