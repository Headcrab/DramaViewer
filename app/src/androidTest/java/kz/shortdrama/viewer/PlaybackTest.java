package kz.shortdrama.viewer;

import android.graphics.SurfaceTexture;
import android.os.SystemClock;
import android.view.Surface;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.TextView;

import androidx.media3.common.MediaItem;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.hls.HlsMediaSource;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

@UnstableApi
@RunWith(AndroidJUnit4.class)
public class PlaybackTest {
    @Test public void catalogAndSearchReturnItems() throws Exception {
        List<VibeSource.Drama> catalog = VibeSource.catalog(1);
        assertFalse("Каталог пуст", catalog.isEmpty());
        assertTrue("Некорректный идентификатор", catalog.get(0).id.matches("[0-9]+"));
        assertFalse("Пустое название", catalog.get(0).title.isEmpty());

        List<VibeSource.Drama> search = VibeSource.search("любовь", 1);
        assertFalse("Поиск не вернул результаты", search.isEmpty());
        assertFalse("Пустое название в результатах поиска", search.get(0).title.isEmpty());
    }

    @Test public void searchFindsMoboReelsWithAnotherCatalogSelected() throws Exception {
        List<VibeSource.Drama> catalog = NartoSource.catalog("moboreels", "");
        assertFalse("Подборка MoboReels пуста", catalog.isEmpty());
        String title = catalog.get(0).title;
        try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {
            scenario.onActivity(activity -> {
                for (int i = 0; i < 2 && activity.findViewById(R.id.catalog_search) == null; i++) {
                    activity.onBackPressed();
                }
                EditText query = activity.findViewById(R.id.catalog_search);
                assertNotNull("Поле поиска не показано", query);
                query.setText(title);
            });
            AtomicBoolean found = new AtomicBoolean();
            long deadline = SystemClock.elapsedRealtime() + TimeUnit.SECONDS.toMillis(30);
            do {
                scenario.onActivity(activity -> {
                    ArrayList<View> matches = new ArrayList<>();
                    activity.getWindow().getDecorView().findViewsWithText(matches, title, View.FIND_VIEWS_WITH_TEXT);
                    for (View match : matches) {
                        if (match instanceof EditText || !(match instanceof TextView)
                                || !title.contentEquals(((TextView) match).getText())) continue;
                        ViewGroup details = (ViewGroup) match.getParent();
                        View provider = details.getChildAt(1);
                        if (provider instanceof TextView && "MoboReels".contentEquals(((TextView) provider).getText())) {
                            found.set(true);
                            return;
                        }
                    }
                });
                if (!found.get()) SystemClock.sleep(200);
            } while (!found.get() && SystemClock.elapsedRealtime() < deadline);
            assertTrue("Общий поиск не показал сериал MoboReels: " + title, found.get());
            scenario.onActivity(activity -> {
                EditText query = activity.findViewById(R.id.catalog_search);
                query.setText("");
            });
        }
    }

    @Test public void freeEpisodeRendersAndAdvances() throws Exception {
        VibeSource.Drama drama = new VibeSource.Drama("42273", "", "Опасная любовь", "", "", "ru");
        String url = VibeSource.stream(drama, 1);
        assertPlays(url);
    }

    @Test public void reelshortRestrictedEpisodeRendersAndAdvances() throws Exception {
        VibeSource.Drama drama = new VibeSource.Drama("6ae879e2cdc118c5f20dd3be",
                "/ru/episodes/episode-1-x-6ae879e2cdc118c5f20dd3be-07mbknvjc2", "79-я невеста Бога-Змея",
                "", "", "ru", "reelshort");
        boolean hasEpisode = false;
        for (VibeSource.Episode episode : ReelSource.episodes(drama)) {
            if (episode.number == 10 && !episode.isFree) hasEpisode = true;
        }
        assertTrue("Закрытая десятая серия отсутствует в списке", hasEpisode);
        assertPlays(ReelSource.stream(drama, 10));
    }

    @Test public void vibeRestrictedEpisodeRendersAndAdvances() throws Exception {
        VibeSource.Drama drama = new VibeSource.Drama("42273", "", "Опасная любовь", "", "", "ru");
        boolean hasEpisode = false;
        for (VibeSource.Episode episode : VibeSource.episodes(drama)) {
            if (episode.number == 10 && !episode.isFree) hasEpisode = true;
        }
        assertTrue("Закрытая десятая серия отсутствует в списке", hasEpisode);
        assertPlays(VibeSource.stream(drama, 10));
    }

    @Test public void vibeReserveDubbedEpisodePlays() throws Exception {
        VibeSource.Drama drama = new VibeSource.Drama("55393", "", "[Дубляж]Судьба Джиа в доме Моретти", "", "", "ru");
        assertPlays(VibeSource.stream(drama, 10), true);
        assertPlays(VibeSource.stream(drama, 34), true);
    }

    @Test public void vibeReserveRejectsWrongIdentity() throws Exception {
        VibeSource.Drama drama = new VibeSource.Drama("1", "", "[Дубляж]Судьба Джиа в доме Моретти", "", "", "ru");
        boolean rejected = false;
        try { VibeSource.nartoStream(drama, 10); }
        catch (java.io.IOException expected) { rejected = true; }
        assertTrue("Источник принял неподтверждённый идентификатор", rejected);
    }

    @Test public void vibeReserveSecondDramaPlays() throws Exception {
        VibeSource.Drama drama = new VibeSource.Drama("27448", "", "[Дубляж]Любовь между двух миров", "", "", "ru");
        assertPlays(VibeSource.stream(drama, 11), true);
    }

    @Test public void vibeIndexedReserveStillPlays() throws Exception {
        VibeSource.Drama drama = new VibeSource.Drama("55393", "", "[Дубляж]Судьба Джиа в доме Моретти", "", "", "ru");
        assertPlays(VibeSource.nartoStream(drama, 10, true), true);
    }

    @Test public void vibeDirectCodeFindsUnindexedDramas() throws Exception {
        VibeSource.Drama[] dramas = {
                new VibeSource.Drama("55091", "", "[Дубляж]Любовь мачехи", "", "", "ru"),
                new VibeSource.Drama("21547", "", "[Дубляж]Запретная любовь на Олимпе", "", "", "ru"),
                new VibeSource.Drama("39668", "", "[Дубляж]Любовь в морских глубинах", "", "", "ru")
        };
        for (VibeSource.Drama drama : dramas) {
            String url = VibeSource.stream(drama, 10);
            assertTrue("Не найден резервный поток Narto", "shortmax-stream.narto-drama.com".equals(android.net.Uri.parse(url).getHost()));
            assertPlays(url, true);
        }
    }

    @Test public void vibeReserveDoesNotAssumeRussianFromTitle() throws Exception {
        VibeSource.Drama drama = new VibeSource.Drama("42273", "", "Опасная любовь", "", "", "ru");
        boolean rejected = false;
        try { VibeSource.nartoStream(drama, 10); }
        catch (java.io.IOException expected) { rejected = true; }
        assertTrue("Неподтверждённая озвучка не должна подставляться", rejected);
    }

    @Test public void vibeConfirmedRussianKeepsCatalogCode() throws Exception {
        VibeSource.Drama found = null;
        for (VibeSource.Drama drama : VibeSource.catalog(1)) {
            if ("45727".equals(drama.id)) found = drama;
        }
        assertTrue("Сериал отсутствует в каталоге", found != null);
        assertTrue("Код сериала потерян", "875090".equals(found.code));
        boolean rejected = false;
        try { VibeSource.nartoStream(found, 10); }
        catch (java.io.IOException expected) { rejected = true; }
        assertTrue("Озвучка не была подтверждена", rejected);
        assertPlays(VibeSource.stream(found, 10, true), true);
        VibeSource.Drama legacy = new VibeSource.Drama(found.id, found.slug, found.title, found.coverUrl,
                found.description, found.language, found.source);
        String url = VibeSource.nartoStream(legacy, 10, false, true);
        assertTrue("Код старой закладки не восстановлен", "shortmax-stream.narto-drama.com".equals(android.net.Uri.parse(url).getHost()));
    }

    @Test public void reelshortGenieEpisode13Plays() throws Exception {
        List<VibeSource.Drama> matches = ReelSource.search("Джинн по контракту", 1);
        VibeSource.Drama found = null;
        for (VibeSource.Drama drama : matches) {
            if ("6a3e44e89c09f596b00e2579".equals(drama.id)) found = drama;
        }
        assertTrue("Сериал отсутствует в каталоге", found != null);
        assertPlays(ReelSource.stream(found, 13), true);
    }

    @Test public void reelshortReservePlaysLaterEpisode() throws Exception {
        VibeSource.Drama found = null;
        for (VibeSource.Drama drama : ReelSource.search("Джинн по контракту", 1)) {
            if ("6a3e44e89c09f596b00e2579".equals(drama.id)) found = drama;
        }
        assertTrue("Сериал отсутствует в каталоге", found != null);
        assertPlays(ReelSource.nartoStream(found, 67), true);
    }

    @Test public void reelshortReserveWorksWhenMoviePageUnavailable() throws Exception {
        VibeSource.Drama found = null;
        for (VibeSource.Drama drama : ReelSource.search("Джинн по контракту", 1)) {
            if ("6a3e44e89c09f596b00e2579".equals(drama.id)) found = drama;
        }
        assertTrue("Сериал отсутствует в каталоге", found != null);
        VibeSource.Drama unavailable = new VibeSource.Drama(found.id, "", found.title, found.coverUrl,
                found.description, found.language, found.source);
        List<VibeSource.Episode> episodes = ReelSource.episodes(unavailable);
        assertTrue("Резервный список не содержит последнюю серию", episodes.stream().anyMatch(e -> e.number == 67));
        assertPlays(ReelSource.stream(unavailable, 13), true);
    }

    @Test public void reelshortDirectCodeFindsUnindexedDrama() throws Exception {
        VibeSource.Drama found = null;
        for (VibeSource.Drama drama : ReelSource.search("Фермерша, в которую ты врезалась", 1)) {
            if ("6ae2f2c81b71f30fd9080918".equals(drama.id)) found = drama;
        }
        assertTrue("Сериал отсутствует в каталоге", found != null);
        VibeSource.Drama unavailable = new VibeSource.Drama(found.id, "", found.title, found.coverUrl,
                found.description, found.language, found.source);
        List<VibeSource.Episode> episodes = ReelSource.episodes(unavailable);
        assertTrue("Резервный список не содержит серию 13", episodes.stream().anyMatch(e -> e.number == 13));
        assertTrue("Резервный список не содержит финальную серию", episodes.stream().anyMatch(e -> e.number == 50));
        assertPlays(ReelSource.stream(unavailable, 13), true);
        boolean rejected = false;
        try { ReelSource.stream(unavailable, 999); }
        catch (java.io.IOException expected) { rejected = true; }
        assertTrue("Источник принял несуществующую серию", rejected);
    }

    @Test public void reelshortRedirectVerifiesOriginalCode() throws Exception {
        VibeSource.Drama drama = new VibeSource.Drama("6a3e44e89c09f596b00e2579", "", "Джинн по контракту", "", "", "ru", "reelshort");
        assertPlays(ReelSource.nartoStream(drama, 13), true);
        assertTrue("Список серий не восстановлен по коду", ReelSource.episodes(drama).stream().anyMatch(e -> e.number == 67));
    }

    @Test public void dramaWaveCatalogAndPlayback() throws Exception {
        verifyNarto("dramawave", "U7nXYDx0rv", true);
    }

    @Test public void moboReelsCatalogAndPlayback() throws Exception {
        List<VibeSource.Drama> catalog = NartoSource.catalog("moboreels", "");
        assertFalse("Подборка MoboReels пуста", catalog.isEmpty());
        VibeSource.Drama found = catalog.get(0);
        assertTrue("Поиск по названию не нашёл сериал из подборки: " + found.title,
                NartoSource.catalog("moboreels", found.title).stream().anyMatch(drama -> found.id.equals(drama.id)));
        assertTrue("Список не содержит серию 10", NartoSource.episodes(found).stream().anyMatch(e -> e.number == 10));
        assertPlays(NartoSource.stream(found, 1), false);
        assertPlays(NartoSource.stream(found, 10, true), false);
        VibeSource.Drama wrong = new VibeSource.Drama(found.id + "-wrong", found.slug, found.title, "", "", "ru", "moboreels");
        boolean rejected = false;
        try { NartoSource.stream(wrong, 1); } catch (java.io.IOException expected) { rejected = true; }
        assertTrue("Источник принял неверный идентификатор", rejected);
    }

    @Test public void dramaWaveLaterEpisodesPlay() throws Exception {
        String[] ids = {"U7nXYDx0rv", "mlkgXXTTqY", "jc0KXPThUL"};
        int[] numbers = {41, 30, 50};
        List<VibeSource.Drama> catalog = NartoSource.catalog("dramawave", "");
        for (int i = 0; i < ids.length; i++) {
            VibeSource.Drama found = null;
            for (VibeSource.Drama drama : catalog) if (ids[i].equals(drama.id)) found = drama;
            assertTrue("Сериал отсутствует в каталоге: " + ids[i], found != null);
            assertPlays(NartoSource.stream(found, numbers[i]), true);
        }
    }

    @Test public void dramaWaveRefreshesMissingEpisodes() throws Exception {
        String[] ids = {"raKndVIJIp", "MwXEvNg6E4"};
        int[] numbers = {31, 28};
        List<VibeSource.Drama> catalog = NartoSource.catalog("dramawave", "");
        for (int i = 0; i < ids.length; i++) {
            VibeSource.Drama found = null;
            for (VibeSource.Drama drama : catalog) if (ids[i].equals(drama.id)) found = drama;
            assertTrue("Сериал отсутствует в каталоге: " + ids[i], found != null);
            assertPlays(NartoSource.stream(found, numbers[i]), true);
        }
    }

    @Test public void dramaWaveForcedRefreshPlays() throws Exception {
        VibeSource.Drama found = null;
        for (VibeSource.Drama drama : NartoSource.catalog("dramawave", "")) {
            if ("U7nXYDx0rv".equals(drama.id)) found = drama;
        }
        assertTrue("Сериал отсутствует в каталоге", found != null);
        assertPlays(NartoSource.stream(found, 1, true), true);
    }

    @Test public void dramaBoxRussianTitleFilter() throws Exception {
        for (VibeSource.Drama drama : NartoSource.catalog("dramabox", "")) {
            String title = drama.title.toLowerCase(java.util.Locale.ROOT);
            assertTrue("Не указана русская версия с дубляжом", title.matches(".*[а-яё].*")
                    && (title.contains("дубляж") || title.contains("озвучка")));
        }
    }

    private void verifyNarto(String source, String id, boolean hls) throws Exception {
        VibeSource.Drama selected = null;
        for (VibeSource.Drama drama : NartoSource.catalog(source, "")) {
            if (id.equals(drama.id)) selected = drama;
        }
        assertTrue("Тестовый сериал отсутствует в подборке", selected != null);
        assertFalse("Поиск по названию не нашёл сериал", NartoSource.catalog(source, selected.title).isEmpty());
        assertFalse("Список серий пуст", NartoSource.episodes(selected).isEmpty());
        assertPlays(NartoSource.stream(selected, 1), hls);
    }

    private void assertPlays(String url) throws Exception {
        assertPlays(url, true);
    }

    private void assertPlays(String url, boolean hls) throws Exception {
        assertTrue("Адрес видео не HTTPS", url.startsWith("https://"));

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
                MediaItem.Builder item = new MediaItem.Builder().setUri(url);
                if (hls) {
                    item.setMimeType(MimeTypes.APPLICATION_M3U8);
                    instance.setMediaSource(new HlsMediaSource.Factory(VideoDataSource.factory()).createMediaSource(item.build()));
                } else {
                    instance.setMediaItem(item.build());
                }
                instance.prepare();
                instance.play();
            });

            assertTrue("Первый кадр не появился за 120 секунд", frameOrError.await(120, TimeUnit.SECONDS));
            if (error.get() != null) throw new AssertionError("Ошибка плеера", error.get());
            assertTrue("Плеер не сообщил об отрисовке первого кадра", rendered.get());

            AtomicLong before = new AtomicLong();
            AtomicLong after = new AtomicLong();
            InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> before.set(player.get().getCurrentPosition()));
            SystemClock.sleep(6000);
            InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> after.set(player.get().getCurrentPosition()));
            if (error.get() != null) throw new AssertionError("Ошибка во время воспроизведения", error.get());
            assertTrue("Позиция видео не продвинулась: " + before.get() + " → " + after.get(),
                    after.get() - before.get() >= 500);
        } finally {
            InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
                if (player.get() != null) player.get().release();
                if (surface.get() != null) surface.get().release();
                if (texture.get() != null) texture.get().release();
            });
        }
    }
}
