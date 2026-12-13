package kz.shortdrama.viewer;

import android.net.Uri;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;

import java.io.IOException;
import java.io.InterruptedIOException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Public episode indexes only. A list entry does not imply access to its stream. */
final class LocalizedEpisodes {
    private static final Pattern COUNT = Pattern.compile("(?<!\\d)(\\d{1,4})\\s+сери(?:й|и|я|ю)", Pattern.CASE_INSENSITIVE);
    private static final Pattern IVI_NUMBER = Pattern.compile("^(\\d{1,4})\\s*\\.");
    private static final Pattern MOBO_COUNT = Pattern.compile("/\\s*(\\d{1,4})\\s*\\)");

    interface Reader { String get(String address) throws IOException; }

    private LocalizedEpisodes() { }

    static List<VibeSource.Episode> load(String source, Uri series, Reader reader) throws IOException {
        EpisodeIndex index = new EpisodeIndex();
        String address = series.toString();
        Document doc = Jsoup.parse(reader.get(address), address);
        switch (source) {
            case "shortmax": shortMax(doc, series, index, reader); break;
            case "ivi": ivi(doc, series, index); break;
            case "moboreels": mobo(doc, series, index); break;
            case "stories":
                index.declared(match(COUNT, doc.select("h2").text()));
                Map<Integer, String> pages = storiesPages(doc, series);
                for (Element item : doc.select("li[data-blocked]")) {
                    int n = number(item.text());
                    index.add(n, "false".equals(item.attr("data-blocked")), pages.get(n));
                }
                break;
            default: throw new IOException("Неизвестный источник");
        }
        return index.build();
    }

    private static Map<Integer, String> storiesPages(Document doc, Uri series) {
        Map<Integer, String> pages = new HashMap<>();
        // The public project card embeds its episode list as a JSON string in a Next.js record.
        String prefix = "self.__next_f.push(";
        for (Element script : doc.select("script")) {
            String data = script.data().trim();
            if (!data.startsWith(prefix) || !data.contains("deep_link")) continue;
            try {
                String record = new JSONArray(data.substring(prefix.length())).getString(1);
                JSONObject response = new JSONArray(record.substring(record.indexOf(':') + 1))
                        .getJSONObject(3).getJSONObject("response");
                JSONObject project = response.getJSONObject("project");
                String id = project.getString("id");
                if (!id.matches("[1-9][0-9]*") || !project.getJSONObject("attributes")
                        .getString("seo_slug").equals(series.getLastPathSegment())) continue;
                JSONArray episodes = response.getJSONArray("episodes");
                for (int i = 0; i < episodes.length(); i++) {
                    JSONObject item = episodes.optJSONObject(i);
                    JSONObject attrs = item == null ? null : item.optJSONObject("attributes");
                    if (attrs == null || !"EPISODE".equals(attrs.optString("type"))
                            || !id.equals(attrs.optString("project_id"))) continue;
                    String track = item.optString("id");
                    String query = "projectId=" + id + "&trackId=" + track;
                    if (!track.matches("[1-9][0-9]*")
                            || !("stories://project/?" + query).equals(attrs.optString("deep_link"))) continue;
                    int n = number(attrs.optString("number"));
                    pages.putIfAbsent(n, "https://stories.show/app/project?" + query);
                }
            } catch (JSONException ignored) { /* Keep the visible episode list without links. */ }
        }
        return pages;
    }

    private static void shortMax(Document doc, Uri series, EpisodeIndex index, Reader reader) throws IOException {
        String slug = series.getLastPathSegment();
        if (slug == null) return;
        index.declared(match(COUNT, doc.select(".episode-count").text()));
        Pattern href = Pattern.compile("/ru/episode/" + Pattern.quote(slug) + "-(\\d{1,4})");
        for (Element a : doc.select("a.all-episodes-list-item[href], a.episode[href]")) {
            Uri uri = localLink(a, series);
            if (uri == null) continue;
            int n = matchPath(href, uri);
            if (n == 0 || n != number(a.select(".episode-number").text())) continue;
            index.add(n, !a.hasClass("locked") && a.selectFirst(".lock-icon") == null, uri.toString());
        }
        if (index.total() > 0 && index.size() == index.total()) return;
        // A teaser may expose only 24 links. Follow only this title's own pagination,
        // not recommendations, tracking links, or arbitrary URLs in the document.
        String path = "/ru/episodes/" + slug;
        Pattern page = Pattern.compile(Pattern.quote(path) + "/([1-9][0-9]?)");
        TreeSet<Integer> pending = new TreeSet<>();
        pending.add(1);
        Set<Integer> seen = new HashSet<>();
        while (!pending.isEmpty()) {
            int p = pending.pollFirst();
            if (!seen.add(p)) continue;
            String url = series.buildUpon().path(path + (p == 1 ? "" : "/" + p)).build().toString();
            Document list;
            try { list = Jsoup.parse(reader.get(url), url); }
            catch (InterruptedIOException interrupted) { throw interrupted; }
            catch (IOException unavailable) {
                if (index.size() == 0 && index.total() == 0) throw unavailable;
                break;
            }
            for (Element a : list.select("a[href]")) {
                Uri uri = localLink(a, series);
                if (uri == null) continue;
                int n = matchPath(href, uri);
                if (n > 0) {
                    // A pagination card has no reliable access flag. Do not overwrite the
                    // explicit flag of a matching link from the title page.
                    if (!index.contains(n)) index.add(n, false, uri.toString());
                } else {
                    int next = matchPath(page, uri);
                    if (next > 0 && !seen.contains(next)) pending.add(next);
                }
            }
            if (index.total() > 0 && index.size() == index.total()) break;
        }
    }

    private static void ivi(Document doc, Uri series, EpisodeIndex index) {
        for (Element script : doc.select("script[type=application/ld+json]")) {
            try {
                JSONObject data = new JSONObject(script.data());
                if (!"TVSeries".equals(data.optString("@type"))) continue;
                Uri identity = OfficialCatalog.watchUri("ivi", data.optString("url"));
                if (identity != null && series.equals(identity)) index.declared(data.optInt("numberOfEpisodes"));
            } catch (JSONException ignored) { /* Public anchors still work. */ }
        }
        Pattern href = Pattern.compile(Pattern.quote(series.getPath()) + "/[0-9]+");
        for (Element a : doc.select("a[href]")) {
            Uri uri = localLink(a, series);
            if (uri == null || uri.getPath() == null || !href.matcher(uri.getPath()).matches()) continue;
            int n = match(IVI_NUMBER, a.select(".nbl-posterUprightDetailBlock__titleText").text());
            index.add(n, false, uri.toString());
        }
    }

    private static void mobo(Document doc, Uri series, EpisodeIndex index) {
        String slug = series.getLastPathSegment();
        if (slug == null) return;
        String id = slug.substring(slug.lastIndexOf('-') + 1);
        Pattern href = Pattern.compile("/episode/[^/]+-" + Pattern.quote(id) + "-(\\d{1,4})");
        index.declared(match(MOBO_COUNT, doc.select(".episodes-title").text()));
        for (Element a : doc.select(".episodes-list a[href]")) {
            Uri uri = localLink(a, series);
            if (uri == null) continue;
            index.add(matchPath(href, uri), false, uri.toString());
        }
    }

    /** Ignore untrusted HTML base tags; resolve root-relative links against the verified origin. */
    private static Uri localLink(Element a, Uri series) {
        String raw = a.attr("href");
        Uri uri = raw.startsWith("/") && !raw.startsWith("//")
                ? Uri.parse("https://" + series.getHost() + raw) : Uri.parse(raw);
        boolean sameSite = series.getHost().equals(uri.getHost())
                || ("www.ivi.tv".equals(series.getHost()) && "www.ivi.ru".equals(uri.getHost()));
        if (!OfficialCatalog.safeHttps(uri) || !sameSite || uri.getPath() == null) return null;
        return series.buildUpon().path(uri.getPath()).clearQuery().fragment(null).build();
    }

    private static int matchPath(Pattern pattern, Uri uri) {
        if (uri.getPath() == null) return 0;
        Matcher m = pattern.matcher(uri.getPath());
        return m.matches() ? number(m.group(1)) : 0;
    }

    private static int match(Pattern pattern, String value) {
        Matcher m = pattern.matcher(value);
        return m.find() ? number(m.group(1)) : 0;
    }

    private static int number(String value) {
        return value != null && value.matches("[0-9]{1,4}") ? Integer.parseInt(value) : 0;
    }
}
