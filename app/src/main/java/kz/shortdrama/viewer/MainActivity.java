package kz.shortdrama.viewer;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.MotionEvent;
import android.widget.SeekBar;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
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
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.media3.ui.PlayerView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

@UnstableApi
public final class MainActivity extends Activity {
    private static final int BG = Color.rgb(12, 14, 22);
    private static final int SURFACE = Color.rgb(28, 31, 44);
    private static final int MUTED = Color.rgb(174, 178, 193);
    private static final int ACCENT = Color.rgb(162, 150, 255);
    private final ExecutorService io = Executors.newFixedThreadPool(4);
    private final ExecutorService imageIo = Executors.newFixedThreadPool(3);
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ArrayList<VibeSource.Drama> results = new ArrayList<>();
    private LinearLayout root;
    private LinearLayout body;
    private EditText search;
    private TextView status;
    private ExoPlayer player;
    private VibeSource.Drama selected;
    private String query = "";
    private String section = "catalog";
    private String previousSection = "catalog";
    private String source = "vibeshort";
    private int page = 1;
    private int generation;
    private boolean loading;
    private boolean more = true;
    private boolean foreground;
    private Runnable pendingSearch;
    private final ArrayList<Integer> episodeNumbers = new ArrayList<>();
    private int episodeIndex;
    private float touchX, touchY;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            view.setPadding(insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(),
                    insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
            return insets;
        });
        setContentView(root);
        showCatalog();
        loadResults(true);
        JSONArray history = history();
        JSONObject last = history.optJSONObject(0);
        if (state == null && last != null && !last.optBoolean("finalEpisode") && last.optInt("episode") > 0) {
            showDrama(dramaFromJson(last), last.optInt("episode"));
        }
    }

    private int dp(float value) { return (int) (value * getResources().getDisplayMetrics().density + 0.5f); }

    private GradientDrawable background(int color, int radius) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(dp(radius));
        return drawable;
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
        button.setBackground(background(SURFACE, 12));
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

    private void base(String heading, boolean back) {
        root.removeAllViews();
        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(18), dp(12), dp(18), dp(12));
        if (back) {
            Button previous = button("‹");
            previous.setTextSize(24);
            previous.setOnClickListener(v -> onBackPressed());
            header.addView(previous, new LinearLayout.LayoutParams(dp(48), dp(44)));
        }
        TextView title = text(heading, 23, Color.WHITE, true);
        if (back) title.setPadding(dp(14), 0, 0, 0);
        header.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        root.addView(header);
    }

    private void showCatalog() {
        releasePlayer();
        section = "catalog";
        selected = null;
        base("Короткие сериалы", false);
        LinearLayout controls = column();
        controls.setPadding(dp(18), 0, dp(18), dp(12));
        search = new EditText(this);
        search.setSingleLine(true);
        search.setTextColor(Color.WHITE);
        search.setHintTextColor(MUTED);
        search.setHint(source.equals("reelshort") ? "Поиск по подборке ReelShort" : "Поиск по названию");
        search.setTextSize(16);
        search.setPadding(dp(14), 0, dp(14), 0);
        search.setBackground(background(SURFACE, 12));
        search.setText(query);
        controls.addView(search, new LinearLayout.LayoutParams(-1, dp(50)));
        addGap(controls, 10);
        LinearLayout tabs = new LinearLayout(this);
        Button catalog = button("Каталог");
        Button saved = button("Закладки");
        Button history = button("История");
        catalog.setOnClickListener(v -> { section = "catalog"; showCatalog(); loadResults(true); });
        saved.setOnClickListener(v -> showSaved());
        history.setOnClickListener(v -> showHistory());
        tabs.addView(catalog, new LinearLayout.LayoutParams(0, dp(44), 1));
        LinearLayout.LayoutParams savedParams = new LinearLayout.LayoutParams(0, dp(44), 1);
        savedParams.leftMargin = dp(8);
        tabs.addView(saved, savedParams);
        LinearLayout.LayoutParams historyParams = new LinearLayout.LayoutParams(0, dp(44), 1);
        historyParams.leftMargin = dp(8);
        tabs.addView(history, historyParams);
        controls.addView(tabs);
        addGap(controls, 10);
        String[][] sourceRows = {{"vibeshort", "reelshort"}, {"dramawave", "moboreels"}};
        for (String[] row : sourceRows) {
            LinearLayout sources = new LinearLayout(this);
            for (int i = 0; i < row.length; i++) {
                String value = row[i];
                Button item = button(sourceName(value));
                item.setBackground(background(source.equals(value) ? ACCENT : SURFACE, 12));
                item.setOnClickListener(v -> selectSource(value));
                LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, dp(44), 1);
                if (i > 0) params.leftMargin = dp(8);
                sources.addView(item, params);
            }
            controls.addView(sources);
            if (row == sourceRows[0]) addGap(controls, 8);
        }
        root.addView(controls);
        ScrollView scroll = new ScrollView(this);
        body = column();
        body.setPadding(dp(18), 0, dp(18), dp(24));
        scroll.addView(body);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                query = s.toString().trim();
                if (pendingSearch != null) main.removeCallbacks(pendingSearch);
                ++generation;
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
        int request = ++generation;
        if (reset) { page = 1; results.clear(); more = true; }
        if (!more) return;
        loading = true;
        renderResults();
        int nextPage = page;
        String currentQuery = query;
        String currentSource = source;
        io.execute(() -> {
            try {
                List<VibeSource.Drama> found;
                if (currentSource.equals("reelshort")) {
                    found = currentQuery.isEmpty() ? ReelSource.catalog(nextPage)
                            : ReelSource.search(currentQuery, nextPage);
                } else if (currentSource.equals("dramawave") || currentSource.equals("dramabox") || currentSource.equals("moboreels")) {
                    found = NartoSource.catalog(currentSource, currentQuery);
                } else {
                    found = currentQuery.isEmpty() ? VibeSource.catalog(nextPage)
                            : VibeSource.search(currentQuery, nextPage);
                }
                main.post(() -> {
                    if (request != generation || !section.equals("catalog")) return;
                    loading = false;
                    results.addAll(found);
                    more = currentSource.equals("reelshort") ? found.size() == 12
                            : currentSource.equals("vibeshort") && !currentQuery.isEmpty() && !found.isEmpty();
                    page = nextPage + 1;
                    renderResults();
                });
            } catch (Exception error) {
                main.post(() -> {
                    if (request != generation || !section.equals("catalog")) return;
                    loading = false;
                    renderResults();
                    status.setText("Не удалось загрузить данные. Проверьте подключение и повторите.");
                });
            }
        });
    }

    private void renderResults() {
        if (body == null || !section.equals("catalog")) return;
        body.removeAllViews();
        String sourceName = sourceName(source);
        body.addView(text(query.isEmpty() ? "Каталог " + sourceName : "Результаты поиска", 19, Color.WHITE, true));
        if (source.equals("dramawave") || source.equals("dramabox")) {
            body.addView(text("Русские названия с пометкой дубляжа; поиск по подборке", 13, MUTED, false));
        } else if (source.equals("moboreels")) {
            body.addView(text("Поиск по подборке. Названия переведены; язык озвучки может быть другим.", 13, MUTED, false));
        }
        addGap(body, 12);
        for (VibeSource.Drama drama : results) addDrama(body, drama);
        status = text(loading ? "Загрузка…" : results.isEmpty() ?
                (source.equals("dramawave") || source.equals("dramabox") ? "Русские сериалы с пометкой дубляжа не найдены." : "Пока ничего не найдено.") : "", 14, MUTED, false);
        body.addView(status);
        if (!loading && more) {
            Button next = button(results.isEmpty() ? "Повторить" : "Показать ещё");
            next.setOnClickListener(v -> loadResults(results.isEmpty()));
            addGap(body, 10);
            body.addView(next, new LinearLayout.LayoutParams(-1, dp(48)));
        }
    }

    private void addDrama(LinearLayout parent, VibeSource.Drama drama) {
        LinearLayout row = new LinearLayout(this);
        row.setPadding(dp(10), dp(10), dp(10), dp(10));
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(background(SURFACE, 14));
        ImageView cover = new ImageView(this);
        cover.setScaleType(ImageView.ScaleType.CENTER_CROP);
        cover.setBackground(background(Color.rgb(49, 52, 67), 8));
        row.addView(cover, new LinearLayout.LayoutParams(dp(76), dp(105)));
        LinearLayout info = column();
        info.setPadding(dp(14), 0, 0, 0);
        TextView name = text(drama.title, 16, Color.WHITE, true);
        name.setMaxLines(3);
        info.addView(name);
        info.addView(text(sourceName(drama.source), 12, MUTED, false));
        addGap(info, 7);
        TextView description = text(drama.description, 13, MUTED, false);
        description.setMaxLines(3);
        info.addView(description);
        row.addView(info, new LinearLayout.LayoutParams(0, -2, 1));
        row.setOnClickListener(v -> {
            JSONObject watched = historyEntry(drama);
            showDrama(drama, watched != null && !watched.optBoolean("finalEpisode") ? watched.optInt("episode") : 0);
        });
        parent.addView(row, new LinearLayout.LayoutParams(-1, -2));
        addGap(parent, 10);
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
        base("История просмотра", true);
        ScrollView scroll = new ScrollView(this);
        LinearLayout list = column();
        list.setPadding(dp(18), 0, dp(18), dp(24));
        scroll.addView(list);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        JSONArray items = history();
        if (items.length() == 0) list.addView(text("Просмотренные сериалы появятся здесь.", 15, MUTED, false));
        for (int i = 0; i < items.length(); i++) {
            JSONObject item = items.optJSONObject(i);
            if (item == null) continue;
            list.addView(text("Серия " + item.optInt("episode"), 14, MUTED, false));
            addGap(list, 6);
            addDrama(list, dramaFromJson(item));
        }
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
        list.setPadding(dp(18), 0, dp(18), dp(24));
        scroll.addView(list);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        JSONArray items = saved();
        if (items.length() == 0) list.addView(text("Здесь появятся сохранённые сериалы.", 15, MUTED, false));
        for (int i = 0; i < items.length(); i++) {
            JSONObject item = items.optJSONObject(i);
            if (item == null || item.optString("source").equals("dramabox")) continue;
            addDrama(list, dramaFromJson(item));
        }
    }

    private void showDrama(VibeSource.Drama drama) { showDrama(drama, 0); }

    private void showDrama(VibeSource.Drama drama, int resumeEpisode) {
        ++generation;
        if (!section.equals("player")) previousSection = section;
        section = "drama";
        selected = drama;
        releasePlayer();
        base("Сериал", true);
        ScrollView scroll = new ScrollView(this);
        LinearLayout details = column();
        details.setPadding(dp(18), 0, dp(18), dp(24));
        scroll.addView(details);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        details.addView(text(drama.title, 24, Color.WHITE, true));
        addGap(details, 10);
        details.addView(text(drama.description, 15, MUTED, false));
        addGap(details, 14);
        Button bookmark = button(isSaved(drama) ? "Убрать из закладок" : "Добавить в закладки");
        bookmark.setOnClickListener(v -> { toggleSaved(drama); bookmark.setText(isSaved(drama) ? "Убрать из закладок" : "Добавить в закладки"); });
        details.addView(bookmark, new LinearLayout.LayoutParams(-1, dp(48)));
        addGap(details, 20);
        details.addView(text("Серии", 20, Color.WHITE, true));
        addGap(details, 10);
        TextView message = text("Загрузка серий…", 15, MUTED, false);
        details.addView(message);
        int request = generation;
        io.execute(() -> {
            try {
                List<VibeSource.Episode> episodes = drama.source.equals("reelshort") ? ReelSource.episodes(drama)
                        : drama.source.equals("vibeshort") ? VibeSource.episodes(drama) : NartoSource.episodes(drama);
                main.post(() -> {
                    if (request != generation || !section.equals("drama")) return;
                    message.setText(episodes.isEmpty() ? "Русские серии не найдены." : "");
                    episodeNumbers.clear();
                    for (VibeSource.Episode episode : episodes) episodeNumbers.add(episode.number);
                    int resumeIndex = episodeNumbers.indexOf(resumeEpisode);
                    if (resumeIndex >= 0 && resumeIndex < episodeNumbers.size() - 1) {
                        play(drama, resumeEpisode);
                        return;
                    }
                    for (VibeSource.Episode episode : episodes) {
                        Button entry = button("Серия " + episode.number);
                        entry.setOnClickListener(v -> play(drama, episode.number));
                        addGap(details, 8);
                        details.addView(entry, new LinearLayout.LayoutParams(-1, dp(46)));
                    }
                });
            } catch (Exception error) {
                main.post(() -> { if (request == generation && section.equals("drama")) message.setText("Не удалось загрузить серии. Вернитесь и повторите попытку."); });
            }
        });
    }

    private void play(VibeSource.Drama drama, int number) {
        play(drama, number, false);
    }

    private void play(VibeSource.Drama drama, int number, boolean useReserve) {
        int request = ++generation;
        releasePlayer();
        episodeIndex = episodeNumbers.indexOf(number);
        section = "player";
        base("Серия " + number, true);
        TextView message = text("Получаем видео…", 15, MUTED, false);
        message.setPadding(dp(18), dp(10), dp(18), dp(10));
        root.addView(message);
        Button retry = button("Повторить");
        retry.setVisibility(View.GONE);
        retry.setOnClickListener(v -> play(drama, number));
        root.addView(retry, new LinearLayout.LayoutParams(-1, dp(40)));
        boolean confirmedRussian = drama.source.equals("vibeshort")
                && getPreferences(MODE_PRIVATE).getBoolean("russian_audio_" + drama.id, false);
        String lowerTitle = drama.title.toLowerCase(java.util.Locale.ROOT);
        boolean canConfirmRussian = drama.source.equals("vibeshort") && !confirmedRussian
                && !lowerTitle.contains("дубляж") && !lowerTitle.contains("озвучка");
        Button confirmRussian = button("Первые серии на русском — попробовать");
        confirmRussian.setVisibility(View.GONE);
        confirmRussian.setOnClickListener(v -> {
            getPreferences(MODE_PRIVATE).edit().putBoolean("russian_audio_" + drama.id, true).apply();
            play(drama, number);
        });
        root.addView(confirmRussian, new LinearLayout.LayoutParams(-1, dp(48)));
        FrameLayout frame = new FrameLayout(this);
        frame.setBackgroundColor(Color.BLACK);
        root.addView(frame, new LinearLayout.LayoutParams(-1, 0, 1));
        View.OnTouchListener swipe = (v, event) -> {
            if (event.getAction() == MotionEvent.ACTION_DOWN) {
                touchX = event.getX(); touchY = event.getY(); return true;
            }
            if (event.getAction() == MotionEvent.ACTION_UP) {
                float dx = event.getX() - touchX, dy = event.getY() - touchY;
                if (Math.abs(dy) > dp(70) && Math.abs(dy) > Math.abs(dx) * 1.5f) changeEpisode(dy < 0 ? 1 : -1);
                return true;
            }
            return true;
        };
        frame.setOnTouchListener(swipe);
        LinearLayout controls = new LinearLayout(this);
        controls.setGravity(Gravity.CENTER_VERTICAL);
        Button previous = button("‹");
        Button toggle = button("▶");
        Button next = button("›");
        previous.setContentDescription("Предыдущая серия");
        next.setContentDescription("Следующая серия");
        previous.setEnabled(episodeIndex > 0);
        next.setEnabled(episodeIndex >= 0 && episodeIndex < episodeNumbers.size() - 1);
        previous.setOnClickListener(v -> changeEpisode(-1));
        next.setOnClickListener(v -> changeEpisode(1));
        toggle.setOnClickListener(v -> { if (player != null) { if (player.isPlaying()) player.pause(); else player.play(); } });
        controls.addView(previous, new LinearLayout.LayoutParams(dp(40), dp(40)));
        controls.addView(toggle, new LinearLayout.LayoutParams(dp(40), dp(40)));
        SeekBar seek = new SeekBar(this);
        seek.setMax(1000);
        controls.addView(seek, new LinearLayout.LayoutParams(0, dp(40), 1));
        controls.addView(next, new LinearLayout.LayoutParams(dp(40), dp(40)));
        root.addView(controls);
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
                    toggle.setText(player.isPlaying() ? "Ⅱ" : "▶");
                    long duration = player.getDuration();
                    if (duration > 0 && !seek.isPressed()) seek.setProgress((int) (player.getCurrentPosition() * 1000 / duration));
                }
                main.postDelayed(this, 500);
            }
        };
        main.post(update);
        io.execute(() -> {
            try {
                String url = drama.source.equals("reelshort") ? (useReserve ? ReelSource.nartoStream(drama, number, true) : ReelSource.stream(drama, number))
                        : drama.source.equals("vibeshort") ? (useReserve ? VibeSource.nartoStream(drama, number, true, confirmedRussian) : VibeSource.stream(drama, number, confirmedRussian)) : NartoSource.stream(drama, number, useReserve);
                main.post(() -> {
                    if (request != generation || !section.equals("player")) return;
                    player = new ExoPlayer.Builder(this)
                            .setMediaSourceFactory(new DefaultMediaSourceFactory(VideoDataSource.factory()))
                            .build();
                    PlayerView playerView = new PlayerView(this);
                    playerView.setUseController(false);
                    playerView.setPlayer(player);
                    playerView.setOnTouchListener(swipe);
                    frame.addView(playerView, new FrameLayout.LayoutParams(-1, -1));
                    player.addListener(new Player.Listener() {
                        @Override public void onPlayerError(PlaybackException error) {
                            if (request != generation || !section.equals("player")) return;
                            if ((drama.source.equals("reelshort") || drama.source.equals("vibeshort") || drama.source.equals("dramawave") || drama.source.equals("moboreels")) && !useReserve) {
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
                            if (state == Player.STATE_READY) {
                                message.setText(drama.title);
                                if (!recorded) {
                                    recorded = true;
                                    recordHistory(drama, number, episodeIndex == episodeNumbers.size() - 1);
                                }
                            }
                        }
                    });
                    MediaItem.Builder media = new MediaItem.Builder().setUri(url);
                    if (drama.source.equals("vibeshort") || drama.source.equals("dramawave")
                            || (android.net.Uri.parse(url).getPath() != null && android.net.Uri.parse(url).getPath().endsWith(".m3u8"))) media.setMimeType(MimeTypes.APPLICATION_M3U8);
                    player.setMediaItem(media.build());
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
        int index = episodeIndex + direction;
        if (index >= 0 && index < episodeNumbers.size()) play(selected, episodeNumbers.get(index));
    }

    private void releasePlayer() {
        if (player != null) { player.release(); player = null; }
    }

    @SuppressWarnings("deprecation")
    @Override public void onBackPressed() {
        ++generation;
        if (section.equals("player") && selected != null) showDrama(selected);
        else if (section.equals("drama") && previousSection.equals("saved")) showSaved();
        else if (section.equals("drama") && previousSection.equals("history")) showHistory();
        else if (section.equals("drama") || section.equals("saved") || section.equals("history")) {
            boolean refresh = loading || results.isEmpty();
            loading = false;
            showCatalog();
            if (refresh) loadResults(true);
        }
        else super.onBackPressed();
    }

    @Override protected void onStart() { super.onStart(); foreground = true; }
    @Override protected void onStop() { foreground = false; if (player != null) player.pause(); super.onStop(); }
    @Override protected void onDestroy() { ++generation; releasePlayer(); io.shutdownNow(); imageIo.shutdownNow(); super.onDestroy(); }
}
