package kz.shortdrama.viewer;

import android.content.Context;
import android.net.Uri;

import androidx.media3.common.util.UnstableApi;
import androidx.media3.database.StandaloneDatabaseProvider;
import androidx.media3.datasource.ByteArrayDataSource;
import androidx.media3.datasource.DataSource;
import androidx.media3.datasource.DataSourceUtil;
import androidx.media3.datasource.DataSpec;
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor;
import androidx.media3.datasource.cache.SimpleCache;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

@UnstableApi
@RunWith(AndroidJUnit4.class)
public class VideoCacheTest {
    @Test public void reusesWatchedBytesWithFreshTokenButKeepsEpisodesAndTracksSeparate() throws Exception {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        File directory = Files.createTempDirectory(context.getCacheDir().toPath(), "video-test-").toFile();
        StandaloneDatabaseProvider index = new StandaloneDatabaseProvider(context);
        int limit = 5;
        SimpleCache cache = new SimpleCache(directory, new LeastRecentlyUsedCacheEvictor(limit), index);
        try {
            byte[] bytes = {11, 22, 33, 44, 55, 66};
            AtomicInteger opened = new AtomicInteger();
            DataSource.Factory online = () -> new ByteArrayDataSource(uri -> {
                opened.incrementAndGet();
                return bytes;
            });
            VibeSource.Drama drama = new VibeSource.Drama("7", "", "Sample", "", "", "ru", "moboreels");
            DataSource.Factory firstEpisode = VideoCache.cachingDataSourceFactory(
                    cache, online, VideoCache.episodeKey(drama, 1, false));
            DataSource.Factory secondEpisode = VideoCache.cachingDataSourceFactory(
                    cache, online, VideoCache.episodeKey(drama, 2, false));
            String asset = "https://moboreels-e1.nartodrama-api.online/vid/unique/clip.mp4";
            assertArrayEquals(new byte[]{22, 33, 44}, read(firstEpisode, asset + "?audio=ru&__token__=old", 1, 3));
            assertEquals(1, opened.get());
            assertArrayEquals(new byte[]{33, 44}, read(firstEpisode, asset + "?__token__=fresh&audio=ru", 2, 2));
            assertEquals(1, opened.get());
            assertArrayEquals(new byte[]{33, 44}, read(secondEpisode, asset + "?audio=ru&__token__=fresh", 2, 2));
            assertArrayEquals(new byte[]{33, 44}, read(firstEpisode, asset + "?audio=en&__token__=fresh", 2, 2));
            assertEquals(3, opened.get());
            assertTrue(cache.getCacheSpace() <= limit);

            long lastTouch = 0;
            for (String key : cache.getKeys()) {
                lastTouch = Math.max(lastTouch, cache.getCachedSpans(key).last().lastTouchTimestamp);
            }
            VideoCache.removeExpired(cache, lastTouch + VideoCache.MAX_IDLE_MS - 1);
            assertFalse(cache.getKeys().isEmpty());
            VideoCache.removeExpired(cache, lastTouch + VideoCache.MAX_IDLE_MS);
            assertTrue(cache.getKeys().isEmpty());
            assertEquals(0, cache.getCacheSpace());
        } finally {
            cache.release();
            SimpleCache.delete(directory, index);
            index.close();
        }
    }

    private static byte[] read(DataSource.Factory factory, String url, long position, long length) throws IOException {
        DataSource stream = factory.createDataSource();
        try {
            stream.open(new DataSpec(Uri.parse(url), position, length));
            return DataSourceUtil.readToEnd(stream);
        } finally {
            stream.close();
        }
    }
}
