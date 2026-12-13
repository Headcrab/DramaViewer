package kz.shortdrama.viewer;

import android.content.Context;
import android.graphics.SurfaceTexture;
import android.os.SystemClock;
import android.view.Surface;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.TextView;

import androidx.media3.common.MediaItem;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.nio.file.Files;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.Assert.*;

@UnstableApi
@RunWith(AndroidJUnit4.class)
public class PlaybackTest {
    @Test public void manualCardsRemainSearchableWithoutMediaRequests() {
        List<VibeSource.Drama> catalog = ReferenceCards.titles("vibeshort", null);
        assertFalse(catalog.isEmpty());
        boolean found = false;
        for (VibeSource.Drama title : catalog) {
            assertTrue(title.id.matches("[0-9]+"));
            if (OfficialCatalog.normalize(title.title).contains("любовь")) found = true;
            assertFalse(EpisodeRoutes.nativePlayer(title, new VibeSource.Episode(1, true)));
        }
        assertTrue(found);
    }

    @Test public void globalSearchIncludesBundledFilms() {
        try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {
            scenario.onActivity(activity -> {
                EditText query = activity.findViewById(R.id.catalog_search);
                assertNotNull(query);
                query.setText("Каминандес");
            });
            AtomicBoolean found = new AtomicBoolean();
            long deadline = SystemClock.elapsedRealtime() + 25_000;
            do {
                scenario.onActivity(activity -> found.set(hasTitle(activity.getWindow().getDecorView(), "Каминандес")));
                if (found.get()) break;
                SystemClock.sleep(200);
            } while (SystemClock.elapsedRealtime() < deadline);
            assertTrue("Local titles must not depend on a network response", found.get());
        }
    }

    private boolean hasTitle(View view, String title) {
        if (view instanceof TextView && !(view instanceof EditText) && title.contentEquals(((TextView) view).getText())) return true;
        if (view instanceof ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) if (hasTitle(group.getChildAt(i), title)) return true;
        }
        return false;
    }

    @Test public void restrictedEntriesCannotGenerateNativeMediaRequests() throws Exception {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        OfflineStore store = new OfflineStore(context);
        for (String source : new String[]{"vibeshort", "dramawave", "moboreels", "reelshort", "shortmax", "ivi", "stories"}) {
            VibeSource.Drama drama = new VibeSource.Drama("7", "invalid", "Title", "", "", "ru", source);
            VibeSource.Episode entry = new VibeSource.Episode(2, false);
            assertNull(OpenFilms.find(drama, 2));
            try {
                EpisodeRoutes.media(drama, entry, store);
                fail("A protected entry produced a native stream");
            } catch (java.io.IOException expected) { /* no network call */ }
        }
    }

    /** On a disposable device, download 35 MB of CC BY media, close it and play from file only. */
    @Test public void verifiedLocalFilmRendersAndAdvances() throws Exception {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        OpenFilms.Film film = OpenFilms.ALL.get(0);
        File file = File.createTempFile("licensed-film-", ".mp4", context.getCacheDir());
        try {
            FilmTransfer.fetch(film, file);
            assertEquals(film.bytes, file.length());
            assertPlays(android.net.Uri.fromFile(file));
        } finally { Files.deleteIfExists(file.toPath()); }
    }

    private void assertPlays(android.net.Uri uri) throws Exception {
        assertEquals("file", uri.getScheme());
        AtomicReference<ExoPlayer> player = new AtomicReference<>();
        AtomicReference<SurfaceTexture> texture = new AtomicReference<>();
        AtomicReference<Surface> surface = new AtomicReference<>();
        AtomicReference<PlaybackException> error = new AtomicReference<>();
        AtomicBoolean rendered = new AtomicBoolean();
        CountDownLatch frameOrError = new CountDownLatch(1);
        try {
            InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
                texture.set(new SurfaceTexture(false));
                surface.set(new Surface(texture.get()));
                ExoPlayer instance = new ExoPlayer.Builder(
                        InstrumentationRegistry.getInstrumentation().getTargetContext()).build();
                player.set(instance);
                instance.setVideoSurface(surface.get());
                instance.addListener(new Player.Listener() {
                    @Override public void onRenderedFirstFrame() {
                        rendered.set(true);
                        frameOrError.countDown();
                    }
                    @Override public void onPlayerError(PlaybackException failure) {
                        error.set(failure);
                        frameOrError.countDown();
                    }
                });
                instance.setMediaItem(MediaItem.fromUri(uri));
                instance.prepare();
                instance.play();
            });
            assertTrue("First frame timeout", frameOrError.await(90, TimeUnit.SECONDS));
            if (error.get() != null) throw new AssertionError("Player failed", error.get());
            assertTrue("No rendered frames", rendered.get());
            AtomicLong before = new AtomicLong();
            AtomicLong after = new AtomicLong();
            InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> before.set(player.get().getCurrentPosition()));
            SystemClock.sleep(4000);
            InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> after.set(player.get().getCurrentPosition()));
            if (error.get() != null) throw new AssertionError("Player failed", error.get());
            assertTrue("Playback did not advance", after.get() - before.get() >= 500);
        } finally {
            InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
                if (player.get() != null) player.get().release();
                if (surface.get() != null) surface.get().release();
                if (texture.get() != null) texture.get().release();
            });
        }
    }
}
