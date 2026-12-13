package kz.shortdrama.viewer;

import android.net.Uri;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.io.File;
import java.util.List;
import java.util.Locale;

import static org.junit.Assert.*;

/** Opt-in public metadata checks; no credentials and no paid streams. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class LiveSourcesTest {
    @Test public void iviIncludesTitlesWithMoreEpisodesThanPreview() throws Exception {
        check("ivi", "probivaya-lyod", "https://www.ivi.tv/watch/probivaya-lyod", 70);
    }

    @Test public void iviSixEpisodesHaveIndividualPublicPages() throws Exception {
        String slug = "ya-polyubil-devushku-s-kavkaza";
        VibeSource.Drama drama = new VibeSource.Drama(slug, "https://www.ivi.tv/watch/" + slug,
                "Тест", "", "", "ru", "ivi");
        List<VibeSource.Episode> rows = LocalizedEpisodes.load("ivi",
                Uri.parse(drama.slug), OfficialCatalog::get);
        assertEquals(6, rows.size());
        for (VibeSource.Episode row : rows) {
            assertNotNull(row.page);
            assertEquals(row.page, OfficialEpisodes.page(drama, row).toString());
        }
    }

    @Test public void storiesCollectionIncludesWatchButtons() throws Exception {
        List<VibeSource.Drama> cards = OfficialCatalog.load("stories");
        assertTrue(cards.stream().anyMatch(card -> OfficialCatalog.storiesPlayer(card) != null));
    }

    @Test public void storiesShowsTheDeclaredSeriesLength() throws Exception {
        check("stories", "roman-bez-pamyati", "https://stories.show/app/projects/roman-bez-pamyati", 67);
    }

    @Test public void moboReelsUsesItsOwnCatalog() throws Exception {
        check("moboreels", "214902418", "https://www.moboreels.com/drama/214902418", 50);
    }

    @Test public void moboReelsSavedOfficialPageMatchesThePlayerCatalog() throws Exception {
        VibeSource.Drama saved = new VibeSource.Drama("214902418", "https://www.moboreels.com/drama/214902418",
                "Богиня из супермаркета", "", "", "ru", "moboreels");
        List<VibeSource.Episode> rows = NartoSource.episodes(saved);
        assertEquals(50, rows.size());
        assertEquals(1, rows.get(0).number);
        assertEquals(50, rows.get(49).number);
    }

    @Test public void dramaWaveMetadataDoesNotPromisePlayback() throws Exception {
        List<VibeSource.Drama> rows = NartoSource.catalog("dramawave", "");
        assertFalse(rows.isEmpty());
        assertFalse(EpisodeRoutes.nativePlayer(rows.get(0), new VibeSource.Episode(1, true)));
        List<VibeSource.Episode> episodes = NartoSource.episodes(rows.get(0));
        assertFalse(episodes.isEmpty());
        System.out.println("dramawave: titles=" + rows.size() + ", sample episodes=" + episodes.size());
    }

    @Test public void originalRussianCatalogsKeepRealFirstAndLastNumbers() throws Exception {
        for (String source : new String[]{"dramawave", "moboreels"}) {
            List<VibeSource.Drama> catalog = NartoSource.catalog(source, "");
            assertFalse(catalog.isEmpty());
            VibeSource.Drama title = catalog.get(0);
            List<Integer> numbers = PublishedEpisodes.load(title);
            assertFalse(numbers.isEmpty());
            assertEquals(1, (int) numbers.get(0));
            assertEquals(numbers.size(), new java.util.HashSet<>(numbers).size());
            List<Integer> sample = PublishedEpisodes.bundled(title);
            if (!sample.isEmpty()) assertEquals(sample, numbers);
            assertTrue(NartoSource.matches(title));
            System.out.printf(Locale.ROOT, "%s: %s / %s · total=%d, first=%d, last=%d%n", source, title.id, title.title,
                    numbers.size(), numbers.get(0), numbers.get(numbers.size() - 1));
        }
    }

    private static void check(String source, String id, String url, int expected) throws Exception {
        List<VibeSource.Drama> titles = OfficialCatalog.load(source);
        assertFalse(source, titles.isEmpty());
        VibeSource.Drama drama = new VibeSource.Drama(id, url, "Тест", "", "", "ru", source);
        List<VibeSource.Episode> episodes = OfficialCatalog.episodes(drama);
        long links = episodes.stream().filter(e -> e.page != null).count();
        System.out.printf(Locale.ROOT, "%s: titles=%d, episodes=%d, links=%d%n", source, titles.size(), episodes.size(), links);
        assertEquals(source, expected, episodes.size());
        if ("stories".equals(source)) {
            assertEquals(expected, links);
            assertEquals("https://stories.show/app/project?projectId=119&trackId=37422", episodes.get(1).page);
        }
        for (int i = 0; i < episodes.size(); i++) assertEquals(source, i + 1, episodes.get(i).number);
        if (OfficialEpisodes.supports(source)) {
            assertNotNull(OfficialEpisodes.page(drama, episodes.get(0)));
        }
    }

    /** Uses the production request, redirect and integrity validation path, not a test client. */
    @Test public void downloadLicensedFirstEpisode() throws Exception {
        OpenFilms.Film film = OpenFilms.ALL.get(0);
        OfflineStore store = new OfflineStore(org.robolectric.RuntimeEnvironment.getApplication());
        store.start(film);
        String ticket = store.ticket(film);
        File temp = store.partial(film, ticket);
        try {
            FilmTransfer.fetch(film, temp);
            assertEquals(film.bytes, temp.length());
            store.publish(film, ticket);
            OfflineStore reopened = new OfflineStore(org.robolectric.RuntimeEnvironment.getApplication());
            reopened.recover();
            Uri uri = EpisodeRoutes.media(film.drama, OpenFilms.episodes(film.drama).get(0), reopened);
            assertEquals("file", uri.getScheme());
            assertTrue(reopened.ready(film));
            FilmTransfer.verify(new File(uri.getPath()), film.bytes, film.sha256);
            System.out.println("verified local " + film.title + ": " + reopened.bytes(film) + " bytes");
        } finally { store.remove(film); }
        assertFalse(store.ready(film));
    }
}
