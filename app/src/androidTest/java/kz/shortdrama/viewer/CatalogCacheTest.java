package kz.shortdrama.viewer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Collections;
import java.util.concurrent.TimeUnit;

@RunWith(AndroidJUnit4.class)
public class CatalogCacheTest {
    private File directory;

    @Before public void createDirectory() throws IOException {
        File cacheDir = InstrumentationRegistry.getInstrumentation().getTargetContext().getCacheDir();
        directory = Files.createTempDirectory(cacheDir.toPath(), "catalog-test").toFile();
    }

    @After public void removeDirectory() {
        if (directory == null) return;
        File[] files = directory.listFiles();
        if (files != null) {
            for (File file : files) file.delete();
        }
        directory.delete();
    }

    @Test public void retainsFullSnapshotAcrossInstancesUntilItExpires() {
        long now = System.currentTimeMillis();
        VibeSource.Drama original = new VibeSource.Drama("123", "/title/123", "Морской ветер",
                "https://example.org/cover.png", "Описание сериала", "ru", "vibeshort", "456");
        new CatalogCache(directory, 1024).write("vibeshort",
                new CatalogCache.Snapshot(Collections.singletonList(original), now));

        CatalogCache reopened = new CatalogCache(directory, 1024);
        CatalogCache.Snapshot saved = reopened.read("vibeshort", now);
        assertNotNull(saved);
        assertTrue(saved.isFresh(now));
        VibeSource.Drama restored = saved.dramas.get(0);
        assertEquals(original.id, restored.id);
        assertEquals(original.slug, restored.slug);
        assertEquals(original.title, restored.title);
        assertEquals(original.coverUrl, restored.coverUrl);
        assertEquals(original.description, restored.description);
        assertEquals(original.language, restored.language);
        assertEquals(original.source, restored.source);
        assertEquals(original.code, restored.code);

        long staleAt = now + TimeUnit.MINUTES.toMillis(31);
        assertNotNull(reopened.read("vibeshort", staleAt));
        assertFalse(saved.isFresh(staleAt));
        assertNull(reopened.read("vibeshort", now + TimeUnit.DAYS.toMillis(8)));
        assertFalse(new File(directory, "vibeshort.json").exists());
    }

    @Test public void replacementFitsWithoutEvictionAndOldestSourceIsEvictedWhenNeeded() {
        long now = System.currentTimeMillis();
        CatalogCache cache = new CatalogCache(directory, 900);
        cache.write("vibeshort", snapshot("vibeshort", "1", now - 3000));
        cache.write("reelshort", snapshot("reelshort", "2", now - 2000));
        cache.write("vibeshort", snapshot("vibeshort", "3", now - 1000));
        assertNotNull(cache.read("reelshort", now));
        CatalogCache.Snapshot replacement = cache.read("vibeshort", now);
        assertNotNull(replacement);
        assertEquals("3", replacement.dramas.get(0).id);

        cache.write("moboreels", snapshot("moboreels", "4", now));
        assertNull(cache.read("reelshort", now));
        assertNotNull(cache.read("vibeshort", now));
        assertNotNull(cache.read("moboreels", now));
        long used = new File(directory, "vibeshort.json").length() + new File(directory, "moboreels.json").length();
        assertTrue(used <= 900);
    }

    @Test public void incompleteWritesCannotReplaceLastGoodCatalog() throws IOException {
        long now = System.currentTimeMillis();
        CatalogCache cache = new CatalogCache(directory, 1024);
        cache.write("vibeshort", snapshot("vibeshort", "1", now));
        File original = new File(directory, "vibeshort.json");
        File backup = new File(directory, "vibeshort.json.bak");
        assertTrue(original.renameTo(backup));
        File uncommitted = new File(directory, "vibeshort.json.new");
        Files.write(uncommitted.toPath(), "{".getBytes(StandardCharsets.UTF_8));

        CatalogCache.Snapshot recovered = new CatalogCache(directory, 1024).read("vibeshort", now);
        assertNotNull(recovered);
        assertEquals("1", recovered.dramas.get(0).id);
        assertFalse(uncommitted.exists());
        assertFalse(backup.exists());
    }

    private CatalogCache.Snapshot snapshot(String source, String id, long savedAt) {
        char[] description = new char[250];
        java.util.Arrays.fill(description, 'x');
        VibeSource.Drama drama = new VibeSource.Drama(id, "", "Title " + id, "", new String(description),
                "ru", source);
        return new CatalogCache.Snapshot(Collections.singletonList(drama), savedAt);
    }
}
