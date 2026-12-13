package kz.shortdrama.viewer;

import androidx.media3.common.PlaybackException;

/** Keep a device/codec failure distinct from an inaccessible or missing download. */
final class PlaybackFailure {
    private PlaybackFailure() { }

    static String message(int code, boolean local) {
        switch (code) {
            case PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES:
            case PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED:
            case PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED:
                return "Устройство не поддерживает формат этого видео или звука.";
            case PlaybackException.ERROR_CODE_DECODER_INIT_FAILED:
            case PlaybackException.ERROR_CODE_DECODER_QUERY_FAILED:
            case PlaybackException.ERROR_CODE_DECODING_FAILED:
            case PlaybackException.ERROR_CODE_DECODING_RESOURCES_RECLAIMED:
                return "Сбой декодера на устройстве. Закройте другие плееры и повторите попытку.";
            case PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED:
            case PlaybackException.ERROR_CODE_AUDIO_TRACK_WRITE_FAILED:
            case PlaybackException.ERROR_CODE_AUDIO_TRACK_OFFLOAD_INIT_FAILED:
            case PlaybackException.ERROR_CODE_AUDIO_TRACK_OFFLOAD_WRITE_FAILED:
                return "Не удалось вывести звук. Проверьте аудиоустройство и повторите попытку.";
            default:
                if (!local) return "Не удалось воспроизвести видео. Проверьте подключение и повторите попытку.";
                if (code == PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND) {
                    return "Файл не найден. Скачайте его заново в разделе «Загрузки».";
                }
                if (code == PlaybackException.ERROR_CODE_IO_NO_PERMISSION) {
                    return "Нет доступа к файлу. Проверьте его в разделе «Загрузки».";
                }
                return "Не удалось прочитать файл. Повторите попытку или проверьте его в разделе «Загрузки».";
        }
    }
}
