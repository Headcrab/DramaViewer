package kz.shortdrama.viewer;

import android.net.Uri;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.io.File;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class OfficialEpisodesTest {
    private VibeSource.Drama title(String source, String id, String slug) {
        return new VibeSource.Drama(id, slug, "Тест", "", "", "ru", source);
    }

    @Test public void onlyIviAndStoriesUseOfficialViewingRoutes() {
        assertTrue(OfficialEpisodes.supports("ivi"));
        assertTrue(OfficialEpisodes.supports("stories"));
        for (String source : Arrays.asList("vibeshort", "reelshort", "dramawave", "moboreels",
                "shortmax", "dramabox", OpenFilms.SOURCE, "unknown")) {
            assertFalse(source, OfficialEpisodes.supports(source));
        }
    }

    @Test public void episodePagesAreCanonicalAndScopedToTheSelectedTitle() {
        VibeSource.Drama ivi = title("ivi", "test", "https://www.ivi.tv/watch/test?tracking=yes");
        Uri series = Uri.parse("https://www.ivi.tv/watch/test");
        VibeSource.Episode linked = new VibeSource.Episode(2, false,
                "https://www.ivi.ru/watch/test/580946?tracking=yes#comments");
        assertEquals("https://www.ivi.tv/watch/test/580946", OfficialEpisodes.page(ivi, linked).toString());
        assertEquals(series, OfficialEpisodes.page(ivi, null));
        for (String bad : Arrays.asList("https://example.org/watch/test/580946",
                "https://www.ivi.tv/watch/other/580946", "http://www.ivi.tv/watch/test/580946",
                "https://user@www.ivi.tv/watch/test/580946", "https://www.ivi.tv/watch/test")) {
            assertEquals(bad, series, OfficialEpisodes.page(ivi, new VibeSource.Episode(2, false, bad)));
        }
        VibeSource.Drama stories = title("stories", "test", "https://stories.show/app/projects/test");
        assertEquals("https://stories.show/app/projects/test",
                OfficialEpisodes.page(stories, new VibeSource.Episode(2, true,
                        "https://stories.show/invented/episode/2")).toString());
        assertNull(OfficialEpisodes.page(title("ivi", "other", ivi.slug), linked));
        assertNull(OfficialEpisodes.page(title("vibeshort", "test", ivi.slug), linked));
    }

    @Test public void cachedNumbersSurviveRelaunchWithoutBecomingPlaybackPermissions() {
        File base = RuntimeEnvironment.getApplication().getCacheDir();
        VibeSource.Drama title = title("ivi", "cache-test", "https://www.ivi.tv/watch/cache-test");
        List<Integer> published = Arrays.asList(1, 2, 70);
        new EpisodeListCache(base).write(title, published);
        EpisodeListCache.Snapshot saved = new EpisodeListCache(base).read(title, System.currentTimeMillis());
        assertNotNull(saved);
        assertEquals(published, saved.numbers);
        assertTrue(saved.fresh);
        List<VibeSource.Episode> cached = OfficialEpisodes.cached(saved);
        assertEquals(3, cached.size());
        WatchOrder playback = WatchOrder.select(title, Collections.emptyList(),
                Arrays.asList(new VibeSource.Episode(70, false), new VibeSource.Episode(91, false)));
        assertEquals(Arrays.asList(1, 2, 70, 91), OfficialEpisodes.numbers(
                OfficialEpisodes.display(cached, playback)));
        assertEquals(Arrays.asList(70, 91), playback.numbers);
        for (VibeSource.Episode row : cached) {
            assertFalse(EpisodeRoutes.nativePlayer(title, row));
            assertFalse(EpisodeRoutes.nativePlayer(title, new VibeSource.Episode(row.number, true)));
        }
        assertNull(new EpisodeListCache(base).read(title("stories", "cache-test",
                "https://stories.show/app/projects/cache-test"), System.currentTimeMillis()));
    }
}
