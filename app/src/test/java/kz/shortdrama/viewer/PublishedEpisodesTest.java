package kz.shortdrama.viewer;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.io.File;
import java.io.IOException;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class PublishedEpisodesTest {
    private VibeSource.Drama title(String provider, String id, String slug) {
        return new VibeSource.Drama(id, slug, "Тест", "", "", "ru", provider);
    }

    @Test public void curatedCountsAreNotPlayerPermissionsOrMissingTeasers() {
        check("vibeshort", "61835", 30);
        check("vibeshort", "55393", 34);
        check("vibeshort", "27448", 79);
        check("shortmax", "64563", 36);
        check("shortmax", "61799", 50);
        check("shortmax", "64623", 25);
        check("reelshort", "6a3e44e89c09f596b00e2579", 67);
        check("moboreels", "214902418", 50);
        check("dramawave", "mlkgXXTTqY", 30);
        for (String source : Arrays.asList("ivi", "stories", "dramabox", OpenFilms.SOURCE, "unknown")) {
            assertFalse(PublishedEpisodes.supports(source));
            assertTrue(PublishedEpisodes.bundled(title(source, "61835", "")).isEmpty());
        }
    }

    private void check(String source, String id, int expected) {
        VibeSource.Drama book = title(source, id, "");
        List<Integer> entries = PublishedEpisodes.bundled(book);
        assertEquals(source, expected, entries.size());
        for (int i = 1; i <= expected; i++) {
            assertEquals(i, entries.get(i - 1).intValue());
            assertFalse(EpisodeRoutes.nativePlayer(book, new VibeSource.Episode(i, true)));
        }
        assertTrue(PublishedEpisodes.bundled(new VibeSource.Drama(id, "", "Тест", "", "", "en", source)).isEmpty());
    }

    @Test public void incompatibleMoboReelsCardsAreRejectedBeforeNetworkAccess() {
        String url = "https://www.moboreels.com/drama/series-214902418";
        for (VibeSource.Drama invalid : Arrays.asList(
                title("moboreels", "7", url),
                title("dramawave", "214902418", url),
                title("moboreels", "214902418", url.replace(".com/", ".com.invalid/")),
                new VibeSource.Drama("214902418", url, "Test", "", "", "en", "moboreels"))) {
            assertThrows(IOException.class, () -> NartoSource.catalogUrl(invalid));
        }
    }

    @Test public void officialMoboReelsShelfRemainsUsableUntilThePlayerCatalogLoads() {
        long now = System.currentTimeMillis();
        VibeSource.Drama old = title("moboreels", "214902418", "https://www.moboreels.com/drama/214902418");
        CatalogCache.Snapshot shelf = new CatalogCache.Snapshot(Collections.singletonList(old), now);
        assertTrue(shelf.isUsable(now));
        assertFalse(shelf.isFresh(now));
        VibeSource.Drama current = title("moboreels", "214902418",
                "https://edge.narto-drama.com/search/import?provider=moboreels&book_id=214902418");
        assertTrue(new CatalogCache.Snapshot(Collections.singletonList(current), now).isFresh(now));
    }

    @Test public void oldBookmarksRequireExactProviderAndIdentityBeforeAnyRequest() throws IOException {
        String url = "https://edge.narto-drama.com/search/import?provider=moboreels&book_id=214902418";
        assertEquals(url, NartoSource.catalogUrl(title("moboreels", "214902418", url)));
        assertTrue(NartoSource.matches(title("moboreels", "214902418", url)));
        assertFalse(NartoSource.matches(title("dramawave", "214902418", url)));
        assertFalse(NartoSource.matches(title("moboreels", "7", url)));
        assertFalse(NartoSource.matches(title("moboreels", "214902418", url + "&book_id=7")));
        assertFalse(NartoSource.matches(title("moboreels", "214902418", url.replace("com/", "com.example.org/"))));
        for (String source : Arrays.asList("shortmax", "vibeshort", "reelshort", "dramawave", "moboreels")) {
            assertTrue(PublishedEpisodes.networkSource(source));
        }
        for (String source : Arrays.asList("ivi", "stories")) {
            try {
                PublishedEpisodes.load(title(source, "7", url));
                fail("Must never request an unapproved list");
            } catch (IOException expected) { /* intentionally rejected before the network */ }
        }
    }

    @Test public void reelSearchFindsTheReferenceEdition() throws IOException {
        assertEquals(1, ReelSource.search("Джинн по контракту", 1).size());
    }

    @Test public void cachedProviderOrderSurvivesRelaunchButCannotCrossEditionsOrCreatePlayback() {
        File base = RuntimeEnvironment.getApplication().getCacheDir();
        EpisodeListCache cache = new EpisodeListCache(base);
        VibeSource.Drama title = title("dramawave", "book1", "");
        List<Integer> numbers = Arrays.asList(4, 1, 17);
        cache.write(title, numbers);
        EpisodeListCache reopened = new EpisodeListCache(base);
        long now = System.currentTimeMillis();
        assertEquals(numbers, reopened.read(title, now).numbers);
        assertTrue(reopened.read(title, now).fresh);
        assertFalse(reopened.read(title, now + TimeUnit.HOURS.toMillis(1)).fresh);
        assertNull(reopened.read(title("moboreels", "book1", ""), now));
        assertNull(reopened.read(title("dramawave", "book2", ""), now));
        assertNull(reopened.read(new VibeSource.Drama("book1", "", "Тест", "", "", "en", "dramawave"), now));
        WatchOrder playable = WatchOrder.published(title, Arrays.asList(17, 91));
        assertEquals(Arrays.asList(4, 1, 17), PublishedEpisodes.display(numbers, playable));
        assertEquals(Arrays.asList(17, 91), playable.numbers);
        assertNull(reopened.read(title, now + TimeUnit.DAYS.toMillis(8)));
    }
}
