package kz.shortdrama.viewer;

import android.net.Uri;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.regex.Pattern;

final class OfficialEpisodes {
    private static final Pattern STORIES_TRACK = Pattern.compile(
            "https://stories\\.show/app/project\\?projectId=([1-9][0-9]{0,19})&trackId=[1-9][0-9]{0,19}");

    private OfficialEpisodes() { }

    static boolean supports(String source) {
        return "ivi".equals(source) || "stories".equals(source);
    }

    static List<VibeSource.Episode> cached(EpisodeListCache.Snapshot snapshot) {
        if (snapshot == null) return Collections.emptyList();
        ArrayList<VibeSource.Episode> rows = new ArrayList<>();
        for (int number : snapshot.numbers) {
            rows.add(new VibeSource.Episode(number, false, snapshot.pages.get(number)));
        }
        return rows;
    }

    static List<Integer> numbers(List<VibeSource.Episode> rows) {
        return new ArrayList<>(index(rows).keySet());
    }

    static LinkedHashMap<Integer, VibeSource.Episode> index(List<VibeSource.Episode> published) {
        LinkedHashMap<Integer, VibeSource.Episode> rows = new LinkedHashMap<>();
        for (VibeSource.Episode row : published) {
            if (row.number > 0 && row.number <= EpisodeIndex.MAX) rows.putIfAbsent(row.number, row);
        }
        return rows;
    }

    static List<VibeSource.Episode> display(List<VibeSource.Episode> published, WatchOrder playback) {
        LinkedHashMap<Integer, VibeSource.Episode> rows = index(published);
        for (int number : playback.numbers) rows.putIfAbsent(number, playback.entries.get(number));
        return new ArrayList<>(rows.values());
    }

    static Uri page(VibeSource.Drama drama, VibeSource.Episode episode) {
        if (drama == null || !supports(drama.source)) return null;
        Uri series = OfficialCatalog.watchUri(drama.source, drama.slug);
        if (series == null || !drama.id.equals(series.getLastPathSegment())) return null;
        if (episode == null || episode.page == null) return series;
        if ("stories".equals(drama.source)) {
            var track = STORIES_TRACK.matcher(episode.page);
            return track.matches() && (drama.code.isEmpty() || drama.code.equals(track.group(1)))
                    ? Uri.parse(episode.page) : series;
        }
        Uri candidate = Uri.parse(episode.page);
        String path = candidate.getPath();
        boolean sameSite = series.getHost().equals(candidate.getHost())
                || ("www.ivi.tv".equals(series.getHost()) && "www.ivi.ru".equals(candidate.getHost()));
        if (!OfficialCatalog.safeHttps(candidate) || !sameSite || path == null
                || !path.matches(Pattern.quote(series.getPath()) + "/[0-9]+")) return series;
        return series.buildUpon().path(path).build();
    }
}
