package kz.shortdrama.viewer;

import android.net.Uri;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.IOException;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

@RunWith(AndroidJUnit4.class)
public class OfficialCatalogTest {
    @Test public void shortMaxKeepsCuratedRussianCardsWithoutAutomatedRequests() {
        List<VibeSource.Drama> cards = ReferenceCards.titles("shortmax", null);
        assertFalse(cards.isEmpty());
        boolean found = false;
        for (VibeSource.Drama card : cards) {
            assertEquals("shortmax", card.source);
            assertFalse(EpisodeRoutes.nativePlayer(card, new VibeSource.Episode(1, true)));
            if (card.id.equals("64563")) {
                found = true;
                assertEquals(36, ReferenceCards.limit(card));
            }
        }
        assertTrue(found);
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

    /** Synthetic first-party metadata, never an HTTP call to the provider. */
    private List<VibeSource.Episode> fixture() throws IOException {
        Uri title = Uri.parse("https://shorttv.live/ru/drama/test-64563");
        StringBuilder html = new StringBuilder("<div class='episode-count'>36 серий</div>");
        for (int n = 1; n <= 36; n++) {
            html.append("<a class='all-episodes-list-item").append(n > 7 ? " locked" : "")
                    .append("' href='/ru/episode/test-64563-").append(n)
                    .append("'><span class=episode-number>").append(n).append("</span></a>");
        }
        return LocalizedEpisodes.load("shortmax", title, url -> html.toString());
    }

    @Test public void fullIndexRetainsOriginalNumbersAndFormsOnlineQueue() throws IOException {
        List<VibeSource.Episode> parsed = fixture();
        assertEquals(36, parsed.size());
        java.util.ArrayList<Integer> numbers = new java.util.ArrayList<>();
        for (VibeSource.Episode row : parsed) numbers.add(row.number);
        VibeSource.Drama title = new VibeSource.Drama("64563", "", "Тест", "", "", "ru", "shortmax");
        assertTrue(WatchOrder.select(title, parsed).numbers.isEmpty());
        assertEquals(36, WatchOrder.published(title, numbers).numbers.size());
    }

    @Test public void paidEpisodesAreMarkedInMetadataOnly() throws IOException {
        List<VibeSource.Episode> parsed = fixture();
        assertTrue(parsed.get(0).isFree);
        assertFalse(parsed.get(14).isFree);
    }
}
