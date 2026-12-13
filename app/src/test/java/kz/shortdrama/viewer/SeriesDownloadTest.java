package kz.shortdrama.viewer;

import android.app.job.JobInfo;
import android.app.job.JobScheduler;
import android.content.Context;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class SeriesDownloadTest {
    private final VibeSource.Drama title = OpenFilms.TITLES.get(0);
    private final OpenFilms.Film first = OpenFilms.ALL.get(0);
    private final OpenFilms.Film second = OpenFilms.ALL.get(1);
    private final OpenFilms.Film third = OpenFilms.ALL.get(2);
    private final List<Integer> numbers = Arrays.asList(1, 2, 3);
    private JobScheduler scheduler;
    private OfflineStore store;

    @Before public void setup() throws Exception {
        Context context = RuntimeEnvironment.getApplication();
        scheduler = context.getSystemService(JobScheduler.class);
        store = new OfflineStore(context);
        clear();
        store.setWifiOnly(true);
    }

    @After public void clear() throws Exception {
        for (OpenFilms.Film film : OpenFilms.ALL) store.remove(film);
    }

    private SeriesDownload plan() { return SeriesDownload.inspect(title, numbers, store); }

    @Test public void requiresEveryNumberOfALicensedMultiEpisodeTitle() {
        assertNotNull(plan());
        assertNull(SeriesDownload.inspect(title, Arrays.asList(1, 2), store));
        assertNull(SeriesDownload.inspect(title, Arrays.asList(1, 1, 3), store));
        assertNull(SeriesDownload.inspect(title, Arrays.asList(1, 2, 3, 4), store));
        assertNull(SeriesDownload.inspect(OpenFilms.TITLES.get(1), Arrays.asList(1), store));
        assertNull(SeriesDownload.inspect(ReelSource.referenceTitles().get(0), numbers, store));
        VibeSource.Drama other = new VibeSource.Drama(title.id, title.slug, title.title, "", "", "ru", "ivi");
        assertNull(SeriesDownload.inspect(other, numbers, store));
    }

    @Test public void plansAllEpisodesAndDeduplicatesRepeatedConfirmation() throws Exception {
        SeriesDownload request = plan();
        assertEquals(300_024_337L, request.total);
        assertEquals(request.total, request.bytes);
        assertEquals(3, request.pending.size());
        assertEquals(0, scheduler.getAllPendingJobs().size());
        assertEquals(3, request.enqueue(store));
        String ticket = store.ticket(first);
        assertEquals(0, request.enqueue(store));
        assertEquals(ticket, store.ticket(first));
        assertEquals(3, scheduler.getAllPendingJobs().size());
        assertEquals(3, plan().queued);
        assertEquals(0, plan().ready);
        assertEquals(0L, plan().bytes);
        for (JobInfo job : scheduler.getAllPendingJobs()) {
            assertTrue(job.isPersisted());
            assertEquals(JobInfo.NETWORK_TYPE_UNMETERED, job.getNetworkType());
        }
    }

    @Test public void skipsSavedAndScheduledAndResumesOnlyFailedBytes() throws Exception {
        store.start(first);
        String a = store.ticket(first);
        // A sparse test fixture for the store's already-verified published state. No actual download.
        try (RandomAccessFile f = new RandomAccessFile(store.partial(first, a), "rw")) { f.setLength(first.bytes); }
        store.publish(first, a);
        scheduler.cancel(first.jobId);
        store.start(second);
        String b = store.ticket(second);
        store.start(third);
        String c = store.ticket(third);
        Files.write(store.partial(third, c).toPath(), new byte[1024]);
        scheduler.cancel(third.jobId);
        store.fail(third, c, "Тест");
        store.setWifiOnly(false);
        SeriesDownload plan = plan();
        assertEquals(1, plan.ready);
        assertEquals(1, plan.queued);
        assertEquals(1, plan.pending.size());
        assertEquals(third.bytes - 1024, plan.bytes);
        assertFalse(plan.unmetered);
        assertThrows(IOException.class, () -> plan.enqueue(store, third.bytes + 16L * 1024 * 1024));
        assertNull(scheduler.getPendingJob(third.jobId));
        assertEquals(1, plan.enqueue(store));
        assertNull(scheduler.getPendingJob(first.jobId));
        assertEquals(b, store.ticket(second));
        assertEquals(c, store.ticket(third));
        assertEquals(JobInfo.NETWORK_TYPE_UNMETERED, scheduler.getPendingJob(second.jobId).getNetworkType());
        assertEquals(JobInfo.NETWORK_TYPE_ANY, scheduler.getPendingJob(third.jobId).getNetworkType());
        assertTrue(store.ready(first));
    }

    @Test public void noPartialQueueOnInsufficientSpaceOrChangedConsent() throws Exception {
        SeriesDownload request = plan();
        assertThrows(IOException.class, () -> request.enqueue(store, request.total + 16L * 1024 * 1024 - 1));
        assertEquals(0, scheduler.getAllPendingJobs().size());
        store.setWifiOnly(false);
        assertThrows(IOException.class, () -> request.enqueue(store));
        assertEquals(0, scheduler.getAllPendingJobs().size());
        store.start(first);
        SeriesDownload two = plan();
        store.remove(first);
        assertThrows(IOException.class, () -> two.enqueue(store));
        assertEquals(0, scheduler.getAllPendingJobs().size());
    }
}
