package in.vaanikey.ime;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Build;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.Switch;
import android.widget.TextView;

/**
 * Shared Gboard-inspired, TalkBack-accessible UI helpers for VaaniKey Settings.
 * Ensures consistent typography, generous touch targets (>=48dp), clean dividers,
 * crisp accessibility headings, and calm visual hierarchy across all screens.
 */
final class SettingsUi {

    static final int BG_PAGE = Color.parseColor("#F2F5F7");
    static final int BG_CARD = Color.WHITE;
    static final int BORDER_CARD = Color.parseColor("#DCE4E9");
    static final int DIVIDER = Color.parseColor("#E8EEF1");
    static final int ACCENT = Color.parseColor("#0F5C6E");
    static final int ACCENT_DARK = Color.parseColor("#093E4A");
    static final int ACCENT_SOFT = Color.parseColor("#E6F2F5");
    static final int TEXT_PRIMARY = Color.parseColor("#18272E");
    static final int TEXT_SECONDARY = Color.parseColor("#546B75");
    static final int PRESSED_BG = Color.parseColor("#E9F2F5");
    static final int OK_GREEN = Color.parseColor("#15803D");
    static final int WARN_AMBER = Color.parseColor("#B45309");
    static final int OK_BG = Color.parseColor("#ECFDF3");
    static final int OK_BORDER = Color.parseColor("#A7F3D0");
    static final int WARN_BG = Color.parseColor("#FFFBEB");
    static final int WARN_BORDER = Color.parseColor("#FCD34D");

    interface BoolConsumer {
        void accept(boolean value);
    }

    private SettingsUi() {
    }

    static int dp(Context ctx, int value) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, value, ctx.getResources().getDisplayMetrics()));
    }

    static void setHeading(View view) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            view.setAccessibilityHeading(true);
        }
    }

    static GradientDrawable roundedBox(Context ctx, int fill, int stroke, int radiusDp, int strokeDp) {
        GradientDrawable gd = new GradientDrawable();
        gd.setShape(GradientDrawable.RECTANGLE);
        gd.setColor(fill);
        gd.setCornerRadius(dp(ctx, radiusDp));
        if (strokeDp > 0) {
            gd.setStroke(dp(ctx, strokeDp), stroke);
        }
        return gd;
    }

    static StateListDrawable rowRippleBg(Context ctx, int normalFill) {
        StateListDrawable sld = new StateListDrawable();
        sld.addState(new int[]{android.R.attr.state_pressed},
                roundedBox(ctx, PRESSED_BG, Color.TRANSPARENT, 0, 0));
        sld.addState(new int[]{android.R.attr.state_focused},
                roundedBox(ctx, PRESSED_BG, ACCENT, 0, 2));
        sld.addState(new int[]{},
                roundedBox(ctx, normalFill, Color.TRANSPARENT, 0, 0));
        return sld;
    }

    /**
     * Clean Gboard-style top bar with an accessible Back button and screen title.
     */
    static LinearLayout buildTopBar(Activity activity, String titleText, String subtitleText) {
        LinearLayout bar = new LinearLayout(activity);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackgroundColor(Color.WHITE);
        bar.setPadding(dp(activity, 8), dp(activity, 10), dp(activity, 16), dp(activity, 10));
        bar.setElevation(dp(activity, 1));

        Button backBtn = new Button(activity);
        backBtn.setText("←");
        backBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
        backBtn.setTextColor(TEXT_PRIMARY);
        backBtn.setBackground(rowRippleBg(activity, Color.WHITE));
        backBtn.setMinWidth(dp(activity, 48));
        backBtn.setMinimumHeight(dp(activity, 48));
        backBtn.setContentDescription("Back");
        backBtn.setOnClickListener(v -> activity.finish());
        bar.addView(backBtn, new LinearLayout.LayoutParams(dp(activity, 48), dp(activity, 48)));

        LinearLayout titles = new LinearLayout(activity);
        titles.setOrientation(LinearLayout.VERTICAL);
        titles.setPadding(dp(activity, 6), 0, 0, 0);

        TextView title = new TextView(activity);
        title.setText(titleText);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setTextColor(TEXT_PRIMARY);
        setHeading(title);
        titles.addView(title);

        if (subtitleText != null && !subtitleText.isEmpty()) {
            TextView sub = new TextView(activity);
            sub.setText(subtitleText);
            sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            sub.setTextColor(TEXT_SECONDARY);
            titles.addView(sub);
        }

        bar.addView(titles, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        return bar;
    }

    /**
     * Subtle uppercase-free Gboard category section label with TalkBack heading semantics.
     */
    static TextView groupHeader(Context ctx, String text) {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setTextColor(ACCENT);
        tv.setPadding(dp(ctx, 16), dp(ctx, 14), dp(ctx, 16), dp(ctx, 6));
        setHeading(tv);
        return tv;
    }

    /**
     * Rounded white container card grouping related setting rows cleanly.
     */
    static LinearLayout groupCard(Context ctx) {
        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(roundedBox(ctx, BG_CARD, BORDER_CARD, 14, 1));
        card.setPadding(0, dp(ctx, 2), 0, dp(ctx, 2));
        return card;
    }

    /**
     * Inner padded card for form controls or explanatory summaries.
     */
    static LinearLayout contentCard(Context ctx) {
        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(roundedBox(ctx, BG_CARD, BORDER_CARD, 14, 1));
        card.setPadding(dp(ctx, 16), dp(ctx, 12), dp(ctx, 16), dp(ctx, 12));
        return card;
    }

    static LinearLayout.LayoutParams cardMargins(Context ctx) {
        LinearLayout.LayoutParams lp = matchWrap();
        lp.setMargins(dp(ctx, 12), 0, dp(ctx, 12), dp(ctx, 8));
        return lp;
    }

    static View divider(Context ctx) {
        View v = new View(ctx);
        v.setBackgroundColor(DIVIDER);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(ctx, 1)));
        lp.setMargins(dp(ctx, 16), 0, dp(ctx, 16), 0);
        v.setLayoutParams(lp);
        v.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return v;
    }

    /**
     * Holder for a tappable Gboard-style navigation row so live summaries can be refreshed easily.
     */
    static final class NavRow {
        final LinearLayout root;
        final TextView titleView;
        final TextView summaryView;
        private final String baseTitle;

        NavRow(LinearLayout root, TextView titleView, TextView summaryView, String baseTitle) {
            this.root = root;
            this.titleView = titleView;
            this.summaryView = summaryView;
            this.baseTitle = baseTitle;
        }

        void setSummary(String summary) {
            summaryView.setText(summary);
            root.setContentDescription(baseTitle + ". " + summary + ". Double tap to open.");
        }
    }

    /**
     * Creates a single tappable Gboard-style preference row:
     * [icon]   Title             ›
     *          Live summary
     */
    static NavRow navRow(Context ctx, String iconText, String titleText, String summaryText, View.OnClickListener onClick) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(ctx, 64));
        row.setPadding(dp(ctx, 16), dp(ctx, 12), dp(ctx, 14), dp(ctx, 12));
        row.setBackground(rowRippleBg(ctx, Color.TRANSPARENT));
        row.setClickable(true);
        row.setFocusable(true);
        row.setOnClickListener(onClick);

        if (iconText != null && !iconText.isEmpty()) {
            TextView icon = new TextView(ctx);
            icon.setText(iconText);
            icon.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
            icon.setGravity(Gravity.CENTER);
            icon.setBackground(roundedBox(ctx, ACCENT_SOFT, Color.TRANSPARENT, 10, 0));
            icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(dp(ctx, 38), dp(ctx, 38));
            iconLp.setMargins(0, 0, dp(ctx, 14), 0);
            row.addView(icon, iconLp);
        }

        LinearLayout textCol = new LinearLayout(ctx);
        textCol.setOrientation(LinearLayout.VERTICAL);

        TextView title = new TextView(ctx);
        title.setText(titleText);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setTextColor(TEXT_PRIMARY);
        title.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        textCol.addView(title);

        TextView summary = new TextView(ctx);
        summary.setText(summaryText);
        summary.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        summary.setTextColor(TEXT_SECONDARY);
        summary.setPadding(0, dp(ctx, 2), 0, 0);
        summary.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        textCol.addView(summary);

        row.addView(textCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView chevron = new TextView(ctx);
        chevron.setText("›");
        chevron.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24);
        chevron.setTextColor(Color.parseColor("#8FA3AD"));
        chevron.setPadding(dp(ctx, 8), 0, dp(ctx, 2), 0);
        chevron.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        row.addView(chevron);

        FeedbackHelper.applyActionLabels(row, "Open " + titleText, null);
        NavRow holder = new NavRow(row, title, summary, titleText);
        holder.setSummary(summaryText);
        return holder;
    }

    static View switchRow(Context ctx, String title, String desc, boolean initial, BoolConsumer onChange) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(dp(ctx, 16), dp(ctx, 8), dp(ctx, 16), dp(ctx, 10));

        Switch sw = new Switch(ctx);
        sw.setText(title);
        sw.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        sw.setTypeface(Typeface.DEFAULT_BOLD);
        sw.setTextColor(TEXT_PRIMARY);
        sw.setChecked(initial);
        sw.setMinHeight(dp(ctx, 48));
        sw.setContentDescription(title + (desc != null && !desc.isEmpty() ? ". " + desc : ""));
        sw.setOnCheckedChangeListener((btn, isChecked) -> onChange.accept(isChecked));
        row.addView(sw, matchWrap());

        if (desc != null && !desc.isEmpty()) {
            TextView sub = new TextView(ctx);
            sub.setText(desc);
            sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
            sub.setTextColor(TEXT_SECONDARY);
            sub.setPadding(0, 0, dp(ctx, 40), 0);
            sub.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            row.addView(sub, matchWrap());
        }
        return row;
    }

    static RadioButton radioRow(Context ctx, String label, String tag) {
        RadioButton rb = new RadioButton(ctx);
        rb.setText(label);
        rb.setTag(tag);
        rb.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        rb.setTextColor(TEXT_PRIMARY);
        rb.setMinHeight(dp(ctx, 48));
        rb.setPadding(dp(ctx, 6), dp(ctx, 8), dp(ctx, 8), dp(ctx, 8));
        return rb;
    }

    static Button primaryButton(Context ctx, String text, View.OnClickListener listener) {
        Button btn = new Button(ctx);
        btn.setText(text);
        btn.setAllCaps(false);
        btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        btn.setTypeface(Typeface.DEFAULT_BOLD);
        btn.setTextColor(Color.WHITE);
        btn.setMinimumHeight(dp(ctx, 48));
        btn.setBackground(roundedBox(ctx, ACCENT, ACCENT_DARK, 10, 1));
        btn.setOnClickListener(listener);
        return btn;
    }

    static Button secondaryButton(Context ctx, String text, View.OnClickListener listener) {
        Button btn = new Button(ctx);
        btn.setText(text);
        btn.setAllCaps(false);
        btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        btn.setTypeface(Typeface.DEFAULT_BOLD);
        btn.setTextColor(ACCENT);
        btn.setMinimumHeight(dp(ctx, 48));
        btn.setBackground(roundedBox(ctx, ACCENT_SOFT, ACCENT, 10, 1));
        btn.setOnClickListener(listener);
        return btn;
    }

    static LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    static LinearLayout.LayoutParams matchWrapMargin(int l, int t, int r, int b) {
        LinearLayout.LayoutParams lp = matchWrap();
        lp.setMargins(l, t, r, b);
        return lp;
    }

    static LinearLayout.LayoutParams weightLp(float w, int left, int right) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, w);
        lp.setMargins(left, 0, right, 0);
        return lp;
    }
}
