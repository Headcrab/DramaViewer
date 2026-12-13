package kz.shortdrama.viewer;

import android.util.AtomicFile;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.DataInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.TimeUnit;

final class CatalogCache {
    private static final long MAX_BYTES = 5L * 1024 * 1024;
    private static final long FRESH_AGE_MS = TimeUnit.MINUTES.toMillis(30);
    private static final long MAX_AGE_MS = TimeUnit.DAYS.toMillis(7);
    private static final Object FILE_LOCK = new Object();

    private final File directory;
    private final long maxBytes;

    CatalogCache(File cacheDir) {
        this(new File(cacheDir, "catalog-v1"), MAX_BYTES);
    }

    CatalogCache(File directory, long maxBytes) {
        this.directory = directory;
        this.maxBytes = maxBytes;
    }

    static final class Snapshot {
        final List<VibeSource.Drama> dramas;
        final long savedAt;

        Snapshot(List<VibeSource.Drama> dramas, long savedAt) {
            this.dramas = dramas;
            this.savedAt = savedAt;
        }

        boolean isFresh(long now) {
            if (savedAt <= 0 || now < savedAt || now - savedAt >= FRESH_AGE_MS) return false;
            // Keep the older official MoboReels shelf offline, refresh it on first connection.
            return dramas.isEmpty() || !"moboreels".equals(dramas.get(0).source) || NartoSource.matches(dramas.get(0));
        }
        boolean isUsable(long now) { return usable(savedAt, now); }
    }

    Snapshot read(String source, long now) {
        synchronized (FILE_LOCK) {
            long checkedAt = Math.max(now, System.currentTimeMillis());
            trim(checkedAt, null);
            AtomicFile file = file(source);
            try (DataInputStream input = new DataInputStream(file.openRead())) {
                File base = file.getBaseFile();
                long length = base.length();
                long savedAt = base.lastModified();
                if (!usable(savedAt, checkedAt) || length > maxBytes) {
                    file.delete();
                    return null;
                }
                byte[] bytes = new byte[(int) length];
                input.readFully(bytes);
                JSONArray entries = new JSONArray(new String(bytes, StandardCharsets.UTF_8));
                List<VibeSource.Drama> dramas = new ArrayList<>(entries.length());
                for (int i = 0; i < entries.length(); i++) {
                    JSONObject item = entries.getJSONObject(i);
                    dramas.add(new VibeSource.Drama(item.getString("id"), item.getString("slug"),
                            item.getString("title"), item.getString("coverUrl"), item.getString("description"),
                            item.getString("language"), item.getString("source"), item.getString("code")));
                }
                return new Snapshot(dramas, savedAt);
            } catch (IOException | JSONException unavailable) {
                // A deleted or corrupt cache entry behaves like a miss.
                file.delete();
                return null;
            }
        }
    }

    void write(String source, Snapshot snapshot) {
        try {
            JSONArray entries = new JSONArray();
            for (VibeSource.Drama drama : snapshot.dramas) {
                entries.put(new JSONObject().put("id", drama.id).put("slug", drama.slug)
                        .put("title", drama.title).put("coverUrl", drama.coverUrl)
                        .put("description", drama.description).put("language", drama.language)
                        .put("source", drama.source).put("code", drama.code));
            }
            byte[] bytes = entries.toString().getBytes(StandardCharsets.UTF_8);
            if (bytes.length > maxBytes) return;
            synchronized (FILE_LOCK) {
                recoverInterruptedWrites();
                AtomicFile file = file(source);
                File base = file.getBaseFile();
                if (base.lastModified() > snapshot.savedAt) return;
                FileOutputStream output = file.startWrite();
                try {
                    output.write(bytes);
                    file.finishWrite(output);
                    if (!new File(directory, base.getName() + ".new").exists()) {
                        base.setLastModified(snapshot.savedAt);
                    }
                    trim(System.currentTimeMillis(), base);
                } catch (IOException error) {
                    file.failWrite(output);
                }
            }
        } catch (IOException | JSONException unavailable) {
            // A full or removed cache directory must not interrupt catalog loading.
        }
    }

    private void trim(long now, File keep) {
        recoverInterruptedWrites();
        File[] entries = directory.listFiles((dir, name) -> name.endsWith(".json"));
        if (entries == null) return;
        Arrays.sort(entries, Comparator.comparingLong(File::lastModified));
        long bytes = 0;
        for (File entry : entries) {
            if (!usable(entry.lastModified(), now)) new AtomicFile(entry).delete();
            bytes += entry.length();
        }
        for (File entry : entries) {
            if (bytes <= maxBytes) break;
            if (entry.equals(keep)) continue;
            long length = entry.length();
            new AtomicFile(entry).delete();
            bytes -= length - entry.length();
        }
        if (bytes > maxBytes && keep != null) new AtomicFile(keep).delete();
    }

    private void recoverInterruptedWrites() {
        File[] interrupted = directory.listFiles((dir, name) -> name.endsWith(".json.new")
                || name.endsWith(".json.bak"));
        if (interrupted == null) return;
        for (File pending : interrupted) {
            String name = pending.getName();
            File base = new File(directory, name.substring(0, name.length() - 4));
            AtomicFile file = new AtomicFile(base);
            // AtomicFile restores an old .bak and drops a .new if the base already exists.
            try { file.openRead().close(); }
            catch (IOException ignored) { }
            if (pending.exists()) pending.delete();
        }
    }

    private AtomicFile file(String source) {
        return new AtomicFile(new File(directory, source + ".json"));
    }

    private static boolean usable(long savedAt, long now) {
        return savedAt > 0 && now >= savedAt && now - savedAt < MAX_AGE_MS;
    }
}
