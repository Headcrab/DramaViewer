package kz.shortdrama.viewer;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/** The sole ordering used by the grid, resume, manual marks, swipes and auto-next.
 * Numbers are identifiers, not positions. Catalog declarations never grant playback. */
final class WatchOrder {
    final Map<Integer, VibeSource.Episode> entries;
    final List<Integer> numbers;

    private WatchOrder(TreeMap<Integer, VibeSource.Episode> entries) {
        this.entries = Collections.unmodifiableMap(entries);
        numbers = Collections.unmodifiableList(new ArrayList<>(entries.keySet()));
    }

    static WatchOrder forTitle(VibeSource.Drama drama, EpisodeFiles files) {
        return select(drama, OpenFilms.episodes(drama), files.index(drama));
    }

    static WatchOrder select(VibeSource.Drama drama, List<VibeSource.Episode> candidates,
                             List<VibeSource.Episode> local) {
        TreeMap<Integer, VibeSource.Episode> playable = new TreeMap<>();
        for (VibeSource.Episode row : candidates) {
            if (EpisodeRoutes.nativePlayer(drama, row)) playable.put(row.number, row);
        }
        for (VibeSource.Episode row : local) {
            if (row.number > 0 && row.number <= EpisodeIndex.MAX) playable.put(row.number, row);
        }
        return new WatchOrder(playable);
    }

    int resume(int previous, boolean finished, Set<String> watched) {
        if (numbers.isEmpty()) return 0;
        if (!finished && entries.containsKey(previous)) return previous;
        // A stale position can point to an episode no longer provided, or to a removed file.
        for (int number : numbers) {
            if (number > previous && !watched.contains(Integer.toString(number))) return number;
        }
        for (int number : numbers) if (!watched.contains(Integer.toString(number))) return number;
        return numbers.get(0);
    }

    int next(int number) {
        int index = numbers.indexOf(number);
        return index >= 0 && index + 1 < numbers.size() ? numbers.get(index + 1) : 0;
    }

    String heading(int number) {
        // “91 of 2” is misleading for a pair of user-linked episodes numbered 5 and 91.
        boolean contiguous = !numbers.isEmpty() && numbers.get(numbers.size() - 1) == numbers.size();
        return "Серия " + number + (contiguous ? " из " + numbers.size() : "");
    }
}
