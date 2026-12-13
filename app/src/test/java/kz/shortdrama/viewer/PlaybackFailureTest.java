package kz.shortdrama.viewer;

import androidx.media3.common.PlaybackException;

import org.junit.Test;

import static org.junit.Assert.*;

public class PlaybackFailureTest {
    @Test public void decoderAndAudioFailuresDoNotAskForAnotherDownload() {
        for (boolean local : new boolean[]{true, false}) {
            String decoder = PlaybackFailure.message(PlaybackException.ERROR_CODE_DECODING_FAILED, local);
            assertTrue(decoder.contains("декодера"));
            String format = PlaybackFailure.message(PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED, local);
            assertTrue(format.contains("не поддерживает"));
            String audio = PlaybackFailure.message(PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED, local);
            assertTrue(audio.contains("звук"));
            for (String label : new String[]{decoder, format, audio}) assertFalse(label.contains("Скачайте"));
        }
    }

    @Test public void onlyAMissingLocalFilePromptsForRedownload() {
        int missing = PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND;
        assertTrue(PlaybackFailure.message(missing, true).contains("Скачайте"));
        assertFalse(PlaybackFailure.message(missing, false).contains("Скачайте"));
        assertTrue(PlaybackFailure.message(PlaybackException.ERROR_CODE_IO_NO_PERMISSION, true).contains("доступа"));
        assertFalse(PlaybackFailure.message(PlaybackException.ERROR_CODE_IO_UNSPECIFIED, true).contains("Скачайте"));
    }
}
