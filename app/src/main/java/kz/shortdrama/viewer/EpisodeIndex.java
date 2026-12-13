package kz.shortdrama.viewer;

import java.util.ArrayList;
import java.util.List;
import java.util.TreeMap;

/**
 * Episode numbers are independent from access rights. A declared total can fill gaps,
 * but it never grants playback or manufactures a deep link.
 */
final class EpisodeIndex {
    static final int MAX = 1000;
    private int total;
    private final TreeMap<Integer, VibeSource.Episode> rows = new TreeMap<>();

    void declared(int value) {
        if (value > 0 && value <= MAX) total = Math.max(total, value);
    }

    int size() { return rows.size(); }
    int total() { return total; }
    boolean contains(int number) { return rows.containsKey(number); }

    void add(int number, boolean free, String page) {
        if (number < 1 || number > MAX) return;
        VibeSource.Episode old = rows.get(number);
        if (old != null) {
            free = free && old.isFree;
            if (old.page != null) page = old.page;
        }
        rows.put(number, new VibeSource.Episode(number, free, page));
    }

    List<VibeSource.Episode> build() {
        for (int number = 1; number <= total; number++) {
            rows.putIfAbsent(number, new VibeSource.Episode(number, false));
        }
        return new ArrayList<>(rows.values());
    }
}
