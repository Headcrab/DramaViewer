package kz.shortdrama.viewer;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.io.File;
import java.io.FileOutputStream;
import java.time.Duration;

import static org.junit.Assert.*;

/** Starts the actual launcher Activity and walks its public controls; no live network required. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, qualifiers = "ru-rRU-w393dp-h852dp-port-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class ViewerNavigationTest {
    private ActivityController<MainActivity> controller;
    private MainActivity activity;
    private View root;

    @Before public void open() throws Exception {
        RuntimeEnvironment.getApplication().getSharedPreferences(MainActivity.class.getName(), Context.MODE_PRIVATE)
                .edit().clear().putString("catalog_source", OpenFilms.SOURCE).commit();
        controller = Robolectric.buildActivity(MainActivity.class).setup().visible();
        activity = controller.get();
        root = activity.getWindow().getDecorView();
        assertEquals(activity.getLocalClassName(), OpenFilms.SOURCE, activity.getPreferences(Context.MODE_PRIVATE).getString("catalog_source", ""));
        await("Каминандес");
    }

    @After public void close() {
        if (controller != null) controller.pause().stop().destroy();
    }

    @Test public void searchOnlyTakesFocusAfterUserInteraction() throws Exception {
        View input = activity.findViewById(R.id.catalog_search);
        assertFalse(input.hasFocus());
        assertTrue(input.requestFocus());
        assertTrue(input.hasFocus());
        tap("Загрузки");
        tap("Каталог");
        await("Каминандес");
        assertFalse(activity.findViewById(R.id.catalog_search).hasFocus());
    }

    @Test public void catalogDetailBookmarkDownloadsAndBack() throws Exception {
        assertNotNull(activity.findViewById(R.id.catalog_search));
        screenshot("catalog");
        tap("Каминандес");
        await("Серий: 3 · Можно скачать");
        assertNotNull(find(root, "Скачать: Llama Drama"));
        screenshot("title");
        tap("Добавить в закладки");
        assertNotNull(find(root, "Убрать из закладок"));
        activity.onBackPressed();
        tap("Закладки");
        await("Каминандес");
        screenshot("saved");
        tap("Загрузки");
        await("Открыть короткометражки");
        screenshot("downloads");
        tap("Открыть короткометражки");
        await("Каминандес");
        tap("История");
        await("История пока пуста");
        activity.onBackPressed();
        await("Каминандес");
        tap("Списком");
        await("Постеры");
        screenshot("compact");
    }

    @Test public void queueAndCancelViaTheActualEpisodeButton() throws Exception {
        tap("Каминандес");
        await("Скачать: Llama Drama");
        tap("Скачать: Llama Drama");
        await("Отменить загрузку: Llama Drama");
        OfflineStore store = new OfflineStore(activity);
        OpenFilms.Film film = OpenFilms.ALL.get(0);
        assertTrue(store.active(film));
        tap("Отменить загрузку: Llama Drama");
        await("Скачать: Llama Drama");
        assertNull(store.ticket(film));
        assertFalse(store.ready(film));
    }

    @Test public void manualProgressUpdatesTheActionWithoutReopening() throws Exception {
        tap("Каминандес");
        await("Смотреть · серия 1");
        assertTrue(find(root, "Серия 1").performLongClick());
        await("Продолжить · серия 2");
        assertNotNull(find(root, "Серия 1, просмотрена"));
        assertTrue(find(root, "Серия 1, просмотрена").performLongClick());
        await("Продолжить · серия 1");
        assertNotNull(find(root, "Серия 1"));
        activity.onBackPressed();
        await("Продолжить просмотр");
    }

    @Test public void disabledSourcesStayHiddenButDoNotEraseValidLegacyHistory() throws Exception {
        String hidden = "{\"id\":\"999\",\"source\":\"blinkdrama\",\"title\":\"Скрытая запись\",\"episode\":1}";
        String known = "{\"id\":\"caminandes\",\"source\":\"openfilms\",\"title\":\"Каминандес\",\"episode\":2}";
        String entries = "[" + hidden + "," + known + "]";
        activity.getPreferences(Context.MODE_PRIVATE).edit()
                .putString("bookmarks", entries).putString("history", entries).commit();
        tap("Закладки");
        await("Каминандес");
        assertNull(find(root, "Скрытая запись"));
        tap("История");
        await("Каминандес");
        assertNull(find(root, "Скрытая запись"));
        tap("Каталог");
        await("Продолжить просмотр");
        assertEquals(entries, activity.getPreferences(Context.MODE_PRIVATE).getString("history", ""));
    }

    @Test
    @Config(qualifiers = "ru-rRU-w320dp-h640dp-port-xhdpi")
    public void navigationAndTitleAtSmallWidth() throws Exception {
        screenshot("small");
        tap("Каминандес");
        await("Смотреть · серия 1");
        screenshot("small-title");
    }

    private View find(View node, String value) {
        if (node.getVisibility() != View.VISIBLE) return null;
        if (value.contentEquals(node.getContentDescription() == null ? "" : node.getContentDescription())
                || (node instanceof TextView && value.contentEquals(((TextView) node).getText()))) return node;
        if (node instanceof ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) {
                View result = find(group.getChildAt(i), value);
                if (result != null) return result;
            }
        }
        return null;
    }

    private void await(String label) throws Exception {
        for (int i = 0; i < 100; i++) {
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(40));
            if (find(root, label) != null) return;
            Thread.sleep(10);
        }
        fail("Not visible: " + label);
    }

    private void tap(String label) throws Exception {
        await(label);
        View view = find(root, label);
        while (view != null && !view.isClickable()) {
            view = view.getParent() instanceof View ? (View) view.getParent() : null;
        }
        assertNotNull(label + " is not actionable", view);
        assertTrue(label, view.performClick());
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(40));
    }

    private void screenshot(String name) throws Exception {
        String path = System.getenv("DV_SCREEN_DIR");
        if (path == null || path.isEmpty()) return;
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(250));
        Bitmap image = Bitmap.createBitmap(root.getWidth(), root.getHeight(), Bitmap.Config.ARGB_8888);
        root.draw(new Canvas(image));
        try (FileOutputStream out = new FileOutputStream(new File(path, name + ".png"))) {
            assertTrue(image.compress(Bitmap.CompressFormat.PNG, 100, out));
        } finally { image.recycle(); }
    }
}
