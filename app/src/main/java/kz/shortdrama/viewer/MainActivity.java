package kz.shortdrama.viewer;

import android.app.Activity;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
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
import java.net.HttpURLConnection;
import java.net.URL;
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
public final class MainActivity extends Activity {
    private static final int BG = Color.rgb(12, 14, 22);
    private static final int SURFACE = Color.rgb(28, 31, 44);
    private static final int MUTED = Color.rgb(174, 178, 193);
    private static final int ACCENT = Color.rgb(162, 150, 255);
    private static final List<String> CATALOG_SOURCES = Arrays.asList(
            "vibeshort", "reelshort", "dramawave", "moboreels", "shortmax");
    private final ExecutorService io = Executors.newFixedThreadPool(4);
    private final ExecutorService imageIo = Executors.newFixedThreadPool(3);
    private final Handler main = new Handler(Looper.getMainLooper());
    private final LinkedHashMap<String, VibeSource.Drama> results = new LinkedHashMap<>();
    private final LinkedHashMap<String, Integer> catalogPages = new LinkedHashMap<>();
    private final LinkedHashSet<String> failedCatalogSources = new LinkedHashSet<>();
    private final ArrayList<Future<?>> catalogRequests = new ArrayList<>();
    private CatalogCache catalogCache;
    private CatalogCache.Snapshot catalogSnapshot;
    private int visibleCatalogRows;
    private boolean catalogRefreshFailed;
    private LinearLayout root;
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
    private String source = "vibeshort";
    private int pendingCatalogPages;
    private volatile int generation;
    private boolean loading;
    private boolean foreground;
    private Runnable pendingSearch;
    private final ArrayList<Integer> episodeNumbers = new ArrayList<>();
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
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);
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
        showCatalog();
        loadResults(true);
        JSONArray history = history();
        JSONObject last = history.optJSONObject(0);
        if (state == null && last != null && !last.optBoolean("finalEpisode") && last.optInt("episode") > 0) {
            VibeSource.Drama drama = dramaFromJson(last);
            if (isHistorySource(drama.source)) showDrama(drama, last.optInt("episode"));
        }
    }

    private int dp(float value) { return (int) (value * getResources().getDisplayMetrics().density + 0.5f); }

    private GradientDrawable background(int color, int radius) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(dp(radius));
        return drawable;
    }

    private RippleDrawable touchBackground(int color, int radius) {
        return new RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), background(color, radius),
                background(Color.WHITE, radius));
    }

    private TextView text(String value, int size, int color, boolean bold) {
        TextView text = new TextView(this);
        text.setText(value);
        text.setTextSize(size);
        text.setTextColor(color);
        if (bold) text.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return text;
    }

    private Button button(String label) {
        Button button = new Button(this);
        button.setText(label);
        button.setAllCaps(false);
        button.setTextColor(Color.WHITE);
        button.setTextSize(14);
        button.setBackground(touchBackground(SURFACE, 10));
        return button;
    }

    private ImageButton iconButton(int icon, String label) {
        ImageButton button = new ImageButton(this);
        button.setScaleType(ImageView.ScaleType.CENTER);
        button.setImageResource(icon);
        button.setImageTintList(ColorStateList.valueOf(Color.WHITE));
        button.setContentDescription(label);
        button.setTooltipText(label);
        button.setBackground(touchBackground(Color.TRANSPARENT, 10));
        return button;
    }

    private LinearLayout column() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        return layout;
    }

    private void addGap(LinearLayout layout, int height) {
        layout.addView(new View(this), new LinearLayout.LayoutParams(1, dp(height)));
    }

    private LinearLayout base(String heading, boolean back) {
        root.removeAllViews();
        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(back ? 6 : 16), dp(2), dp(8), dp(2));
        if (back) {
            ImageButton previous = iconButton(R.drawable.ic_back, "Назад");
            previous.setOnClickListener(v -> onBackPressed());
            header.addView(previous, new LinearLayout.LayoutParams(dp(48), dp(48)));
        }
        TextView title = text(heading, 20, Color.WHITE, true);
        title.setGravity(Gravity.CENTER_VERTICAL);
        title.setMaxLines(1);
        title.setEllipsize(TextUtils.TruncateAt.END);
        header.addView(title, new LinearLayout.LayoutParams(0, dp(48), 1));
        root.addView(header);
        return header;
    }

    private void showCatalog() {
        releasePlayer();
        section = "catalog";
        selected = null;
        LinearLayout toolbar = base("Короткие сериалы", false);
        ImageButton saved = iconButton(R.drawable.ic_bookmark, "Закладки");
        saved.setOnClickListener(v -> showSaved());
        toolbar.addView(saved, new LinearLayout.LayoutParams(dp(48), dp(48)));
        ImageButton history = iconButton(R.drawable.ic_history, "История просмотра");
        history.setOnClickListener(v -> showHistory());
        toolbar.addView(history, new LinearLayout.LayoutParams(dp(48), dp(48)));

        LinearLayout controls = column();
        controls.setPadding(dp(16), dp(3), dp(16), dp(4));
        LinearLayout searchBar = new LinearLayout(this);
        searchBar.setGravity(Gravity.CENTER_VERTICAL);
        searchBar.setBackground(background(SURFACE, 11));
        search = new EditText(this);
        search.setId(R.id.catalog_search);
        search.setSingleLine(true);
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
        sourceStrip.setVisibility(query.isEmpty() ? View.VISIBLE : View.GONE);
        LinearLayout sources = new LinearLayout(this);
        sources.setGravity(Gravity.CENTER_VERTICAL);
        for (String value : CATALOG_SOURCES) {
            boolean active = source.equals(value);
            Button item = button(sourceName(value));
            item.setSingleLine(true);
            item.setTextSize(12);
            item.setMinWidth(0);
            item.setMinimumWidth(0);
            item.setPadding(dp(9), 0, dp(9), 0);
            item.setTextColor(active ? ACCENT : MUTED);
            item.setSelected(active);
            item.setBackground(touchBackground(active ? SURFACE : Color.TRANSPARENT, 8));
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
        body = column();
        body.setPadding(dp(16), 0, dp(16), dp(16));
        scroll.addView(body);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                query = s.toString().trim();
                sourceStrip.setVisibility(query.isEmpty() ? View.VISIBLE : View.GONE);
                clearSearch.setVisibility(s.length() == 0 ? View.INVISIBLE : View.VISIBLE);
                if (pendingSearch != null) main.removeCallbacks(pendingSearch);
                ++generation;
                loading = true;
                results.clear();
                renderResults();
                pendingSearch = () -> loadResults(true);
                main.postDelayed(pendingSearch, 400);
            }
            public void afterTextChanged(Editable e) { }
        });
        renderResults();
    }

    private String sourceName(String value) {
        switch (value) {
            case "reelshort": return "ReelShort";
            case "dramawave": return "DramaWave";
            case "moboreels": return "MoboReels";
            case "dramabox": return "DramaBox";
            case "shortmax": return "ShortMax";
            default: return "VibeShort";
        }
    }

    private void selectSource(String value) {
        if (source.equals(value)) return;
        if (pendingSearch != null) main.removeCallbacks(pendingSearch);
        source = value;
        showCatalog();
        loadResults(true);
    }

    private void loadResults(boolean reset) {
        if (!section.equals("catalog")) return;
        if (query.isEmpty()) {
            if (reset) {
                catalogSnapshot = null;
                visibleCatalogRows = ReelSource.PAGE_SIZE;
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
            for (String provider : CATALOG_SOURCES) catalogPages.put(provider, 1);
            loading = true;
            renderResults();
        }
        requestCatalogPages(false);
    }

    private void refreshBrowseCatalog(boolean force) {
        if (!section.equals("catalog") || !query.isEmpty() || loading) return;
        long now = System.currentTimeMillis();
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
            if (!force && saved != null && saved.isFresh(System.currentTimeMillis())) {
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
            case "moboreels":
                return NartoSource.catalog(provider, "");
            default:
                return VibeSource.catalog(1);
        }
    }

    private void displayBrowseCatalog(CatalogCache.Snapshot snapshot) {
        catalogSnapshot = snapshot;
        results.clear();
        resultList.removeAllViews();
        if (snapshot != null) appendBrowseRows(0);
    }

    private void appendBrowseRows(int first) {
        int limit = hasPagedCatalog() ? visibleCatalogRows : catalogSnapshot.dramas.size();
        for (int i = first; i < Math.min(limit, catalogSnapshot.dramas.size()); i++) {
            VibeSource.Drama drama = catalogSnapshot.dramas.get(i);
            if (results.putIfAbsent(drama.source + ":" + drama.id, drama) == null) addDrama(resultList, drama);
        }
    }

    private boolean hasPagedCatalog() {
        return source.equals("reelshort") || OfficialCatalog.supports(source);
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
        if (OfficialCatalog.supports(provider)) return searchOfficialCatalog(provider, currentQuery);
        switch (provider) {
            case "reelshort":
                return currentQuery.isEmpty() ? ReelSource.catalog(page) : ReelSource.search(currentQuery, page);
            case "dramawave":
            case "dramabox":
            case "moboreels":
                return NartoSource.catalog(provider, currentQuery);
            default:
                return currentQuery.isEmpty() ? VibeSource.catalog(page) : VibeSource.search(currentQuery, page);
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
        String query = text.toLowerCase(Locale.ROOT);
        List<VibeSource.Drama> matches = new ArrayList<>();
        for (VibeSource.Drama drama : dramas) {
            if (drama.title.toLowerCase(Locale.ROOT).contains(query)) matches.add(drama);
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
                    addDrama(resultList, drama);
                    addedResults = true;
                }
            }
            boolean hasNextPage = provider.equals("reelshort") ? found.size() == ReelSource.PAGE_SIZE
                    : provider.equals("vibeshort") && !currentQuery.isEmpty();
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
            body.addView(text("Результаты поиска по всем источникам", 16, Color.WHITE, true));
            addGap(body, 6);
        } else if (source.equals("dramawave") || source.equals("dramabox")) {
            body.addView(text("Подборка с пометками дубляжа и озвучки", 13, MUTED, false));
            addGap(body, 6);
        } else if (source.equals("moboreels")) {
            body.addView(text("Названия переведены. Язык озвучки может отличаться.", 13, MUTED, false));
            addGap(body, 6);
        } else if (OfficialCatalog.supports(source)) {
            body.addView(text(OfficialCatalog.languageNote(source), 13, MUTED, false));
            addGap(body, 6);
        }
        resultList = column();
        body.addView(resultList);
        for (VibeSource.Drama drama : results.values()) addDrama(resultList, drama);
        resultFooter = column();
        body.addView(resultFooter);
        renderResultFooter();
    }

    private void renderResultFooter() {
        resultFooter.removeAllViews();
        if (query.isEmpty()) {
            if (loading) {
                resultFooter.addView(text(catalogSnapshot == null ? "Загрузка…" : "Обновляем каталог…", 13, MUTED, false));
            } else if (catalogRefreshFailed) {
                resultFooter.addView(text(catalogSnapshot == null ? "Не удалось загрузить каталог"
                        : "Не удалось обновить каталог", 13, MUTED, false));
                addGap(resultFooter, 6);
                Button retry = button("Повторить");
                retry.setOnClickListener(v -> refreshBrowseCatalog(true));
                resultFooter.addView(retry, new LinearLayout.LayoutParams(-1, dp(48)));
            } else if (results.isEmpty()) {
                resultFooter.addView(text("Ничего не найдено", 13, MUTED, false));
            }
            if (hasPagedCatalog() && catalogSnapshot != null
                    && visibleCatalogRows < catalogSnapshot.dramas.size()) {
                showMoreCatalogResults();
            }
            return;
        }
        if (loading) {
            resultFooter.addView(text("Загрузка…", 13, MUTED, false));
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
            resultFooter.addView(text("Ничего не найдено", 13, MUTED, false));
        }
        if (catalogPages.size() > failedCatalogSources.size()) {
            showMoreCatalogResults();
        }
    }

    private void showMoreCatalogResults() {
        addGap(resultFooter, 6);
        Button next = button("Показать ещё");
        next.setOnClickListener(v -> loadResults(false));
        resultFooter.addView(next, new LinearLayout.LayoutParams(-1, dp(48)));
    }

    private void addDrama(LinearLayout parent, VibeSource.Drama drama) {
        LinearLayout row = new LinearLayout(this);
        row.setPadding(0, dp(5), dp(6), dp(5));
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(touchBackground(Color.TRANSPARENT, 8));
        ImageView cover = new ImageView(this);
        cover.setScaleType(ImageView.ScaleType.CENTER_CROP);
        cover.setBackground(background(SURFACE, 6));
        cover.setClipToOutline(true);
        row.addView(cover, new LinearLayout.LayoutParams(dp(52), dp(72)));
        LinearLayout info = column();
        info.setPadding(dp(11), 0, 0, 0);
        TextView name = text(drama.title, 15, Color.WHITE, true);
        name.setMaxLines(2);
        name.setEllipsize(TextUtils.TruncateAt.END);
        info.addView(name);
        info.addView(text(sourceName(drama.source), 12, ACCENT, false));
        if (!drama.description.isEmpty()) {
            TextView description = text(drama.description, 12, MUTED, false);
            description.setMaxLines(1);
            description.setEllipsize(TextUtils.TruncateAt.END);
            info.addView(description);
        }
        row.addView(info, new LinearLayout.LayoutParams(0, -2, 1));
        row.setOnClickListener(v -> {
            JSONObject watched = historyEntry(drama);
            showDrama(drama, watched != null && !watched.optBoolean("finalEpisode") ? watched.optInt("episode") : 0);
        });
        parent.addView(row, new LinearLayout.LayoutParams(-1, -2));
        addGap(parent, 2);
        loadImage(drama.coverUrl, cover);
    }

    private void loadImage(String address, ImageView target) {
        if (address == null || !address.startsWith("https://")) return;
        imageIo.execute(() -> {
            HttpURLConnection connection = null;
            try {
                connection = (HttpURLConnection) new URL(address).openConnection();
                connection.setConnectTimeout(10000);
                connection.setReadTimeout(10000);
                BitmapFactory.Options options = new BitmapFactory.Options();
                options.inSampleSize = 4;
                Bitmap image = BitmapFactory.decodeStream(connection.getInputStream(), null, options);
                if (image != null) main.post(() -> target.setImageBitmap(image));
            } catch (Exception ignored) {
            } finally { if (connection != null) connection.disconnect(); }
        });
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
        return CATALOG_SOURCES.contains(provider) || "dramabox".equals(provider);
    }

    private String watchedEpisodesKey(VibeSource.Drama drama) {
        return "watched_episodes_" + drama.source + ":" + drama.id;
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
        ++generation;
        section = "history";
        releasePlayer();
        base("История", true);
        ScrollView scroll = new ScrollView(this);
        LinearLayout list = column();
        list.setPadding(dp(16), 0, dp(16), dp(16));
        scroll.addView(list);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        JSONArray items = history();
        for (int i = 0; i < items.length(); i++) {
            JSONObject item = items.optJSONObject(i);
            if (item == null) continue;
            VibeSource.Drama drama = dramaFromJson(item);
            if (!isHistorySource(drama.source)) continue;
            list.addView(text("Серия " + item.optInt("episode"), 12, MUTED, false));
            addDrama(list, drama);
        }
        if (list.getChildCount() == 0) list.addView(text("Просмотренные сериалы появятся здесь.", 15, MUTED, false));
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
        ++generation;
        section = "saved";
        releasePlayer();
        base("Закладки", true);
        ScrollView scroll = new ScrollView(this);
        LinearLayout list = column();
        list.setPadding(dp(16), 0, dp(16), dp(16));
        scroll.addView(list);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        JSONArray items = saved();
        for (int i = 0; i < items.length(); i++) {
            JSONObject item = items.optJSONObject(i);
            if (item == null) continue;
            VibeSource.Drama drama = dramaFromJson(item);
            if (CATALOG_SOURCES.contains(drama.source)) addDrama(list, drama);
        }
        if (list.getChildCount() == 0) list.addView(text("Здесь появятся сохранённые сериалы.", 15, MUTED, false));
    }

    private void showDrama(VibeSource.Drama drama) { showDrama(drama, 0); }

    private void showDrama(VibeSource.Drama drama, int resumeEpisode) {
        ++generation;
        if (!section.equals("player")) previousSection = section;
        section = "drama";
        selected = drama;
        releasePlayer();
        LinearLayout toolbar = base(sourceName(drama.source), true);
        ImageButton bookmark = iconButton(R.drawable.ic_bookmark, "Добавить в закладки");
        bookmark.setOnClickListener(v -> {
            toggleSaved(drama);
            updateBookmarkButton(bookmark, drama);
        });
        updateBookmarkButton(bookmark, drama);
        toolbar.addView(bookmark, new LinearLayout.LayoutParams(dp(48), dp(48)));
        ScrollView scroll = new ScrollView(this);
        LinearLayout details = column();
        details.setPadding(dp(16), dp(3), dp(16), dp(16));
        scroll.addView(details);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        details.addView(text(drama.title, 22, Color.WHITE, true));
        if (!drama.description.isEmpty()) {
            addGap(details, 6);
            details.addView(text(drama.description, 14, MUTED, false));
        }
        addGap(details, 13);
        details.addView(text("Серии", 17, Color.WHITE, true));
        addGap(details, 7);
        TextView message = text("Загрузка серий…", 14, MUTED, false);
        details.addView(message);
        int request = generation;
        boolean official = OfficialCatalog.supports(drama.source);
        io.execute(() -> {
            try {
                List<VibeSource.Episode> episodes = official ? OfficialCatalog.episodes(drama)
                        : drama.source.equals("reelshort") ? ReelSource.episodes(drama)
                        : drama.source.equals("vibeshort") ? VibeSource.episodes(drama) : NartoSource.episodes(drama);
                main.post(() -> {
                    if (request != generation || !section.equals("drama")) return;
                    episodeNumbers.clear();
                    if (episodes.isEmpty()) {
                        message.setText("Серии не найдены.");
                        return;
                    }
                    message.setVisibility(View.GONE);
                    for (VibeSource.Episode episode : episodes) episodeNumbers.add(episode.number);
                    int resumeIndex = episodeNumbers.indexOf(resumeEpisode);
                    if (resumeIndex >= 0 && resumeIndex < episodeNumbers.size() - 1) {
                        play(drama, resumeEpisode);
                        return;
                    }
                    GridLayout episodeGrid = new GridLayout(this);
                    int columns = Math.max(1, Math.min(8, (getResources().getConfiguration().screenWidthDp - 32) / 60));
                    episodeGrid.setColumnCount(columns);
                    Set<String> watched = getPreferences(MODE_PRIVATE)
                            .getStringSet(watchedEpisodesKey(drama), Collections.emptySet());
                    for (VibeSource.Episode episode : episodes) {
                        String number = Integer.toString(episode.number);
                        boolean completed = watched.contains(number);
                        boolean paid = !episode.isFree
                                && !drama.source.equals("dramawave")
                                && !drama.source.equals("moboreels");
                        FrameLayout cell = new FrameLayout(this);
                        Button entry = button(number);
                        entry.setStateListAnimator(null);
                        entry.setContentDescription("Серия " + number
                                + (paid ? ", платная" : "")
                                + (completed ? ", просмотрена" : ""));
                        if (completed) {
                            entry.setTextColor(ACCENT);
                            entry.setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_watched, 0, 0, 0);
                            entry.setCompoundDrawableTintList(ColorStateList.valueOf(ACCENT));
                            entry.setCompoundDrawablePadding(dp(2));
                        }
                        entry.setMinWidth(0);
                        entry.setMinimumWidth(0);
                        entry.setPadding(dp(4), 0, dp(4), 0);
                        entry.setOnClickListener(v -> play(drama, episode.number));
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
                        episodeGrid.addView(cell, params);
                    }
                    details.addView(episodeGrid, new LinearLayout.LayoutParams(-1, -2));
                });
            } catch (Exception error) {
                main.post(() -> { if (request == generation && section.equals("drama")) message.setText("Не удалось загрузить серии. Вернитесь и повторите попытку."); });
            }
        });
    }

    private void updateBookmarkButton(ImageButton button, VibeSource.Drama drama) {
        boolean bookmarked = isSaved(drama);
        String label = bookmarked ? "Убрать из закладок" : "Добавить в закладки";
        button.setImageResource(bookmarked ? R.drawable.ic_bookmark_filled : R.drawable.ic_bookmark);
        button.setImageTintList(ColorStateList.valueOf(bookmarked ? ACCENT : Color.WHITE));
        button.setContentDescription(label);
        button.setTooltipText(label);
    }

    private void play(VibeSource.Drama drama, int number) {
        play(drama, number, false);
    }

    private Uri episodeUri(VibeSource.Drama drama, int number, boolean reserve, boolean confirmedRussian)
            throws IOException {
        if (OfficialCatalog.supports(drama.source)) {
            return Uri.parse(OfficialCatalog.stream(drama, number, reserve, confirmedRussian));
        }
        switch (drama.source) {
            case "reelshort":
                return Uri.parse(reserve ? ReelSource.nartoStream(drama, number, true) : ReelSource.stream(drama, number));
            case "vibeshort":
                return Uri.parse(reserve ? VibeSource.nartoStream(drama, number, true, confirmedRussian)
                        : VibeSource.stream(drama, number, confirmedRussian));
            default:
                return Uri.parse(NartoSource.stream(drama, number, reserve));
        }
    }

    private MediaItem episodeMediaItem(Uri uri, boolean hls) {
        return new MediaItem.Builder().setUri(uri).setMimeType(hls ? MimeTypes.APPLICATION_M3U8 : null).build();
    }

    private void play(VibeSource.Drama drama, int number, boolean useReserve) {
        int request = ++generation;
        releaseVideo();
        episodeIndex = episodeNumbers.indexOf(number);
        section = "player";
        LinearLayout header = base("Серия " + number, true);
        TextView title = text(drama.title, 14, MUTED, false);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        title.setPadding(dp(16), 0, dp(16), dp(6));
        root.addView(title);
        TextView message = text("Получаем видео…", 14, MUTED, false);
        message.setPadding(dp(16), dp(8), dp(16), dp(8));
        root.addView(message);
        Button retry = button("Повторить");
        retry.setVisibility(View.GONE);
        retry.setOnClickListener(v -> play(drama, number));
        root.addView(retry, new LinearLayout.LayoutParams(-1, dp(40)));
        String russianKey = drama.source.equals("vibeshort")
                ? "russian_audio_" + drama.id : "russian_audio_" + drama.source + "_" + drama.id;
        boolean supportsConfirmRussian = drama.source.equals("vibeshort") || drama.source.equals("shortmax");
        boolean confirmedRussian = supportsConfirmRussian
                && getPreferences(MODE_PRIVATE).getBoolean(russianKey, false);
        String lowerTitle = drama.title.toLowerCase(java.util.Locale.ROOT);
        boolean canConfirmRussian = supportsConfirmRussian && !confirmedRussian
                && !lowerTitle.contains("дубляж") && !lowerTitle.contains("озвучка");
        Button confirmRussian = button("Первые серии на русском — попробовать");
        confirmRussian.setVisibility(View.GONE);
        confirmRussian.setOnClickListener(v -> {
            getPreferences(MODE_PRIVATE).edit().putBoolean(russianKey, true).apply();
            play(drama, number);
        });
        root.addView(confirmRussian, new LinearLayout.LayoutParams(-1, dp(48)));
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
        controls.setGravity(Gravity.CENTER_VERTICAL);
        ImageButton previous = iconButton(R.drawable.player_previous, "Предыдущая серия");
        ImageButton toggle = iconButton(R.drawable.player_play, "Воспроизвести");
        ImageButton next = iconButton(R.drawable.player_next, "Следующая серия");
        ImageButton autoNext = iconButton(R.drawable.player_auto_next, "Автоследующая серия");
        ImageButton fullscreen = iconButton(R.drawable.player_fullscreen, "На весь экран");
        previous.setEnabled(episodeIndex > 0);
        previous.setAlpha(previous.isEnabled() ? 1f : .38f);
        toggle.setEnabled(false);
        toggle.setAlpha(.38f);
        next.setEnabled(episodeIndex >= 0 && episodeIndex < episodeNumbers.size() - 1);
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
        controls.addView(previous, new LinearLayout.LayoutParams(controlSize, controlSize));
        controls.addView(toggle, new LinearLayout.LayoutParams(controlSize, controlSize));
        SeekBar seek = new SeekBar(this);
        seek.setMax(1000);
        seek.setThumbTintList(ColorStateList.valueOf(ACCENT));
        seek.setProgressTintList(ColorStateList.valueOf(ACCENT));
        seek.setContentDescription("Позиция воспроизведения");
        controls.addView(seek, new LinearLayout.LayoutParams(0, controlSize, 1));
        controls.addView(next, new LinearLayout.LayoutParams(controlSize, controlSize));
        controls.addView(autoNext, new LinearLayout.LayoutParams(controlSize, controlSize));
        controls.addView(fullscreen, new LinearLayout.LayoutParams(controlSize, controlSize));
        stage.addView(controls, new FrameLayout.LayoutParams(-1, controlSize, Gravity.BOTTOM));
        View.OnClickListener toggleControls = v -> controls.setVisibility(controls.isShown() ? View.INVISIBLE : View.VISIBLE);
        updatePlayerLayout = () -> {
            header.setVisibility(playerFullscreen ? View.GONE : View.VISIBLE);
            title.setVisibility(playerFullscreen ? View.GONE : View.VISIBLE);
            frameParams.bottomMargin = playerFullscreen ? 0 : controlSize;
            frame.setLayoutParams(frameParams);
            frame.setOnClickListener(playerFullscreen ? toggleControls : null);
            frame.setClickable(playerFullscreen);
            frame.setContentDescription(playerFullscreen ? "Показать или скрыть управление" : null);
            controls.setBackgroundColor(playerFullscreen ? 0xB30C0E16 : BG);
            controls.setVisibility(View.VISIBLE);
            fullscreen.setImageResource(playerFullscreen ? R.drawable.player_fullscreen_exit : R.drawable.player_fullscreen);
            fullscreen.setContentDescription(playerFullscreen ? "Выйти из полноэкранного режима" : "На весь экран");
            fullscreen.setTooltipText(fullscreen.getContentDescription());
        };
        updatePlayerLayout.run();

        GestureDetector gestures = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDown(MotionEvent event) { return true; }

            @Override public boolean onSingleTapUp(MotionEvent event) {
                return playerFullscreen && frame.performClick();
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
            public void run() {
                if (request != generation || !section.equals("player")) return;
                if (player != null) {
                    long duration = player.getDuration();
                    if (duration > 0 && !seek.isPressed()) seek.setProgress((int) (player.getCurrentPosition() * 1000 / duration));
                }
                main.postDelayed(this, 500);
            }
        };
        main.post(update);
        io.execute(() -> {
            try {
                Uri uri = episodeUri(drama, number, useReserve, confirmedRussian);
                boolean hls = VideoCache.isHls(drama, uri);
                MediaSource.Factory factory = VideoCache.mediaSourceFactory(this, drama, number, useReserve, hls);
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
                            if (!playing || !foreground || !next.isEnabled()) {
                                nextEpisodePreloader.cancel();
                                return;
                            }
                            int nextNumber = episodeNumbers.get(episodeIndex + 1);
                            nextEpisodePreloader.start(() -> {
                                Uri nextUri = episodeUri(drama, nextNumber, false, confirmedRussian);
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
                            boolean playing = current.getPlayWhenReady() && state != Player.STATE_ENDED;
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
                            if (!useReserve) {
                                message.setText("Пробуем получить видео заново…");
                                main.post(() -> { if (request == generation && section.equals("player")) play(drama, number, true); });
                            } else {
                                message.setText("Не удалось воспроизвести видео.");
                                retry.setVisibility(View.VISIBLE);
                                if (canConfirmRussian) confirmRussian.setVisibility(View.VISIBLE);
                            }
                        }
                        private boolean recorded;
                        @Override public void onPlaybackStateChanged(int state) {
                            if (request != generation) return;
                            if (state == Player.STATE_READY) {
                                message.setVisibility(View.GONE);
                                if (!recorded) {
                                    recorded = true;
                                    recordHistory(drama, number, episodeIndex == episodeNumbers.size() - 1);
                                }
                            } else if (state == Player.STATE_ENDED) {
                                restorePlaybackSpeed();
                                markEpisodeWatched(drama, number);
                                if (foreground && player.getPlayWhenReady() && next.isEnabled() && autoNext.isSelected()) {
                                    main.post(() -> {
                                        if (request == generation && foreground && player.getPlayWhenReady() && autoNext.isSelected()) {
                                            changeEpisode(1);
                                        }
                                    });
                                }
                            }
                        }
                    });
                    player.setMediaItem(episodeMediaItem(uri, hls));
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
                        if (canConfirmRussian) confirmRussian.setVisibility(View.VISIBLE);
                    }
                });
            }
        });
    }

    private void changeEpisode(int direction) {
        if (episodeIndex < 0) return;
        int index = episodeIndex + direction;
        if (index >= 0 && index < episodeNumbers.size()) play(selected, episodeNumbers.get(index));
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
                    controller.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_BARS_BY_SWIPE);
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
        if (player != null) { player.release(); player = null; }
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
        ++generation;
        if (section.equals("player") && selected != null) showDrama(selected);
        else if (section.equals("drama") && previousSection.equals("saved")) showSaved();
        else if (section.equals("drama") && previousSection.equals("history")) showHistory();
        else if (section.equals("drama") || section.equals("saved") || section.equals("history")) {
            boolean refresh = loading || results.isEmpty();
            loading = false;
            showCatalog();
            if (query.isEmpty()) refreshBrowseCatalog(false);
            else if (refresh) loadResults(true);
        }
        else super.onBackPressed();
    }

    @Override protected void onStart() {
        super.onStart();
        foreground = true;
        if (query.isEmpty()) refreshBrowseCatalog(false);
    }
    @Override protected void onStop() {
        foreground = false;
        nextEpisodePreloader.cancel();
        canSwipeVideo = false;
        restorePlaybackSpeed();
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
        imageIo.shutdownNow();
        super.onDestroy();
    }
}
