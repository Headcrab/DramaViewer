package kz.shortdrama.viewer;

import android.net.Uri;
import android.content.Context;
import android.content.Intent;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class WatchOrderTest {
    private static VibeSource.Episode row(int n) { return new VibeSource.Episode(n, false); }

    @Test public void publicationIsNotPlayabilityEvenIfAFreeFlagIsPresent() {
        List<VibeSource.Episode> rows = Arrays.asList(row(2), new VibeSource.Episode(1, true, "https://example.org/card"));
        for (String provider : Arrays.asList("vibeshort", "shortmax", "reelshort", "ivi", "stories", "dramawave", "moboreels", "dramabox")) {
            VibeSource.Drama drama = new VibeSource.Drama("61835", "slug", "Драма", "", "", "ru", provider);
            WatchOrder order = WatchOrder.select(drama, rows, Collections.emptyList());
            assertTrue(provider, order.numbers.isEmpty());
            assertEquals(0, order.resume(2, false, Collections.emptySet()));
            assertEquals(0, order.next(1));
        }
    }

    @Test public void nativeListOnlyContainsKnownFilesAndPreservesAllLicensedEpisodes() {
        VibeSource.Drama drama = OpenFilms.TITLES.get(0);
        WatchOrder order = WatchOrder.select(drama, Arrays.asList(new VibeSource.Episode(4, true),
                new VibeSource.Episode(2, true), new VibeSource.Episode(1, true),
                new VibeSource.Episode(3, true)), Collections.emptyList());
        assertEquals(Arrays.asList(1, 2, 3), order.numbers);
        assertEquals("Серия 3 из 3", order.heading(3));
        assertEquals(2, order.next(1));
        assertEquals(0, order.next(3));
    }

    @Test public void sparseResumePreservesNumbersAndDoesNotRepeatClosedOrMissingOnes() {
        VibeSource.Drama drama = ReelSource.loadCatalog().get(0);
        WatchOrder order = WatchOrder.select(drama, ReelSource.episodes(drama),
                Arrays.asList(row(91), row(7), row(0), row(5), row(7), row(1001)));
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

    @Test public void onlyGrantedDocumentOfTheExactEditionCanEnterTheGrid() throws Exception {
        Context context = RuntimeEnvironment.getApplication();
        VibeSource.Drama title = ReelSource.loadCatalog().get(0);
        String key = EpisodeFiles.key(title);
        Uri file = Uri.parse("content://local/real/009");
        context.getSharedPreferences("episode_files_v1", Context.MODE_PRIVATE).edit()
                .putString("title:" + key, EpisodeFiles.describe(title, 91))
                .putString("file:" + key + ":9", file.toString())
                .putString("file:" + key + ":4", "https://example.org/no.mp4").commit();
        EpisodeFiles files = new EpisodeFiles(context);
        assertTrue(files.titles().isEmpty());
        assertTrue(WatchOrder.forTitle(title, files).numbers.isEmpty());
        context.getContentResolver().takePersistableUriPermission(file, Intent.FLAG_GRANT_READ_URI_PERMISSION);
        files.refreshGrants();
        assertEquals(Collections.singletonList(9), WatchOrder.forTitle(title, files).numbers);
        assertEquals(1, files.titles().size());
        VibeSource.Drama otherEdition = new VibeSource.Drama(title.id, title.slug, title.title, "", "", "en", title.source);
        assertTrue(WatchOrder.forTitle(otherEdition, files).numbers.isEmpty());
        context.getContentResolver().releasePersistableUriPermission(file, Intent.FLAG_GRANT_READ_URI_PERMISSION);
        files.refreshGrants();
        assertTrue(WatchOrder.forTitle(title, files).numbers.isEmpty());
        assertTrue(files.titles().isEmpty());
    }
}
