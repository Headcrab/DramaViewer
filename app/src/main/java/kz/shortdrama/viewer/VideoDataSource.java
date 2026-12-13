package kz.shortdrama.viewer;

import androidx.media3.common.util.UnstableApi;
import androidx.media3.datasource.DataSource;
import androidx.media3.datasource.DefaultHttpDataSource;

/** Standard Media3 HTTP only. No synthetic Referer, custom segment decryption, or proxy fallback. */
@UnstableApi
final class VideoDataSource {
    private VideoDataSource() { }

    static DataSource.Factory factory() {
        return new DefaultHttpDataSource.Factory()
                .setConnectTimeoutMs(15_000)
                .setReadTimeoutMs(20_000)
                .setAllowCrossProtocolRedirects(false);
    }
}
