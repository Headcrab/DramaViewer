package kz.shortdrama.viewer;

import android.net.Uri;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;

/**
 * Publication order for the five original catalog grids. Deliberately stores integers
 * rather than Episode or Uri: this list can never itself be passed to the player.
 */
final class PublishedEpisodes {
    private PublishedEpisodes() { }

    static boolean supports(String source) {
        return ReferenceCards.supports(source) || "reelshort".equals(source) || networkSource(source);
    }

    static boolean networkSource(String source) {
        return "dramawave".equals(source) || "moboreels".equals(source);
    }

    static List<Integer> bundled(VibeSource.Drama title) {
        if (!supports(title.source) || !"ru".equals(title.language)) return Collections.emptyList();
        int count = ReferenceCards.limit(title);
        // Public metadata samples for offline cold starts, checked against the same Russian IDs.
        if ("moboreels".equals(title.source) && "214902418".equals(title.id)) count = 50;
        if ("dramawave".equals(title.source) && "mlkgXXTTqY".equals(title.id)) count = 30;
        ArrayList<Integer> numbers = new ArrayList<>(count);
        for (int i = 1; i <= count; i++) numbers.add(i);
        return numbers;
    }

    static List<Integer> load(VibeSource.Drama title) throws IOException {
        if (!networkSource(title.source) || !"ru".equals(title.language)) {
            throw new IOException("Нет сетевого списка для этого издания");
        }
        List<VibeSource.Episode> rows;
        if ("dramawave".equals(title.source)) {
            rows = NartoSource.episodes(title);
        } else {
            // A saved 0.20.4 MoboReels card used an exact provider + book_id lookup.
            // Newer bookmarks contain the first-party slug with the same numeric ID.
            if (!title.id.matches("[0-9]{1,32}")) throw new IOException("Некорректный номер сериала");
            Uri uri = Uri.parse(title.slug);
            if ("edge.narto-drama.com".equals(uri.getHost())) {
                if (!NartoSource.matches(title)) throw new IOException("Карточка другого сериала");
                try {
                    rows = NartoSource.episodes(title);
                } catch (IOException unavailable) {
                    // Ask only for official title metadata, never a player or a video address.
                    rows = OfficialCatalog.episodes(title);
                }
            } else {
                if (OfficialCatalog.watchUri(title.source, title.slug) == null) {
                    throw new IOException("Некорректный адрес сериала");
                }
                rows = OfficialCatalog.episodes(title);
            }
        }
        LinkedHashSet<Integer> numbers = new LinkedHashSet<>();
        for (VibeSource.Episode row : rows) {
            if (row.number > 0 && row.number <= EpisodeIndex.MAX) numbers.add(row.number);
        }
        if (numbers.isEmpty()) throw new IOException("Серии не найдены");
        return new ArrayList<>(numbers);
    }

    static List<Integer> display(List<Integer> published, WatchOrder playback) {
        LinkedHashSet<Integer> numbers = new LinkedHashSet<>(published);
        // A previously linked local document must survive a missing or shorter catalog page.
        numbers.addAll(playback.numbers);
        return new ArrayList<>(numbers);
    }
}
