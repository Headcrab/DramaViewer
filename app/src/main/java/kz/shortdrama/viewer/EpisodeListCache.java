package kz.shortdrama.viewer;

import android.net.Uri;
import android.util.AtomicFile;

import org.json.JSONArray;
import org.json.JSONException;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/** Episode numbers and optional official page IDs. No media URLs, tokens or playback permissions. */
final class EpisodeListCache {
    private static final int KEEP = 128;
    private static final int MAX_BYTES = EpisodeIndex.MAX * 56 + 2;
    private static final Object LOCK = new Object();
    private final File directory;

    EpisodeListCache(File base) { directory = new File(base, "episode-lists-v1"); }

    static final class Snapshot {
        final List<Integer> numbers;
        final Map<Integer, String> pages;
        final boolean fresh;

        Snapshot(Map<Integer, String> pages, boolean fresh) {
            this.numbers = new ArrayList<>(pages.keySet());
            this.pages = pages;
            this.fresh = fresh;
        }
    }

    private AtomicFile target(VibeSource.Drama drama) {
        String key = DramaIdentity.key(drama);
        if ((!PublishedEpisodes.networkSource(drama.source) && !OfficialEpisodes.supports(drama.source))
                || key.length() > 220) return null;
        return new AtomicFile(new File(directory, key + ".json"));
    }

    Snapshot read(VibeSource.Drama drama, long now) {
        synchronized (LOCK) {
            AtomicFile file = target(drama);
            if (file == null) return null;
            try (java.io.InputStream input = file.openRead()) {
                long age = now - file.getBaseFile().lastModified();
                long length = file.getBaseFile().length();
                if (age < 0 || age >= TimeUnit.DAYS.toMillis(7) || length <= 0 || length > MAX_BYTES) {
                    file.delete();
                    return null;
                }
                byte[] data = new byte[(int) length];
                new java.io.DataInputStream(input).readFully(data);
                JSONArray rows = new JSONArray(new String(data, StandardCharsets.UTF_8));
                Map<Integer, String> values = new LinkedHashMap<>();
                Uri series = OfficialEpisodes.page(drama, null);
                for (int i = 0; i < rows.length(); i++) {
                    JSONArray pair = rows.optJSONArray(i);
                    int n = pair == null ? rows.getInt(i) : pair.getInt(0);
                    if (n <= 0 || n > EpisodeIndex.MAX || values.containsKey(n)) return null;
                    String page = null;
                    if (series != null && pair != null) {
                        String id = pair.optString(1);
                        if ("ivi".equals(drama.source) && pair.length() == 2 && id.matches("[0-9]{1,20}")) {
                            page = Uri.withAppendedPath(series, id).toString();
                        } else if ("stories".equals(drama.source) && pair.length() == 3) {
                            String url = "https://stories.show/app/project?projectId=" + id + "&trackId=" + pair.optString(2);
                            Uri track = OfficialEpisodes.page(drama, new VibeSource.Episode(n, false, url));
                            if (track != null && !series.equals(track)) page = track.toString();
                        }
                    }
                    values.put(n, page);
                }
                return values.isEmpty() ? null
                        : new Snapshot(values, age < TimeUnit.MINUTES.toMillis(30));
            } catch (IOException | JSONException ignored) { return null; }
        }
    }

    void write(VibeSource.Drama drama, List<Integer> numbers) {
        save(drama, new JSONArray(numbers));
    }

    void writeOfficial(VibeSource.Drama drama, List<VibeSource.Episode> episodes) {
        JSONArray rows = new JSONArray();
        Uri series = OfficialEpisodes.page(drama, null);
        for (VibeSource.Episode episode : OfficialEpisodes.index(episodes).values()) {
            Uri page = episode.page == null ? null : OfficialEpisodes.page(drama, episode);
            if (page == null || page.equals(series)) {
                rows.put(episode.number);
            } else if ("stories".equals(drama.source)) {
                rows.put(new JSONArray().put(episode.number).put(page.getQueryParameter("projectId"))
                        .put(page.getQueryParameter("trackId")));
            } else if (page.getLastPathSegment().length() <= 20) {
                rows.put(new JSONArray().put(episode.number).put(page.getLastPathSegment()));
            } else {
                rows.put(episode.number);
            }
        }
        save(drama, rows);
    }

    private void save(VibeSource.Drama drama, JSONArray rows) {
        synchronized (LOCK) {
            AtomicFile file = target(drama);
            if (file == null || rows.length() == 0 || rows.length() > EpisodeIndex.MAX) return;
            byte[] bytes = rows.toString().getBytes(StandardCharsets.UTF_8);
            if (bytes.length > MAX_BYTES) return;
            FileOutputStream out = null;
            try {
                out = file.startWrite();
                out.write(bytes);
                file.finishWrite(out);
            } catch (IOException unavailable) {
                if (out != null) file.failWrite(out);
                return;
            }
            File[] saved = directory.listFiles((dir, name) -> name.endsWith(".json"));
            if (saved == null || saved.length <= KEEP) return;
            Arrays.sort(saved, Comparator.comparingLong(File::lastModified));
            for (int i = 0; i < saved.length - KEEP; i++) new AtomicFile(saved[i]).delete();
        }
    }
}
