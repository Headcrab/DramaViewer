package kz.shortdrama.viewer;

import android.app.job.JobParameters;
import android.app.job.JobService;
import android.os.Handler;
import android.os.Looper;

import java.io.File;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * Android owns network constraints, reboot persistence and exponential backoff.
 * One process-wide writer prevents an interrupted job and its retry appending concurrently.
 */
public final class FilmJobService extends JobService {
    private static final ExecutorService WRITER = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Map<Integer, Running> tasks = new HashMap<>();

    private static final class Running {
        final String ticket;
        Future<?> future;
        Running(String ticket) { this.ticket = ticket; }
    }

    @Override public boolean onStartJob(JobParameters params) {
        OpenFilms.Film film = OpenFilms.job(params.getJobId());
        String ticket = params.getExtras().getString(OfflineStore.TOKEN);
        OfflineStore store = new OfflineStore(this);
        if (film == null || !store.current(film, ticket) || !store.active(film)) return false;
        Running run = new Running(ticket);
        Running old = tasks.put(film.jobId, run);
        if (old != null) old.future.cancel(true);
        run.future = WRITER.submit(() -> {
            boolean retry = transfer(store, film, ticket);
            main.post(() -> {
                if (tasks.remove(film.jobId, run)) jobFinished(params, retry);
            });
        });
        return true;
    }

    private boolean transfer(OfflineStore store, OpenFilms.Film film, String ticket) {
        File part = store.partial(film, ticket);
        try {
            if (!store.current(film, ticket)) return false;
            FilmTransfer.fetch(film, part);
            store.publish(film, ticket);
        } catch (FilmTransfer.InvalidMedia invalid) {
            store.fail(film, ticket, invalid.getMessage());
        } catch (IOException transientFailure) {
            if (Thread.currentThread().isInterrupted() || store.canRetry(film, ticket)) return true;
            store.fail(film, ticket, "Загрузка прервана. Проверьте подключение и свободное место.");
        } catch (RuntimeException unexpected) {
            store.fail(film, ticket, "Не удалось сохранить видео");
        } finally {
            if (!store.current(film, ticket) && part.exists()) {
                try { java.nio.file.Files.deleteIfExists(part.toPath()); }
                catch (IOException ignored) { /* A cancelled temporary file is never playable. */ }
            }
        }
        return false;
    }

    @Override public boolean onStopJob(JobParameters params) {
        // JobParameters is parcelled separately for start/stop. Compare job ID and ticket,
        // not object identity, so losing Wi-Fi actually interrupts the active transfer.
        String ticket = params.getExtras().getString(OfflineStore.TOKEN);
        Running run = tasks.get(params.getJobId());
        if (run != null && run.ticket.equals(ticket)) {
            tasks.remove(params.getJobId());
            run.future.cancel(true);
        }
        OpenFilms.Film film = OpenFilms.job(params.getJobId());
        OfflineStore store = new OfflineStore(this);
        return film != null && store.current(film, ticket) && store.active(film);
    }

    @Override public void onDestroy() {
        for (Running run : tasks.values()) run.future.cancel(true);
        tasks.clear();
        super.onDestroy();
    }
}
