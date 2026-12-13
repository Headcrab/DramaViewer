package kz.shortdrama.viewer;

import android.app.job.JobInfo;
import android.app.job.JobScheduler;
import android.content.Context;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;

import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class OfflineStoreTest {
    private Context context;
    private JobScheduler scheduler;
    private OfflineStore store;
    private final OpenFilms.Film film = OpenFilms.ALL.get(0);

    @Before public void setup() throws Exception {
        context = RuntimeEnvironment.getApplication();
        scheduler = context.getSystemService(JobScheduler.class);
        store = new OfflineStore(context);
        store.remove(film);
    }

    @Test public void queueSurvivesReopenAndCancelInvalidatesLateCompletion() throws Exception {
        store.start(film);
        String ticket = store.ticket(film);
        store.start(film);
        assertEquals(ticket, store.ticket(film));
        JobInfo job = scheduler.getPendingJob(film.jobId);
        assertTrue(job.isPersisted());
        assertEquals(JobInfo.NETWORK_TYPE_UNMETERED, job.getNetworkType());
        File part = store.partial(film, ticket);
        Files.write(part.toPath(), "incomplete".getBytes());
        OfflineStore reopened = new OfflineStore(context);
        reopened.recover();
        assertTrue(reopened.active(film));
        assertEquals(10, reopened.bytes(film));
        assertNull(reopened.localUri(film));
        assertThrows(IOException.class, () -> reopened.publish(film, ticket));
        reopened.remove(film);
        assertFalse(part.exists());
        assertNull(scheduler.getPendingJob(film.jobId));
        store.publish(film, ticket);
        assertNull(store.localUri(film));
        store.start(film);
        assertNotEquals(ticket, store.ticket(film));
        store.fail(film, ticket, "stale");
        assertTrue(store.active(film));
        store.remove(film);
    }

    @Test public void orphanedQueueIsRecoverableAndRetryBudgetIsBounded() throws Exception {
        store.setWifiOnly(false);
        store.start(film);
        assertEquals(JobInfo.NETWORK_TYPE_ANY, scheduler.getPendingJob(film.jobId).getNetworkType());
        String ticket = store.ticket(film);
        for (int i = 0; i < 4; i++) assertTrue(store.canRetry(film, ticket));
        assertFalse(store.canRetry(film, ticket));
        scheduler.cancel(film.jobId);
        store.recover();
        assertFalse(store.active(film));
        assertFalse(store.error(film).isEmpty());
        store.start(film);
        assertTrue(store.active(film));
        assertTrue(store.canRetry(film, ticket));
        store.remove(film);
    }
}
