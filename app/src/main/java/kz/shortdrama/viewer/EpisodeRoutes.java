package kz.shortdrama.viewer;

import android.net.Uri;

import java.io.IOException;
import java.util.List;

/** Keep the distinction between indexed, directly playable and downloadable episodes explicit. */
final class EpisodeRoutes {
    private EpisodeRoutes() { }

    static List<VibeSource.Episode> load(VibeSource.Drama drama) throws IOException {
        if (OfficialCatalog.supports(drama.source)) return OfficialCatalog.episodes(drama);
        switch (drama.source) {
            case "vibeshort": return VibeSource.episodes(drama);
            case "reelshort": return ReelSource.episodes(drama);
            case "dramawave":
            case "dramabox": return NartoSource.episodes(drama);
            default: throw new IOException("Неизвестный источник");
        }
    }

    static boolean nativePlayer(VibeSource.Drama drama, VibeSource.Episode episode) {
        return episode != null && episode.isFree && ("vibeshort".equals(drama.source)
                || OpenFilms.find(drama, episode.number) != null);
    }

    static Uri media(VibeSource.Drama drama, VibeSource.Episode episode, OfflineStore store) throws IOException {
        if (!nativePlayer(drama, episode)) throw new IOException("Нет разрешённого видео для этой серии");
        OpenFilms.Film film = OpenFilms.find(drama, episode.number);
        if (film != null) {
            Uri local = store.localUri(film);
            return local != null ? local : Uri.parse(film.url);
        }
        // Recheck the provider's current flag at playback time, even if the list was cached.
        return Uri.parse(VibeSource.stream(drama, episode.number));
    }
}
