package kz.shortdrama.viewer;

import android.app.AlertDialog;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.Toast;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.widget.SeekBar;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.media3.common.MediaItem;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.source.MediaSource;
import androidx.media3.ui.PlayerView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

@UnstableApi
public final class MainActivity extends ViewerUi {
    private static final String WATCH_NOW = "watch_now";
    private static final List<String> CATALOG_SOURCES = Arrays.asList(
            WATCH_NOW, OpenFilms.SOURCE, "vibeshort", "ivi", "stories", "shortmax", "moboreels", "dramawave", "reelshort");
    private static final int PICK_EPISODE = 240;
    private EpisodeFiles episodesOnDevice;
    private String pendingTitle;
    private int pendingNumber;
    private final ExecutorService io = Executors.newFixedThreadPool(5);
    private final ExecutorService transfers = Executors.newSingleThreadExecutor();
    private WatchOrder order;
    private OfflineStore offline;
    private DownloadPanel downloads;
    private ScrollView catalogScroll;
    private int catalogScrollY;
    private int playingNumber;
    private VibeSource.Drama playingDrama;
    private boolean compact;
    private int resumeCatalogScroll;
    private final LinkedHashMap<String, VibeSource.Drama> results = new LinkedHashMap<>();
    private final LinkedHashMap<String, Integer> catalogPages = new LinkedHashMap<>();
    private final LinkedHashSet<String> failedCatalogSources = new LinkedHashSet<>();
    private final ArrayList<Future<?>> catalogRequests = new ArrayList<>();
    private CatalogCache catalogCache;
    private EpisodeListCache listCache;
    private CatalogCache.Snapshot catalogSnapshot;
    private int visibleCatalogRows;
    private boolean catalogRefreshFailed;
    private LinearLayout body;
    private LinearLayout resultList;
    private LinearLayout resultFooter;
    private EditText search;
    private ExoPlayer player;
    private NextEpisodePreloader nextEpisodePreloader;
    private VibeSource.Drama selected;
    private String query = "";
    private String section = "catalog";
    private String previousSection = "catalog";
    private String source = WATCH_NOW;
    private int pendingCatalogPages;
    private volatile int generation;
    private boolean loading;
    private boolean foreground;
    private Runnable pendingSearch;
    private int episodeIndex;
    private float touchX, touchY;
    private boolean canSwipeVideo;
    private boolean playerFullscreen;
    private Runnable updatePlayerLayout;
    private TextView speedIndicator;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        nextEpisodePreloader = new NextEpisodePreloader(this, io);
        catalogCache = new CatalogCache(getCacheDir());
        listCache = new EpisodeListCache(getCacheDir());
        offline = new OfflineStore(this);
        episodesOnDevice = new EpisodeFiles(this);
        transfers.execute(offline::recover);
        downloads = new DownloadPanel(this, offline, new DownloadPanel.Actions() {
            @Override public void play(OpenFilms.Film film) {
                if (section.equals("drama") && selected != null && selected.id.equals(film.drama.id)) {
                    MainActivity.this.play(selected, film.number);
                } else {
                    showDrama(film.drama, film.number);
                }
            }
            @Override public void browse() {
                source = OpenFilms.SOURCE;
                query = "";
                catalogScrollY = 0;
                getPreferences(MODE_PRIVATE).edit().putString("selected_shelf_v2", source).apply();
                showCatalog();
                loadResults(true);
            }
            @Override public void notify(String message) { toast(message); }
            @Override public void work(Runnable task) { transfers.execute(task); }
        });
        compact = getPreferences(MODE_PRIVATE).getBoolean("compact_cards", false);
        // Start on playable titles once after migration; preserve subsequent explicit choices.
        source = getPreferences(MODE_PRIVATE).getString("selected_shelf_v2", WATCH_NOW);
        if (!CATALOG_SOURCES.contains(source)) source = WATCH_NOW;
        if (state != null) {
            pendingTitle = state.getString("pendingTitle");
            pendingNumber = state.getInt("pendingNumber");
            query = state.getString("query", "");
            resumeCatalogScroll = state.getInt("scroll", 0);
        }
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);
        // A touch-mode EditText must not summon the keyboard on an ordinary catalog launch.
        root.setFocusableInTouchMode(true);
        root.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            if (playerFullscreen) {
                view.setPadding(0, 0, 0, 0);
            } else {
                view.setPadding(insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(),
                        insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
            }
            return insets;
        });
        setContentView(root);
        String initial = state == null ? "catalog" : state.getString("section", "catalog");
        if ("downloads".equals(initial)) showDownloads();
        else if ("saved".equals(initial)) showSaved();
        else if ("history".equals(initial)) showHistory();
        else {
            showCatalog();
            loadResults(true);
        }
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putString("pendingTitle", pendingTitle);
        out.putInt("pendingNumber", pendingNumber);
        out.putString("query", query);
        out.putString("section", section);
        out.putInt("scroll", "catalog".equals(section) && catalogScroll != null ? catalogScroll.getScrollY() : catalogScrollY);
    }

    private void toast(String message) {
        main.post(() -> {
            if (!isDestroyed() && !isFinishing()) Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
        });
    }

    private boolean playable(VibeSource.Drama drama, VibeSource.Episode entry) {
        return entry != null && (episodesOnDevice.find(drama, entry.number) != null
                || EpisodeRoutes.nativePlayer(drama, entry));
    }

    private boolean devicePlayback(VibeSource.Drama drama, int number) {
        return episodesOnDevice.find(drama, number) != null || offline.ready(OpenFilms.find(drama, number));
    }

    private void addDeviceEpisode(VibeSource.Drama drama) {
        // Separate, explicit action. A missing stream must never launch a file picker.
        EditText input = new EditText(this);
        input.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        input.setHint("Номер серии");
        input.setSingleLine(true);
        input.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(4)});
        int limit = ReferenceCards.limit(drama);
        if (limit <= 0) limit = EpisodeIndex.MAX;
        int maximum = limit;
        LinearLayout fields = column();
        fields.setPadding(dp(22), dp(8), dp(22), 0);
        fields.addView(input);
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle("Добавить своё видео")
                .setMessage("Укажите номер серии для файла с устройства. Оригинал останется на месте.")
                .setView(fields).setNegativeButton("Отмена", null)
                .setPositiveButton("Выбрать видео", null).create();
        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            int number;
            try { number = Integer.parseInt(input.getText().toString()); }
            catch (NumberFormatException missing) { number = 0; }
            if (number < 1 || number > maximum) {
                input.setError("Укажите номер от 1 до " + maximum);
                return;
            }
            dialog.dismiss();
            if (episodesOnDevice.find(drama, number) != null) manageFile(drama, number);
            else chooseEpisodeFile(drama, number);
        }));
        dialog.show();
    }

    private void manageFile(VibeSource.Drama drama, int number) {
        new AlertDialog.Builder(this).setTitle("Файл серии " + number)
                .setMessage("Привязка действует только в DramaViewer. Сам файл останется на устройстве.")
                .setPositiveButton("Заменить", (dialog, which) -> chooseEpisodeFile(drama, number))
                .setNeutralButton("Отвязать", (dialog, which) -> {
                    releasePlayer();
                    episodesOnDevice.detach(drama, number);
                    getPreferences(MODE_PRIVATE).edit().remove(positionKey(drama, number)).apply();
                    showDrama(drama);
                    toast("Файл отвязан");
                })
                .setNegativeButton("Закрыть", null).show();
    }

    @SuppressWarnings("deprecation")
    private void chooseEpisodeFile(VibeSource.Drama drama, int number) {
        int expected = ReferenceCards.limit(drama);
        if (number < 1 || number > (expected > 0 ? expected : EpisodeIndex.MAX)
                || OpenFilms.SOURCE.equals(drama.source)) return;
        pendingTitle = EpisodeFiles.describe(drama, Math.max(expected, number));
        pendingNumber = number;
        try { startActivityForResult(EpisodeFiles.picker(), PICK_EPISODE); }
        catch (android.content.ActivityNotFoundException | SecurityException error) {
            pendingTitle = null;
            toast("Android не может открыть выбор видео");
        }
    }

    @Override @SuppressWarnings("deprecation")
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != PICK_EPISODE || pendingTitle == null) return;
        String title = pendingTitle;
        int number = pendingNumber;
        pendingTitle = null;
        pendingNumber = 0;
        if (resultCode != RESULT_OK || data == null || data.getData() == null) return;
        VibeSource.Drama drama = EpisodeFiles.parse(title);
        if (drama == null) return;
        int current = generation;
        Uri uri = data.getData();
        transfers.execute(() -> {
            try {
                episodesOnDevice.attach(drama, number, new JSONObject(title).getInt("total"), uri);
                main.post(() -> {
                    if (isDestroyed() || isFinishing()) return;
                    // releaseVideo persists the last frame. Discard that position *after* releasing
                    // the previous document, so a replacement begins at 0 rather than mid-scene.
                    if (current == generation && playingDrama != null && playingNumber == number
                            && EpisodeFiles.key(playingDrama).equals(EpisodeFiles.key(drama))) releaseVideo();
                    getPreferences(MODE_PRIVATE).edit().remove(positionKey(drama, number)).apply();
                    if (current != generation) { toast("Видео доступно в загрузках"); return; }
                    // Rebuild the filtered order, including a newly linked sparse number.
                    showDrama(selected != null && EpisodeFiles.key(selected).equals(EpisodeFiles.key(drama))
                            ? selected : drama, number);
                });
            } catch (IOException | SecurityException | IllegalArgumentException | org.json.JSONException invalid) {
                toast("Не удалось открыть видео. Выберите доступный файл с устройства.");
            }
        });
    }

    private String catalogLabel(VibeSource.Drama drama) {
        String label = sourceName(drama.source);
        if (OpenFilms.SOURCE.equals(drama.source)) return label;
        return label + (episodesOnDevice.hasTitle(drama) ? " · С устройства"
                : PublishedEpisodes.supports(drama.source) || OfficialEpisodes.supports(drama.source)
                ? " · Серии" : " · Карточка");
    }

    private void leavePage() {
        if (catalogScroll != null && "catalog".equals(section)) catalogScrollY = catalogScroll.getScrollY();
        if (pendingSearch != null) main.removeCallbacks(pendingSearch);
        pendingSearch = null;
        cancelCatalogRequests();
        ++generation;
        hideKeyboard();
        releasePlayer();
    }

    private void hideKeyboard() {
        if (search == null || !search.isAttachedToWindow()) return;
        InputMethodManager keyboard = getSystemService(InputMethodManager.class);
        if (keyboard != null) keyboard.hideSoftInputFromWindow(search.getWindowToken(), 0);
        search.clearFocus();
    }

    private void navigation() {
        LinearLayout bar = row();
        bar.setBackgroundColor(PANEL);
        addTab(bar, "Каталог", R.drawable.ic_catalog, "catalog".equals(section), v -> {
            if ("catalog".equals(section)) catalogScroll.smoothScrollTo(0, 0);
            else returnToCatalog();
        });
        addTab(bar, "Закладки", R.drawable.ic_bookmark, "saved".equals(section), v -> showSaved());
        addTab(bar, "История", R.drawable.ic_history, "history".equals(section), v -> showHistory());
        addTab(bar, "Загрузки", R.drawable.ic_offline, "downloads".equals(section), v -> showDownloads());
        root.addView(bar, new LinearLayout.LayoutParams(-1, -2));
    }

    private void showDownloads() {
        leavePage();
        section = "downloads";
        selected = null;
        base("Загрузки", false);
        LinearLayout list = paddedList();
        List<VibeSource.Drama> linked = episodesOnDevice.titles();
        if (!linked.isEmpty()) {
            list.addView(text("Видео с устройства", 18, Color.WHITE, true));
            addGap(list, 8);
            for (VibeSource.Drama drama : linked) addDrama(list, drama);
            addGap(list, 8);
        }
        downloads.library(list);
        navigation();
    }

    private void returnToCatalog() {
        boolean reload = loading || results.isEmpty();
        loading = false;
        showCatalog();
        if (reload) loadResults(true);
        else if (query.isEmpty()) refreshBrowseCatalog(false);
    }

    private void showCatalog() {
        leavePage();
        section = "catalog";
        selected = null;
        LinearLayout toolbar = base("DramaViewer", false);
        root.requestFocus();
        ImageButton mode = iconButton(compact ? R.drawable.ic_catalog : R.drawable.ic_list, compact ? "Постеры" : "Списком");
        mode.setOnClickListener(v -> {
            compact = !compact;
            getPreferences(MODE_PRIVATE).edit().putBoolean("compact_cards", compact).apply();
            mode.setImageResource(compact ? R.drawable.ic_catalog : R.drawable.ic_list);
            mode.setContentDescription(compact ? "Постеры" : "Списком");
            mode.setTooltipText(mode.getContentDescription());
            renderResults();
            catalogScroll.scrollTo(0, 0);
        });
        toolbar.addView(mode, new LinearLayout.LayoutParams(dp(48), dp(48)));
        ImageButton refresh = iconButton(R.drawable.ic_refresh, "Обновить");
        refresh.setOnClickListener(v -> {
            if (loading) return;
            if (query.isEmpty()) refreshBrowseCatalog(true);
            else loadResults(true);
        });
        toolbar.addView(refresh, new LinearLayout.LayoutParams(dp(48), dp(48)));

        LinearLayout controls = column();
        controls.setPadding(dp(16), dp(3), dp(16), dp(4));
        LinearLayout searchBar = new LinearLayout(this);
        searchBar.setGravity(Gravity.CENTER_VERTICAL);
        searchBar.setBackground(background(SURFACE, 16));
        search = new EditText(this);
        search.setId(R.id.catalog_search);
        search.setSingleLine(true);
        search.setSaveEnabled(false);
        search.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        search.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(256)});
        search.setOnEditorActionListener((v, action, event) -> {
            if (action != EditorInfo.IME_ACTION_SEARCH) return false;
            hideKeyboard();
            if (pendingSearch != null) {
                main.removeCallbacks(pendingSearch);
                pendingSearch = null;
                loadResults(true);
            }
            return true;
        });
        search.setTextColor(Color.WHITE);
        search.setHintTextColor(MUTED);
        search.setHint("Поиск по всем источникам");
        search.setTextSize(15);
        search.setPadding(dp(12), 0, 0, 0);
        search.setCompoundDrawablePadding(dp(8));
        search.setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_search, 0, 0, 0);
        search.setCompoundDrawableTintList(ColorStateList.valueOf(MUTED));
        search.setBackgroundColor(Color.TRANSPARENT);
        search.setText(query);
        searchBar.addView(search, new LinearLayout.LayoutParams(0, dp(48), 1));
        ImageButton clearSearch = iconButton(R.drawable.ic_clear, "Очистить поиск");
        clearSearch.setOnClickListener(v -> search.setText(""));
        clearSearch.setVisibility(query.isEmpty() ? View.INVISIBLE : View.VISIBLE);
        searchBar.addView(clearSearch, new LinearLayout.LayoutParams(dp(48), dp(48)));
        controls.addView(searchBar);

        HorizontalScrollView sourceStrip = new HorizontalScrollView(this);
        sourceStrip.setFillViewport(true);
        sourceStrip.setHorizontalScrollBarEnabled(false);
        sourceStrip.setVisibility(query.isEmpty() ? View.VISIBLE : View.GONE);
        LinearLayout sources = new LinearLayout(this);
        sources.setGravity(Gravity.CENTER_VERTICAL);
        for (String value : CATALOG_SOURCES) {
            boolean active = source.equals(value);
            Button item = button(sourceName(value));
            item.setSingleLine(true);
            item.setTextSize(14);
            item.setMinWidth(0);
            item.setMinimumWidth(0);
            item.setTextColor(active ? INK : MUTED);
            item.setSelected(active);
            item.setMinWidth(dp(48));
            item.setBackground(new android.graphics.drawable.InsetDrawable(
                    touchBackground(active ? ACCENT : PANEL, 17), dp(2), dp(7), dp(3), dp(7)));
            item.setPadding(dp(16), 0, dp(16), 0);
            item.setOnClickListener(v -> selectSource(value));
            sources.addView(item, new LinearLayout.LayoutParams(-2, dp(48), 1));
            if (active) sourceStrip.post(() -> {
                if (item.getRight() > sourceStrip.getWidth()) sourceStrip.scrollTo(item.getLeft(), 0);
            });
        }
        sourceStrip.addView(sources, new FrameLayout.LayoutParams(-1, -1));
        LinearLayout.LayoutParams sourceParams = new LinearLayout.LayoutParams(-1, dp(48));
        sourceParams.topMargin = dp(4);
        controls.addView(sourceStrip, sourceParams);
        root.addView(controls);
        ScrollView scroll = new ScrollView(this);
        catalogScroll = scroll;
        scroll.setVerticalScrollBarEnabled(false);
        body = column();
        body.setPadding(dp(16), 0, dp(16), dp(16));
        scroll.addView(body);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        navigation();
        if (catalogScrollY > 0) scroll.post(() -> scroll.scrollTo(0, catalogScrollY));
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                catalogScrollY = 0;
                scroll.scrollTo(0, 0);
                query = s.toString().trim();
                sourceStrip.setVisibility(query.isEmpty() ? View.VISIBLE : View.GONE);
                clearSearch.setVisibility(s.length() == 0 ? View.INVISIBLE : View.VISIBLE);
                if (pendingSearch != null) main.removeCallbacks(pendingSearch);
                ++generation;
                loading = true;
                results.clear();
                renderResults();
                pendingSearch = () -> { pendingSearch = null; loadResults(true); };
                main.postDelayed(pendingSearch, 400);
            }
            public void afterTextChanged(Editable e) { }
        });
        renderResults();
    }

    private String sourceName(String value) {
        switch (value) {
            case WATCH_NOW: return "Что посмотреть";
            case "reelshort": return "ReelShort";
            case "dramawave": return "DramaWave";
            case "moboreels": return "MoboReels";
            case "dramabox": return "DramaBox";
            case "shortmax": return "ShortMax";
            case "ivi": return "Иви";
            case "stories": return "Сторис";
            case OpenFilms.SOURCE: return "Короткий метр";
            default: return "VibeShort";
        }
    }

    private void selectSource(String value) {
        if (source.equals(value)) return;
        if (pendingSearch != null) main.removeCallbacks(pendingSearch);
        source = value;
        catalogScroll.scrollTo(0, 0);
        getPreferences(MODE_PRIVATE).edit().putString("selected_shelf_v2", source).apply();
        showCatalog();
        loadResults(true);
    }

    private void loadResults(boolean reset) {
        if (!section.equals("catalog")) return;
        if (query.isEmpty()) {
            if (reset) {
                catalogSnapshot = null;
                visibleCatalogRows = Math.max(ReelSource.PAGE_SIZE, columns() * 4);
                catalogRefreshFailed = false;
                loading = false;
                results.clear();
                renderResults();
                refreshBrowseCatalog(false);
            } else if (catalogSnapshot != null) {
                int previous = visibleCatalogRows;
                visibleCatalogRows += ReelSource.PAGE_SIZE;
                appendBrowseRows(previous);
                renderResultFooter();
            }
            return;
        }
        if (reset) {
            results.clear();
            catalogPages.clear();
            failedCatalogSources.clear();
            // Render known playable results before dispatching optional catalog requests.
            String needle = OfficialCatalog.normalize(query);
            for (VibeSource.Drama drama : watchNow()) {
                if (OfficialCatalog.normalize(drama.title).contains(needle)) {
                    results.putIfAbsent(drama.source + ":" + drama.id, drama);
                }
            }
            catalogPages.put("reelshort", 1);
            for (String provider : CATALOG_SOURCES) {
                if (!WATCH_NOW.equals(provider) && !OpenFilms.SOURCE.equals(provider)) catalogPages.put(provider, 1);
            }
            loading = true;
            renderResults();
        }
        requestCatalogPages(false);
    }

    private List<VibeSource.Drama> watchNow() {
        List<VibeSource.Drama> titles = episodesOnDevice.titles();
        titles.addAll(OpenFilms.TITLES);
        return titles;
    }

    private boolean hasNetwork() {
        android.net.ConnectivityManager service = getSystemService(android.net.ConnectivityManager.class);
        return service != null && service.getActiveNetwork() != null;
    }

    private void refreshBrowseCatalog(boolean force) {
        if (!section.equals("catalog") || !query.isEmpty() || loading) return;
        long now = System.currentTimeMillis();
        if (WATCH_NOW.equals(source) || OpenFilms.SOURCE.equals(source) || "reelshort".equals(source)) {
            // The watch shelf never waits for a network call and never writes device titles to disk cache.
            cancelCatalogRequests();
            List<VibeSource.Drama> titles = WATCH_NOW.equals(source) ? watchNow()
                    : OpenFilms.SOURCE.equals(source) ? OpenFilms.TITLES : ReelSource.loadCatalog();
            acceptBrowseCatalog(++generation, new CatalogCache.Snapshot(titles, now));
            return;
        }
        if (!force && catalogSnapshot != null && catalogSnapshot.isFresh(now)) return;
        if (catalogSnapshot != null && !catalogSnapshot.isUsable(now)) displayBrowseCatalog(null);
        cancelCatalogRequests();
        int request = ++generation;
        String provider = source;
        boolean showSaved = catalogSnapshot == null;
        loading = true;
        catalogRefreshFailed = false;
        renderResultFooter();
        catalogRequests.add(io.submit(() -> {
            CatalogCache.Snapshot saved = catalogCache.read(provider, System.currentTimeMillis());
            if (request != generation) return;
            if (ReferenceCards.supports(provider)) {
                CatalogCache.Snapshot reference = new CatalogCache.Snapshot(ReferenceCards.titles(provider, saved), now);
                main.post(() -> acceptBrowseCatalog(request, reference));
                return;
            }
            if (!hasNetwork() || (!force && saved != null && saved.isFresh(System.currentTimeMillis()))) {
                main.post(() -> acceptBrowseCatalog(request, saved));
                return;
            }
            if (showSaved && saved != null) {
                main.post(() -> {
                    if (request != generation || !section.equals("catalog")) return;
                    displayBrowseCatalog(saved);
                    renderResultFooter();
                });
            }
            try {
                List<VibeSource.Drama> dramas = browseCatalog(provider);
                CatalogCache.Snapshot fresh = new CatalogCache.Snapshot(dramas, System.currentTimeMillis());
                if (request == generation && !Thread.currentThread().isInterrupted()) {
                    catalogCache.write(provider, fresh);
                }
                main.post(() -> acceptBrowseCatalog(request, fresh));
            } catch (Exception error) {
                main.post(() -> acceptBrowseCatalog(request, null));
            }
        }));
    }

    private void acceptBrowseCatalog(int request, CatalogCache.Snapshot fresh) {
        if (request != generation || !section.equals("catalog")) return;
        loading = false;
        catalogRefreshFailed = fresh == null;
        if (fresh != null) displayBrowseCatalog(fresh);
        renderResultFooter();
    }

    private List<VibeSource.Drama> browseCatalog(String provider) throws java.io.IOException {
        if (OfficialCatalog.supports(provider)) return OfficialCatalog.load(provider);
        switch (provider) {
            case "reelshort":
                return ReelSource.loadCatalog();
            case "dramawave":
            case "dramabox":
                return NartoSource.catalog(provider, "");
            default:
                throw new IOException("Подборка недоступна");
        }
    }

    private void displayBrowseCatalog(CatalogCache.Snapshot snapshot) {
        catalogSnapshot = snapshot;
        results.clear();
        resultList.removeAllViews();
        if (snapshot != null) {
            appendBrowseRows(0);
            if (resumeCatalogScroll > 0) {
                int restoreY = resumeCatalogScroll;
                resumeCatalogScroll = 0;
                catalogScroll.post(() -> catalogScroll.scrollTo(0, restoreY));
            }
        }
    }

    private void appendBrowseRows(int first) {
        int limit = visibleCatalogRows;
        for (int i = first; i < Math.min(limit, catalogSnapshot.dramas.size()); i++) {
            VibeSource.Drama drama = catalogSnapshot.dramas.get(i);
            if (results.putIfAbsent(drama.source + ":" + drama.id, drama) == null) addResult(drama);
        }
    }

    private void cancelCatalogRequests() {
        for (Future<?> task : catalogRequests) task.cancel(true);
        catalogRequests.clear();
    }

    private void requestCatalogPages(boolean retryFailed) {
        LinkedHashMap<String, Integer> requested = new LinkedHashMap<>();
        for (Map.Entry<String, Integer> entry : catalogPages.entrySet()) {
            if (failedCatalogSources.contains(entry.getKey()) == retryFailed) {
                requested.put(entry.getKey(), entry.getValue());
            }
        }
        if (requested.isEmpty()) return;
        cancelCatalogRequests();
        int request = ++generation;
        pendingCatalogPages = requested.size();
        loading = true;
        renderResultFooter();
        String currentQuery = query;
        for (Map.Entry<String, Integer> entry : requested.entrySet()) {
            String provider = entry.getKey();
            int page = entry.getValue();
            catalogRequests.add(io.submit(() -> {
                try {
                    List<VibeSource.Drama> found = catalogPage(provider, currentQuery, page);
                    main.post(() -> acceptCatalogPage(request, provider, page, currentQuery, found));
                } catch (Exception error) {
                    main.post(() -> acceptCatalogPage(request, provider, page, currentQuery, null));
                }
            }));
        }
    }

    private List<VibeSource.Drama> catalogPage(String provider, String currentQuery, int page) throws java.io.IOException {
        if (ReferenceCards.supports(provider)) {
            String needle = OfficialCatalog.normalize(currentQuery);
            List<VibeSource.Drama> refs = ReferenceCards.titles(provider,
                    catalogCache.read(provider, System.currentTimeMillis()));
            refs.removeIf(title -> !OfficialCatalog.normalize(title.title).contains(needle));
            return refs;
        }
        if (!hasNetwork() && !"reelshort".equals(provider)) {
            CatalogCache.Snapshot cache = catalogCache.read(provider, System.currentTimeMillis());
            if (cache == null) throw new IOException("Нет сети");
            List<VibeSource.Drama> matches = new ArrayList<>(cache.dramas);
            String needle = OfficialCatalog.normalize(currentQuery);
            matches.removeIf(title -> !OfficialCatalog.normalize(title.title).contains(needle));
            return matches;
        }
        if (OfficialCatalog.supports(provider)) return searchOfficialCatalog(provider, currentQuery);
        switch (provider) {
            case "reelshort":
                return currentQuery.isEmpty() ? ReelSource.catalog(page) : ReelSource.search(currentQuery, page);
            case "dramawave":
            case "dramabox":
                return NartoSource.catalog(provider, currentQuery);
            default:
                throw new IOException("Подборка недоступна");
        }
    }

    private List<VibeSource.Drama> searchOfficialCatalog(String provider, String text) throws IOException {
        long now = System.currentTimeMillis();
        CatalogCache.Snapshot saved = catalogCache.read(provider, now);
        List<VibeSource.Drama> dramas;
        if (saved != null && saved.isFresh(now)) {
            dramas = saved.dramas;
        } else {
            try {
                dramas = OfficialCatalog.load(provider);
                if (!Thread.currentThread().isInterrupted()) {
                    catalogCache.write(provider, new CatalogCache.Snapshot(dramas, System.currentTimeMillis()));
                }
            } catch (IOException unavailable) {
                if (saved == null) throw unavailable;
                dramas = saved.dramas;
            }
        }
        String query = OfficialCatalog.normalize(text);
        List<VibeSource.Drama> matches = new ArrayList<>();
        for (VibeSource.Drama drama : dramas) {
            if (OfficialCatalog.normalize(drama.title).contains(query)) matches.add(drama);
        }
        return matches;
    }

    private void acceptCatalogPage(int request, String provider, int page, String currentQuery,
                                   List<VibeSource.Drama> found) {
        if (request != generation || !section.equals("catalog")) return;
        if (found == null) {
            failedCatalogSources.add(provider);
        } else {
            failedCatalogSources.remove(provider);
            boolean addedResults = false;
            for (VibeSource.Drama drama : found) {
                if (results.putIfAbsent(drama.source + ":" + drama.id, drama) == null) {
                    addResult(drama);
                    addedResults = true;
                }
            }
            boolean hasNextPage = provider.equals("reelshort") && found.size() == ReelSource.PAGE_SIZE;
            if (hasNextPage && addedResults) catalogPages.put(provider, page + 1);
            else catalogPages.remove(provider);
        }
        loading = --pendingCatalogPages > 0;
        renderResultFooter();
    }

    private void renderResults() {
        if (body == null || !section.equals("catalog")) return;
        body.removeAllViews();
        if (!query.isEmpty()) {
            body.addView(text("Поиск по всем источникам", 17, Color.WHITE, true));
            addGap(body, 12);
        } else {
            addContinueCard(body);
            String note = WATCH_NOW.equals(source) ? "Видео для встроенного плеера"
                    : OpenFilms.SOURCE.equals(source) ? "Встроенный плеер · есть загрузка без интернета"
                    : PublishedEpisodes.supports(source) ? "Списки серий · видео для плеера в «Что посмотреть»"
                    : OfficialEpisodes.supports(source) ? "Публичные списки серий · просмотр на официальном сайте"
                    : "Подборка карточек. Видео в плеере собраны в «Что посмотреть».";
            if (!note.isEmpty()) {
                body.addView(text(note, 13, MUTED, false));
                addGap(body, 12);
            }
        }
        resultList = column();
        body.addView(resultList);
        for (VibeSource.Drama drama : results.values()) addResult(drama);
        resultFooter = column();
        body.addView(resultFooter);
        renderResultFooter();
    }

    private void renderResultFooter() {
        resultFooter.removeAllViews();
        if (query.isEmpty()) {
            if (loading) {
                showLoading(resultFooter, catalogSnapshot == null ? "Загружаем подборку…" : "Обновляем каталог…");
            } else if (catalogRefreshFailed) {
                resultFooter.addView(text(catalogSnapshot == null ? "Не удалось загрузить каталог"
                        : "Не удалось обновить каталог", 13, MUTED, false));
                addGap(resultFooter, 6);
                Button retry = button("Повторить");
                retry.setOnClickListener(v -> refreshBrowseCatalog(true));
                resultFooter.addView(retry, new LinearLayout.LayoutParams(-1, dp(48)));
            } else if (results.isEmpty()) {
                resultFooter.addView(empty(R.drawable.ic_catalog, "Здесь пока пусто", "Выберите другую подборку или обновите каталог."));
            }
            if (catalogSnapshot != null
                    && visibleCatalogRows < catalogSnapshot.dramas.size()) {
                showMoreCatalogResults();
            }
            return;
        }
        if (loading) {
            showLoading(resultFooter, "Ищем сериалы…");
            return;
        }
        if (!failedCatalogSources.isEmpty()) {
            List<String> names = new ArrayList<>();
            for (String provider : failedCatalogSources) names.add(sourceName(provider));
            resultFooter.addView(text("Не удалось загрузить данные из " + String.join(", ", names), 13, MUTED, false));
            addGap(resultFooter, 6);
            Button retry = button("Повторить");
            retry.setOnClickListener(v -> requestCatalogPages(true));
            resultFooter.addView(retry, new LinearLayout.LayoutParams(-1, dp(48)));
        } else if (results.isEmpty()) {
            resultFooter.addView(empty(R.drawable.ic_search, "Ничего не найдено", "Проверьте название или введите одно ключевое слово."));
        }
        if (catalogPages.size() > failedCatalogSources.size()) {
            showMoreCatalogResults();
        }
    }

    private void showLoading(LinearLayout target, String message) {
        LinearLayout spinner = row();
        spinner.setGravity(Gravity.CENTER);
        spinner.setPadding(0, dp(18), 0, dp(18));
        android.widget.ProgressBar indicator = new android.widget.ProgressBar(this);
        indicator.setIndeterminateTintList(ColorStateList.valueOf(ACCENT));
        spinner.addView(indicator, new LinearLayout.LayoutParams(dp(26), dp(26)));
        TextView hint = text(message, 14, MUTED, false);
        hint.setPadding(dp(10), 0, 0, 0);
        hint.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        spinner.addView(hint);
        target.addView(spinner);
    }

    private void showMoreCatalogResults() {
        addGap(resultFooter, 6);
        Button next = button("Показать ещё");
        next.setOnClickListener(v -> loadResults(false));
        resultFooter.addView(next, new LinearLayout.LayoutParams(-1, dp(48)));
    }

    private void addResult(VibeSource.Drama drama) {
        if (compact) { addDrama(resultList, drama); return; }
        addPosterCard(resultList, drama, catalogLabel(drama), isSaved(drama),
                v -> showDrama(drama), v -> {
                    toggleSaved(drama);
                    toast(isSaved(drama) ? "Добавлено в закладки" : "Удалено из закладок");
                    int y = catalogScroll.getScrollY();
                    renderResults();
                    catalogScroll.post(() -> catalogScroll.scrollTo(0, y));
                    return true;
                });
    }

    private void addContinueCard(LinearLayout parent) {
        JSONArray recent = history();
        JSONObject last = null;
        int resumeNumber = 0;
        for (int i = 0; i < recent.length(); i++) {
            JSONObject item = recent.optJSONObject(i);
            if (item == null || item.optInt("episode") < 1) continue;
            if (!isHistorySource(item.optString("source", "vibeshort"))) continue;
            VibeSource.Drama title = dramaFromJson(item);
            WatchOrder visible = WatchOrder.forTitle(title, episodesOnDevice);
            if (visible.numbers.isEmpty()) continue;
            int previous = item.optInt("episode");
            if (item.optBoolean("finalEpisode") && visible.numbers.get(visible.numbers.size() - 1) <= previous) continue;
            resumeNumber = visible.resume(previous, item.optBoolean("finalEpisode"), watched(title));
            last = item;
            break;
        }
        if (last == null) return;
        VibeSource.Drama drama = dramaFromJson(last);
        int n = resumeNumber;
        LinearLayout card = row();
        card.setPadding(dp(10), dp(10), dp(14), dp(10));
        card.setBackground(gradient(0xFF3A2734, 0xFF222232, 20));
        card.setForeground(touchBackground(Color.TRANSPARENT, 20));
        card.addView(poster(drama, 12), new LinearLayout.LayoutParams(dp(56), dp(76)));
        LinearLayout info = column();
        info.setPadding(dp(13), 0, dp(8), 0);
        info.addView(text("Продолжить просмотр", 12, ACCENT, true));
        addGap(info, 4);
        info.addView(limited(drama.title, 16, Color.WHITE, 2));
        addGap(info, 4);
        long position = getPreferences(MODE_PRIVATE).getLong(positionKey(drama, n), 0);
        info.addView(text("Серия " + n + (position > 0 ? "  ·  " + clock(position) : ""), 12, MUTED, false));
        card.addView(info, new LinearLayout.LayoutParams(0, -2, 1));
        ImageView play = icon(R.drawable.player_play, INK);
        play.setPadding(dp(6), dp(6), dp(6), dp(6));
        play.setBackground(background(ACCENT, 21));
        card.addView(play, new LinearLayout.LayoutParams(dp(42), dp(42)));
        card.setOnClickListener(v -> showDrama(drama, n));
        parent.addView(card);
        addGap(parent, 16);
    }

    private void addDrama(LinearLayout parent, VibeSource.Drama drama) {
        LinearLayout row = row();
        row.setPadding(dp(9), dp(9), dp(12), dp(9));
        row.setBackground(touchBackground(PANEL, 17));
        row.addView(poster(drama, 10), new LinearLayout.LayoutParams(dp(64), dp(86)));
        LinearLayout info = column();
        info.setPadding(dp(12), dp(2), dp(6), dp(2));
        info.addView(limited(drama.title, 16, Color.WHITE, 2));
        addGap(info, 5);
        JSONObject watched = historyEntry(drama);
        String caption = catalogLabel(drama);
        if (watched != null) {
            WatchOrder visible = WatchOrder.forTitle(drama, episodesOnDevice);
            if (!visible.numbers.isEmpty()) {
                int previous = watched.optInt("episode");
                boolean done = watched.optBoolean("finalEpisode")
                        && visible.numbers.get(visible.numbers.size() - 1) <= previous;
                caption += "  ·  " + (done ? "Просмотрено" : "Серия "
                        + visible.resume(previous, watched.optBoolean("finalEpisode"), watched(drama)));
            }
        }
        info.addView(limited(caption, 12, ACCENT, 2));
        if (!drama.description.isEmpty()) {
            addGap(info, 5);
            info.addView(limited(drama.description, 12, MUTED, 1));
        }
        row.addView(info, new LinearLayout.LayoutParams(0, -2, 1));
        if ("saved".equals(section)) {
            ImageButton remove = iconButton(R.drawable.ic_bookmark_filled, "Убрать из закладок: " + drama.title);
            remove.setImageTintList(ColorStateList.valueOf(ACCENT));
            remove.setOnClickListener(v -> {
                toggleSaved(drama);
                showSaved();
                toast("Удалено из закладок");
            });
            row.addView(remove, new LinearLayout.LayoutParams(dp(48), dp(48)));
        } else {
            row.addView(icon(R.drawable.ic_arrow, MUTED), new LinearLayout.LayoutParams(dp(20), dp(20)));
        }
        row.setOnClickListener(v -> showDrama(drama));
        parent.addView(row, new LinearLayout.LayoutParams(-1, -2));
        addGap(parent, 10);
    }

    private JSONArray saved() {
        try { return new JSONArray(getPreferences(MODE_PRIVATE).getString("bookmarks", "[]")); }
        catch (Exception ignored) { return new JSONArray(); }
    }

    private JSONArray history() {
        try { return new JSONArray(getPreferences(MODE_PRIVATE).getString("history", "[]")); }
        catch (Exception ignored) { return new JSONArray(); }
    }

    private static boolean isHistorySource(String provider) {
        return !WATCH_NOW.equals(provider) && (CATALOG_SOURCES.contains(provider) || "dramabox".equals(provider));
    }

    private String watchedEpisodesKey(VibeSource.Drama drama) {
        return "watched_episodes_" + drama.source + ":" + drama.id;
    }

    private Set<String> watched(VibeSource.Drama drama) {
        return getPreferences(MODE_PRIVATE).getStringSet(watchedEpisodesKey(drama), Collections.emptySet());
    }

    private void markEpisodeWatched(VibeSource.Drama drama, int number) {
        String key = watchedEpisodesKey(drama);
        android.content.SharedPreferences preferences = getPreferences(MODE_PRIVATE);
        Set<String> watched = preferences.getStringSet(key, Collections.emptySet());
        String episode = Integer.toString(number);
        if (watched.contains(episode)) return;
        Set<String> updated = new HashSet<>(watched);
        updated.add(episode);
        preferences.edit().putStringSet(key, updated).apply();
    }

    private VibeSource.Drama dramaFromJson(JSONObject item) {
        return new VibeSource.Drama(item.optString("id"), item.optString("slug"), item.optString("title"),
                item.optString("coverUrl"), item.optString("description"), item.optString("language"),
                item.optString("source", "vibeshort"), item.optString("code", ""));
    }

    private JSONObject historyEntry(VibeSource.Drama drama) {
        JSONArray items = history();
        for (int i = 0; i < items.length(); i++) {
            JSONObject item = items.optJSONObject(i);
            if (matchesSaved(item, drama)) return item;
        }
        return null;
    }

    private void recordHistory(VibeSource.Drama drama, int number, boolean finalEpisode) {
        JSONArray updated = new JSONArray();
        try {
            JSONObject item = new JSONObject();
            item.put("id", drama.id); item.put("slug", drama.slug); item.put("title", drama.title);
            item.put("coverUrl", drama.coverUrl); item.put("description", drama.description);
            item.put("language", drama.language); item.put("source", drama.source);
            item.put("code", drama.code);
            item.put("episode", number); item.put("finalEpisode", finalEpisode);
            updated.put(item);
            JSONArray old = history();
            for (int i = 0; i < old.length(); i++) {
                JSONObject entry = old.optJSONObject(i);
                if (entry != null && !matchesSaved(entry, drama)) updated.put(entry);
            }
            getPreferences(MODE_PRIVATE).edit().putString("history", updated.toString()).apply();
        } catch (Exception ignored) { }
    }

    private void showHistory() {
        leavePage();
        section = "history";
        selected = null;
        LinearLayout toolbar = base("История", false);
        LinearLayout list = paddedList();
        JSONArray items = history();
        for (int i = 0; i < items.length(); i++) {
            JSONObject item = items.optJSONObject(i);
            if (item == null) continue;
            VibeSource.Drama drama = dramaFromJson(item);
            if (isHistorySource(drama.source)) addDrama(list, drama);
        }
        if (list.getChildCount() == 0) {
            list.addView(empty(R.drawable.ic_history, "История пока пуста",
                    "Здесь появятся запущенные в приложении серии и эпизоды, которые вы отметите вручную."));
        } else {
            ImageButton clear = iconButton(R.drawable.ic_trash, "Очистить историю");
            clear.setOnClickListener(v -> new AlertDialog.Builder(this)
                    .setTitle("Очистить историю?")
                    .setMessage("Отметки и позиции просмотра будут удалены. Закладки и загрузки сохранятся.")
                    .setNegativeButton("Отмена", null)
                    .setPositiveButton("Очистить", (dialog, which) -> {
                        android.content.SharedPreferences prefs = getPreferences(MODE_PRIVATE);
                        android.content.SharedPreferences.Editor editor = prefs.edit().remove("history");
                        for (String key : prefs.getAll().keySet()) {
                            if (key.startsWith("watched_episodes_") || key.startsWith("position:")) editor.remove(key);
                        }
                        editor.apply();
                        showHistory();
                    }).show());
            toolbar.addView(clear, new LinearLayout.LayoutParams(dp(48), dp(48)));
        }
        navigation();
    }

    private boolean isSaved(VibeSource.Drama drama) {
        JSONArray items = saved();
        for (int i = 0; i < items.length(); i++) {
            JSONObject item = items.optJSONObject(i);
            if (matchesSaved(item, drama)) return true;
        }
        return false;
    }

    private boolean matchesSaved(JSONObject item, VibeSource.Drama drama) {
        if (item == null) return false;
        String savedSource = item.optString("source", "vibeshort");
        if (savedSource.isEmpty() || savedSource.equals("null")) savedSource = "vibeshort";
        return drama.id.equals(item.optString("id")) && drama.source.equals(savedSource);
    }

    private void toggleSaved(VibeSource.Drama drama) {
        JSONArray old = saved();
        JSONArray updated = new JSONArray();
        boolean present = false;
        for (int i = 0; i < old.length(); i++) {
            JSONObject item = old.optJSONObject(i);
            if (item == null) continue;
            if (matchesSaved(item, drama)) present = true;
            else updated.put(item);
        }
        if (!present) {
            JSONObject item = new JSONObject();
            try {
                item.put("id", drama.id); item.put("slug", drama.slug); item.put("title", drama.title);
                item.put("coverUrl", drama.coverUrl); item.put("description", drama.description);
                item.put("language", drama.language);
                item.put("source", drama.source);
                item.put("code", drama.code);
                updated.put(item);
            } catch (Exception ignored) { }
        }
        getPreferences(MODE_PRIVATE).edit().putString("bookmarks", updated.toString()).apply();
    }

    private void showSaved() {
        leavePage();
        section = "saved";
        selected = null;
        base("Закладки", false);
        LinearLayout list = paddedList();
        JSONArray items = saved();
        for (int i = items.length() - 1; i >= 0; i--) {
            JSONObject item = items.optJSONObject(i);
            if (item == null) continue;
            VibeSource.Drama drama = dramaFromJson(item);
            if (CATALOG_SOURCES.contains(drama.source)) addDrama(list, drama);
        }
        if (list.getChildCount() == 0) {
            list.addView(empty(R.drawable.ic_bookmark, "Соберите свою подборку",
                    "Нажмите закладку в карточке сериала или удерживайте постер в каталоге."));
        }
        navigation();
    }

    private void showDrama(VibeSource.Drama drama) { showDrama(drama, 0); }

    private void showDrama(VibeSource.Drama drama, int resumeEpisode) {
        String oldSection = section;
        leavePage();
        if (!"player".equals(oldSection) && !"drama".equals(oldSection)) previousSection = oldSection;
        section = "drama";
        selected = drama;
        LinearLayout toolbar = base(sourceName(drama.source), true);
        ImageButton bookmark = iconButton(R.drawable.ic_bookmark, "Добавить в закладки");
        bookmark.setOnClickListener(v -> {
            toggleSaved(drama);
            updateBookmarkButton(bookmark, drama);
            toast(isSaved(drama) ? "Добавлено в закладки" : "Удалено из закладок");
        });
        updateBookmarkButton(bookmark, drama);
        toolbar.addView(bookmark, new LinearLayout.LayoutParams(dp(48), dp(48)));
        LinearLayout details = paddedList();
        LinearLayout header = row();
        boolean originalList = PublishedEpisodes.supports(drama.source);
        if (!originalList) header.addView(poster(drama, 16), new LinearLayout.LayoutParams(dp(108), dp(150)));
        LinearLayout info = column();
        if (!originalList) info.setPadding(dp(16), 0, 0, 0);
        TextView title = text(drama.title, originalList ? 22 : 21, Color.WHITE, true);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        info.addView(title);
        addGap(info, 10);
        TextView count = text(sourceName(drama.source), 13, ACCENT, true);
        info.addView(count);
        header.addView(info, new LinearLayout.LayoutParams(0, -2, 1));
        details.addView(header);
        addGap(details, 16);
        if (!drama.description.trim().isEmpty()) {
            TextView description = text(drama.description.trim(), 14, MUTED, false);
            description.setLineSpacing(dp(3), 1f);
            description.setMaxLines(4);
            description.setEllipsize(TextUtils.TruncateAt.END);
            description.setOnClickListener(v -> description.setMaxLines(description.getMaxLines() == 4 ? Integer.MAX_VALUE : 4));
            details.addView(description);
            addGap(details, 16);
        }
        LinearLayout content = column();
        details.addView(content);
        // Catalog totals and teaser links are not playback candidates. Build immediately
        // from verified media and persisted user selections, even with no connectivity.
        order = WatchOrder.forTitle(drama, episodesOnDevice);
        if (resumeEpisode > 0 && order.entries.containsKey(resumeEpisode)) {
            play(drama, resumeEpisode);
            return;
        }
        if (originalList) {
            showPublishedEpisodes(drama, count, content);
            return;
        }
        if (OfficialEpisodes.supports(drama.source)) {
            showOfficialEpisodes(drama, count, content);
            return;
        }
        if (order.numbers.isEmpty()) {
            count.setText("Карточка сериала");
            content.addView(text("Нет видео для просмотра в приложении", 17, Color.WHITE, true));
            addGap(content, 12);
            addFileButton(content, drama);
            return;
        }
        JSONObject last = historyEntry(drama);
        int previous = last == null ? 0 : last.optInt("episode");
        boolean ended = last != null && last.optBoolean("finalEpisode");
        int number = order.resume(previous, ended, watched(drama));
        boolean offlineTitle = OpenFilms.SOURCE.equals(drama.source);
        count.setText(getString(offlineTitle ? R.string.episode_count_downloadable : R.string.episode_count, order.numbers.size()));
        Button action = primary("", 0, null);
        updateEpisodeAction(action, drama, number, previous > 0 && (!ended || number > previous));
        content.addView(action, new LinearLayout.LayoutParams(-1, -2));
        downloads.series(content, SeriesDownload.inspect(drama, order.numbers, offline));
        addGap(content, 18);
        content.addView(text("Серии", 18, Color.WHITE, true));
        addGap(content, 6);
        content.addView(text("Удерживайте номер, чтобы отметить просмотр.", 13, MUTED, false));
        addGap(content, 12);
        LinearLayout numbers = column();
        content.addView(numbers);
        episodeGrid(drama, action, numbers, number, Math.max(0, order.numbers.indexOf(number)) / 30);
        if (offlineTitle) downloads.details(content, drama);
        else {
            addGap(content, 16);
            addFileButton(content, drama);
        }
    }

    /** The original five catalogs display their full publication lists, not the playback queue. */
    private void showPublishedEpisodes(VibeSource.Drama drama, TextView count, LinearLayout content) {
        boolean remote = PublishedEpisodes.networkSource(drama.source);
        List<Integer> initial = PublishedEpisodes.bundled(drama);
        // A chosen file must be available immediately, even when the catalog cannot be reached.
        renderPublished(drama, count, content, initial, remote && initial.isEmpty(), false);
        if (!remote) return;
        int request = generation;
        io.execute(() -> {
            EpisodeListCache.Snapshot cached = listCache.read(drama, System.currentTimeMillis());
            if (request != generation) return;
            List<Integer> saved = cached == null ? initial : cached.numbers;
            boolean network = hasNetwork();
            if (cached != null || !network) {
                postPublished(request, drama, count, content, saved, saved.isEmpty() && !network);
                if (!network || (cached != null && cached.fresh)) return;
            }
            try {
                List<Integer> rows = PublishedEpisodes.load(drama);
                if (request != generation) return;
                listCache.write(drama, rows);
                if (!rows.equals(saved)) postPublished(request, drama, count, content, rows, false);
            } catch (IOException unavailable) {
                if (saved.isEmpty()) postPublished(request, drama, count, content, saved, true);
            }
        });
    }

    private void postPublished(int request, VibeSource.Drama drama, TextView count,
                               LinearLayout content, List<Integer> rows, boolean failed) {
        main.post(() -> {
            if (request == generation && section.equals("drama") && selected == drama && !isDestroyed()) {
                renderPublished(drama, count, content, rows, false, failed);
            }
        });
    }

    private void renderPublished(VibeSource.Drama drama, TextView count, LinearLayout content,
                                 List<Integer> published, boolean pending, boolean failed) {
        List<Integer> numbers = PublishedEpisodes.display(published, order);
        content.removeAllViews();
        if (numbers.isEmpty()) count.setText(sourceName(drama.source));
        else count.setText(getString(R.string.episode_count, numbers.size()));
        if (!order.numbers.isEmpty()) {
            JSONObject last = historyEntry(drama);
            int previous = last == null ? 0 : last.optInt("episode");
            boolean finished = last != null && last.optBoolean("finalEpisode");
            int target = order.resume(previous, finished, watched(drama));
            Button action = primary("", 0, null);
            updateEpisodeAction(action, drama, target, previous > 0 && (!finished || target > previous));
            content.addView(action, new LinearLayout.LayoutParams(-1, -2));
            addGap(content, 13);
        }
        content.addView(text("Серии", 17, Color.WHITE, true));
        addGap(content, 7);
        if (!numbers.isEmpty()) {
            String hint = order.numbers.isEmpty()
                    ? "Выберите номер, чтобы добавить своё видео."
                    : "С видео на устройстве: " + order.numbers.size() + ". Удерживайте такой номер для отметки.";
            content.addView(text(hint, 13, MUTED, false));
            addGap(content, 9);
            GridLayout grid = new GridLayout(this);
            int columns = Math.max(1, Math.min(8, (getResources().getConfiguration().screenWidthDp - 32) / 60));
            grid.setColumnCount(columns);
            Set<String> watched = watched(drama);
            for (int number : numbers) {
                String label = Integer.toString(number);
                boolean completed = watched.contains(label);
                boolean paid = ReferenceCards.paidBadge(drama, number);
                boolean available = order.entries.containsKey(number);
                FrameLayout cell = new FrameLayout(this);
                Button entry = button(label);
                entry.setStateListAnimator(null);
                entry.setContentDescription("Серия " + label + (paid ? ", платная" : "")
                        + (completed ? ", просмотрена" : ""));
                if (completed) {
                    entry.setTextColor(ACCENT);
                    entry.setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_watched, 0, 0, 0);
                    entry.setCompoundDrawableTintList(ColorStateList.valueOf(ACCENT));
                    entry.setCompoundDrawablePadding(dp(2));
                } else if (available) entry.setTextColor(MINT);
                entry.setMinWidth(0);
                entry.setMinimumWidth(0);
                entry.setPadding(dp(4), 0, dp(4), 0);
                if (available) {
                    entry.setOnClickListener(v -> play(drama, number));
                    entry.setOnLongClickListener(v -> {
                        toggleWatched(drama, number, completed);
                        renderPublished(drama, count, content, published, pending, failed);
                        return true;
                    });
                } else {
                    // Neither the badge nor a visible number is a playable stream.
                    entry.setOnClickListener(v -> new AlertDialog.Builder(this).setTitle("Серия " + label)
                            .setMessage("Для этой серии нет видео во встроенном плеере. Можно выбрать свой файл с устройства.")
                            .setNegativeButton("Закрыть", null)
                            .setPositiveButton("Выбрать видео", (dialog, which) -> chooseEpisodeFile(drama, number))
                            .show());
                }
                cell.addView(entry, new FrameLayout.LayoutParams(-1, -1));
                if (paid) {
                    TextView badge = text("$", 10, Color.rgb(245, 200, 92), true);
                    badge.setPadding(0, dp(2), dp(5), 0);
                    badge.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                    badge.setClickable(false);
                    badge.setFocusable(false);
                    cell.addView(badge, new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.END));
                }
                GridLayout.LayoutParams params = new GridLayout.LayoutParams(
                        GridLayout.spec(GridLayout.UNDEFINED), GridLayout.spec(GridLayout.UNDEFINED, 1f));
                params.width = 0;
                params.height = dp(48);
                params.setMargins(0, 0, dp(5), dp(5));
                grid.addView(cell, params);
            }
            content.addView(grid, new LinearLayout.LayoutParams(-1, -2));
        }
        if (pending) content.addView(text("Загрузка серий…", 14, MUTED, false));
        else if (failed) {
            content.addView(text("Не удалось загрузить серии. Проверьте подключение.", 14, MUTED, false));
            Button retry = button("Повторить");
            retry.setOnClickListener(v -> showPublishedEpisodes(drama, count, content));
            content.addView(retry);
        } else if (numbers.isEmpty()) {
            content.addView(text("Серии не найдены.", 14, MUTED, false));
        }
        addGap(content, 12);
        addFileButton(content, drama);
    }

    private void showOfficialEpisodes(VibeSource.Drama drama, TextView count, LinearLayout content) {
        renderOfficialEpisodes(drama, count, content, Collections.emptyList(), true, false);
        int request = generation;
        io.execute(() -> {
            EpisodeListCache.Snapshot cached = listCache.read(drama, System.currentTimeMillis());
            if (request != generation) return;
            List<VibeSource.Episode> saved = OfficialEpisodes.cached(cached);
            boolean network = hasNetwork();
            if (cached != null || !network) {
                postOfficialEpisodes(request, drama, count, content, saved, saved.isEmpty() && !network);
                if (!network || (cached != null && cached.fresh)) return;
            }
            try {
                List<VibeSource.Episode> rows = OfficialCatalog.episodes(drama);
                List<Integer> current = OfficialEpisodes.numbers(rows);
                if (current.isEmpty()) throw new IOException("Серии не найдены");
                if (request != generation) return;
                listCache.write(drama, current);
                if (!current.equals(OfficialEpisodes.numbers(saved))) {
                    postOfficialEpisodes(request, drama, count, content, rows, false);
                }
            } catch (IOException unavailable) {
                if (saved.isEmpty()) postOfficialEpisodes(request, drama, count, content, saved, true);
            }
        });
    }

    private void postOfficialEpisodes(int request, VibeSource.Drama drama, TextView count,
                                      LinearLayout content, List<VibeSource.Episode> rows, boolean failed) {
        main.post(() -> {
            if (request == generation && section.equals("drama") && selected == drama && !isDestroyed()) {
                renderOfficialEpisodes(drama, count, content, rows, false, failed);
            }
        });
    }

    private void renderOfficialEpisodes(VibeSource.Drama drama, TextView count, LinearLayout content,
                                        List<VibeSource.Episode> published, boolean pending, boolean failed) {
        List<VibeSource.Episode> episodes = OfficialEpisodes.display(published, order);
        content.removeAllViews();
        count.setText(episodes.isEmpty() ? sourceName(drama.source)
                : getString(R.string.episode_count, episodes.size()));
        if (!order.numbers.isEmpty()) {
            JSONObject last = historyEntry(drama);
            int previous = last == null ? 0 : last.optInt("episode");
            boolean finished = last != null && last.optBoolean("finalEpisode");
            int target = order.resume(previous, finished, watched(drama));
            Button action = primary("", 0, null);
            updateEpisodeAction(action, drama, target, previous > 0 && (!finished || target > previous));
            content.addView(action, new LinearLayout.LayoutParams(-1, -2));
            addGap(content, 8);
        }
        if (OfficialEpisodes.page(drama, null) != null) {
            content.addView(primary("Смотреть на " + sourceName(drama.source), R.drawable.ic_arrow,
                    v -> openOfficial(drama, null)), new LinearLayout.LayoutParams(-1, -2));
            addGap(content, 18);
        }
        content.addView(text("Серии", 17, Color.WHITE, true));
        addGap(content, 7);
        if (!episodes.isEmpty()) {
            String hint = "Номера из публичного каталога. Нажмите номер, чтобы открыть "
                    + sourceName(drama.source) + " или добавить своё видео.";
            content.addView(text(hint, 13, MUTED, false));
            addGap(content, 9);
            GridLayout grid = new GridLayout(this);
            int columns = Math.max(1, Math.min(8, (getResources().getConfiguration().screenWidthDp - 32) / 60));
            grid.setColumnCount(columns);
            Set<String> watched = watched(drama);
            for (VibeSource.Episode episode : episodes) {
                int number = episode.number;
                String label = Integer.toString(number);
                boolean completed = watched.contains(label);
                boolean available = order.entries.containsKey(number);
                FrameLayout cell = new FrameLayout(this);
                Button entry = button(label);
                entry.setContentDescription("Серия " + label
                        + (available ? "" : ", " + sourceName(drama.source))
                        + (completed ? ", просмотрена" : ""));
                if (completed) {
                    entry.setTextColor(ACCENT);
                    entry.setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_watched, 0, 0, 0);
                    entry.setCompoundDrawableTintList(ColorStateList.valueOf(ACCENT));
                    entry.setCompoundDrawablePadding(dp(2));
                } else if (available) entry.setTextColor(MINT);
                entry.setPadding(dp(4), 0, dp(4), 0);
                if (available) {
                    entry.setOnClickListener(v -> play(drama, number));
                    entry.setOnLongClickListener(v -> {
                        toggleWatched(drama, number, completed);
                        renderOfficialEpisodes(drama, count, content, published, pending, failed);
                        return true;
                    });
                } else {
                    entry.setOnClickListener(v -> showOfficialEpisode(drama, episode));
                }
                cell.addView(entry, new FrameLayout.LayoutParams(-1, -1));
                GridLayout.LayoutParams params = new GridLayout.LayoutParams(
                        GridLayout.spec(GridLayout.UNDEFINED), GridLayout.spec(GridLayout.UNDEFINED, 1f));
                params.width = 0;
                params.height = dp(48);
                params.setMargins(0, 0, dp(5), dp(5));
                grid.addView(cell, params);
            }
            content.addView(grid, new LinearLayout.LayoutParams(-1, -2));
        }
        if (pending) content.addView(text("Загрузка серий…", 14, MUTED, false));
        else if (failed) {
            content.addView(text("Не удалось загрузить серии. Проверьте подключение.", 14, MUTED, false));
            Button retry = button("Повторить");
            retry.setOnClickListener(v -> showOfficialEpisodes(drama, count, content));
            content.addView(retry);
        } else if (episodes.isEmpty()) {
            content.addView(text("Серии не найдены.", 14, MUTED, false));
        }
        addGap(content, 12);
        addFileButton(content, drama);
    }

    private void showOfficialEpisode(VibeSource.Drama drama, VibeSource.Episode episode) {
        boolean direct = "ivi".equals(drama.source) && episode.page != null;
        String destination = direct ? "Откроется страница этой серии на Иви."
                : "Откроется страница сериала на " + sourceName(drama.source)
                + ". Выберите там серию " + episode.number + ".";
        String access = "ivi".equals(drama.source)
                ? " Доступ зависит от региона, подписки и поддержки DRM."
                : " Доступ к серии определяет Сторис.";
        new AlertDialog.Builder(this).setTitle("Серия " + episode.number)
                .setMessage(destination + access)
                .setPositiveButton("Открыть " + sourceName(drama.source),
                        (dialog, which) -> openOfficial(drama, episode))
                .setNeutralButton("Свой файл", (dialog, which) -> chooseEpisodeFile(drama, episode.number))
                .setNegativeButton("Отмена", null).show();
    }

    private void openOfficial(VibeSource.Drama drama, VibeSource.Episode episode) {
        Uri destination = OfficialEpisodes.page(drama, episode);
        if (destination == null) {
            toast("Адрес официальной страницы недоступен");
            return;
        }
        Intent intent = new Intent(Intent.ACTION_VIEW, destination).addCategory(Intent.CATEGORY_BROWSABLE);
        try { startActivity(intent); }
        catch (android.content.ActivityNotFoundException | SecurityException unavailable) {
            toast("Не удалось открыть официальную страницу");
        }
    }

    private int toggleWatched(VibeSource.Drama drama, int number, boolean completed) {
        String label = Integer.toString(number);
        Set<String> changed = new HashSet<>(watched(drama));
        if (completed) changed.remove(label); else changed.add(label);
        getPreferences(MODE_PRIVATE).edit().putStringSet(watchedEpisodesKey(drama), changed).apply();
        int following = order.next(number);
        boolean finished = !completed && following == 0;
        int next = !completed && !finished ? following : number;
        if (!completed) getPreferences(MODE_PRIVATE).edit().remove(positionKey(drama, number)).apply();
        recordHistory(drama, next, finished);
        toast(completed ? "Отметка снята" : "Серия отмечена как просмотренная");
        return finished ? 0 : next;
    }

    private void addFileButton(LinearLayout content, VibeSource.Drama drama) {
        if (OpenFilms.SOURCE.equals(drama.source)) return;
        Button add = button("Добавить своё видео");
        add.setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_device_video, 0, 0, 0);
        add.setCompoundDrawablePadding(dp(8));
        add.setCompoundDrawableTintList(ColorStateList.valueOf(ACCENT));
        add.setOnClickListener(v -> addDeviceEpisode(drama));
        content.addView(add, new LinearLayout.LayoutParams(-1, -2));
    }

    private void updateEpisodeAction(Button button, VibeSource.Drama drama, int number, boolean resume) {
        button.setText(getString(resume ? R.string.resume_episode : R.string.play_episode, number));
        button.setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.player_play, 0, 0, 0);
        button.setCompoundDrawablePadding(dp(6));
        button.setCompoundDrawableTintList(ColorStateList.valueOf(INK));
        button.setOnClickListener(v -> play(drama, number));
    }

    private void episodeGrid(VibeSource.Drama drama, Button action, LinearLayout parent, int initial, int page) {
        parent.removeAllViews();
        int total = order.numbers.size();
        int first = page * 30;
        if (total > 30) {
            HorizontalScrollView strip = new HorizontalScrollView(this);
            strip.setHorizontalScrollBarEnabled(false);
            LinearLayout ranges = row();
            for (int i = 0; i < total; i += 30) {
                int p = i / 30;
                int firstNumber = order.numbers.get(i);
                int lastNumber = order.numbers.get(Math.min(i + 29, total - 1));
                boolean consecutive = lastNumber - firstNumber == Math.min(29, total - i - 1);
                Button tab = button(!consecutive ? "Стр. " + (p + 1)
                        : firstNumber == lastNumber ? Integer.toString(firstNumber) : firstNumber + "–" + lastNumber);
                tab.setTextColor(p == page ? ACCENT : MUTED);
                tab.setSelected(p == page);
                tab.setBackground(touchBackground(p == page ? SURFACE : Color.TRANSPARENT, 14));
                tab.setOnClickListener(v -> episodeGrid(drama, action, parent, initial, p));
                ranges.addView(tab);
                if (p == page) strip.post(() -> strip.scrollTo(Math.max(0, tab.getLeft() - dp(12)), 0));
            }
            strip.addView(ranges);
            parent.addView(strip);
            addGap(parent, 10);
        }
        int columns = Math.min(Math.min(8, Math.max(1, (getResources().getConfiguration().screenWidthDp - 32) / 56)), total);
        Set<String> watched = getPreferences(MODE_PRIVATE).getStringSet(watchedEpisodesKey(drama), Collections.emptySet());
        for (int i = first; i < Math.min(total, first + 30); i += columns) {
            LinearLayout line = row();
            for (int j = i; j < i + columns; j++) {
                LinearLayout.LayoutParams spec = new LinearLayout.LayoutParams(0, dp(52), 1);
                if (j > i) spec.setMarginStart(dp(6));
                if (j >= total || j >= first + 30) {
                    line.addView(new View(this), spec);
                    continue;
                }
                int number = order.numbers.get(j);
                String label = Integer.toString(number);
                boolean completed = watched.contains(label);
                FrameLayout cell = new FrameLayout(this);
                Button button = button(label);
                button.setTextSize(15);
                button.setPadding(0, 0, 0, 0);
                button.setTextColor(completed ? MINT : number == initial ? ACCENT : Color.WHITE);
                button.setBackground(touchBackground(number == initial ? 0xFF422B36 : SURFACE, 13));
                button.setContentDescription("Серия " + label + (completed ? ", просмотрена" : ""));
                button.setOnClickListener(v -> play(drama, number));
                button.setOnLongClickListener(v -> {
                    int next = toggleWatched(drama, number, completed);
                    int focus = next > 0 ? next : order.numbers.get(0);
                    updateEpisodeAction(action, drama, focus, next > 0);
                    episodeGrid(drama, action, parent, focus, page);
                    return true;
                });
                cell.addView(button, new FrameLayout.LayoutParams(-1, -1));
                if (completed) {
                    ImageView marker = icon(R.drawable.ic_watched, MINT);
                    FrameLayout.LayoutParams markerParams = new FrameLayout.LayoutParams(dp(12), dp(12), Gravity.TOP | Gravity.END);
                    markerParams.setMargins(0, dp(5), dp(5), 0);
                    cell.addView(marker, markerParams);
                }
                line.addView(cell, spec);
            }
            parent.addView(line);
            addGap(parent, 6);
        }
    }

    private void updateBookmarkButton(ImageButton button, VibeSource.Drama drama) {
        boolean bookmarked = isSaved(drama);
        String label = bookmarked ? "Убрать из закладок" : "Добавить в закладки";
        button.setImageResource(bookmarked ? R.drawable.ic_bookmark_filled : R.drawable.ic_bookmark);
        button.setImageTintList(ColorStateList.valueOf(bookmarked ? ACCENT : Color.WHITE));
        button.setContentDescription(label);
        button.setTooltipText(label);
    }

    private static String positionKey(VibeSource.Drama drama, int n) {
        return "position:" + drama.source + ":" + drama.id + ":" + n;
    }

    private void savePosition() {
        if (player == null || playingDrama == null || playingNumber <= 0) return;
        if (player.getPlaybackState() == Player.STATE_ENDED) return;
        long position = player.getCurrentPosition();
        long duration = player.getDuration();
        if (position > 0 && (duration <= 0 || position < duration)) {
            getPreferences(MODE_PRIVATE).edit().putLong(positionKey(playingDrama, playingNumber), position).apply();
        }
    }

    private static String clock(long ms) {
        long seconds = Math.max(0, ms) / 1000;
        return String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60);
    }

    private MediaItem episodeMediaItem(Uri uri, boolean hls) {
        return new MediaItem.Builder().setUri(uri).setMimeType(hls ? MimeTypes.APPLICATION_M3U8 : null).build();
    }

    private void play(VibeSource.Drama drama, int number) {
        play(drama, number, false);
    }

    // Gestures call performClick via onSingleTapConfirmed; accessible controls remain exposed.
    @android.annotation.SuppressLint("ClickableViewAccessibility")
    private void play(VibeSource.Drama drama, int number, boolean canonical) {
        VibeSource.Episode entry = order.entries.get(number);
        if (!playable(drama, entry)) {
            // A persisted document grant may have been revoked while the Activity was away.
            showDrama(drama);
            return;
        }
        Uri ownFile = episodesOnDevice.find(drama, number);
        int request = ++generation;
        releaseVideo();
        playingDrama = drama;
        playingNumber = number;
        episodeIndex = order.numbers.indexOf(number);
        section = "player";
        OpenFilms.Film licensed = OpenFilms.find(drama, number);
        boolean local = ownFile != null || offline.ready(licensed);
        LinearLayout header = base(order.heading(number), true);
        if (local) {
            TextView badge = text("Офлайн", 13, MINT, true);
            badge.setPadding(dp(8), 0, dp(10), 0);
            header.addView(badge);
        }
        if (ownFile != null) {
            ImageButton manage = iconButton(R.drawable.ic_device_video, "Управление файлом серии");
            manage.setOnClickListener(v -> manageFile(drama, number));
            header.addView(manage, new LinearLayout.LayoutParams(dp(48), dp(48)));
        }
        TextView title = text(drama.title, 14, MUTED, false);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        title.setPadding(dp(16), 0, dp(16), dp(6));
        root.addView(title);
        TextView message = text("Получаем видео…", 14, MUTED, false);
        message.setPadding(dp(16), dp(8), dp(16), dp(8));
        message.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        root.addView(message);
        Button retry = button(!local && licensed != null ? "Другой источник видео" : "Повторить");
        retry.setVisibility(View.GONE);
        retry.setOnClickListener(v -> play(drama, number, !canonical && !local && licensed != null));
        root.addView(retry, new LinearLayout.LayoutParams(-1, dp(48)));
        Button replace = button("Заменить файл");
        replace.setVisibility(View.GONE);
        replace.setOnClickListener(v -> chooseEpisodeFile(drama, number));
        root.addView(replace);
        FrameLayout stage = new FrameLayout(this);
        stage.setBackgroundColor(Color.BLACK);
        root.addView(stage, new LinearLayout.LayoutParams(-1, 0, 1));
        FrameLayout frame = new FrameLayout(this);
        frame.setBackgroundColor(Color.BLACK);
        FrameLayout.LayoutParams frameParams = new FrameLayout.LayoutParams(-1, -1);
        stage.addView(frame, frameParams);

        speedIndicator = text("2×", 14, Color.WHITE, true);
        speedIndicator.setPadding(dp(12), dp(6), dp(12), dp(6));
        speedIndicator.setBackground(background(0xCC1C1F2C, 16));
        speedIndicator.setVisibility(View.GONE);
        FrameLayout.LayoutParams speedParams = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        speedParams.topMargin = dp(12);
        stage.addView(speedIndicator, speedParams);

        LinearLayout controls = new LinearLayout(this);
        controls.setGravity(Gravity.CENTER);
        controls.setPadding(dp(8), 0, dp(8), dp(4));
        ImageButton previous = iconButton(R.drawable.player_previous, "Предыдущая серия");
        ImageButton toggle = iconButton(R.drawable.player_play, "Воспроизвести");
        ImageButton next = iconButton(R.drawable.player_next, "Следующая серия");
        ImageButton autoNext = iconButton(R.drawable.player_auto_next, "Автоследующая серия");
        ImageButton fullscreen = iconButton(R.drawable.player_fullscreen, "На весь экран");
        previous.setEnabled(episodeIndex > 0);
        previous.setAlpha(previous.isEnabled() ? 1f : .38f);
        toggle.setEnabled(false);
        toggle.setAlpha(.38f);
        next.setEnabled(episodeIndex >= 0 && episodeIndex < order.numbers.size() - 1);
        next.setAlpha(next.isEnabled() ? 1f : .38f);
        previous.setOnClickListener(v -> changeEpisode(-1));
        next.setOnClickListener(v -> changeEpisode(1));
        toggle.setOnClickListener(v -> {
            if (player == null) return;
            if (player.getPlaybackState() == Player.STATE_ENDED) {
                player.seekToDefaultPosition();
                player.play();
            } else {
                player.setPlayWhenReady(!player.getPlayWhenReady());
            }
        });
        Runnable updateAutoNext = () -> {
            boolean enabled = getPreferences(MODE_PRIVATE).getBoolean("auto_next_episode", false);
            autoNext.setSelected(enabled);
            autoNext.setImageTintList(ColorStateList.valueOf(enabled ? ACCENT : MUTED));
            autoNext.setContentDescription(enabled ? "Автоследующая серия включена" : "Автоследующая серия выключена");
            autoNext.setTooltipText(autoNext.getContentDescription());
        };
        updateAutoNext.run();
        autoNext.setOnClickListener(v -> {
            getPreferences(MODE_PRIVATE).edit().putBoolean("auto_next_episode", !v.isSelected()).apply();
            updateAutoNext.run();
        });
        fullscreen.setOnClickListener(v -> setPlayerFullscreen(!playerFullscreen));
        int controlSize = dp(48);
        LinearLayout panel = column();
        LinearLayout scrubber = row();
        scrubber.setPadding(dp(16), 0, dp(16), 0);
        TextView elapsed = text("0:00", 12, Color.WHITE, true);
        TextView durationLabel = text("–:––", 12, MUTED, true);
        scrubber.addView(elapsed);
        SeekBar seek = new SeekBar(this);
        seek.setMax(1000);
        seek.setThumbTintList(ColorStateList.valueOf(ACCENT));
        seek.setProgressTintList(ColorStateList.valueOf(ACCENT));
        seek.setContentDescription("Позиция воспроизведения");
        scrubber.addView(seek, new LinearLayout.LayoutParams(0, controlSize, 1));
        scrubber.addView(durationLabel);
        panel.addView(scrubber);
        controls.addView(autoNext, new LinearLayout.LayoutParams(0, controlSize, 1));
        controls.addView(previous, new LinearLayout.LayoutParams(0, controlSize, 1));
        toggle.setBackground(touchBackground(ACCENT, 26));
        toggle.setImageTintList(ColorStateList.valueOf(INK));
        controls.addView(toggle, new LinearLayout.LayoutParams(dp(52), dp(52)));
        controls.addView(next, new LinearLayout.LayoutParams(0, controlSize, 1));
        controls.addView(fullscreen, new LinearLayout.LayoutParams(0, controlSize, 1));
        panel.addView(controls);
        stage.addView(panel, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));
        View.OnClickListener toggleControls = v -> panel.setVisibility(panel.isShown() ? View.INVISIBLE : View.VISIBLE);
        updatePlayerLayout = () -> {
            header.setVisibility(playerFullscreen ? View.GONE : View.VISIBLE);
            title.setVisibility(playerFullscreen ? View.GONE : View.VISIBLE);
            frameParams.bottomMargin = playerFullscreen ? 0 : dp(104);
            frame.setLayoutParams(frameParams);
            frame.setOnClickListener(playerFullscreen ? toggleControls : null);
            frame.setClickable(playerFullscreen);
            frame.setContentDescription(playerFullscreen ? "Показать или скрыть управление" : null);
            panel.setBackgroundColor(playerFullscreen ? 0xDB101018 : BG);
            panel.setVisibility(View.VISIBLE);
            fullscreen.setImageResource(playerFullscreen ? R.drawable.player_fullscreen_exit : R.drawable.player_fullscreen);
            fullscreen.setContentDescription(playerFullscreen ? "Выйти из полноэкранного режима" : "На весь экран");
            fullscreen.setTooltipText(fullscreen.getContentDescription());
        };
        updatePlayerLayout.run();

        GestureDetector gestures = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDown(MotionEvent event) { return true; }

            @Override public boolean onSingleTapConfirmed(MotionEvent event) {
                if (request != generation) return false;
                if (playerFullscreen) return frame.performClick();
                return toggle.performClick();
            }
            @Override public boolean onDoubleTap(MotionEvent event) {
                if (request != generation || player == null || player.getDuration() <= 0) return false;
                long delta = event.getX() < frame.getWidth() / 2f ? -10_000 : 10_000;
                player.seekTo(Math.max(0, Math.min(player.getDuration(), player.getCurrentPosition() + delta)));
                return true;
            }

            @Override public void onLongPress(MotionEvent event) {
                if (request == generation && canSwipeVideo && foreground && hasWindowFocus() && player != null && player.isPlaying()) {
                    canSwipeVideo = false;
                    player.setPlaybackSpeed(2f);
                    speedIndicator.setVisibility(View.VISIBLE);
                }
            }
        });
        View.OnTouchListener videoTouch = (v, event) -> {
            if (request != generation) return false;
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    touchX = event.getX();
                    touchY = event.getY();
                    canSwipeVideo = true;
                    break;
                case MotionEvent.ACTION_UP:
                    boolean swipe = canSwipeVideo;
                    canSwipeVideo = false;
                    restorePlaybackSpeed();
                    float dx = event.getX() - touchX;
                    float dy = event.getY() - touchY;
                    gestures.onTouchEvent(event);
                    if (swipe && Math.abs(dy) > dp(70) && Math.abs(dy) > Math.abs(dx) * 1.5f) {
                        changeEpisode(dy < 0 ? 1 : -1);
                    }
                    return true;
                case MotionEvent.ACTION_CANCEL:
                case MotionEvent.ACTION_POINTER_DOWN:
                    canSwipeVideo = false;
                    restorePlaybackSpeed();
                    break;
                default:
                    break;
            }
            gestures.onTouchEvent(event);
            return true;
        };
        frame.setOnTouchListener(videoTouch);
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                if (fromUser && player != null && player.getDuration() > 0) player.seekTo(player.getDuration() * progress / 1000);
            }
            public void onStartTrackingTouch(SeekBar bar) { }
            public void onStopTrackingTouch(SeekBar bar) { }
        });
        Runnable update = new Runnable() {
            long lastSaved;
            public void run() {
                if (request != generation || !section.equals("player")) return;
                if (player != null) {
                    long duration = player.getDuration();
                    if (duration > 0 && !seek.isPressed()) {
                        seek.setProgress((int) (player.getCurrentPosition() * 1000 / duration));
                        elapsed.setText(clock(player.getCurrentPosition()));
                        durationLabel.setText(clock(duration));
                    }
                    long now = android.os.SystemClock.elapsedRealtime();
                    if (player.isPlaying() && now - lastSaved >= 5000) { savePosition(); lastSaved = now; }
                }
                main.postDelayed(this, 500);
            }
        };
        main.post(update);
        io.execute(() -> {
            try {
                Uri uri = ownFile != null ? ownFile : canonical && !local && licensed != null
                        ? Uri.parse(licensed.canonical) : EpisodeRoutes.media(drama, entry, offline);
                boolean hls = ownFile == null && VideoCache.isHls(drama, uri);
                MediaSource.Factory factory;
                if (ownFile != null) {
                    // Progressive only: a document can never inject an HLS playlist or a network URL.
                    factory = new androidx.media3.exoplayer.source.ProgressiveMediaSource.Factory(
                            () -> new androidx.media3.datasource.ContentDataSource(getApplicationContext()));
                } else if ("file".equals(uri.getScheme())) {
                    factory = new DefaultMediaSourceFactory(getApplicationContext());
                } else {
                    factory = VideoCache.mediaSourceFactory(this, drama, number, false, hls);
                }
                main.post(() -> {
                    if (request != generation || !section.equals("player")) return;
                    player = new ExoPlayer.Builder(this)
                            .setMediaSourceFactory(factory)
                            .build();
                    PlayerView playerView = new PlayerView(this);
                    playerView.setUseController(false);
                    playerView.setPlayer(player);
                    playerView.setOnTouchListener(videoTouch);
                    frame.addView(playerView, new FrameLayout.LayoutParams(-1, -1));
                    player.addListener(new Player.Listener() {
                        @Override public void onIsPlayingChanged(boolean playing) {
                            if (request != generation) return;
                            if (!playing || !foreground || local || !next.isEnabled()) {
                                nextEpisodePreloader.cancel();
                                return;
                            }
                            int nextNumber = order.numbers.get(episodeIndex + 1);
                            VibeSource.Episode nextEntry = order.entries.get(nextNumber);
                            if (!EpisodeRoutes.nativePlayer(drama, nextEntry) || devicePlayback(drama, nextNumber)) return;
                            nextEpisodePreloader.start(() -> {
                                Uri nextUri = EpisodeRoutes.media(drama, nextEntry, offline);
                                boolean nextHls = VideoCache.isHls(drama, nextUri);
                                MediaSource.Factory nextFactory = VideoCache.cachedMediaSourceFactory(
                                        MainActivity.this, drama, nextNumber, false, nextHls);
                                return nextFactory == null ? null
                                        : new NextEpisodePreloader.Request(episodeMediaItem(nextUri, nextHls), nextFactory);
                            });
                        }

                        @Override public void onEvents(Player current, Player.Events events) {
                            if (request != generation || player != current
                                    || !events.containsAny(Player.EVENT_PLAYBACK_STATE_CHANGED, Player.EVENT_PLAY_WHEN_READY_CHANGED,
                                    Player.EVENT_PLAYBACK_SUPPRESSION_REASON_CHANGED)) return;
                            int state = current.getPlaybackState();
                            boolean playing = current.getPlayerError() == null && current.getPlayWhenReady()
                                    && state != Player.STATE_IDLE && state != Player.STATE_ENDED;
                            toggle.setImageResource(playing ? R.drawable.player_pause : R.drawable.player_play);
                            toggle.setContentDescription(playing ? "Пауза" : "Воспроизвести");
                            toggle.setTooltipText(toggle.getContentDescription());
                            frame.setKeepScreenOn(foreground && playing
                                    && (state == Player.STATE_READY || state == Player.STATE_BUFFERING)
                                    && current.getPlaybackSuppressionReason() == Player.PLAYBACK_SUPPRESSION_REASON_NONE);
                        }

                        @Override public void onPlayerError(PlaybackException error) {
                            if (request != generation || !section.equals("player")) return;
                            restorePlaybackSpeed();
                            message.setVisibility(View.VISIBLE);
                            message.setText(ownFile == null ? PlaybackFailure.message(error.errorCode, local)
                                    : "Не удалось прочитать выбранное видео. Проверьте файл или замените его.");
                            toggle.setImageResource(R.drawable.player_play);
                            toggle.setOnClickListener(v -> play(drama, number));
                            retry.setVisibility(View.VISIBLE);
                            if (ownFile != null) replace.setVisibility(View.VISIBLE);
                        }
                        private boolean recorded;
                        @Override public void onPlaybackStateChanged(int state) {
                            if (request != generation) return;
                            if (state == Player.STATE_READY) {
                                message.setVisibility(View.GONE);
                                if (!recorded) {
                                    recorded = true;
                                    recordHistory(drama, number, false);
                                }
                            } else if (state == Player.STATE_ENDED) {
                                restorePlaybackSpeed();
                                markEpisodeWatched(drama, number);
                                getPreferences(MODE_PRIVATE).edit().remove(positionKey(drama, number)).apply();
                                int following = order.next(number);
                                boolean last = following == 0;
                                recordHistory(drama, last ? number : following, last);
                                if (foreground && player.getPlayWhenReady() && !last && autoNext.isSelected()
                                        && playable(drama, order.entries.get(following))
                                        && (!local || devicePlayback(drama, following))) {
                                    main.post(() -> {
                                        if (request == generation && foreground && player.getPlayWhenReady() && autoNext.isSelected()) {
                                            changeEpisode(1);
                                        }
                                    });
                                }
                            }
                        }
                    });
                    long position = getPreferences(MODE_PRIVATE).getLong(positionKey(drama, number), 0);
                    player.setMediaItem(episodeMediaItem(uri, hls), Math.max(0, position));
                    toggle.setEnabled(true);
                    toggle.setAlpha(1f);
                    player.prepare();
                    player.setPlayWhenReady(foreground);
                });
            } catch (Exception error) {
                main.post(() -> {
                    if (request == generation && section.equals("player")) {
                        message.setText("Видео сейчас недоступно.");
                        retry.setVisibility(View.VISIBLE);
                        if (ownFile != null) replace.setVisibility(View.VISIBLE);
                    }
                });
            }
        });
    }

    private void changeEpisode(int direction) {
        if (episodeIndex < 0) return;
        int index = episodeIndex + direction;
        if (index >= 0 && index < order.numbers.size()) play(selected, order.numbers.get(index));
    }

    @SuppressWarnings("deprecation")
    private void setPlayerFullscreen(boolean fullscreen) {
        restorePlaybackSpeed();
        playerFullscreen = fullscreen;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            WindowInsetsController controller = getWindow().getInsetsController();
            if (controller != null) {
                if (fullscreen) {
                    controller.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
                    controller.hide(WindowInsets.Type.systemBars());
                } else {
                    controller.show(WindowInsets.Type.systemBars());
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        controller.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_DEFAULT);
                    }
                }
            }
        } else {
            getWindow().getDecorView().setSystemUiVisibility(fullscreen
                    ? View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                            | View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                    : 0);
        }
        root.requestApplyInsets();
        if (updatePlayerLayout != null) updatePlayerLayout.run();
    }

    private void restorePlaybackSpeed() {
        if (speedIndicator == null || speedIndicator.getVisibility() != View.VISIBLE) return;
        speedIndicator.setVisibility(View.GONE);
        if (player != null) player.setPlaybackSpeed(1f);
    }

    private void releaseVideo() {
        nextEpisodePreloader.cancel();
        canSwipeVideo = false;
        restorePlaybackSpeed();
        speedIndicator = null;
        updatePlayerLayout = null;
        savePosition();
        if (player != null) { player.release(); player = null; }
        playingDrama = null;
        playingNumber = 0;
    }

    private void releasePlayer() {
        releaseVideo();
        if (playerFullscreen) setPlayerFullscreen(false);
    }

    @SuppressWarnings("deprecation")
    @Override public void onBackPressed() {
        if (section.equals("player") && playerFullscreen) {
            setPlayerFullscreen(false);
            return;
        }
        if (section.equals("player") && selected != null) showDrama(selected);
        else if (section.equals("drama") && previousSection.equals("saved")) showSaved();
        else if (section.equals("drama") && previousSection.equals("history")) showHistory();
        else if (section.equals("drama") && previousSection.equals("downloads")) showDownloads();
        else if (!section.equals("catalog")) returnToCatalog();
        else if (!query.isEmpty()) { search.setText(""); hideKeyboard(); }
        else super.onBackPressed();
    }

    @Override public void onConfigurationChanged(Configuration configuration) {
        super.onConfigurationChanged(configuration);
        if (section.equals("catalog")) {
            int scrollY = catalogScroll.getScrollY();
            renderResults();
            catalogScroll.post(() -> catalogScroll.scrollTo(0, scrollY));
        } else if (section.equals("drama") && selected != null) {
            showDrama(selected);
        } else if (section.equals("player") && updatePlayerLayout != null) {
            updatePlayerLayout.run();
        }
    }

    @Override protected void onStart() {
        super.onStart();
        foreground = true;
        episodesOnDevice.refreshGrants();
        if (query.isEmpty()) refreshBrowseCatalog(false);
    }
    @Override protected void onStop() {
        foreground = false;
        nextEpisodePreloader.cancel();
        canSwipeVideo = false;
        restorePlaybackSpeed();
        savePosition();
        if (player != null) player.pause();
        super.onStop();
    }
    @Override public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        if (!focused) {
            canSwipeVideo = false;
            restorePlaybackSpeed();
        }
    }
    @Override protected void onDestroy() {
        ++generation;
        main.removeCallbacksAndMessages(null);
        releasePlayer();
        io.shutdownNow();
        posters.close();
        transfers.shutdown();
        super.onDestroy();
    }
}
