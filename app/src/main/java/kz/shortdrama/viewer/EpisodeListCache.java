package kz.shortdrama.viewer;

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
import java.util.LinkedHashSet;
import java.util.List;
import java.util.concurrent.TimeUnit;

/** Number-only offline index. Never caches links, tokens or a decision to play a video. */
final class EpisodeListCache {
    private static final int KEEP = 128;
    private static final int MAX_BYTES = EpisodeIndex.MAX * 5 + 2;
    private static final Object LOCK = new Object();
    private final File directory;

    EpisodeListCache(File base) { directory = new File(base, "episode-lists-v1"); }

    static final class Snapshot {
        final List<Integer> numbers;
        final boolean fresh;

        Snapshot(List<Integer> numbers, boolean fresh) {
            this.numbers = numbers;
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
                LinkedHashSet<Integer> values = new LinkedHashSet<>();
                for (int i = 0; i < rows.length(); i++) {
                    int n = rows.getInt(i);
                    if (n <= 0 || n > EpisodeIndex.MAX || !values.add(n)) return null;
                }
                return values.isEmpty() ? null
                        : new Snapshot(new ArrayList<>(values), age < TimeUnit.MINUTES.toMillis(30));
            } catch (IOException | JSONException ignored) { return null; }
        }
    }

    void write(VibeSource.Drama drama, List<Integer> numbers) {
        synchronized (LOCK) {
            AtomicFile file = target(drama);
            if (file == null || numbers.isEmpty() || numbers.size() > EpisodeIndex.MAX) return;
            byte[] bytes = new JSONArray(numbers).toString().getBytes(StandardCharsets.UTF_8);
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
