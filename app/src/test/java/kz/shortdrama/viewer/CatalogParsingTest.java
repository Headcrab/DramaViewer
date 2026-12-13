package kz.shortdrama.viewer;

import android.net.Uri;

import org.json.JSONArray;
import org.jsoup.Jsoup;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class CatalogParsingTest {
    @Test public void referenceReelShortMetadataDoesNotRequireScraping() {
        int count = 0;
        for (VibeSource.Drama drama : ReelSource.referenceTitles()) {
            assertEquals("www.reelshort.com", Uri.parse(drama.slug).getHost());
            assertEquals(Uri.parse(drama.slug).getEncodedPath(), ReelSource.cardPath(drama.slug, drama.id));
            count += ReelSource.total(drama);
            assertTrue(ReelSource.total(drama) > 0);
            assertFalse(EpisodeRoutes.nativePlayer(drama, new VibeSource.Episode(1, true)));
        }
        assertEquals(586, count);
        assertEquals(9, ReelSource.referenceTitles().size());
        assertTrue(ReelSource.referenceTitles().stream().anyMatch(
                drama -> OfficialCatalog.normalize(drama.title).contains("крестный")));
    }

    @Test public void reelShortBookmarksAcceptBothCardFormatsAndRequireExactIdentity() {
        String id = "6981b17ac2c3f98da80d11ba";
        String episode = "/ru/episodes/episode-1-x-" + id + "-abc123";
        String movie = "/ru/movie/" + Uri.encode("Мой-сериал") + "-" + id;
        String host = "https://www.reelshort.com";
        assertEquals(episode, ReelSource.cardPath(episode, id));
        assertEquals(movie, ReelSource.cardPath(host + movie, id));
        assertNull(ReelSource.cardPath(host + ".example.org" + movie, id));
        assertNull(ReelSource.cardPath("http://www.reelshort.com" + movie, id));
        assertNull(ReelSource.cardPath(host + "/ru/movie/test%2Fother-" + id, id));
        assertNull(ReelSource.cardPath(host + movie + "1", id));
        assertNull(ReelSource.cardPath(episode.replace(id, "0" + id), id));
    }

    @Test public void officialCardsRequireOriginAndIdentity() {
        assertNull(OfficialCatalog.watchUri("ivi", "https://www.ivi.tv.example.org/watch/a"));
        assertNull(OfficialCatalog.watchUri("stories", "https://e@stories.show/app/projects/a"));
        assertNull(OfficialCatalog.watchUri("shortmax", "http://shorttv.live/ru/drama/x-1"));
        assertNull(OfficialCatalog.watchUri("shortmax", "https://shorttv.live/ru/drama/x%2Fbad-1"));
        assertNull(OfficialCatalog.watchUri("moboreels", "https://www.moboreels.com:8000/drama/1"));
        assertEquals("https://shorttv.live/ru/drama/test-7", OfficialCatalog.watchUri("shortmax",
                "https://www.shorttv.live/ru/drama/test-7?tracking=yes#comments").toString());
    }

    @Test public void shortMaxFullGridIsNotLimitedToTeaserAndLockedWins() throws IOException {
        StringBuilder grid = new StringBuilder("<div class=episode-count>36 серий</div>");
        for (int n = 1; n <= 24; n++) grid.append(link("episode", n));
        for (int n = 36; n > 0; n--) grid.append(link(n > 7 ? "all-episodes-list-item locked" : "all-episodes-list-item", n));
        grid.append("<a class=episode href='/ru/episode/other-1-77'><span class=episode-number>77</span></a>");
        Uri series = Uri.parse("https://shorttv.live/ru/drama/test-7");
        List<VibeSource.Episode> rows = LocalizedEpisodes.load("shortmax", series,
                url -> { assertEquals(series.toString(), url); return grid.toString(); });
        assertEquals(36, rows.size());
        for (int i = 0; i < rows.size(); i++) {
            assertEquals(i + 1, rows.get(i).number);
            assertEquals(i < 7, rows.get(i).isFree);
            assertTrue(rows.get(i).page.endsWith("test-7-" + (i + 1)));
        }
    }

    private static String link(String type, int n) {
        return "<a href='/ru/episode/test-7-" + n + "' class='" + type + "'>"
                + "<span class=episode-number>" + n + "</span></a>";
    }

    @Test public void paginationIsScopedSortedAndCycleSafe() throws IOException {
        Uri series = Uri.parse("https://shorttv.live/ru/drama/test-7");
        List<String> calls = new ArrayList<>();
        List<VibeSource.Episode> result = LocalizedEpisodes.load("shortmax", series, url -> {
            calls.add(url);
            if (url.equals(series.toString())) return "<div class=episode-count>4 серии</div>" + link("episode", 1);
            if (url.endsWith("/test-7")) return link("x", 2)
                    + "<a href='/ru/episodes/test-7/2'></a><a href='//evil.test/ru/episodes/test-7/3'></a>"
                    + "<a href='/ru/episodes/other-9/4'></a>";
            if (url.endsWith("/test-7/2")) return link("x", 4) + "<a href='/ru/episodes/test-7/2'></a>";
            throw new AssertionError(url);
        });
        assertEquals(3, calls.size());
        assertEquals(4, result.size());
        assertEquals(3, result.get(2).number);
        assertNull(result.get(2).page);
        assertFalse(result.get(2).isFree);
        assertNotNull(result.get(3).page);
    }

    @Test public void iviUsesDeclaredTotalWithoutGuessingNumericIds() throws IOException {
        Uri series = Uri.parse("https://www.ivi.tv/watch/test");
        String html = "<script type='application/ld+json'>{\"@type\":\"TVSeries\",\"numberOfEpisodes\":70,"
                + "\"url\":\"" + series + "\"}</script>"
                + "<a href='/watch/test/70010'><span class=nbl-posterUprightDetailBlock__titleText>1. Серия 1</span></a>"
                + "<a href='/watch/other/70011'><span class=nbl-posterUprightDetailBlock__titleText>2. Серия 2</span></a>";
        List<VibeSource.Episode> episodes = LocalizedEpisodes.load("ivi", series, url -> html);
        assertEquals(70, episodes.size());
        assertEquals("https://www.ivi.tv/watch/test/70010", episodes.get(0).page);
        assertNull(episodes.get(1).page);
        assertNull(episodes.get(69).page);
        VibeSource.Drama drama = new VibeSource.Drama("test", series.toString(), "Тест", "", "", "ru", "ivi");
        assertFalse(EpisodeRoutes.nativePlayer(drama, episodes.get(69)));
        assertFalse(EpisodeRoutes.nativePlayer(drama, new VibeSource.Episode(1, true)));
    }

    @Test public void storiesLinksMatchSlugProjectAndTrack() throws IOException {
        String episode = "{\"id\":30400,\"attributes\":{\"type\":\"EPISODE\",\"number\":2,"
                + "\"project_id\":94,\"deep_link\":\"stories://project/?projectId=94&trackId=30400\"}}";
        String record = "22:[\"$\",\"$L23\",null,{\"response\":{\"project\":{\"id\":94,"
                + "\"attributes\":{\"seo_slug\":\"test\"}},\"episodes\":["
                + episode.replace("EPISODE", "TRAILER").replace(":2,", ":1,") + ","
                + episode + "," + episode.replace(":2,", ":3,").replace("trackId=30400", "trackId=99")
                + "," + episode.replace(":2,", ":4,").replace("94", "95") + "]}}]";
        String html = "<script>self.__next_f.push([1," + org.json.JSONObject.quote(record).replace("&", "\\u0026")
                + "])</script><h2>4 серии</h2><li data-blocked=false>1</li><li data-blocked=false>2</li>"
                + "<li data-blocked=true>3</li><li data-blocked=true>4</li>";
        List<VibeSource.Episode> rows = LocalizedEpisodes.load("stories",
                Uri.parse("https://stories.show/projects/test"), url -> html);
        assertNull(rows.get(0).page);
        assertEquals("https://stories.show/app/project?projectId=94&trackId=30400", rows.get(1).page);
        assertNull(rows.get(2).page);
        assertNull(rows.get(3).page);
        assertNull(LocalizedEpisodes.load("stories", Uri.parse("https://stories.show/app/projects/other"),
                url -> html).get(1).page);
    }

    @Test public void storiesDoesNotEquateUnblockedWithExternalPlaybackRights() throws IOException {
        String html = "<h2>67 серий</h2><ul><li data-blocked=false>1</li><li data-blocked=true>2</li></ul>";
        String slug = "https://stories.show/app/projects/test";
        List<VibeSource.Episode> episodes = LocalizedEpisodes.load("stories", Uri.parse(slug), url -> html);
        assertEquals(67, episodes.size());
        assertTrue(episodes.get(0).isFree);
        assertFalse(episodes.get(1).isFree);
        VibeSource.Drama drama = new VibeSource.Drama("test", slug, "Тест", "", "", "ru", "stories");
        assertFalse(EpisodeRoutes.nativePlayer(drama, episodes.get(0)));
        assertNull(OpenFilms.find(drama, 1));
    }

    @Test public void moboReelsDoesNotMistakeFourPreviewsForWholeSeason() throws IOException {
        String html = "<div class=episodes-title><span>(1/50)</span></div>"
                + "<div class=episodes-list><a href='/episode/test-123-01'>1</a><a href='/episode/x-321-02'>2</a></div>";
        List<VibeSource.Episode> episodes = LocalizedEpisodes.load("moboreels",
                Uri.parse("https://www.moboreels.com/drama/test-123"), url -> html);
        assertEquals(50, episodes.size());
        assertTrue(episodes.get(0).page.endsWith("test-123-01"));
        assertNull(episodes.get(1).page);
    }

    @Test public void storiesPlayerUsesOnlyTheMatchingCardsWatchButton() {
        String html = "<article><a href='/app/projects/old'>Старая карточка</a></article>"
                + "<article><a href='/app/project?projectId=94'><img></a>"
                + "<h2><a href='/projects/new'>Новая карточка</a></h2>"
                + "<a href='/app/project?projectId=94'><svg></svg>Смотреть</a></article>"
                + "<article><a href='/projects/other'>Другой сайт</a>"
                + "<a href='https://example.org/app/project?projectId=95'>Смотреть</a></article>"
                + "<article><a href='/projects/mixed'>Две кнопки</a>"
                + "<a href='/app/project?projectId=96'>Смотреть</a>"
                + "<a href='/app/project?projectId=97'>Смотреть</a></article>";
        Map<String, VibeSource.Drama> items = new LinkedHashMap<>();
        LocalizedCatalog.parse("stories", Jsoup.parse(html, "https://stories.show/"), items);
        assertEquals(4, items.size());
        assertEquals("https://stories.show/projects/new", items.get("new").slug);
        assertEquals("https://stories.show/app/project?projectId=94",
                OfficialCatalog.storiesPlayer(items.get("new")).toString());
        for (String id : new String[]{"old", "other", "mixed"}) {
            assertNull(OfficialCatalog.storiesPlayer(items.get(id)));
        }
        assertNull(OfficialCatalog.storiesPlayer(new VibeSource.Drama("old", items.get("new").slug,
                "Подмена", "", "", "ru", "stories", "94")));
    }

    @Test public void cardsAreDeduplicatedAndRestrictedToOfficialPages() {
        String card = "<article><a href='/app/projects/romance'>Мелодрама</a>"
                + "<img src='https://static.stories.show/poster.jpg'><p>Описание</p></article>";
        Map<String, VibeSource.Drama> items = new LinkedHashMap<>();
        LocalizedCatalog.parse("stories", Jsoup.parse(card + card + card.replace("/app/", "//bad.test/app/"),
                "https://stories.show/"), items);
        assertEquals(1, items.size());
        assertEquals("Описание", items.get("romance").description);
        assertEquals("елка", OfficialCatalog.normalize("  Ёлка  "));
    }

    @Test public void publicFlagsCannotTurnMissingOrProtectedAddressesIntoPlayButtons() throws Exception {
        String model = "[{\"number\":1,\"is_free\":true,\"play_url\":\"%s\"}]";
        for (String bad : new String[]{"", "http://www.vibeshort.live/movie.mp4",
                "https://vibeshort.live.example.org/movie.mp4", "https://user@www.vibeshort.live/movie.mp4",
                "https://www.vibeshort.live:8443/movie.mp4", "https://shorttv.live/hls-encrypted-full/a.m3u8",
                "https://www.vibeshort.live/page", "content://user/video.mp4"}) {
            JSONArray rows = new JSONArray(String.format(java.util.Locale.ROOT, model, bad));
            assertFalse(VibeSource.parseEpisodes(rows).get(0).isFree);
            assertThrows(IOException.class, () -> VibeSource.freeStream(rows, 1));
        }
        VibeSource.Drama drama = new VibeSource.Drama("7", "test", "Сериал", "", "");
        assertFalse(VideoCache.isHls(drama, Uri.parse("https://media.vibeshort.live/free.mp4")));
        assertTrue(VideoCache.isHls(drama, Uri.parse("https://media.vibeshort.live/free.m3u8")));
        assertTrue(VibeSource.compatible("https://media.vibeshort.live/free.m3u8"));
    }

    @Test public void accessMustBeExplicitEvenForConflictingDuplicateRows() throws Exception {
        JSONArray data = new JSONArray("[{\"number\":2,\"is_free\":true,\"play_url\":\"https://media.vibeshort.live/free.mp4\"},"
                + "{\"number\":1,\"is_free\":true,\"play_url\":\"https://media.vibeshort.live/conflict.mp4\"},"
                + "{\"number\":1,\"is_free\":false},{\"number\":3},{\"number\":100000}]");
        assertEquals(3, VibeSource.parseEpisodes(data).size());
        assertThrows(IOException.class, () -> VibeSource.freeStream(data, 1));
        assertThrows(IOException.class, () -> VibeSource.freeStream(data, 3));
        assertEquals("https://media.vibeshort.live/free.mp4", VibeSource.freeStream(data, 2));
    }

    @Test public void extensionlessStreamsUseTheOriginalCatalogFormat() {
        for (String source : new String[]{"shortmax", "dramawave", "vibeshort", "reelshort", "moboreels"}) {
            VibeSource.Drama title = new VibeSource.Drama("7", "", "Test", "", "", "ru", source);
            boolean hls = !"reelshort".equals(source) && !"moboreels".equals(source);
            assertEquals(source, hls, VideoCache.isHls(title, Uri.parse("https://example.org/stream?episode=2")));
            assertFalse(VideoCache.isHls(title, Uri.parse("https://example.org/video.mp4")));
            assertTrue(VideoCache.isHls(title, Uri.parse("https://example.org/video.m3u8")));
        }
    }
}
