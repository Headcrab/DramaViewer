package kz.shortdrama.viewer;

import android.content.Intent;
import android.net.Uri;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class EpisodeFilesTest {
    @Test public void pickerOnlyAsksForLocalVideoReadAccess() {
        Intent picker = EpisodeFiles.picker();
        assertEquals(Intent.ACTION_OPEN_DOCUMENT, picker.getAction());
        assertNull(picker.getData());
        assertTrue(picker.getBooleanExtra(Intent.EXTRA_LOCAL_ONLY, false));
        assertTrue(picker.hasCategory(Intent.CATEGORY_OPENABLE));
        assertEquals(0, picker.getFlags() & Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        assertEquals("video/*", picker.getType());
    }

    @Test public void noRemoteUrlsOrPlaylists() {
        Uri document = Uri.parse("content://com.android.providers.media.documents/document/video%3A42");
        assertTrue(EpisodeFiles.accepts(document, "video/mp4"));
        assertFalse(EpisodeFiles.accepts(document, "application/x-mpegURL"));
        assertFalse(EpisodeFiles.accepts(document, "video/x-mpegurl"));
        assertFalse(EpisodeFiles.accepts(Uri.parse("https://example.org/video.mp4"), "video/mp4"));
        assertFalse(EpisodeFiles.accepts(Uri.parse("file:///anywhere.mp4"), "video/mp4"));
        assertFalse(EpisodeFiles.accepts(Uri.parse("intent://media"), "video/mp4"));
        assertFalse(EpisodeFiles.accepts(Uri.parse("content://me@media/x"), "video/mp4"));
    }

    @Test public void episodeFileIdentityNeverCrossesProviderOrLanguage() {
        VibeSource.Drama original = new VibeSource.Drama("17", "one", "Моя серия", "", "", "ru", "ivi");
        VibeSource.Drama copy = EpisodeFiles.parse(EpisodeFiles.describe(original, 70));
        assertNotNull(copy);
        assertEquals(EpisodeFiles.key(original), EpisodeFiles.key(copy));
        assertNotEquals(EpisodeFiles.key(original), EpisodeFiles.key(
                new VibeSource.Drama("17", "one", "Моя серия", "", "", "en", "ivi")));
        assertNotEquals(EpisodeFiles.key(original), EpisodeFiles.key(
                new VibeSource.Drama("17", "one", "Моя серия", "", "", "ru", "stories")));
        assertNull(EpisodeFiles.parse("{"));
    }
}
