package kz.shortdrama.viewer;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import androidx.media3.common.MediaItem;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.exoplayer.source.MediaSource;
import androidx.media3.exoplayer.source.preload.DefaultPreloadManager;
import androidx.media3.exoplayer.source.preload.PreloadException;
import androidx.media3.exoplayer.source.preload.PreloadManagerListener;

import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;

/** Warms the shared video cache without attaching a second player. Call from the main thread. */
@UnstableApi
final class NextEpisodePreloader {
    private static final String TAG = "EpisodePreloader";
    private static final long START_DELAY_MS = 2_000;
    private static final long PRELOAD_DURATION_MS = 10_000;
    private static final long TIMEOUT_MS = 30_000;

    static final class Request {
        final MediaItem item;
        final MediaSource.Factory factory;

        Request(MediaItem item, MediaSource.Factory factory) {
            this.item = item;
            this.factory = factory;
        }
    }

    private final Context context;
    private final ConnectivityManager connectivity;
    private final ExecutorService io;
    private final Handler main = new Handler(Looper.getMainLooper());
    private ConnectivityManager.NetworkCallback networkCallback;
    private Future<?> pending;
    private DefaultPreloadManager manager;
    private int generation;

    NextEpisodePreloader(Context context, ExecutorService io) {
        this.context = context.getApplicationContext();
        connectivity = this.context.getSystemService(ConnectivityManager.class);
        this.io = io;
    }

    void start(Callable<Request> resolve) {
        if (connectivity == null || networkCallback != null) return;
        try {
            Network network = connectivity.getActiveNetwork();
            if (network == null || !isUnmetered(connectivity.getNetworkCapabilities(network))) return;
            int request = ++generation;
            ConnectivityManager.NetworkCallback callback = new ConnectivityManager.NetworkCallback() {
                @Override public void onAvailable(Network available) {
                    if (request == generation && !network.equals(available)) cancel();
                }

                @Override public void onCapabilitiesChanged(Network changed, NetworkCapabilities capabilities) {
                    if (request == generation && network.equals(changed) && !isUnmetered(capabilities)) cancel();
                }

                @Override public void onLost(Network lost) {
                    if (request == generation && network.equals(lost)) cancel();
                }
            };
            connectivity.registerDefaultNetworkCallback(callback, main);
            networkCallback = callback;
            main.postDelayed(() -> resolve(request, network, resolve), START_DELAY_MS);
            main.postDelayed(() -> { if (request == generation) cancel(); }, TIMEOUT_MS);
        } catch (RuntimeException unavailable) {
            cancel();
        }
    }

    private void resolve(int request, Network network, Callable<Request> resolve) {
        if (request != generation) return;
        try {
            pending = io.submit(() -> {
                try {
                    Request source = canUse(network) ? resolve.call() : null;
                    if (!Thread.currentThread().isInterrupted()) {
                        main.post(() -> preload(request, network, source));
                    }
                } catch (Exception unavailable) {
                    Log.d(TAG, "Next episode resolution failed: " + unavailable.getClass().getSimpleName());
                    main.post(() -> { if (request == generation) cancel(); });
                }
            });
        } catch (RuntimeException unavailable) {
            cancel();
        }
    }

    private void preload(int request, Network network, Request source) {
        if (request != generation) return;
        pending = null;
        try {
            if (source == null || !canUse(network)) {
                cancel();
                return;
            }
            DefaultPreloadManager.Status target = new DefaultPreloadManager.Status(
                    DefaultPreloadManager.Status.STAGE_LOADED_FOR_DURATION_MS, PRELOAD_DURATION_MS);
            manager = new DefaultPreloadManager.Builder(context, index -> target)
                    .setMediaSourceFactory(source.factory)
                    .build();
            manager.addListener(new PreloadManagerListener() {
                @Override public void onCompleted(MediaItem mediaItem) { finish(); }
                @Override public void onError(PreloadException error) {
                    Throwable cause = error.getCause();
                    Log.d(TAG, "Next episode preload failed: " + (cause == null ? error.getClass() : cause.getClass()).getSimpleName());
                    finish();
                }

                private void finish() {
                    main.post(() -> { if (request == generation) cancel(); });
                }
            });
            manager.add(source.item, 1);
            manager.setCurrentPlayingIndex(0);
            manager.invalidate();
        } catch (RuntimeException unavailable) {
            Log.d(TAG, "Could not start preload: " + unavailable.getClass().getSimpleName());
            cancel();
        }
    }

    void cancel() {
        ++generation;
        main.removeCallbacksAndMessages(null);
        if (networkCallback != null) {
            ConnectivityManager.NetworkCallback callback = networkCallback;
            networkCallback = null;
            try { connectivity.unregisterNetworkCallback(callback); }
            catch (IllegalArgumentException ignored) { }
        }
        if (pending != null) {
            pending.cancel(true);
            pending = null;
        }
        if (manager != null) {
            manager.release();
            manager = null;
        }
    }

    private boolean canUse(Network network) {
        return network.equals(connectivity.getActiveNetwork())
                && isUnmetered(connectivity.getNetworkCapabilities(network));
    }

    private static boolean isUnmetered(NetworkCapabilities capabilities) {
        return capabilities != null
                && capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
                && capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED);
    }
}
