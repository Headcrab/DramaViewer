package kz.shortdrama.viewer;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

final class WatchOrder {
    final Map<Integer, VibeSource.Episode> entries;
    final List<Integer> numbers;

    private WatchOrder(TreeMap<Integer, VibeSource.Episode> entries) {
        this.entries = Collections.unmodifiableMap(entries);
        numbers = Collections.unmodifiableList(new ArrayList<>(entries.keySet()));
    }

    static WatchOrder forTitle(VibeSource.Drama drama) {
        if (PublishedEpisodes.supports(drama.source)) {
            return published(drama, PublishedEpisodes.bundled(drama));
        }
        return select(drama, OpenFilms.episodes(drama));
    }

    static WatchOrder select(VibeSource.Drama drama, List<VibeSource.Episode> candidates) {
        TreeMap<Integer, VibeSource.Episode> playable = new TreeMap<>();
        for (VibeSource.Episode row : candidates) {
            if (EpisodeRoutes.nativePlayer(drama, row)) playable.put(row.number, row);
        }
        return new WatchOrder(playable);
    }

    static WatchOrder published(VibeSource.Drama drama, List<Integer> published) {
        TreeMap<Integer, VibeSource.Episode> online = new TreeMap<>();
        if (PublishedEpisodes.supports(drama.source)) {
            for (int number : published) {
                if (number > 0 && number <= EpisodeIndex.MAX) {
                    online.put(number, new VibeSource.Episode(number, false));
                }
            }
        }
        return new WatchOrder(online);
    }

    int resume(int previous, boolean finished, Set<String> watched) {
        if (numbers.isEmpty()) return 0;
        if (!finished && entries.containsKey(previous)) return previous;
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
        boolean contiguous = !numbers.isEmpty() && numbers.get(numbers.size() - 1) == numbers.size();
        return "Серия " + number + (contiguous ? " из " + numbers.size() : "");
    }
}
