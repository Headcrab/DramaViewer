package kz.shortdrama.viewer;

import android.net.Uri;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Manually verified catalog references only. Do not scrape ReelShort's pages or player APIs. */
public final class ReelSource {
    static final int PAGE_SIZE = 12;
    static final String HOME = "https://www.reelshort.com/ru";

    private static final class Pick {
        final VibeSource.Drama drama;
        final int total;
        final int paidStart;

        Pick(String title, int total, int paidStart, String slug) {
            String id = slug.substring(slug.lastIndexOf('-') + 1);
            String url = HOME + "/movie/" + Uri.encode(slug);
            this.drama = new VibeSource.Drama(id, url, title, "",
                    "Русский дубляж", "ru", "reelshort");
            this.total = total;
            this.paidStart = paidStart;
        }
    }

    // Numbered episodes (excluding trailers) and first paid number from each Russian FAQ.
    // Presentation metadata checked on 2026-12-13; never an entitlement or media locator.
    private static final Pick[] PICKS = {
            new Pick("Переродилась, чтобы полюбить того самого", 91, 10,
                    "переродилась-чтобы-полюбить-того-самого-6981b17ac2c3f98da80d11ba"),
            new Pick("Добро пожаловать в ад, Данте", 68, 13,
                    "добро-пожаловать-в-ад-данте-6a42343f0a4c032682026d94"),
            new Pick("Как разбить сердце моего обидчика", 67, 12,
                    "как-разбить-сердце-моего-обидчика-6a7d3e04869bd90fe60fb169"),
            new Pick("Супер-крёстный: бывшая просит пощады", 63, 2,
                    "супер-крёстный-бывшая-просит-пощады-6a3b765a33b979f44307fe01"),
            new Pick("Расплата взлетает", 41, 10,
                    "расплата-взлетает-6981b1869fd3c33ab307b999"),
            new Pick("Скандальная тайна", 70, 11,
                    "скандальная-тайна-69e9d9bfae32abe97200475b"),
            new Pick("Обед, Обман и Опустошение", 69, 10,
                    "обед-обман-и-опустошение-69d4aa6874172c5ebb038916"),
            new Pick("Признайся или Разбейся", 50, 9,
                    "признайся-или-разбейся-6ae2e123a5a298ab0f0b897e"),
            new Pick("Джинн по контракту", 67, 13,
                    "джинн-по-контракту-6a3e44e89c09f596b00e2579")
    };

    private ReelSource() { }

    static List<VibeSource.Drama> loadCatalog() {
        List<VibeSource.Drama> result = new ArrayList<>();
        for (Pick pick : PICKS) result.add(pick.drama);
        return result;
    }

    public static List<VibeSource.Drama> catalog(int page) throws IOException {
        if (page < 1) throw new IOException("Некорректный номер страницы");
        return page == 1 ? loadCatalog() : Collections.emptyList();
    }

    public static List<VibeSource.Drama> search(String query, int page) throws IOException {
        List<VibeSource.Drama> result = new ArrayList<>();
        if (query == null || query.trim().isEmpty()) return result;
        String needle = OfficialCatalog.normalize(query);
        for (VibeSource.Drama drama : catalog(page)) {
            if (OfficialCatalog.normalize(drama.title).contains(needle)) result.add(drama);
        }
        return result;
    }

    static int total(VibeSource.Drama drama) {
        Pick match = match(drama);
        return match == null ? 0 : match.total;
    }

    static int paidStart(VibeSource.Drama drama) {
        Pick match = match(drama);
        return match == null ? 0 : match.paidStart;
    }

    private static Pick match(VibeSource.Drama drama) {
        if (!"reelshort".equals(drama.source) || !"ru".equals(drama.language)) return null;
        for (Pick pick : PICKS) if (pick.drama.id.equals(drama.id)) return pick;
        return null;
    }

    public static List<VibeSource.Episode> episodes(VibeSource.Drama drama) {
        EpisodeIndex result = new EpisodeIndex();
        result.declared(total(drama));
        return result.build();
    }
}
