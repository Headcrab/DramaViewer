package kz.shortdrama.viewer;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class LocalizedCatalog {
    private static final String SHORT_MAX = "https://www.shorttv.live";
    private static final int MAX_SHORT_MAX_PAGES = 5;
    private static final Pattern ANCHOR = Pattern.compile(
            "<a\\b[^>]*\\bhref=\"([^\"]+)\"[^>]*>(.*?)</a\\s*>", Pattern.DOTALL);
    private static final Pattern SHORT_MAX_TITLE = Pattern.compile("/ru/drama/[^/?#]+-(\\d+)");
    private static final Pattern SHORT_MAX_COVER = Pattern.compile("/ru/episode/[^/?#]+-(\\d+)-1");
    private static final Pattern IMAGE = Pattern.compile("<img\\b[^>]*\\ssrc=\"([^\"]+)\"");

    private LocalizedCatalog() { }

    static void loadShortMax(Map<String, VibeSource.Drama> items) throws IOException {
        for (int page = 1; page <= MAX_SHORT_MAX_PAGES; page++) {
            String path = page == 1 ? "/ru/dramas" : "/ru/dramas/" + page;
            String html = OfficialCatalog.get(SHORT_MAX + path);
            parseShortMaxPage(html, items);
            if (!html.contains("href=\"/ru/dramas/" + (page + 1) + "\"")) break;
        }
    }

    static void parseShortMaxPage(String html, Map<String, VibeSource.Drama> items) {
        Map<String, String> covers = new HashMap<>();
        Matcher links = ANCHOR.matcher(html);
        while (links.find()) {
            Matcher episode = SHORT_MAX_COVER.matcher(links.group(1));
            if (episode.matches()) {
                Matcher image = IMAGE.matcher(links.group(2));
                if (image.find()) covers.put(episode.group(1), OfficialCatalog.text(image.group(1)));
            }
        }
        links.reset();
        while (links.find()) {
            Matcher drama = SHORT_MAX_TITLE.matcher(links.group(1));
            if (!drama.matches()) continue;
            String id = drama.group(1);
            OfficialCatalog.add(items, "shortmax", id, SHORT_MAX + drama.group(),
                    OfficialCatalog.text(links.group(2)), covers.getOrDefault(id, ""), "");
        }
    }
}
