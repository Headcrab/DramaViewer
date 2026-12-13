package kz.shortdrama.viewer;

import android.net.Uri;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;

final class PublishedEpisodes {
    private PublishedEpisodes() { }

    static boolean supports(String source) {
        return ReferenceCards.supports(source) || "reelshort".equals(source) || networkSource(source);
    }

    static boolean networkSource(String source) {
        return ReferenceCards.supports(source) || "reelshort".equals(source)
                || "dramawave".equals(source) || "moboreels".equals(source);
    }

    static List<Integer> bundled(VibeSource.Drama title) {
        if (!supports(title.source) || !"ru".equals(title.language)) return Collections.emptyList();
        int count = ReferenceCards.limit(title);
        if ("moboreels".equals(title.source) && "214902418".equals(title.id)) count = 50;
        if ("dramawave".equals(title.source) && "mlkgXXTTqY".equals(title.id)) count = 30;
        ArrayList<Integer> numbers = new ArrayList<>(count);
        for (int i = 1; i <= count; i++) numbers.add(i);
        return numbers;
    }

    static List<VibeSource.Episode> loadRows(VibeSource.Drama title) throws IOException {
        if (!networkSource(title.source) || !"ru".equals(title.language)) {
            throw new IOException("Нет сетевого списка для этого издания");
        }
        switch (title.source) {
            case "vibeshort": return VibeSource.episodes(title);
            case "reelshort": return ReelSource.episodes(title);
            case "shortmax": return OfficialCatalog.episodes(title);
            case "dramawave": return NartoSource.episodes(title);
            case "moboreels":
                if (!title.id.matches("[0-9]{1,32}")) throw new IOException("Некорректный номер сериала");
                Uri uri = Uri.parse(title.slug);
                if ("edge.narto-drama.com".equals(uri.getHost())) {
                    if (!NartoSource.matches(title)) throw new IOException("Карточка другого сериала");
                    try {
                        return NartoSource.episodes(title);
                    } catch (IOException unavailable) {
                        return OfficialCatalog.episodes(title);
                    }
                }
                if (OfficialCatalog.watchUri(title.source, title.slug) == null) {
                    throw new IOException("Некорректный адрес сериала");
                }
                return OfficialCatalog.episodes(title);
            default: throw new IOException("Нет сетевого списка для этого издания");
        }
    }

    static List<Integer> load(VibeSource.Drama title) throws IOException {
        LinkedHashSet<Integer> numbers = new LinkedHashSet<>();
        for (VibeSource.Episode row : loadRows(title)) {
            if (row.number > 0 && row.number <= EpisodeIndex.MAX) numbers.add(row.number);
        }
        if (numbers.isEmpty()) throw new IOException("Серии не найдены");
        return new ArrayList<>(numbers);
    }

    static List<Integer> display(List<Integer> published, WatchOrder playback) {
        return new ArrayList<>(new LinkedHashSet<>(published));
    }
}
