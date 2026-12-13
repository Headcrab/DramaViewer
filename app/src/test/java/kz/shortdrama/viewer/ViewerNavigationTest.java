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

    @Test public void legacyGridIncludesAllEpisodesWithoutFilePickerOrExternalLinks() throws Exception {
        VibeSource.Drama title = ReelSource.referenceTitles().get(0);
        cacheNumbers(title, 91);
        activity.getPreferences(Context.MODE_PRIVATE).edit().putString("bookmarks",
                new org.json.JSONArray().put(new org.json.JSONObject(DramaIdentity.describe(title, 91))).toString()).commit();
        tap("Закладки");
        tap(title.title);
        await("Серий: 91");
        assertNull(find(root, "Скачать сериал полностью"));
        assertNotNull(find(root, "Смотреть · серия 1"));
        assertNotNull(find(root, "Серия 1"));
        assertNotNull(find(root, "Серия 9"));
        assertNotNull(find(root, "Серия 10"));
        assertNotNull(find(root, "Серия 91"));
        assertNull(find(root, "1–30"));
        assertNull(find(root, "91–91"));
        assertEquals(91, grid(root).getChildCount());
        assertEquals(6, grid(root).getColumnCount());
        assertNull(find(root, "Добавить своё видео"));
        assertNull(find(root, "Заменить файл"));
        assertNull(Shadows.shadowOf(activity).getNextStartedActivity());
        assertEquals("[]", activity.getPreferences(Context.MODE_PRIVATE).getString("history", "[]"));
        screenshot("reelshort-full-index");
    }

    @Test public void onlineCatalogHistoryCreatesResumeWithoutLocalFiles() throws Exception {
        VibeSource.Drama title = ReelSource.referenceTitles().get(0);
        cacheNumbers(title, 91);
        org.json.JSONObject row = new org.json.JSONObject(DramaIdentity.describe(title, 91)).put("episode", 91);
        String history = new org.json.JSONArray().put(row).toString();
        activity.getPreferences(Context.MODE_PRIVATE).edit().putString("history", history).commit();
        tap("История");
        tap(title.title);
        await("Серий: 91");
        assertNotNull(find(root, "Серия 91"));
        assertNotNull(find(root, "Продолжить · серия 91"));
        assertNull(find(root, "Добавить своё видео"));
        activity.onBackPressed();
        tap("Каталог");
        assertNotNull(find(root, "Продолжить просмотр"));
        assertEquals(history, activity.getPreferences(Context.MODE_PRIVATE).getString("history", ""));
    }

    @Test public void continueCardRecognizesOnlineTitlesOutsideTheBundledList() throws Exception {
        VibeSource.Drama title = new VibeSource.Drama("987654321", "", "Драма из сети", "", "", "ru", "vibeshort");
        cacheNumbers(title, 15);
        org.json.JSONObject item = new org.json.JSONObject(DramaIdentity.describe(title, 15)).put("episode", 8);
        activity.getPreferences(Context.MODE_PRIVATE).edit()
                .putString("history", new org.json.JSONArray().put(item).toString()).commit();
        tap("История");
        tap("Каталог");
        await("Продолжить просмотр");
        assertNotNull(find(root, "Серия 8"));
        assertNull(find(root, "Серия 8 из 15"));
    }

    private void cacheNumbers(VibeSource.Drama title, int total) {
        java.util.ArrayList<Integer> numbers = new java.util.ArrayList<>();
        for (int number = 1; number <= total; number++) numbers.add(number);
        new EpisodeListCache(activity.getCacheDir()).write(title, numbers);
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
                ReelSource.referenceTitles().get(0),
                new VibeSource.Drama("mlkgXXTTqY", "", "Система подарила мне трёх девушек", "", "", "ru", "dramawave"),
                new VibeSource.Drama("214902418", "", "Богиня из супермаркета", "", "", "ru", "moboreels"),
                ReferenceCards.titles("shortmax", null).get(3)
        };
        int[] totals = {30, 91, 30, 50, 36};
        org.json.JSONArray bookmarks = new org.json.JSONArray();
        for (int i = 0; i < titles.length; i++) {
            cacheNumbers(titles[i], totals[i]);
            bookmarks.put(new org.json.JSONObject(DramaIdentity.describe(titles[i], 1)));
        }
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
                    assertNotNull(find(root, "Серия 8"));
                    screenshot("shortmax-original-grid");
                }
                assertNull(find(root, "$"));
                assertNull(find(root, "1–30"));
            }
            assertNull(find(root, "Скачать сериал полностью"));
            assertNotNull(find(root, "Смотреть · серия 1"));
            assertNull(find(root, "Добавить своё видео"));
            assertNull(Shadows.shadowOf(activity).getNextStartedActivity());
            activity.onBackPressed();
            await("Закладки");
        }
    }

    @Test public void alternativesAndStoriesPlayerRequireExplicitClicks() throws Exception {
        VibeSource.Drama ivi = new VibeSource.Drama("probivaya-lyod", "https://www.ivi.tv/watch/probivaya-lyod",
                "Пробивая лёд", "", "", "ru", "ivi");
        VibeSource.Drama stories = new VibeSource.Drama("example", "https://stories.show/projects/example",
                "ПРОБИВАЯ  ЛЕД", "", "", "ru", "stories", "94");
        String reel = "https://www.reelshort.com/ru/movie/пробивая-лёд-66996eb4edbf48944f029b0b";
        String player = "https://stories.show/app/project?projectId=94";
        registerBrowser(reel);
        String first = ivi.slug + "/571316";
        new EpisodeListCache(activity.getCacheDir()).writeOfficial(ivi,
                java.util.Collections.singletonList(new VibeSource.Episode(1, false, first)));
        new CatalogCache(activity.getCacheDir()).write("stories", new CatalogCache.Snapshot(
                java.util.Collections.singletonList(stories), System.currentTimeMillis()));
        activity.getPreferences(Context.MODE_PRIVATE).edit().putString("bookmarks",
                "[" + DramaIdentity.describe(ivi, 1) + "]").commit();
        tap("Закладки");
        tap(ivi.title);
        await("Такое же название · Сторис");
        screenshot("ivi-alternatives");
        assertNull(Shadows.shadowOf(activity).getNextStartedActivity());
        tap("Серия 1, Иви");
        assertInternalPlayer(first);
        tap("Открыть сайт ReelShort");
        assertEquals(reel, Shadows.shadowOf(activity).getNextStartedActivity().getDataString());
        tap("Такое же название · Сторис");
        tap("Смотреть в приложении");
        assertInternalPlayer(player);
        assertEquals("[]", activity.getPreferences(Context.MODE_PRIVATE).getString("history", "[]"));
    }

    @Test public void officialCatalogsUseInternalPlayerEvenWithoutEpisodeLinks() throws Exception {
        VibeSource.Drama ivi = new VibeSource.Drama("ya-polyubil-devushku-s-kavkaza",
                "https://www.ivi.tv/watch/ya-polyubil-devushku-s-kavkaza", "Моя кавказская любовь",
                "", "", "ru", "ivi");
        VibeSource.Drama stories = new VibeSource.Drama("roman-bez-pamyati",
                "https://stories.show/app/projects/roman-bez-pamyati", "Роман без памяти",
                "", "", "ru", "stories");
        org.json.JSONArray bookmarks = new org.json.JSONArray();
        EpisodeListCache cache = new EpisodeListCache(activity.getCacheDir());
        for (VibeSource.Drama title : new VibeSource.Drama[]{ivi, stories}) {
            bookmarks.put(new org.json.JSONObject(DramaIdentity.describe(title, 1)));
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
        assertInternalPlayer(ivi.slug);
        assertEquals("[]", activity.getPreferences(Context.MODE_PRIVATE).getString("history", "[]"));
        activity.onBackPressed();
        await("Закладки");
        tap(stories.title);
        await("Серий: 67");
        assertEquals(67, grid(root).getChildCount());
        assertNotNull(find(root, "Серия 67, Сторис"));
        assertNull(find(root, "1–30"));
        screenshot("stories-official-grid");
        tap("Серия 67, Сторис");
        assertInternalPlayer(stories.slug);
    }

    private void assertInternalPlayer(String url) {
        android.content.Intent opened = Shadows.shadowOf(activity).getNextStartedActivity();
        assertNotNull(opened);
        assertEquals(new android.content.ComponentName(activity, OfficialPlayerActivity.class), opened.getComponent());
        assertNotEquals(android.content.Intent.ACTION_VIEW, opened.getAction());
        assertFalse(opened.hasCategory(android.content.Intent.CATEGORY_BROWSABLE));
        assertEquals(url, opened.getDataString());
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
