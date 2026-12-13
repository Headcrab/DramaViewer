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
    @Test public void playerNavigationIsRestrictedToTheSelectedService() {
        assertTrue(OfficialPlayerActivity.allowed(Uri.parse("https://www.ivi.tv/watch/test"), false));
        assertTrue(OfficialPlayerActivity.allowed(Uri.parse("https://www.ivi.ru/watch/test"), false));
        assertTrue(OfficialPlayerActivity.allowed(Uri.parse("https://stories.show/app/project?projectId=94"), true));
        for (String url : new String[]{"https://stories.show.evil.example", "https://ivi.tv@other.example",
                "intent://stories.show", "http://ivi.ru", "file:///etc/passwd", "javascript:alert(1)"}) {
            assertFalse(OfficialPlayerActivity.allowed(Uri.parse(url), true));
            assertFalse(OfficialPlayerActivity.allowed(Uri.parse(url), false));
        }
        assertFalse(OfficialPlayerActivity.allowed(Uri.parse("https://stories.show/"), false));
        assertFalse(OfficialPlayerActivity.allowed(Uri.parse("https://www.ivi.tv/"), true));
    }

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

    @Test public void iviCacheRestoresOnlyValidatedPageIdsAndDropsTracking() {
        File base = RuntimeEnvironment.getApplication().getCacheDir();
        VibeSource.Drama ivi = title("ivi", "ice", "https://www.ivi.tv/watch/ice");
        List<VibeSource.Episode> rows = Arrays.asList(
                new VibeSource.Episode(2, true, "https://www.ivi.ru/watch/ice/123?tracking=yes#comments"),
                new VibeSource.Episode(2, false, "https://www.ivi.tv/watch/ice/456"),
                new VibeSource.Episode(4, false, "https://www.ivi.tv/watch/other/987"),
                new VibeSource.Episode(5, false, "https://example.org/watch/ice/789"),
                new VibeSource.Episode(70, false));
        new EpisodeListCache(base).writeOfficial(ivi, rows);
        EpisodeListCache reopened = new EpisodeListCache(base);
        List<VibeSource.Episode> saved = OfficialEpisodes.cached(reopened.read(ivi, System.currentTimeMillis()));
        assertEquals(Arrays.asList(2, 4, 5, 70), OfficialEpisodes.numbers(saved));
        assertEquals("https://www.ivi.tv/watch/ice/123", saved.get(0).page);
        assertFalse(saved.get(0).isFree);
        assertFalse(EpisodeRoutes.nativePlayer(ivi, saved.get(0)));
        for (int i = 1; i < saved.size(); i++) assertNull(saved.get(i).page);

        VibeSource.Drama stories = title("stories", "ice", "https://stories.show/app/projects/ice");
        reopened.writeOfficial(stories, rows);
        List<VibeSource.Episode> other = OfficialEpisodes.cached(reopened.read(stories, System.currentTimeMillis()));
        assertEquals(Arrays.asList(2, 4, 5, 70), OfficialEpisodes.numbers(other));
        for (VibeSource.Episode row : other) assertNull(row.page);
    }

    @Test public void storiesCacheRestoresOnlyValidatedTracksForTheSameProject() {
        File base = RuntimeEnvironment.getApplication().getCacheDir();
        String slug = "https://stories.show/projects/ice";
        VibeSource.Drama drama = new VibeSource.Drama("ice", slug, "Тест", "", "", "ru", "stories", "94");
        String url = "https://stories.show/app/project?projectId=94&trackId=30400";
        VibeSource.Episode first = new VibeSource.Episode(1, false, url);
        assertEquals(Uri.parse(url), OfficialEpisodes.page(drama, first));
        assertEquals(Uri.parse(url), OfficialEpisodes.page(title("stories", "ice", slug), first));
        for (String bad : Arrays.asList(url.replace("94", "92"), url.replace("94", "x"),
                url.replace("30400", "0"), url.replace("30400", "-1"), url + "&trackId=1",
                url.replace("stories.show", "example.org"), url.replace("https:", "http:"))) {
            assertEquals(bad, Uri.parse(slug), OfficialEpisodes.page(drama, new VibeSource.Episode(1, false, bad)));
        }
        EpisodeListCache cache = new EpisodeListCache(base);
        cache.writeOfficial(drama, Arrays.asList(first, new VibeSource.Episode(2, false, url.replace("94", "92")),
                new VibeSource.Episode(3, false)));
        EpisodeListCache reopened = new EpisodeListCache(base);
        List<VibeSource.Episode> saved = OfficialEpisodes.cached(reopened.read(drama, System.currentTimeMillis()));
        assertEquals(Arrays.asList(1, 2, 3), OfficialEpisodes.numbers(saved));
        assertEquals(url, saved.get(0).page);
        assertNull(saved.get(1).page);
        assertNull(saved.get(2).page);
        VibeSource.Drama changed = new VibeSource.Drama("ice", slug, "Тест", "", "", "ru", "stories", "95");
        assertNull(reopened.read(changed, System.currentTimeMillis()).pages.get(1));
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
