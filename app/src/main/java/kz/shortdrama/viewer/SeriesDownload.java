package kz.shortdrama.viewer;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** A title-wide snapshot, never the visible episode page. No provider-supplied URLs or jobs. */
final class SeriesDownload {
    final List<OpenFilms.Film> films;
    final List<OpenFilms.Film> pending;
    final int ready;
    final int queued;
    final long bytes;
    final long total;
    final boolean unmetered;

    private SeriesDownload(List<OpenFilms.Film> films, OfflineStore store) {
        this.films = films;
        List<OpenFilms.Film> waiting = new ArrayList<>();
        int saved = 0, active = 0;
        long remaining = 0, full = 0;
        for (OpenFilms.Film film : films) {
            full += film.bytes;
            if (store.ready(film)) saved++;
            else if (store.active(film)) active++;
            else {
                waiting.add(film);
                remaining += film.bytes - store.bytes(film);
            }
        }
        ready = saved;
        queued = active;
        bytes = remaining;
        total = full;
        pending = Collections.unmodifiableList(waiting);
        unmetered = store.wifiOnly();
    }

    static SeriesDownload inspect(VibeSource.Drama title, List<Integer> allNumbers, OfflineStore store) {
        if (title == null || !OpenFilms.SOURCE.equals(title.source) || allNumbers.size() < 2) return null;
        List<OpenFilms.Film> expected = new ArrayList<>();
        for (OpenFilms.Film film : OpenFilms.ALL) {
            if (OpenFilms.find(title, film.number) == film) expected.add(film);
        }
        if (expected.size() != allNumbers.size()) return null;
        for (int i = 0; i < expected.size(); i++) {
            if (expected.get(i).number != i + 1 || !Integer.valueOf(i + 1).equals(allNumbers.get(i))) return null;
        }
        return new SeriesDownload(Collections.unmodifiableList(expected), store);
    }

    SeriesDownload refresh(OfflineStore store) { return new SeriesDownload(films, store); }

    String summary() {
        return "Серий: " + films.size() + " · " + DownloadPanel.size(total)
                + "\nСкачано: " + ready + " · В очереди: " + queued
                + (pending.isEmpty() ? "" : "\nОсталось добавить: " + pending.size() + " · " + DownloadPanel.size(bytes));
    }

    String confirmation() {
        return summary() + "\n\n" + (unmetered ? "Только безлимитная сеть, обычно Wi-Fi."
                : "Разрешена загрузка по мобильной сети. Возможен расход трафика.")
                + "\nСкачанные серии и текущие загрузки не повторяются.";
    }

    int enqueue(OfflineStore store) throws IOException {
        return enqueue(store, store.availableBytes());
    }

    int enqueue(OfflineStore store, long available) throws IOException {
        synchronized (OfflineStore.class) {
            SeriesDownload now = refresh(store);
            if (now.pending.isEmpty()) return 0;
            if (now.unmetered != unmetered || !pending.containsAll(now.pending) || now.bytes > bytes) {
                throw new IOException("Условия загрузки изменились. Подтвердите новый объём.");
            }
            // Also reserve the outstanding bytes of jobs already in the queue, across all titles.
            long required = now.bytes;
            for (OpenFilms.Film film : OpenFilms.ALL) {
                if (store.active(film)) required += film.bytes - store.bytes(film);
            }
            if (!FilmTransfer.enoughSpace(available, required, 0)) {
                throw new IOException("Не хватает места на все серии с учётом очереди. Освободите память и повторите.");
            }
            int accepted = 0;
            for (OpenFilms.Film film : now.pending) {
                try {
                    store.start(film);
                    accepted++;
                } catch (IOException error) {
                    throw new IOException("В очередь добавлено: " + accepted + " из " + now.pending.size()
                            + ". " + error.getMessage(), error);
                }
            }
            return accepted;
        }
    }
}
