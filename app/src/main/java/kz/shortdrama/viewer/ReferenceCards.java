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

    /** Manually checked Russian editions. Neither the count nor the badge enables playback. */
    static int limit(VibeSource.Drama title) {
        if (!"ru".equals(title.language)) return 0;
        if ("reelshort".equals(title.source)) return ReelSource.total(title);
        if (supports(title.source)) {
            switch (title.id) {
                case "61835": return 30;
                case "55393": return 34;
                case "27448": return 79;
            }
        }
        if ("shortmax".equals(title.source)) {
            switch (title.id) {
                case "64563": return 36;
                case "61799": return 50;
                case "64623": return 25;
                // Numeric Russian editions preserved for bookmarks from the original build.
                case "58448": return 31;
                case "60106": return 25;
                case "60155": return 26;
                case "53246": return 30;
            }
        }
        return 0;
    }

    static boolean paidBadge(VibeSource.Drama title, int number) {
        if (number < 1 || number > limit(title)) return false;
        switch (title.source) {
            case "reelshort":
                int first = ReelSource.paidStart(title);
                return first > 0 && number >= first;
            case "shortmax":
                switch (title.id) {
                    case "64563": return number >= 8;
                    case "58448": return number >= 7;
                    case "60106": return number >= 10;
                    case "60155": return number >= 9;
                    case "53246": return number >= 11;
                    default: return false;
                }
            case "vibeshort":
                // These individual paid flags were documented for the original editions.
                return ("55393".equals(title.id) && (number == 10 || number == 34))
                        || ("27448".equals(title.id) && number == 11);
            default:
                // DramaWave and MoboReels never displayed dollar badges in 0.20.4.
                return false;
        }
    }
}
