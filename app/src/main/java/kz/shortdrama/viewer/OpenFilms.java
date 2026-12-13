package kz.shortdrama.viewer;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Explicit download allowlist. A public video URL or a provider's "free" flag is NOT
 * a redistribution licence. Only these immutable CC BY 3.0 entries can start a job.
 */
final class OpenFilms {
    static final String SOURCE = "openfilms";
    static final String LICENCE = "https://creativecommons.org/licenses/by/3.0/";
    private static final VibeSource.Drama CAMINANDES = title("caminandes", "Каминандес",
            "Caminandes1LlamaDrama/__ia_thumb.jpg",
            "Три короткие истории о ламе Коро и её приключениях в Патагонии. Без диалогов.");
    private static final VibeSource.Drama SINTEL = title("sintel", "Синтел",
            "Sintel/Poster.jpg", "Девушка отправляется в горы на поиски маленького дракона. Фэнтези, 2010. Английский звук.");
    private static final VibeSource.Drama TEARS = title("tears", "Слёзы стали",
            "Tears-of-Steel/tos-poster.jpg", "Команда учёных пытается исправить прошлое в разрушенном Амстердаме. Фантастика, 2012. Английский звук.");

    private static final VibeSource.Drama BUNNY = title("bunny", "Большой Бак",
            "BigBuckBunny_328/__ia_thumb.jpg", "Лесной великан даёт отпор трём обидчикам. Комедия без диалогов, 2008. Компактная версия 240p.");

    static final List<VibeSource.Drama> TITLES = Collections.unmodifiableList(
            Arrays.asList(CAMINANDES, SINTEL, TEARS, BUNNY));
    static final List<Film> ALL = Collections.unmodifiableList(Arrays.asList(
            new Film(2101, CAMINANDES, 1, "Llama Drama", "Pablo Vázquez / Blender Foundation",
                    "dn600203", "Caminandes1LlamaDrama", "01_llama_drama_1080p.mp4", 35_103_580L,
                    "90cbebdd3ce684a7f8716d45dee1f52d2b1608fd22966637b4d26af1a6db0ebf"),
            new Film(2102, CAMINANDES, 2, "Gran Dillama", "Pablo Vázquez / Blender Foundation",
                    "dn801206", "Caminandes2GranDillama", "02_gran_dillama_1080p.mp4", 125_974_946L,
                    "468e6743c674689a728726bbe4bb4b2a65bd8702a89f021af26a8bb4d450eebd"),
            new Film(2103, CAMINANDES, 3, "Llamigos", "Pablo Vázquez / Blender Foundation",
                    "dn800304", "CaminandesLlamigos", "Caminandes_%20Llamigos-1080p.mp4", 138_945_811L,
                    "826513349ecf02d83b22f414514704e3bba10ff28fb45408a6cdf6cc57bacc06"),
            new Film(2104, SINTEL, 1, "Sintel", "Blender Foundation / Durian",
                    "dn601208", "Sintel", "sintel-2048-stereo_512kb.mp4", 77_410_288L,
                    "93df4e31869e879354a5055a8549fb9335df0f5f73f4963c9bf0db2c888bb704"),
            new Film(2105, TEARS, 1, "Tears of Steel", "Blender Foundation / Mango",
                    "dn600309", "Tears-of-Steel", "tears_of_steel_1080p.mp4", 76_119_705L,
                    "98f80d9841f3ea63dfc23a5e30c26e578b4c02e3e32ee5d040592c0cc4c4fef0"),
            new Film(2106, BUNNY, 1, "Big Buck Bunny", "Blender Foundation / Peach",
                    "dn801203", "BigBuckBunny_328", "BigBuckBunny_512kb.mp4", 43_315_070L,
                    "3aaecd80a8fa3cbe6df8e79364af0412b7da6fa423d14c8c6bd332b32d7626b7")
    ));

    private OpenFilms() { }

    static final class Film {
        final int jobId;
        final VibeSource.Drama drama;
        final int number;
        final String title;
        final String creator;
        final String credits;
        final String license;
        final String url;
        final String canonical;
        final long bytes;
        final String sha256;

        private Film(int jobId, VibeSource.Drama drama, int number, String title, String creator,
                     String node, String archiveId, String file, long bytes, String sha256) {
            this.jobId = jobId;
            this.drama = drama;
            this.number = number;
            this.title = title;
            this.creator = creator;
            this.license = "BigBuckBunny_328".equals(archiveId) ? LICENCE + "us/" : LICENCE;
            this.credits = "https://archive.org/details/" + archiveId;
            // Same original item, file and hash. The current serving node is published in Archive metadata.
            this.url = "https://" + node + ".us.archive.org/0/items/" + archiveId + "/" + file;
            this.canonical = "https://archive.org/download/" + archiveId + "/" + file;
            this.bytes = bytes;
            this.sha256 = sha256;
        }
    }

    private static VibeSource.Drama title(String id, String title, String poster, String description) {
        return new VibeSource.Drama(id, id, title, "https://archive.org/download/" + poster,
                description, "und", SOURCE);
    }

    static Film find(VibeSource.Drama drama, int number) {
        if (drama == null || !SOURCE.equals(drama.source)) return null;
        for (Film film : ALL) {
            if (film.drama.id.equals(drama.id) && film.number == number) return film;
        }
        return null;
    }

    static Film job(int jobId) {
        for (Film film : ALL) if (film.jobId == jobId) return film;
        return null;
    }

    static List<VibeSource.Episode> episodes(VibeSource.Drama drama) {
        List<VibeSource.Episode> result = new ArrayList<>();
        for (Film film : ALL) {
            if (find(drama, film.number) == film) result.add(new VibeSource.Episode(film.number, true));
        }
        return result;
    }
}
