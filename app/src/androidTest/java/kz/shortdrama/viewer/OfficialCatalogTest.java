package kz.shortdrama.viewer;

import android.net.Uri;
import android.util.Log;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.IOException;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

@RunWith(AndroidJUnit4.class)
public class OfficialCatalogTest {
    @Test public void shortMaxPublishesRussianSeries() throws IOException {
        assertCatalog("shortmax", 24);
    }

    @Test public void linksRequireTheOfficialDomainAndDropQueryParameters() {
        Uri url = OfficialCatalog.watchUri("shortmax",
                "https://www.shorttv.live/ru/drama/sample-64563?redirect=https://example.org");
        assertNotNull(url);
        assertNull(url.getQuery());
        assertNull(OfficialCatalog.watchUri("shortmax", "https://www.shorttv.live.example.org/ru/drama/sample-64563"));
        assertNull(OfficialCatalog.watchUri("shortmax", "https://example.org@www.shorttv.live/ru/drama/sample-64563"));
        assertNull(OfficialCatalog.watchUri("shortmax", "https://www.shorttv.live/ru/dramas"));
    }

    @Test public void shortMaxPublishesEpisodeNumbers() throws IOException {
        assertEpisodes("shortmax", "64563",
                "https://www.shorttv.live/ru/drama/дубляжсердце-на-полной-скорости-64563", 36);
    }

    @Test public void paidEpisodesAreMarkedInEpisodeLists() throws IOException {
        assertEpisodeFreeStatus("shortmax", "64563",
                "https://www.shorttv.live/ru/drama/дубляжсердце-на-полной-скорости-64563", 1, 15);
    }

    private void assertEpisodeFreeStatus(String source, String id, String series,
                                         int freeEpisode, int paidEpisode) throws IOException {
        VibeSource.Drama drama = new VibeSource.Drama(id, series, "", "", "", "ru", source);
        List<VibeSource.Episode> episodes = OfficialCatalog.episodes(drama);
        VibeSource.Episode free = null;
        VibeSource.Episode paid = null;
        for (VibeSource.Episode episode : episodes) {
            if (episode.number == freeEpisode) free = episode;
            if (episode.number == paidEpisode) paid = episode;
        }
        assertNotNull(source + ": не найдена бесплатная серия " + freeEpisode, free);
        assertNotNull(source + ": не найдена платная серия " + paidEpisode, paid);
        assertTrue(source + ": серия " + freeEpisode + " должна быть бесплатной", free.isFree);
        assertFalse(source + ": серия " + paidEpisode + " должна быть платной", paid.isFree);
    }

    private void assertEpisodes(String source, String id, String series, int expectedLast) throws IOException {
        VibeSource.Drama drama = new VibeSource.Drama(id, series, "", "", "", "ru", source);
        List<VibeSource.Episode> episodes = OfficialCatalog.episodes(drama);
        Set<Integer> numbers = new HashSet<>();
        for (VibeSource.Episode episode : episodes) {
            assertTrue("Повтор номера серии", numbers.add(episode.number));
        }
        for (int number = 1; number <= expectedLast; number++) {
            assertTrue("Пропущена серия " + number, numbers.contains(number));
        }
    }

    private void assertCatalog(String source, int minimum) throws IOException {
        List<VibeSource.Drama> dramas = OfficialCatalog.load(source);
        assertTrue(source + ": каталог неожиданно мал (" + dramas.size() + ")", dramas.size() >= minimum);
        Set<String> ids = new HashSet<>();
        int dubbed = 0;
        for (VibeSource.Drama drama : dramas) {
            assertEquals(source, drama.source);
            assertTrue("Повтор ID " + drama.id, ids.add(drama.id));
            assertNotNull("Неверная ссылка для " + drama.id, OfficialCatalog.watchUri(source, drama.slug));
            if (drama.title.contains("Дубляж")) dubbed++;
        }
        Log.i("OfficialCatalogTest", source + " count=" + dramas.size() + " dubbed=" + dubbed);
    }
}
