package kz.shortdrama.viewer;

import android.net.Uri;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Parse public cards, not embedded player data. Paging is bounded and tolerates a later page failing. */
final class LocalizedCatalog {
    private static final Pattern TRAILING_ID = Pattern.compile("-([0-9]+)$");
    private static final Pattern SHORT_MAX_COVER = Pattern.compile("/ru/episode/[^/?#]+-([0-9]+)-1/?");
    private LocalizedCatalog() { }

    static void load(String source, Map<String, VibeSource.Drama> items) throws IOException {
        String root;
        switch (source) {
            case "stories": root = "https://stories.show/serials/collections/teper-besplatno"; break;
            case "ivi": root = "https://www.ivi.tv/shorts"; break;
            case "moboreels": root = "https://www.moboreels.com/ru/dramas"; break;
            case "shortmax": root = "https://shorttv.live/ru/dramas"; break;
            default: throw new IOException("Неизвестный источник");
        }
        String base = root + ("moboreels".equals(source) ? "/page/" : "/");
        String address = root;
        for (int page = 1; page <= 5; page++) {
            int oldSize = items.size();
            Document document;
            try { document = Jsoup.parse(OfficialCatalog.get(address), address); }
            catch (IOException unavailable) {
                if (items.isEmpty() || Thread.currentThread().isInterrupted()) throw unavailable;
                break;
            }
            parse(source, document, items);
            if (oldSize == items.size() || !("shortmax".equals(source) || "moboreels".equals(source))) break;
            String next = base + (page + 1);
            boolean linked = false;
            for (Element a : document.select("a[href]")) {
                if (next.equals(a.absUrl("href"))) { linked = true; break; }
            }
            if (!linked) break;
            address = next;
        }
    }

    static void parse(String source, Document document, Map<String, VibeSource.Drama> items) {
        if ("ivi".equals(source)) {
            for (Element script : document.select("script[type=application/ld+json]")) {
                try {
                    JSONObject data = new JSONObject(script.data());
                    if (!"ItemList".equals(data.optString("@type"))) continue;
                    JSONArray entries = data.optJSONArray("itemListElement");
                    if (entries == null) continue;
                    for (int i = 0; i < entries.length(); i++) {
                        JSONObject entry = entries.optJSONObject(i);
                        JSONObject item = entry == null ? null : entry.optJSONObject("item");
                        if (item != null) add(source, item.optString("url"), item.optString("name"),
                                item.optString("image"), item.optString("description"), items);
                    }
                } catch (JSONException ignored) { /* Fall back to accessible cards below. */ }
            }
            for (Element card : document.select("a[href^=/watch/]")) {
                add(source, card.absUrl("href"), card.select(".nbl-slimPosterBlock__titleText").text(),
                        cover(card), "", items);
            }
            return;
        }

        if ("shortmax".equals(source)) {
            // Older pages link the poster to episode one, separately from the title.
            Map<String, String> covers = new HashMap<>();
            for (Element link : document.select("a[href*=/ru/episode/]")) {
                Uri uri = Uri.parse(link.absUrl("href"));
                if (!OfficialCatalog.safeHttps(uri) || !("shorttv.live".equals(uri.getHost())
                        || "www.shorttv.live".equals(uri.getHost()) || "website.shorttv.live".equals(uri.getHost()))) continue;
                Matcher episode = SHORT_MAX_COVER.matcher(uri.getPath());
                if (!episode.matches()) continue;
                String image = cover(link);
                if (!image.isEmpty()) covers.putIfAbsent(episode.group(1), image);
            }
            for (Element anchor : document.select("a[href*=/ru/drama/]")) {
                Uri series = OfficialCatalog.watchUri(source, anchor.absUrl("href"));
                if (series == null) continue;
                Matcher id = TRAILING_ID.matcher(series.getLastPathSegment());
                if (!id.find()) continue;
                Element card = anchor.closest(".drama-card");
                if (card == null) card = anchor;
                String title = anchor.text();
                if (title.isEmpty()) title = card.select("img").attr("alt");
                String image = covers.get(id.group(1));
                if (image == null) image = cover(card);
                OfficialCatalog.add(items, source, id.group(1), series.toString(), title, image, "", "");
            }
            return;
        }

        String selector;
        String link;
        switch (source) {
            case "moboreels": selector = ".genre-list-item"; link = "a[href^=/drama/]"; break;
            case "stories": selector = "article"; link = "a[href^=/app/projects/], a[href^=/projects/]"; break;
            default: return;
        }
        for (Element card : document.select(selector)) {
            Element anchor = card.selectFirst(link);
            if (anchor == null) continue;
            String title = "moboreels".equals(source) ? card.select("h3").text() : anchor.text();
            if (title.isEmpty()) title = card.select("img").attr("alt");
            if ("stories".equals(source)) {
                Uri series = OfficialCatalog.watchUri(source, anchor.absUrl("href"));
                if (series == null) continue;
                String code = "";
                var buttons = card.select("a[href]:matchesOwn(^Смотреть$)");
                if (card.select(link).size() == 1 && buttons.size() == 1) {
                    String player = buttons.first().absUrl("href");
                    if (player.matches("https://stories\\.show/app/project\\?projectId=[1-9][0-9]*")) {
                        code = Uri.parse(player).getQueryParameter("projectId");
                    }
                }
                OfficialCatalog.add(items, source, series.getLastPathSegment(), series.toString(),
                        title, cover(card), card.select("p").text(), code);
            } else {
                add(source, anchor.absUrl("href"), title, cover(card), "", items);
            }
        }
    }

    private static String cover(Element card) {
        Element img = card.selectFirst("img");
        if (img == null) return "";
        String url = img.absUrl("src");
        return url.startsWith("https://") ? url : img.absUrl("data-src");
    }

    private static void add(String source, String url, String title, String cover, String description,
                            Map<String, VibeSource.Drama> items) {
        Uri series = OfficialCatalog.watchUri(source, url);
        if (series == null || series.getLastPathSegment() == null) return;
        String id = series.getLastPathSegment();
        if ("moboreels".equals(source)) {
            Matcher matcher = TRAILING_ID.matcher(id);
            if (!matcher.find()) return;
            id = matcher.group(1);
        }
        OfficialCatalog.add(items, source, id, series.toString(), title, cover, description, "");
    }
}
