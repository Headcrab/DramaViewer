package kz.shortdrama.viewer;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Manually checked title references. No automated provider, player or image requests. */
final class ReferenceCards {
    private ReferenceCards() { }

    static boolean supports(String source) {
        return "shortmax".equals(source) || "vibeshort".equals(source);
    }

    static List<VibeSource.Drama> titles(String source, CatalogCache.Snapshot saved) {
        Map<String, VibeSource.Drama> titles = new LinkedHashMap<>();
        if (!supports(source)) return new ArrayList<>();
        if (saved != null) for (VibeSource.Drama drama : saved.dramas) {
            if (source.equals(drama.source)) titles.putIfAbsent(drama.id, drama);
        }
        add(titles, source, "61835", "Брошенная жена, которую полюбил Дон");
        add(titles, source, "55393", "Судьба Джиа в доме Моретти");
        add(titles, source, "27448", "Любовь между двух миров");
        if ("shortmax".equals(source)) {
            add(titles, source, "64563", "Сердце на полной скорости");
            add(titles, source, "61799", "Второй шанс для сердца");
            add(titles, source, "64623", "Когда сердце сильнее: путь Эдриана");
        }
        return new ArrayList<>(titles.values());
    }

    private static void add(Map<String, VibeSource.Drama> output, String source, String id, String title) {
        output.putIfAbsent(id, new VibeSource.Drama(id, "", title, "", "", "ru", source));
    }

    /** A count only constrains the user's explicit choice; it never creates a button. */
    static int limit(VibeSource.Drama title) {
        if ("reelshort".equals(title.source)) return ReelSource.total(title);
        if (supports(title.source) && "61835".equals(title.id)) return 30;
        if ("shortmax".equals(title.source) && "64563".equals(title.id)) return 36;
        return 0;
    }
}
