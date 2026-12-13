package kz.shortdrama.viewer;

import android.app.AlertDialog;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.Switch;
import android.widget.TextView;

import java.io.IOException;
import java.util.Locale;

import static kz.shortdrama.viewer.ViewerUi.*;

/** A single set of controls for the episode sheet and the independent, network-free downloads tab. */
final class DownloadPanel {
    interface Actions {
        void play(OpenFilms.Film film);
        void browse();
        void notify(String message);
        void work(Runnable task);
    }

    private final ViewerUi ui;
    private final OfflineStore store;
    private final Actions actions;

    DownloadPanel(ViewerUi ui, OfflineStore store, Actions actions) {
        this.ui = ui;
        this.store = store;
        this.actions = actions;
    }

    static String size(long bytes) {
        return String.format(new Locale("ru"), "%.1f МБ", bytes / 1_000_000.0);
    }

    void library(LinearLayout list) {
        LinearLayout summary = ui.column();
        summary.setBackground(ui.gradient(0xFF323047, PANEL, 20));
        summary.setPadding(ui.dp(16), ui.dp(16), ui.dp(16), ui.dp(12));
        TextView count = ui.text("", 19, Color.WHITE, true);
        summary.addView(count);
        ui.addGap(summary, 12);
        Switch wifi = new Switch(ui);
        wifi.setText("Только безлимитные сети");
        wifi.setTextColor(Color.WHITE);
        wifi.setChecked(store.wifiOnly());
        wifi.setSwitchPadding(ui.dp(8));
        wifi.setMinimumHeight(ui.dp(48));
        wifi.setOnCheckedChangeListener((button, enabled) -> store.setWifiOnly(enabled));
        summary.addView(wifi, new LinearLayout.LayoutParams(-1, -2));
        summary.addView(ui.text("Для новых загрузок. Обычно это Wi-Fi. Если выключить, возможен расход мобильного трафика.", 13, MUTED, false));
        list.addView(summary);
        ui.addGap(list, 16);

        LinearLayout entries = ui.column();
        list.addView(entries);
        LinearLayout empty = ui.empty(R.drawable.ic_offline, "Смотрите без интернета",
                "Откройте «Короткий метр» и нажмите значок загрузки рядом с серией. Файлы остаются в приложении.");
        list.addView(empty);
        Button browse = ui.primary("Открыть короткометражки", R.drawable.ic_catalog, v -> actions.browse());
        list.addView(browse, new LinearLayout.LayoutParams(-1, -2));

        Runnable update = new Runnable() {
            String previous = null;
            @Override public void run() {
                if (list.getParent() == null) return;
                int ready = 0;
                long bytes = 0;
                StringBuilder key = new StringBuilder();
                for (OpenFilms.Film film : OpenFilms.ALL) {
                    if (store.ready(film)) ready++;
                    bytes += store.bytes(film);
                    if (store.ready(film) || store.ticket(film) != null) key.append(film.jobId).append('.');
                }
                count.setText(ui.getString(R.string.downloads_total, ready, size(bytes)));
                if (!key.toString().equals(previous)) {
                    previous = key.toString();
                    entries.removeAllViews();
                    empty.setVisibility(key.length() == 0 ? View.VISIBLE : View.GONE);
                    for (OpenFilms.Film film : OpenFilms.ALL) {
                        if (store.ready(film) || store.ticket(film) != null) {
                            addFilm(entries, film, true);
                        }
                    }
                }
                if (list.isAttachedToWindow()) list.postDelayed(this, 1000);
            }
        };
        list.post(update);
    }

    void series(LinearLayout list, SeriesDownload plan) {
        if (plan == null) return;
        ui.addGap(list, 10);
        Button all = ui.button("Скачать сериал полностью");
        all.setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_offline, 0, 0, 0);
        all.setCompoundDrawablePadding(ui.dp(6));
        all.setCompoundDrawableTintList(ColorStateList.valueOf(ACCENT));
        list.addView(all, new LinearLayout.LayoutParams(-1, -2));
        ui.addGap(list, 6);
        TextView summary = ui.text("", 13, MUTED, false);
        list.addView(summary);
        all.setOnClickListener(v -> {
            SeriesDownload current = plan.refresh(store);
            if (current.pending.isEmpty()) return;
            new AlertDialog.Builder(ui).setTitle("Скачать сериал полностью?")
                    .setMessage(current.confirmation())
                    .setNegativeButton("Отмена", null)
                    .setPositiveButton("Скачать", (dialog, which) -> actions.work(() -> {
                        try {
                            int added = current.enqueue(store);
                            actions.notify(added == 0 ? "Все серии уже скачаны или в очереди"
                                    : "Добавлено в очередь: " + added);
                        } catch (IOException failure) {
                            ui.main.post(() -> {
                                if (list.isAttachedToWindow() && !ui.isFinishing()) {
                                    new AlertDialog.Builder(ui).setTitle("Загрузка сериала")
                                            .setMessage(failure.getMessage()).setPositiveButton("Понятно", null).show();
                                } else actions.notify(failure.getMessage());
                            });
                        }
                    })).show();
        });
        Runnable update = new Runnable() {
            String previous;
            @Override public void run() {
                SeriesDownload state = plan.refresh(store);
                String text = state.summary();
                if (!text.equals(previous)) {
                    previous = text;
                    boolean canStart = !state.pending.isEmpty();
                    all.setEnabled(canStart);
                    all.setText(canStart ? "Скачать сериал полностью" : state.ready == state.films.size()
                            ? "Сериал скачан полностью" : "Все оставшиеся серии в очереди");
                    all.setTextColor(canStart ? Color.WHITE : MINT);
                    summary.setText(text);
                }
                if (list.isAttachedToWindow()) list.postDelayed(this, 850);
            }
        };
        list.post(update);
    }

    private void credits(OpenFilms.Film film) {
        String license = film.license.endsWith("/us/") ? "CC BY 3.0 US" : "CC BY 3.0";
        String source = film.credits.substring(film.credits.lastIndexOf('/') + 1);
        new AlertDialog.Builder(ui).setTitle(film.title)
                .setMessage(film.creator + "\n\n" + license + " · видео без изменений"
                        + "\nInternet Archive · " + source
                        + "\n\nАвторство, источник и лицензия указаны в документации DramaViewer.")
                .setPositiveButton("Закрыть", null).show();
    }

    void details(LinearLayout list, VibeSource.Drama drama) {
        OpenFilms.Film first = OpenFilms.find(drama, 1);
        if (first == null) return;
        ui.addGap(list, 10);
        list.addView(ui.text("Для просмотра без интернета", 18, Color.WHITE, true));
        ui.addGap(list, 6);
        list.addView(ui.text(store.wifiOnly() ? "Загружаем только через безлимитные сети. Настройка в «Загрузках»."
                : "Включена загрузка по мобильной сети.", 13, MUTED, false));
        ui.addGap(list, 12);
        for (OpenFilms.Film film : OpenFilms.ALL) {
            if (OpenFilms.find(drama, film.number) == film) addFilm(list, film, false);
        }
        list.addView(ui.text(first.creator + " · видео без изменений", 13, MUTED, false));
        Button license = ui.button("Лицензия CC BY 3.0");
        license.setTextColor(ACCENT);
        license.setBackground(ui.touchBackground(Color.TRANSPARENT, 12));
        license.setOnClickListener(v -> credits(first));
        list.addView(license);
    }

    private void addFilm(LinearLayout list, OpenFilms.Film film, boolean library) {
        LinearLayout card = ui.column();
        card.setBackground(ui.background(PANEL, 16));
        card.setPadding(ui.dp(12), ui.dp(10), ui.dp(6), ui.dp(10));
        LinearLayout heading = ui.row();
        if (library) {
            heading.addView(ui.poster(film.drama, 9), new LinearLayout.LayoutParams(ui.dp(45), ui.dp(64)));
        }
        LinearLayout info = ui.column();
        info.setPadding(library ? ui.dp(10) : 0, 0, ui.dp(6), 0);
        String label = (library ? film.drama.title + " · " : "") + film.number + ". " + film.title;
        info.addView(ui.limited(label, 15, Color.WHITE, 3));
        ui.addGap(info, 5);
        TextView status = ui.text("", 12, MUTED, false);
        info.addView(status);
        heading.addView(info, new LinearLayout.LayoutParams(0, -2, 1));
        ImageButton action = ui.iconButton(R.drawable.ic_offline, "Скачать");
        heading.addView(action, new LinearLayout.LayoutParams(ui.dp(48), ui.dp(48)));
        card.addView(heading);
        ProgressBar bar = new ProgressBar(ui, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(1000);
        bar.setProgressTintList(ColorStateList.valueOf(ACCENT));
        card.addView(bar, new LinearLayout.LayoutParams(-1, ui.dp(8)));
        LinearLayout buttons = ui.row();
        Button play = ui.button("Смотреть");
        play.setTextColor(ACCENT);
        play.setBackground(ui.touchBackground(Color.TRANSPARENT, 10));
        play.setOnClickListener(v -> actions.play(film));
        buttons.addView(play, new LinearLayout.LayoutParams(0, -2, 1));
        Button credits = ui.button("Об авторе");
        credits.setTextColor(MUTED);
        credits.setBackground(ui.touchBackground(Color.TRANSPARENT, 10));
        credits.setOnClickListener(v -> credits(film));
        buttons.addView(credits, new LinearLayout.LayoutParams(0, -2, 1));
        Button clear = ui.button("Сбросить");
        clear.setTextColor(ACCENT);
        clear.setBackground(ui.touchBackground(Color.TRANSPARENT, 10));
        clear.setContentDescription("Удалить неполный файл: " + film.title);
        clear.setOnClickListener(v -> remove(film));
        clear.setVisibility(View.GONE);
        buttons.addView(clear, new LinearLayout.LayoutParams(0, -2, 1));
        card.addView(buttons);
        list.addView(card);
        ui.addGap(list, 10);

        action.setOnClickListener(v -> {
            if (store.ready(film)) {
                new AlertDialog.Builder(ui).setTitle("Удалить «" + film.title + "»?")
                        .setMessage("Освободится " + size(film.bytes) + ". История останется.")
                        .setNegativeButton("Отмена", null)
                        .setPositiveButton("Удалить", (dialog, which) -> remove(film)).show();
            } else if (store.active(film)) {
                remove(film);
            } else {
                enqueue(film);
            }
        });
        Runnable refresh = new Runnable() {
            String lastState;
            @Override public void run() {
                boolean saved = store.ready(film);
                boolean queued = store.active(film);
                String failure = store.error(film);
                long bytes = store.bytes(film);
                int fraction = (int) (bytes * 1000L / film.bytes);
                bar.setVisibility(queued ? View.VISIBLE : View.GONE);
                bar.setProgress(fraction);
                String copy = size(film.bytes);
                if (saved) copy = "Скачано · " + copy;
                else if (!failure.isEmpty()) copy = failure;
                else if (queued) copy = bytes == film.bytes ? "Проверяем файл…"
                        : bytes == 0 ? "В очереди · " + copy : (fraction / 10) + "% · " + size(bytes) + " из " + copy;
                if (!copy.equals(lastState)) {
                    lastState = copy;
                    status.setText(copy);
                    status.setTextColor(saved ? MINT : failure.isEmpty() ? MUTED : ACCENT);
                    String hint = saved ? "Удалить загрузку" : queued ? "Отменить загрузку"
                            : failure.isEmpty() ? "Скачать" : "Повторить загрузку";
                    action.setImageResource(saved ? R.drawable.ic_trash : queued ? R.drawable.ic_clear
                            : failure.isEmpty() ? R.drawable.ic_offline : R.drawable.ic_refresh);
                    action.setImageTintList(ColorStateList.valueOf(saved ? MUTED : ACCENT));
                    action.setTooltipText(hint);
                    action.setContentDescription(hint + ": " + film.title);
                    play.setText(saved ? "Смотреть офлайн" : "Смотреть");
                    play.setVisibility((library && !saved) || !failure.isEmpty() ? View.GONE : View.VISIBLE);
                    clear.setVisibility(failure.isEmpty() ? View.GONE : View.VISIBLE);
                }
                if (card.isAttachedToWindow()) card.postDelayed(this, 850);
            }
        };
        refresh.run();
        if (!card.isAttachedToWindow()) card.post(refresh);
    }

    private void enqueue(OpenFilms.Film film) {
        actions.work(() -> {
            try { store.start(film); }
            catch (IOException error) { actions.notify(error.getMessage()); }
        });
    }

    private void remove(OpenFilms.Film film) {
        actions.work(() -> {
            try { store.remove(film); }
            catch (IOException error) { actions.notify("Не удалось удалить файл"); }
        });
    }
}
