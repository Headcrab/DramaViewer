package kz.shortdrama.viewer;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class WatchOrderTest {
    @Test public void fiveNetworkCatalogsFormAnOnlineQueue() {
        for (String provider : Arrays.asList("vibeshort", "shortmax", "reelshort", "dramawave", "moboreels")) {
            VibeSource.Drama drama = new VibeSource.Drama("61835", "slug", "Драма", "", "", "ru", provider);
            WatchOrder order = WatchOrder.published(drama, Arrays.asList(1, 2, 3));
            assertEquals(provider, Arrays.asList(1, 2, 3), order.numbers);
            assertEquals(2, order.next(1));
            assertEquals(3, order.next(2));
        }
        for (String provider : Arrays.asList("ivi", "stories", "dramabox", OpenFilms.SOURCE)) {
            VibeSource.Drama drama = new VibeSource.Drama("61835", "slug", "Драма", "", "", "ru", provider);
            assertTrue(WatchOrder.published(drama, Arrays.asList(1, 2, 3)).numbers.isEmpty());
        }
    }

    @Test public void nativeListContainsAllLicensedEpisodes() {
        VibeSource.Drama drama = OpenFilms.TITLES.get(0);
        WatchOrder order = WatchOrder.select(drama, Arrays.asList(new VibeSource.Episode(4, true),
                new VibeSource.Episode(2, true), new VibeSource.Episode(1, true),
                new VibeSource.Episode(3, true)));
        assertEquals(Arrays.asList(1, 2, 3), order.numbers);
        assertEquals("Серия 3 из 3", order.heading(3));
        assertEquals(2, order.next(1));
        assertEquals(0, order.next(3));
    }

    @Test public void sparseOnlineQueuePreservesNumbersAndResumeRules() {
        VibeSource.Drama drama = ReelSource.referenceTitles().get(0);
        WatchOrder order = WatchOrder.published(drama, Arrays.asList(91, 7, 5));
        assertEquals(Arrays.asList(5, 7, 91), order.numbers);
        assertEquals(7, order.next(5));
        assertEquals(91, order.next(7));
        assertEquals(0, order.next(91));
        assertEquals("Серия 91", order.heading(91));
        assertEquals(7, order.resume(6, false, Collections.emptySet()));
        assertEquals(91, order.resume(6, false, Collections.singleton("7")));
        assertEquals(7, order.resume(5, true, Collections.emptySet()));
        assertEquals(5, order.resume(92, false, Collections.emptySet()));
        assertEquals(91, order.resume(91, false, Collections.emptySet()));
    }
}
