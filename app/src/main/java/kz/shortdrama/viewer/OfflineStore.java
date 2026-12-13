package kz.shortdrama.viewer;

import android.app.job.JobInfo;
import android.app.job.JobScheduler;
import android.content.ComponentName;
import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.PersistableBundle;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.UUID;

/** Persistent download state. No paths, hashes or URLs from intents or provider pages. */
final class OfflineStore {
    static final String TOKEN = "ticket";
    private static final String PREFS = "open_films_v1";
    private final Context context;
    private final File directory;
    private final SharedPreferences prefs;
    private final JobScheduler scheduler;

    OfflineStore(Context context) {
        this.context = context.getApplicationContext();
        directory = new File(this.context.getNoBackupFilesDir(), "films");
        prefs = this.context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        scheduler = this.context.getSystemService(JobScheduler.class);
    }

    long availableBytes() {
        return FilmTransfer.availableBytes(directory.isDirectory() ? directory : context.getNoBackupFilesDir());
    }

    boolean wifiOnly() { return prefs.getBoolean("unmetered", true); }

    void setWifiOnly(boolean enabled) {
        synchronized (OfflineStore.class) {
            prefs.edit().putBoolean("unmetered", enabled).apply();
        }
    }

    File destination(OpenFilms.Film film) {
        return new File(directory, film.jobId + "-" + film.sha256.substring(0, 12) + ".mp4");
    }

    File partial(OpenFilms.Film film, String ticket) {
        if (ticket == null || !ticket.matches("[a-f0-9-]{36}")) throw new IllegalArgumentException();
        return new File(directory, film.jobId + "-" + ticket + ".part");
    }

    boolean ready(OpenFilms.Film film) {
        return film != null && destination(film).length() == film.bytes;
    }

    Uri localUri(OpenFilms.Film film) {
        return ready(film) ? Uri.fromFile(destination(film)) : null;
    }

    String ticket(OpenFilms.Film film) { return prefs.getString("ticket:" + film.jobId, null); }
    String error(OpenFilms.Film film) { return prefs.getString("error:" + film.jobId, ""); }

    long bytes(OpenFilms.Film film) {
        if (ready(film)) return film.bytes;
        String ticket = ticket(film);
        return ticket == null ? 0 : Math.min(partial(film, ticket).length(), film.bytes);
    }

    boolean active(OpenFilms.Film film) {
        return !ready(film) && ticket(film) != null && error(film).isEmpty();
    }

    boolean current(OpenFilms.Film film, String ticket) {
        return ticket != null && ticket.equals(ticket(film));
    }

    void start(OpenFilms.Film film) throws IOException {
        synchronized (OfflineStore.class) {
            if (film == null || OpenFilms.job(film.jobId) != film) throw new IOException("Нет разрешения на загрузку");
            if (ready(film)) return;
            if (scheduler == null) throw new IOException("Планировщик Android недоступен");
            String existing = ticket(film);
            if (existing != null && active(film) && scheduler.getPendingJob(film.jobId) != null) return;
            if (!directory.isDirectory() && !directory.mkdirs()) throw new IOException("Нет доступа к хранилищу");
            String ticket = existing != null ? existing : UUID.randomUUID().toString();
            if (!FilmTransfer.enoughSpace(FilmTransfer.availableBytes(directory), film.bytes, partial(film, ticket).length())) {
                throw new IOException("Освободите место на устройстве");
            }
            PersistableBundle extras = new PersistableBundle();
            extras.putString(TOKEN, ticket);
            JobInfo job = new JobInfo.Builder(film.jobId, new ComponentName(context, FilmJobService.class))
                    .setPersisted(true)
                    .setRequiresStorageNotLow(true)
                    .setRequiredNetworkType(wifiOnly() ? JobInfo.NETWORK_TYPE_UNMETERED : JobInfo.NETWORK_TYPE_ANY)
                    .setBackoffCriteria(30_000, JobInfo.BACKOFF_POLICY_EXPONENTIAL)
                    .setExtras(extras)
                    .build();
            if (!prefs.edit().putString("ticket:" + film.jobId, ticket).remove("error:" + film.jobId)
                    .remove("retry:" + film.jobId).commit()) throw new IOException("Не удалось сохранить очередь");
            try {
                if (scheduler.schedule(job) == JobScheduler.RESULT_SUCCESS) return;
            } catch (RuntimeException unavailable) { /* Report to the caller and expose retry. */ }
            fail(film, ticket, "Не удалось запланировать загрузку");
            throw new IOException(error(film));
        }
    }

    void recover() {
        synchronized (OfflineStore.class) {
            for (OpenFilms.Film film : OpenFilms.ALL) {
                if (active(film) && (scheduler == null || scheduler.getPendingJob(film.jobId) == null)) {
                    fail(film, ticket(film), "Загрузка прервана. Можно продолжить.");
                }
            }
        }
    }

    boolean canRetry(OpenFilms.Film film, String ticket) {
        synchronized (OfflineStore.class) {
            if (!current(film, ticket)) return false;
            String key = "retry:" + film.jobId;
            int attempts = prefs.getInt(key, 0);
            if (attempts >= 4) return false;
            prefs.edit().putInt(key, attempts + 1).apply();
            return true;
        }
    }

    void fail(OpenFilms.Film film, String ticket, String reason) {
        synchronized (OfflineStore.class) {
            if (current(film, ticket)) prefs.edit().putString("error:" + film.jobId, reason).apply();
        }
    }

    /** Called only by the transfer worker, after the final SHA-256 comparison. */
    void publish(OpenFilms.Film film, String ticket) throws IOException {
        synchronized (OfflineStore.class) {
            if (!current(film, ticket) || Thread.currentThread().isInterrupted()) return;
            File file = partial(film, ticket);
            if (file.length() != film.bytes) throw new IOException("Неполный файл");
            Files.move(file.toPath(), destination(film).toPath(),
                    StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            forget(film);
        }
    }

    void remove(OpenFilms.Film film) throws IOException {
        synchronized (OfflineStore.class) {
            String ticket = ticket(film);
            forget(film); // invalidate first: a late completion can never republish a cancelled request
            if (scheduler != null) scheduler.cancel(film.jobId);
            if (ticket != null) Files.deleteIfExists(partial(film, ticket).toPath());
            Files.deleteIfExists(destination(film).toPath());
        }
    }

    private void forget(OpenFilms.Film film) {
        prefs.edit().remove("ticket:" + film.jobId).remove("error:" + film.jobId)
                .remove("retry:" + film.jobId).apply();
    }
}
