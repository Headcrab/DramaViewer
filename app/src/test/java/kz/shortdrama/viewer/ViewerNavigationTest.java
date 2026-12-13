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
        assertNotNull(find(root, "Смотреть"));
        assertNull(find(root, "Смотреть онлайн"));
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

    @Test public void wholeSeriesRequiresConfirmationAndShowsProgressInTheSameCard() throws Exception {
        tap("Каминандес");
        tap("Скачать сериал полностью");
        android.app.AlertDialog prompt = org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();
        assertNotNull(prompt);
        String copy = Shadows.shadowOf(prompt).getMessage().toString();
        assertTrue(copy.contains("Серий: 3"));
        assertTrue(copy.contains("300,0 МБ"));
        assertTrue(copy.contains("Wi-Fi"));
        OfflineStore store = new OfflineStore(activity);
        for (int i = 0; i < 3; i++) assertNull(store.ticket(OpenFilms.ALL.get(i)));
        prompt.getButton(android.app.AlertDialog.BUTTON_NEGATIVE).performClick();
        tap("Скачать сериал полностью");
        org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog()
                .getButton(android.app.AlertDialog.BUTTON_POSITIVE).performClick();
        await("Все оставшиеся серии в очереди");
        for (int i = 0; i < 3; i++) assertTrue(store.active(OpenFilms.ALL.get(i)));
        screenshot("queued");
        tap("Отменить загрузку: Llama Drama");
        await("Скачать сериал полностью");
        tap("Скачать сериал полностью");
        String remainder = Shadows.shadowOf(org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog())
                .getMessage().toString();
        assertTrue(remainder.contains("Осталось добавить: 1 · 35,1 МБ"));
        for (int i = 0; i < 3; i++) store.remove(OpenFilms.ALL.get(i));
    }

    @Test public void singleFilmCreditsAndLicenseStayInApp() throws Exception {
        tap("Синтел");
        await("Скачать: Sintel");
        assertNull(find(root, "Скачать сериал полностью"));
        tap("Об авторе");
        android.app.AlertDialog credits = org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();
        assertTrue(Shadows.shadowOf(credits).getMessage().toString().contains("Blender Foundation"));
        assertNull(Shadows.shadowOf(activity).getNextStartedActivity());
        credits.dismiss();
        tap("Лицензия CC BY 3.0");
        assertNull(Shadows.shadowOf(activity).getNextStartedActivity());
    }

    @Test public void legacyGridIncludesPaidRowsWithoutStartingPlayersOrExternalLinks() throws Exception {
        await("Что посмотреть");
        assertNull(find(root, "Переродилась, чтобы полюбить того самого"));
        tap("ReelShort");
        tap("Переродилась, чтобы полюбить того самого");
        await("Серий: 91");
        assertNull(find(root, "Скачать сериал полностью"));
        assertNull(find(root, "Смотреть · серия 1"));
        assertNotNull(find(root, "Серия 1"));
        assertNotNull(find(root, "Серия 9"));
        assertNotNull(find(root, "Серия 10, платная"));
        assertNotNull(find(root, "Серия 91, платная"));
        assertNull(find(root, "1–30"));
        assertNull(find(root, "91–91"));
        assertNotNull(find(root, "91"));
        assertEquals(91, grid(root).getChildCount());
        assertEquals(6, grid(root).getColumnCount());
        tap("91");
        android.app.AlertDialog info = org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();
        assertNotNull(info);
        assertNull(Shadows.shadowOf(activity).getNextStartedActivity());
        info.getButton(android.app.AlertDialog.BUTTON_NEGATIVE).performClick();
        assertNull(Shadows.shadowOf(activity).getNextStartedActivity());
        assertEquals("[]", activity.getPreferences(Context.MODE_PRIVATE).getString("history", "[]"));
        screenshot("reelshort-full-index");
        tap("Добавить своё видео");
        android.app.AlertDialog dialog = org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();
        assertNotNull(dialog);
        assertNull(Shadows.shadowOf(activity).getNextStartedActivity());
        android.widget.EditText number = input(dialog.getWindow().getDecorView());
        assertNotNull(number);
        number.setText("92");
        dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE).performClick();
        assertNotNull(number.getError());
        assertNull(Shadows.shadowOf(activity).getNextStartedActivity());
        number.setText("91");
        dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE).performClick();
        android.content.Intent next = Shadows.shadowOf(activity).getNextStartedActivity();
        assertEquals(android.content.Intent.ACTION_OPEN_DOCUMENT, next.getAction());
        assertTrue(next.getBooleanExtra(android.content.Intent.EXTRA_LOCAL_ONLY, false));
        assertNull(next.getData());
    }

    private android.widget.EditText input(View view) {
        if (view instanceof android.widget.EditText field) return field;
        if (view instanceof ViewGroup group) for (int i = 0; i < group.getChildCount(); i++) {
            android.widget.EditText found = input(group.getChildAt(i));
            if (found != null) return found;
        }
        return null;
    }

    @Test public void sparseFilesKeepOriginalNumbersAndManualProgressSkipsGaps() throws Exception {
        VibeSource.Drama title = ReelSource.loadCatalog().get(0);
        android.content.SharedPreferences.Editor files = activity.getSharedPreferences("episode_files_v1", Context.MODE_PRIVATE)
                .edit().putString("title:" + EpisodeFiles.key(title), EpisodeFiles.describe(title, 91));
        for (int n : new int[]{91, 5}) {
            android.net.Uri uri = android.net.Uri.parse("content://local/videos/" + n);
            activity.getContentResolver().takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION);
            files.putString("file:" + EpisodeFiles.key(title) + ":" + n, uri.toString());
        }
        files.commit();
        org.json.JSONObject stale = new org.json.JSONObject(EpisodeFiles.describe(title, 91)).put("episode", 7);
        activity.getPreferences(Context.MODE_PRIVATE).edit().putString("history",
                new org.json.JSONArray().put(stale).toString()).commit();
        controller.pause().stop().start().resume().visible();
        tap("Загрузки");
        tap("Каталог");
        await("Серия 91");
        assertNull(find(root, "Серия 7"));
        tap(title.title + ", ReelShort · С устройства");
        await("Серий: 91");
        assertNotNull(find(root, "Серия 5"));
        assertNotNull(find(root, "Серия 91, платная"));
        assertNotNull(find(root, "Серия 6"));
        assertNotNull(find(root, "Серия 90, платная"));
        assertNull(find(root, "Скачать сериал полностью"));
        assertNotNull(find(root, "Продолжить · серия 91"));
        assertTrue(find(root, "Серия 5").performLongClick());
        await("Серия 5, просмотрена");
        assertNotNull(find(root, "Продолжить · серия 91"));
        screenshot("sparse-episodes");
        assertTrue(find(root, "Серия 91, платная").performLongClick());
        await("Смотреть · серия 5");
        activity.onBackPressed();
        await("Что посмотреть");
        assertNull(find(root, "Продолжить просмотр"));
        assertNull(Shadows.shadowOf(activity).getNextStartedActivity());
    }

    @Test public void oldCatalogOnlyHistoryCannotBecomeAResumeButton() throws Exception {
        VibeSource.Drama title = ReelSource.loadCatalog().get(0);
        org.json.JSONObject row = new org.json.JSONObject(EpisodeFiles.describe(title, 91)).put("episode", 91);
        String history = new org.json.JSONArray().put(row).toString();
        activity.getPreferences(Context.MODE_PRIVATE).edit().putString("history", history).commit();
        tap("История");
        tap(title.title);
        await("Серий: 91");
        assertNotNull(find(root, "Серия 91, платная"));
        assertNull(find(root, "Продолжить · серия 91"));
        activity.onBackPressed();
        tap("Каталог");
        assertNull(find(root, "Продолжить просмотр"));
        assertEquals(history, activity.getPreferences(Context.MODE_PRIVATE).getString("history", ""));
    }

    private android.widget.GridLayout grid(View view) {
        if (view instanceof android.widget.GridLayout found) return found;
        if (view instanceof ViewGroup group) for (int i = 0; i < group.getChildCount(); i++) {
            android.widget.GridLayout nested = grid(group.getChildAt(i));
            if (nested != null) return nested;
        }
        return null;
    }

    @Test public void allFiveOriginalCatalogsKeepTheirContinuousGrid() throws Exception {
        VibeSource.Drama[] titles = {
                ReferenceCards.titles("vibeshort", null).get(0),
                ReelSource.loadCatalog().get(0),
                new VibeSource.Drama("mlkgXXTTqY", "", "Система подарила мне трёх девушек", "", "", "ru", "dramawave"),
                new VibeSource.Drama("214902418", "", "Богиня из супермаркета", "", "", "ru", "moboreels"),
                ReferenceCards.titles("shortmax", null).get(3)
        };
        int[] totals = {30, 91, 30, 50, 36};
        org.json.JSONArray bookmarks = new org.json.JSONArray();
        for (VibeSource.Drama title : titles) bookmarks.put(new org.json.JSONObject(EpisodeFiles.describe(title, 1)));
        activity.getPreferences(Context.MODE_PRIVATE).edit().putString("bookmarks", bookmarks.toString()).commit();
        tap("Закладки");
        for (int i = 0; i < titles.length; i++) {
            tap(titles[i].title);
            if (totals[i] == 0) {
                await("Нет видео для просмотра в приложении");
                assertNull(grid(root));
            } else {
                await("Серий: " + totals[i]);
                assertEquals(titles[i].source, totals[i], grid(root).getChildCount());
                assertNotNull(find(root, "1"));
                assertNotNull(find(root, Integer.toString(totals[i])));
                if (i == 4) {
                    assertNotNull(find(root, "Серия 7"));
                    assertNotNull(find(root, "Серия 8, платная"));
                    screenshot("shortmax-original-grid");
                }
                if (i == 2 || i == 3) assertNull(find(root, "$"));
                assertNull(find(root, "1–30"));
            }
            assertNull(find(root, "Скачать сериал полностью"));
            assertNull(find(root, "Смотреть · серия 1"));
            assertNull(Shadows.shadowOf(activity).getNextStartedActivity());
            activity.onBackPressed();
            await("Закладки");
        }
    }

    @Test public void officialCatalogsUseCachedPublicNumbersAndExplicitExternalActions() throws Exception {
        VibeSource.Drama ivi = new VibeSource.Drama("ya-polyubil-devushku-s-kavkaza",
                "https://www.ivi.tv/watch/ya-polyubil-devushku-s-kavkaza", "Моя кавказская любовь",
                "", "", "ru", "ivi");
        VibeSource.Drama stories = new VibeSource.Drama("roman-bez-pamyati",
                "https://stories.show/app/projects/roman-bez-pamyati", "Роман без памяти",
                "", "", "ru", "stories");
        registerBrowser(ivi.slug);
        registerBrowser(stories.slug);
        org.json.JSONArray bookmarks = new org.json.JSONArray();
        EpisodeListCache cache = new EpisodeListCache(activity.getCacheDir());
        for (VibeSource.Drama title : new VibeSource.Drama[]{ivi, stories}) {
            bookmarks.put(new org.json.JSONObject(EpisodeFiles.describe(title, 1)));
            java.util.ArrayList<Integer> numbers = new java.util.ArrayList<>();
            int total = "ivi".equals(title.source) ? 6 : 67;
            for (int number = 1; number <= total; number++) numbers.add(number);
            cache.write(title, numbers);
        }
        activity.getPreferences(Context.MODE_PRIVATE).edit().putString("bookmarks", bookmarks.toString()).commit();
        tap("Закладки");
        tap(ivi.title);
        await("Серий: 6");
        assertEquals(6, grid(root).getChildCount());
        assertNotNull(find(root, "Серия 6, Иви"));
        assertNull(find(root, "Нет видео для просмотра в приложении"));
        assertNull(Shadows.shadowOf(activity).getNextStartedActivity());
        screenshot("ivi-official-grid");
        tap("Серия 2, Иви");
        android.app.AlertDialog prompt = org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();
        assertNotNull(prompt);
        assertTrue(Shadows.shadowOf(prompt).getMessage().toString().contains("страница сериала на Иви"));
        assertNull(Shadows.shadowOf(activity).getNextStartedActivity());
        prompt.getButton(android.app.AlertDialog.BUTTON_POSITIVE).performClick();
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        android.content.Intent opened = Shadows.shadowOf(activity).getNextStartedActivity();
        assertNotNull("Последнее сообщение: " + org.robolectric.shadows.ShadowToast.getTextOfLatestToast(), opened);
        assertEquals(android.content.Intent.ACTION_VIEW, opened.getAction());
        assertEquals(ivi.slug, opened.getDataString());
        assertTrue(opened.getCategories().contains(android.content.Intent.CATEGORY_BROWSABLE));
        assertEquals("[]", activity.getPreferences(Context.MODE_PRIVATE).getString("history", "[]"));
        activity.onBackPressed();
        await("Закладки");
        tap(stories.title);
        await("Серий: 67");
        assertEquals(67, grid(root).getChildCount());
        assertNotNull(find(root, "Серия 67, Сторис"));
        assertNull(find(root, "1–30"));
        screenshot("stories-official-grid");
        tap("Смотреть на Сторис");
        opened = Shadows.shadowOf(activity).getNextStartedActivity();
        assertEquals(android.content.Intent.ACTION_VIEW, opened.getAction());
        assertEquals(stories.slug, opened.getDataString());
        assertNull(Shadows.shadowOf(activity).getNextStartedActivity());
    }

    private void registerBrowser(String url) {
        android.content.Intent intent = new android.content.Intent(android.content.Intent.ACTION_VIEW,
                android.net.Uri.parse(url)).addCategory(android.content.Intent.CATEGORY_BROWSABLE);
        android.content.pm.ResolveInfo browser = new android.content.pm.ResolveInfo();
        browser.activityInfo = new android.content.pm.ActivityInfo();
        browser.activityInfo.packageName = "test.browser";
        browser.activityInfo.name = "BrowserActivity";
        browser.filter = new android.content.IntentFilter(android.content.Intent.ACTION_VIEW);
        browser.filter.addCategory(android.content.Intent.CATEGORY_DEFAULT);
        browser.filter.addCategory(android.content.Intent.CATEGORY_BROWSABLE);
        browser.filter.addDataScheme("https");
        Shadows.shadowOf(activity.getPackageManager()).addResolveInfoForIntent(intent, browser);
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
