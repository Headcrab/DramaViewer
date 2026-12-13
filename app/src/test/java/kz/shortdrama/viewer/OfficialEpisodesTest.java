package kz.shortdrama.viewer;

import android.net.Uri;

import org.jsoup.Jsoup;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.io.File;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class OfficialEpisodesTest {
    private VibeSource.Drama title(String source, String id, String slug) {
        return new VibeSource.Drama(id, slug, "Тест", "", "", "ru", source);
    }

    @Test public void shortMaxPairsSeparatePostersByIdAndKeepsModernCards() {
        String html = "<a href='/ru/drama/first-11'>Первый сериал</a>"
                + "<a href='https://www.shorttv.live/ru/drama/second-22'>Второй сериал</a>"
                + "<a href='https://bad.test/ru/episode/first-11-1'><img src='/bad.jpg'></a>"
                + "<a href='/ru/episode/first-11-2'><img src='/wrong.jpg'></a>"
                + "<a href='/ru/episode/second-22-1'><img data-src='/second.jpg'></a>"
                + "<a href='/ru/episode/first-11-1'><img src='/first.jpg'></a>"
                + "<div class='drama-card'><img src='/third.jpg' alt='Третий сериал'>"
                + "<a href='/ru/drama/third-33'></a></div>"
                + "<a href='/ru/drama/first-11'>Повтор</a>"
                + "<a href='https://bad.test/ru/drama/foreign-44'>Чужой сайт</a>"
                + "<a href='/ru/drama/no-id'>Нет номера</a>";
        Map<String, VibeSource.Drama> titles = new LinkedHashMap<>();
        LocalizedCatalog.parse("shortmax", Jsoup.parse(html, "https://shorttv.live/ru/dramas"), titles);
        assertEquals(3, titles.size());
        assertEquals("Первый сериал", titles.get("11").title);
        assertEquals("https://shorttv.live/first.jpg", titles.get("11").coverUrl);
        assertEquals("https://shorttv.live/second.jpg", titles.get("22").coverUrl);
        assertEquals("Третий сериал", titles.get("33").title);
        assertEquals("https://shorttv.live/third.jpg", titles.get("33").coverUrl);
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
        WatchOrder playback = WatchOrder.select(title, Collections.emptyList());
        assertEquals(Arrays.asList(1, 2, 70), OfficialEpisodes.numbers(
                OfficialEpisodes.display(cached, playback)));
        assertTrue(playback.numbers.isEmpty());
        for (VibeSource.Episode row : cached) {
            assertFalse(EpisodeRoutes.nativePlayer(title, row));
            assertFalse(EpisodeRoutes.nativePlayer(title, new VibeSource.Episode(row.number, true)));
        }
        assertNull(new EpisodeListCache(base).read(title("stories", "cache-test",
                "https://stories.show/app/projects/cache-test"), System.currentTimeMillis()));
    }
}
