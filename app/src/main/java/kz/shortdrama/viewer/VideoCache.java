package kz.shortdrama.viewer;

import android.content.Context;
import android.net.Uri;
import android.util.Base64;

import androidx.media3.common.C;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.common.util.Util;
import androidx.media3.database.StandaloneDatabaseProvider;
import androidx.media3.datasource.DataSource;
import androidx.media3.datasource.DataSpec;
import androidx.media3.datasource.ResolvingDataSource;
import androidx.media3.datasource.cache.Cache;
import androidx.media3.datasource.cache.CacheDataSource;
import androidx.media3.datasource.cache.CacheSpan;
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor;
import androidx.media3.datasource.cache.SimpleCache;
import androidx.media3.exoplayer.hls.HlsDataSourceFactory;
import androidx.media3.exoplayer.hls.HlsMediaSource;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.media3.exoplayer.source.MediaSource;

import org.json.JSONArray;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.StringJoiner;
import java.util.concurrent.TimeUnit;

@UnstableApi
final class VideoCache {
    private static final long MAX_BYTES = 512L * 1024 * 1024;
    static final long MAX_IDLE_MS = TimeUnit.DAYS.toMillis(7);
    private static SimpleCache sharedCache;

    private VideoCache() { }

    static MediaSource.Factory mediaSourceFactory(Context context, VibeSource.Drama drama, int episode,
                                                   boolean reserve, boolean hls) {
        MediaSource.Factory cached = cachedMediaSourceFactory(context, drama, episode, reserve, hls);
        return cached != null ? cached : new DefaultMediaSourceFactory(VideoDataSource.factory());
    }

    // Called from a worker because Media3 opens and trims its disk index here.
    static MediaSource.Factory cachedMediaSourceFactory(Context context, VibeSource.Drama drama, int episode,
                                                         boolean reserve, boolean hls) {
        Cache cache = openCache(context);
        if (cache == null) return null;

        DataSource.Factory upstream = VideoDataSource.factory();
        DataSource.Factory cached = cachingDataSourceFactory(cache, upstream, episodeKey(drama, episode, reserve));
        if (hls) {
            HlsDataSourceFactory hlsDataSources = type ->
                    (type == C.DATA_TYPE_MEDIA || type == C.DATA_TYPE_MEDIA_INITIALIZATION ? cached : upstream)
                            .createDataSource();
            return new HlsMediaSource.Factory(hlsDataSources);
        }
        return new DefaultMediaSourceFactory(cached);
    }

    static boolean isHls(VibeSource.Drama drama, Uri uri) {
        if (Util.inferContentType(uri) == C.CONTENT_TYPE_HLS) return true;
        String file = uri.getLastPathSegment();
        return (file == null || !file.contains(".")) && ("vibeshort".equals(drama.source)
                || "dramawave".equals(drama.source) || "shortmax".equals(drama.source));
    }

    private static synchronized SimpleCache openCache(Context context) {
        if (sharedCache == null) {
            SimpleCache opened = null;
            try {
                Context app = context.getApplicationContext();
                opened = new SimpleCache(new File(app.getCacheDir(), "video"),
                        new LeastRecentlyUsedCacheEvictor(MAX_BYTES), new StandaloneDatabaseProvider(app));
                opened.checkInitialization();
                sharedCache = opened;
            } catch (Cache.CacheException | RuntimeException error) {
                if (opened != null) opened.release();
                return null;
            }
        }
        try {
            removeExpired(sharedCache, System.currentTimeMillis());
            return sharedCache;
        } catch (RuntimeException error) {
            return null;
        }
    }

    static void removeExpired(Cache cache, long now) {
        long oldest = now - MAX_IDLE_MS;
        synchronized (cache) {
            for (String key : cache.getKeys()) {
                for (CacheSpan span : cache.getCachedSpans(key)) {
                    if (span.lastTouchTimestamp <= oldest) cache.removeSpan(span);
                }
            }
        }
    }

    static DataSource.Factory cachingDataSourceFactory(Cache cache, DataSource.Factory upstream, String episodeKey) {
        CacheDataSource.Factory cached = new CacheDataSource.Factory()
                .setCache(cache)
                .setUpstreamDataSourceFactory(upstream)
                .setCacheKeyFactory(spec -> cacheKey(episodeKey, spec))
                .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR);
        return new ResolvingDataSource.Factory(cached, spec -> spec.buildUpon()
                .setFlags((spec.flags | DataSpec.FLAG_ALLOW_CACHE_FRAGMENTATION)
                        & ~DataSpec.FLAG_DONT_CACHE_IF_LENGTH_UNKNOWN)
                .build());
    }

    static String episodeKey(VibeSource.Drama drama, int episode, boolean reserve) {
        return new JSONArray().put(drama.source).put(drama.id).put(drama.language)
                .put(episode).put(reserve).toString();
    }

    private static String cacheKey(String episodeKey, DataSpec spec) {
        String identity = new JSONArray().put(episodeKey).put(canonicalUri(spec.uri).toString()).put(spec.key).toString();
        try {
            byte[] bytes = MessageDigest.getInstance("SHA-256").digest(identity.getBytes(StandardCharsets.UTF_8));
            return Base64.encodeToString(bytes, Base64.URL_SAFE | Base64.NO_WRAP | Base64.NO_PADDING);
        } catch (NoSuchAlgorithmException error) {
            throw new AssertionError(error);
        }
    }

    private static Uri canonicalUri(Uri uri) {
        String host = uri.getHost();
        String path = uri.getPath();
        String query = uri.getEncodedQuery();
        // The current MoboReels CDN signs a unique MP4 asset path with a changing access token.
        if (!"https".equals(uri.getScheme()) || host == null || path == null || query == null
                || !host.matches("moboreels-e[0-9]+\\.(?:narto-drama\\.com|nartodrama-api\\.online)")
                || !path.startsWith("/vid/") || !path.endsWith(".mp4")) return uri;

        StringJoiner retained = new StringJoiner("&");
        for (String part : query.split("&", -1)) {
            if (!part.startsWith("__token__=")) retained.add(part);
        }
        return uri.buildUpon().encodedQuery(retained.length() == 0 ? null : retained.toString()).build();
    }
}
