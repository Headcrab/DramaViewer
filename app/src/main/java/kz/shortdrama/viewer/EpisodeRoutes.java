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
        if (!nativePlayer(drama, episode)) throw new IOException("Серия открывается у источника");
        OpenFilms.Film film = OpenFilms.find(drama, episode.number);
        if (film != null) {
            Uri local = store.localUri(film);
            return local != null ? local : Uri.parse(film.url);
        }
        // Recheck the provider's current flag at playback time, even if the list was cached.
        return Uri.parse(VibeSource.stream(drama, episode.number));
    }

    static Uri series(VibeSource.Drama drama) {
        if (drama == null || drama.id == null) return null;
        Uri official = OfficialCatalog.watchUri(drama.source, drama.slug);
        if (official != null) return official;
        switch (drama.source) {
            case "vibeshort":
                return drama.id.matches("[0-9]+") ? Uri.parse("https://www.vibeshort.live/ru/drama/" + drama.id) : null;
            case "moboreels":
                return drama.id.matches("[0-9]+") ? Uri.parse("https://www.moboreels.com/drama/" + drama.id) : null;
            case "dramawave":
                if (!drama.id.matches("[A-Za-z0-9_-]{1,100}")) return null;
                return Uri.parse("https://m.mydramawave.com/share/episode/" + drama.id + "?from=share&language=ru");
            case "dramabox": return Uri.parse("https://www.dramabox.com/");
            case "reelshort":
                if (drama.slug == null) return null;
                String page = drama.slug.startsWith("/ru/") ? "https://www.reelshort.com" + drama.slug : drama.slug;
                Uri uri = Uri.parse(page);
                if (!OfficialCatalog.safeHttps(uri) || !"www.reelshort.com".equals(uri.getHost())
                        || uri.getPath() == null || !uri.getPath().matches("/ru/(movie|episodes)/[^/]+")
                        || !drama.id.matches("[0-9a-fA-F]{24}") || !uri.getPath().contains(drama.id)) return null;
                return uri.buildUpon().clearQuery().fragment(null).build();
            default: return null;
        }
    }

    static Uri target(VibeSource.Drama drama, VibeSource.Episode episode) {
        Uri series = series(drama);
        if (series == null || episode == null || episode.page == null) return series;
        Uri uri = Uri.parse(episode.page);
        if (!OfficialCatalog.safeHttps(uri) || !series.getHost().equals(uri.getHost()) || uri.getPath() == null) return series;
        return uri.buildUpon().clearQuery().fragment(null).build();
    }
}
