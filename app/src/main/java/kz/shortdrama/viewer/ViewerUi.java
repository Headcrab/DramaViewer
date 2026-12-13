package kz.shortdrama.viewer;

import android.app.Activity;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** Shared visual language for the native catalog, library, detail pages and player. */
abstract class ViewerUi extends Activity {
    static final int BG = 0xFF101018;
    static final int PANEL = 0xFF191922;
    static final int SURFACE = 0xFF242431;
    static final int MUTED = 0xFFBAB9C9;
    static final int ACCENT = 0xFFFF947E;
    static final int MINT = 0xFF7BDDC1;
    static final int INK = 0xFF301821;
    final Handler main = new Handler(Looper.getMainLooper());
    final PosterLoader posters = new PosterLoader(main);
    LinearLayout root;

    final int dp(float value) { return (int) (value * getResources().getDisplayMetrics().density + 0.5f); }

    final GradientDrawable background(int color, int radius) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(dp(radius));
        return drawable;
    }

    final GradientDrawable gradient(int from, int to, int radius) {
        GradientDrawable fill = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{from, to});
        fill.setCornerRadius(dp(radius));
        return fill;
    }

    final RippleDrawable touchBackground(int color, int radius) {
        return new RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), background(color, radius),
                background(Color.WHITE, radius));
    }

    final TextView text(String value, int size, int color, boolean bold) {
        TextView label = new TextView(this);
        label.setText(value);
        label.setTextSize(size);
        label.setTextColor(color);
        label.setIncludeFontPadding(false);
        label.setLineSpacing(dp(2), 1f);
        if (bold) label.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        if (size >= 18) {
            label.setLetterSpacing(-.025f);
            if (Build.VERSION.SDK_INT >= 28) label.setAccessibilityHeading(true);
        }
        return label;
    }

    final TextView limited(String value, int size, int color, int lines) {
        TextView label = text(value, size, color, true);
        label.setMaxLines(lines);
        label.setEllipsize(TextUtils.TruncateAt.END);
        return label;
    }

    final Button button(String label) {
        Button button = new Button(this);
        button.setText(label);
        button.setAllCaps(false);
        button.setTextColor(Color.WHITE);
        button.setTextSize(14);
        button.setStateListAnimator(null);
        button.setBackground(touchBackground(SURFACE, 14));
        button.setPadding(dp(10), dp(4), dp(10), dp(4));
        button.setMinimumHeight(dp(48));
        button.setMinimumWidth(0);
        button.setMinWidth(0);
        return button;
    }

    final Button primary(String label, int icon, View.OnClickListener action) {
        Button button = button(label);
        button.setTextColor(INK);
        button.setTextSize(15);
        button.setTypeface(Typeface.DEFAULT_BOLD);
        if (icon != 0) {
            button.setCompoundDrawablesRelativeWithIntrinsicBounds(icon, 0, 0, 0);
            button.setCompoundDrawablePadding(dp(6));
            button.setCompoundDrawableTintList(ColorStateList.valueOf(INK));
        }
        button.setBackground(new RippleDrawable(ColorStateList.valueOf(0x55FFFFFF),
                gradient(0xFFFFB080, 0xFFFF7F83, 15), background(Color.WHITE, 15)));
        button.setPadding(dp(16), dp(8), dp(16), dp(8));
        button.setOnClickListener(action);
        return button;
    }

    final ImageButton iconButton(int icon, String label) {
        ImageButton button = new ImageButton(this);
        button.setScaleType(ImageView.ScaleType.CENTER);
        button.setImageResource(icon);
        button.setImageTintList(ColorStateList.valueOf(Color.WHITE));
        button.setContentDescription(label);
        button.setTooltipText(label);
        button.setBackground(touchBackground(Color.TRANSPARENT, 16));
        return button;
    }

    final ImageView icon(int resource, int color) {
        ImageView view = new ImageView(this);
        view.setImageResource(resource);
        if (color != 0) view.setImageTintList(ColorStateList.valueOf(color));
        view.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return view;
    }

    final LinearLayout row() {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        return row;
    }

    final LinearLayout column() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        return layout;
    }

    final void addGap(LinearLayout layout, int height) {
        layout.addView(new View(this), new LinearLayout.LayoutParams(1, dp(height)));
    }

    final LinearLayout paddedList() {
        ScrollView scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        LinearLayout list = column();
        list.setPadding(dp(16), dp(8), dp(16), dp(24));
        scroll.addView(list);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        return list;
    }

    final LinearLayout base(String heading, boolean back) {
        root.removeAllViews();
        LinearLayout header = row();
        header.setPadding(dp(back ? 4 : 16), dp(5), dp(8), dp(5));
        if (back) {
            ImageButton previous = iconButton(R.drawable.ic_back, "Назад");
            previous.setOnClickListener(v -> onBackPressed());
            header.addView(previous, new LinearLayout.LayoutParams(dp(48), dp(48)));
        } else if ("DramaViewer".equals(heading)) {
            header.addView(icon(R.drawable.ic_brand, 0), new LinearLayout.LayoutParams(dp(34), dp(34)));
        }
        TextView title = limited(heading, back ? 19 : 23, Color.WHITE, 1);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        if ("DramaViewer".equals(heading)) {
            android.text.SpannableString logo = new android.text.SpannableString(heading);
            logo.setSpan(new android.text.style.ForegroundColorSpan(ACCENT), 5, heading.length(), 0);
            title.setText(logo);
            title.setPadding(dp(8), 0, 0, 0);
        }
        title.setGravity(Gravity.CENTER_VERTICAL);
        title.setMinimumHeight(dp(48));
        header.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        root.addView(header);
        return header;
    }

    final void addTab(LinearLayout bar, String label, int icon, boolean active, View.OnClickListener action) {
        LinearLayout item = column();
        item.setGravity(Gravity.CENTER);
        item.setPadding(0, dp(7), 0, dp(7));
        item.setMinimumHeight(dp(62));
        item.setBackground(touchBackground(Color.TRANSPARENT, 14));
        item.setContentDescription(label);
        item.setSelected(active);
        item.setOnClickListener(action);
        int color = active ? ACCENT : MUTED;
        ImageView glyph = icon(icon, color);
        glyph.setPadding(0, dp(2), 0, dp(2));
        if (active) glyph.setBackground(background(0x33FF8C7A, 15));
        item.addView(glyph, new LinearLayout.LayoutParams(dp(48), dp(27)));
        addGap(item, 3);
        TextView name = limited(label, 11, color, 1);
        name.setGravity(Gravity.CENTER);
        name.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        item.addView(name);
        bar.addView(item, new LinearLayout.LayoutParams(0, -2, 1));
    }

    final FrameLayout poster(VibeSource.Drama drama, int radius) {
        FrameLayout frame = new FrameLayout(this) {
            final android.graphics.Path corners = new android.graphics.Path();
            @Override protected void onSizeChanged(int w, int h, int oldW, int oldH) {
                super.onSizeChanged(w, h, oldW, oldH);
                corners.reset();
                corners.addRoundRect(0, 0, w, h, dp(radius), dp(radius), android.graphics.Path.Direction.CW);
            }
            @Override protected void dispatchDraw(android.graphics.Canvas canvas) {
                int saved = canvas.save();
                canvas.clipPath(corners);
                super.dispatchDraw(canvas);
                canvas.restoreToCount(saved);
            }
        };
        int[] palette = {0xFF583645, 0xFF193D56, 0xFF39365B, 0xFF305156, 0xFF633E36};
        int tint = palette[Math.floorMod(drama.title.hashCode(), palette.length)];
        frame.setBackground(gradient(tint, PANEL, radius));
        frame.setClipToOutline(true);
        frame.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        ImageView fallback = icon(R.drawable.ic_brand, 0x558F8499);
        frame.addView(fallback, new FrameLayout.LayoutParams(dp(40), dp(40), Gravity.CENTER));
        ImageView cover = new ImageView(this);
        cover.setScaleType(ImageView.ScaleType.CENTER_CROP);
        frame.addView(cover, new FrameLayout.LayoutParams(-1, -1));
        if (OpenFilms.SOURCE.equals(drama.source)) {
            int art = "caminandes".equals(drama.id) ? R.drawable.art_caminandes
                    : "sintel".equals(drama.id) ? R.drawable.art_sintel
                    : "bunny".equals(drama.id) ? R.drawable.art_bunny : R.drawable.art_tears;
            cover.setImageResource(art);
        } else if (drama.coverUrl.isEmpty() || ReferenceCards.supports(drama.source)) {
            fallback.setVisibility(View.GONE);
            TextView print = text(drama.title, 20, Color.WHITE, true);
            print.setTypeface(Typeface.DEFAULT_BOLD);
            print.setGravity(Gravity.CENTER_VERTICAL);
            print.setPadding(dp(14), dp(4), dp(14), dp(24));
            print.setMaxLines(5);
            print.setEllipsize(TextUtils.TruncateAt.END);
            frame.addView(print, new FrameLayout.LayoutParams(-1, -1));
        } else {
            posters.load(drama.coverUrl, cover);
        }
        return frame;
    }

    final LinearLayout empty(int resource, String title, String message) {
        LinearLayout state = column();
        state.setGravity(Gravity.CENTER);
        state.setPadding(dp(12), dp(36), dp(12), dp(20));
        ImageView glyph = icon(resource, ACCENT);
        glyph.setBackground(background(0x24FF947E, 24));
        glyph.setPadding(dp(14), dp(14), dp(14), dp(14));
        state.addView(glyph, new LinearLayout.LayoutParams(dp(58), dp(58)));
        addGap(state, 16);
        TextView heading = text(title, 19, Color.WHITE, true);
        heading.setGravity(Gravity.CENTER);
        state.addView(heading);
        addGap(state, 8);
        TextView hint = text(message, 14, MUTED, false);
        hint.setGravity(Gravity.CENTER);
        state.addView(hint);
        return state;
    }

    final int columns() {
        int width = getResources().getConfiguration().screenWidthDp;
        float fontScale = getResources().getConfiguration().fontScale;
        int min = fontScale >= 1.3f ? 188 : 148;
        return Math.max(1, Math.min(6, (width - 20) / min));
    }

    final void addPosterCard(LinearLayout parent, VibeSource.Drama drama, String source, boolean saved,
                             View.OnClickListener open, View.OnLongClickListener bookmark) {
        int cols = columns();
        LinearLayout row = parent.getChildCount() == 0 ? null : (LinearLayout) parent.getChildAt(parent.getChildCount() - 1);
        if (row == null || row.getTag() == null || (int) row.getTag() >= cols) {
            row = new LinearLayout(this);
            row.setTag(0);
            row.setGravity(Gravity.TOP);
            for (int i = 0; i < cols; i++) {
                LinearLayout slot = column();
                LinearLayout.LayoutParams spec = new LinearLayout.LayoutParams(0, -2, 1);
                if (i > 0) spec.setMarginStart(dp(12));
                row.addView(slot, spec);
            }
            parent.addView(row, new LinearLayout.LayoutParams(-1, -2));
        }
        int pos = (int) row.getTag();
        row.setTag(pos + 1);
        LinearLayout card = (LinearLayout) row.getChildAt(pos);
        card.setOnClickListener(open);
        card.setOnLongClickListener(bookmark);
        card.setContentDescription(drama.title + ", " + source + (saved ? ", в закладках" : ""));
        card.setBackground(touchBackground(Color.TRANSPARENT, 16));
        FrameLayout mask = new FrameLayout(this) {
            @Override protected void onMeasure(int widthSpec, int heightSpec) {
                int width = MeasureSpec.getSize(widthSpec);
                super.onMeasure(widthSpec, MeasureSpec.makeMeasureSpec((int) (width * 1.35f), MeasureSpec.EXACTLY));
            }
        };
        mask.addView(poster(drama, 16));
        String badgeLabel = source;
        if (OpenFilms.SOURCE.equals(drama.source)) {
            badgeLabel = "caminandes".equals(drama.id) ? "3 серии · 6 мин" :
                    "sintel".equals(drama.id) ? "15 мин" : "bunny".equals(drama.id) ? "10 мин" : "12 мин";
        }
        TextView badge = text(badgeLabel, 11, Color.WHITE, true);
        badge.setPadding(dp(8), dp(4), dp(8), dp(4));
        badge.setBackground(background(0xD012121C, 8));
        FrameLayout.LayoutParams badgeParams = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.START);
        badgeParams.setMargins(dp(8), 0, dp(6), dp(8));
        mask.addView(badge, badgeParams);
        if (saved) {
            ImageView savedIcon = icon(R.drawable.ic_bookmark_filled, ACCENT);
            savedIcon.setBackground(background(0xD012121C, 10));
            savedIcon.setPadding(dp(5), dp(5), dp(5), dp(5));
            FrameLayout.LayoutParams savedParams = new FrameLayout.LayoutParams(dp(32), dp(32), Gravity.TOP | Gravity.END);
            savedParams.setMargins(0, dp(8), dp(8), 0);
            mask.addView(savedIcon, savedParams);
        }
        card.addView(mask, new LinearLayout.LayoutParams(-1, -2));
        addGap(card, 8);
        TextView title = limited(drama.title, 15, Color.WHITE, 2);
        title.setMinLines(2);
        card.addView(title);
        addGap(card, 14);
    }
}
