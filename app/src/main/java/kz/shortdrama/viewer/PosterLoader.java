package kz.shortdrama.viewer;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Rect;
import android.view.View;
import android.view.ViewTreeObserver;
import android.net.Uri;
import android.os.Handler;
import android.util.LruCache;
import android.widget.ImageView;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.ref.WeakReference;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.Executors;

/** Bounded thumbnail decoding with an activity-local memory cache. Never holds a detached view strongly. */
final class PosterLoader {
    private final Handler main;
    private final ExecutorService workers = Executors.newFixedThreadPool(3);
    private final LruCache<String, Bitmap> memory = new LruCache<String, Bitmap>(12 * 1024 * 1024) {
        @Override protected int sizeOf(String key, Bitmap bitmap) { return bitmap.getAllocationByteCount(); }
    };

    PosterLoader(Handler main) { this.main = main; }

    void load(String url, ImageView target) {
        if (url == null || !url.startsWith("https://") || !OfficialCatalog.safeHttps(Uri.parse(url))) return;
        new VisibleRequest(url, target);
    }

    /** ScrollViews retain their children. Keep bitmaps only on screen or in the bounded LRU. */
    private final class VisibleRequest implements View.OnAttachStateChangeListener,
            ViewTreeObserver.OnScrollChangedListener, View.OnLayoutChangeListener {
        final WeakReference<ImageView> target;
        final String url;
        final Rect rect = new Rect();
        boolean visible;
        Future<?> request;

        VisibleRequest(String url, ImageView image) {
            this.url = url;
            this.target = new WeakReference<>(image);
            image.addOnAttachStateChangeListener(this);
            if (image.isAttachedToWindow()) onViewAttachedToWindow(image);
        }

        @Override public void onViewAttachedToWindow(View view) {
            view.getViewTreeObserver().addOnScrollChangedListener(this);
            view.addOnLayoutChangeListener(this);
            onScrollChanged();
        }

        @Override public void onViewDetachedFromWindow(View view) {
            ViewTreeObserver observer = view.getViewTreeObserver();
            if (observer.isAlive()) observer.removeOnScrollChangedListener(this);
            view.removeOnLayoutChangeListener(this);
            cancel((ImageView) view);
        }

        @Override public void onLayoutChange(View view, int l, int t, int r, int b, int ol, int ot, int or, int ob) {
            onScrollChanged();
        }

        private void cancel(ImageView image) {
            if (request != null) request.cancel(true);
            request = null;
            visible = false;
            image.animate().cancel();
            image.setImageDrawable(null);
        }

        @Override public void onScrollChanged() {
            ImageView image = target.get();
            if (image == null || workers.isShutdown()) return;
            boolean now = image.isAttachedToWindow() && image.getGlobalVisibleRect(rect);
            if (now == visible) return;
            if (!now) { cancel(image); return; }
            visible = true;
            Bitmap hit = memory.get(url);
            if (hit != null) {
                image.setAlpha(1f);
                image.setImageBitmap(hit);
                return;
            }
            request = workers.submit(() -> {
                Bitmap bitmap;
                try { bitmap = decode(url); }
                catch (IOException | RuntimeException invalidCover) { return; }
                if (bitmap == null || workers.isShutdown() || Thread.currentThread().isInterrupted()) return;
                memory.put(url, bitmap);
                main.post(() -> {
                    ImageView view = target.get();
                    if (view != null && visible && view.isAttachedToWindow()) {
                        view.setImageBitmap(bitmap);
                        view.setAlpha(0f);
                        view.animate().alpha(1f).setDuration(180).start();
                    }
                });
            });
        }
    }

    private static Bitmap decode(String url) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) new URL(url).openConnection();
        connection.setConnectTimeout(7_000);
        connection.setReadTimeout(9_000);
        connection.setInstanceFollowRedirects(false);
        try {
            if (connection.getResponseCode() != 200) return null;
            try (InputStream input = connection.getInputStream();
                 ByteArrayOutputStream bytes = new ByteArrayOutputStream()) {
                byte[] buffer = new byte[8192];
                for (int n; (n = input.read(buffer)) > 0; ) {
                    if (bytes.size() + n > 4 * 1024 * 1024 || Thread.currentThread().isInterrupted()) return null;
                    bytes.write(buffer, 0, n);
                }
                byte[] data = bytes.toByteArray();
                BitmapFactory.Options options = new BitmapFactory.Options();
                options.inJustDecodeBounds = true;
                BitmapFactory.decodeByteArray(data, 0, data.length, options);
                if (options.outWidth < 1 || options.outHeight < 1) return null;
                options.inSampleSize = 1;
                while (options.outWidth / options.inSampleSize > 648 || options.outHeight / options.inSampleSize > 900) {
                    options.inSampleSize *= 2;
                }
                options.inJustDecodeBounds = false;
                return BitmapFactory.decodeByteArray(data, 0, data.length, options);
            }
        } finally { connection.disconnect(); }
    }

    void close() {
        workers.shutdownNow();
        memory.evictAll();
    }
}
