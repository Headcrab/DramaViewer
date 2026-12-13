package kz.shortdrama.viewer;

import android.net.Uri;

import java.io.IOException;

/** Keep the distinction between indexed, directly playable and downloadable episodes explicit. */
final class EpisodeRoutes {
    private EpisodeRoutes() { }

    static boolean nativePlayer(VibeSource.Drama drama, VibeSource.Episode episode) {
        // No HTML page, “free” flag or matching provider ID is a media grant.
        return drama != null && episode != null && episode.isFree
                && OpenFilms.find(drama, episode.number) != null;
    }

    static Uri media(VibeSource.Drama drama, VibeSource.Episode episode, OfflineStore store) throws IOException {
        if (!nativePlayer(drama, episode)) throw new IOException("Нет проверенного видео для этой серии");
        OpenFilms.Film film = OpenFilms.find(drama, episode.number);
        Uri local = store.localUri(film);
        return local != null ? local : Uri.parse(film.url);
    }
}
