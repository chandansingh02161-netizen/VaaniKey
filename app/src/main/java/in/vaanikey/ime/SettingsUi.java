package in.vaanikey.ime;

import android.app.Activity;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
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
 * Material 3 / Material You Gboard-style UI helper with live dynamic colors on Android 12+
 * and automatic Day/Night surface theming — zero external dependencies.
 */
final class SettingsUi {

    // Legacy fallback constants kept for existing callers
    static final int BG_PAGE = Color.parseColor("#F2F5FA");
    static final int BG_CARD = Color.WHITE;
    static final int BORDER_CARD = Color.parseColor("#E1E6EE");
    static final int DIVIDER = Color.parseColor("#E8EDF4");
    static final int ACCENT = Color.parseColor("#1A73E8");
    static final int ACCENT_DARK = Color.parseColor("#1558B0");
    static final int ACCENT_SOFT = Color.parseColor("#D3E3FD");
    static final int TEXT_PRIMARY = Color.parseColor("#1F1F1F");
    static final int TEXT_SECONDARY = Color.parseColor("#5F6368");
    static final int PRESSED_BG = Color.parseColor("#E8F0FE");
    static final int OK_GREEN = Color.parseColor("#137333");
    static final int WARN_AMBER = Color.parseColor("#B06000");
    static final int OK_BG = Color.parseColor("#E6F4EA");
    static final int OK_BORDER = Color.parseColor("#A8DAB5");
    static final int WARN_BG = Color.parseColor("#FEF7E0");
    static final int WARN_BORDER = Color.parseColor("#FDD663");

    interface BoolConsumer {
        void accept(boolean value);
    }

    static final class Tokens {
        final int pageBg;
        final int cardBg;
        final int cardBorder;
        final int divider;
        final int accent;
        final int accentContainer;
        final int onAccent;
        final int onAccentContainer;
        final int textPrimary;
        final int textSecondary;
        final int ripple;
        final int okBg;
        final int okBorder;
        final int okText;
        final int warnBg;
        final int warnBorder;
        final int warnText;

        Tokens(int pageBg, int cardBg, int cardBorder, int divider,
               int accent, int accentContainer, int onAccent, int onAccentContainer,
               int textPrimary, int textSecondary, int ripple,
               int okBg, int okBorder, int okText,
               int warnBg, int warnBorder, int warnText) {
            this.pageBg = pageBg;
            this.cardBg = cardBg;
            this.cardBorder = cardBorder;
            this.divider = divider;
            this.accent = accent;
            this.accentContainer = accentContainer;
            this.onAccent = onAccent;
            this.onAccentContainer = onAccentContainer;
            this.textPrimary = textPrimary;
            this.textSecondary = textSecondary;
            this.ripple = ripple;
            this.okBg = okBg;
            this.okBorder = okBorder;
            this.okText = okText;
            this.warnBg = warnBg;
            this.warnBorder = warnBorder;
            this.warnText = warnText;
        }
    }

    private SettingsUi() {
    }

    static Tokens tokens(Context ctx) {
        boolean dark = ThemePalette.isDarkMode(ctx);
        if (ctx != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            try {
                if (dark) {
                    return new Tokens(
                            ctx.getColor(android.R.color.system_neutral1_900),
                            ctx.getColor(android.R.color.system_neutral1_800),
                            ctx.getColor(android.R.color.system_neutral2_700),
                            ctx.getColor(android.R.color.system_neutral2_700),
                            ctx.getColor(android.R.color.system_accent1_200),
                            ctx.getColor(android.R.color.system_accent1_700),
                            ctx.getColor(android.R.color.system_accent1_900),
                            ctx.getColor(android.R.color.system_accent1_100),
                            ctx.getColor(android.R.color.system_neutral1_50),
                            ctx.getColor(android.R.color.system_neutral2_300),
                            Color.argb(40, 255, 255, 255),
                            Color.parseColor("#13301D"), Color.parseColor("#2A5E3B"), Color.parseColor("#81C995"),
                            Color.parseColor("#332609"), Color.parseColor("#6B4F0E"), Color.parseColor("#FDD663")
                    );
                } else {
                    return new Tokens(
                            ctx.getColor(android.R.color.system_neutral2_50),
                            Color.WHITE,
                            ctx.getColor(android.R.color.system_neutral2_100),
                            ctx.getColor(android.R.color.system_neutral2_100),
                            ctx.getColor(android.R.color.system_accent1_600),
                            ctx.getColor(android.R.color.system_accent1_100),
                            Color.WHITE,
                            ctx.getColor(android.R.color.system_accent1_900),
                            ctx.getColor(android.R.color.system_neutral1_900),
                            ctx.getColor(android.R.color.system_neutral2_600),
                            Color.argb(26, 26, 115, 232),
                            OK_BG, OK_BORDER, OK_GREEN,
                            WARN_BG, WARN_BORDER, WARN_AMBER
                    );
                }
            } catch (RuntimeException ignored) {
            }
        }
        if (dark) {
            return new Tokens(
                    Color.parseColor("#131314"),
                    Color.parseColor("#1E1F20"),
                    Color.parseColor("#2D2E30"),
                    Color.parseColor("#2D2E30"),
                    Color.parseColor("#A8C7FA"),
                    Color.parseColor("#004A77"),
                    Color.parseColor("#062E6F"),
                    Color.parseColor("#C2E7FF"),
                    Color.parseColor("#E3E3E3"),
                    Color.parseColor("#9AA0A6"),
                    Color.argb(40, 255, 255, 255),
                    Color.parseColor("#13301D"), Color.parseColor("#2A5E3B"), Color.parseColor("#81C995"),
                    Color.parseColor("#332609"), Color.parseColor("#6B4F0E"), Color.parseColor("#FDD663")
            );
        }
        return new Tokens(
                BG_PAGE, BG_CARD, BORDER_CARD, DIVIDER,
                ACCENT, ACCENT_SOFT, Color.WHITE, Color.parseColor("#041E49"),
                TEXT_PRIMARY, TEXT_SECONDARY, Color.argb(28, 26, 115, 232),
                OK_BG, OK_BORDER, OK_GREEN,
                WARN_BG, WARN_BORDER, WARN_AMBER
        );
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

    static RippleDrawable rippleBg(Context ctx, int normalFill, int radiusDp) {
        Tokens t = tokens(ctx);
        GradientDrawable content = roundedBox(ctx, normalFill, Color.TRANSPARENT, radiusDp, 0);
        GradientDrawable mask = roundedBox(ctx, Color.WHITE, Color.TRANSPARENT, radiusDp, 0);
        return new RippleDrawable(ColorStateList.valueOf(t.ripple), content, mask);
    }

    static StateListDrawable rowRippleBg(Context ctx, int normalFill) {
        Tokens t = tokens(ctx);
        StateListDrawable sld = new StateListDrawable();
        sld.addState(new int[]{android.R.attr.state_pressed},
                roundedBox(ctx, t.accentContainer, Color.TRANSPARENT, 0, 0));
        sld.addState(new int[]{android.R.attr.state_focused},
                roundedBox(ctx, t.accentContainer, t.accent, 0, 2));
        sld.addState(new int[]{},
                roundedBox(ctx, normalFill, Color.TRANSPARENT, 0, 0));
        return sld;
    }

    /**
     * Clean Material You Gboard-style top app bar with Back button and heading semantics.
     */
    static LinearLayout buildTopBar(Activity activity, String titleText, String subtitleText) {
        Tokens t = tokens(activity);
        LinearLayout bar = new LinearLayout(activity);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackgroundColor(t.pageBg);
        bar.setPadding(dp(activity, 8), dp(activity, 10), dp(activity, 16), dp(activity, 8));

        Button backBtn = new Button(activity);
        backBtn.setText("←");
        backBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
        backBtn.setTextColor(t.textPrimary);
        backBtn.setBackground(rippleBg(activity, Color.TRANSPARENT, 24));
        backBtn.setStateListAnimator(null);
        backBtn.setMinWidth(dp(activity, 48));
        backBtn.setMinimumHeight(dp(activity, 48));
        backBtn.setContentDescription("Back");
        backBtn.setOnClickListener(v -> activity.finish());
        bar.addView(backBtn, new LinearLayout.LayoutParams(dp(activity, 48), dp(activity, 48)));

        LinearLayout titles = new LinearLayout(activity);
        titles.setOrientation(LinearLayout.VERTICAL);
        titles.setPadding(dp(activity, 8), 0, 0, 0);

        TextView title = new TextView(activity);
        title.setText(titleText);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        title.setTextColor(t.textPrimary);
        setHeading(title);
        titles.addView(title);

        if (subtitleText != null && !subtitleText.isEmpty()) {
            TextView sub = new TextView(activity);
            sub.setText(subtitleText);
            sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            sub.setTextColor(t.textSecondary);
            titles.addView(sub);
        }

        bar.addView(titles, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        return bar;
    }

    /**
     * Subtle Material 3 category header with TalkBack heading semantics.
     */
    static TextView groupHeader(Context ctx, String text) {
        Tokens t = tokens(ctx);
        TextView tv = new TextView(ctx);
        tv.setText(text);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        tv.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        tv.setTextColor(t.accent);
        tv.setPadding(dp(ctx, 22), dp(ctx, 16), dp(ctx, 20), dp(ctx, 6));
        setHeading(tv);
        return tv;
    }

    /**
     * Borderless Material 3 tonal surface container (20dp radius) matching modern Gboard.
     */
    static LinearLayout groupCard(Context ctx) {
        Tokens t = tokens(ctx);
        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(roundedBox(ctx, t.cardBg, t.cardBorder, 20, 0));
        card.setPadding(0, dp(ctx, 4), 0, dp(ctx, 4));
        card.setClipToOutline(true);
        return card;
    }

    static LinearLayout contentCard(Context ctx) {
        Tokens t = tokens(ctx);
        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(roundedBox(ctx, t.cardBg, t.cardBorder, 20, 0));
        card.setPadding(dp(ctx, 18), dp(ctx, 14), dp(ctx, 18), dp(ctx, 14));
        return card;
    }

    static LinearLayout.LayoutParams cardMargins(Context ctx) {
        LinearLayout.LayoutParams lp = matchWrap();
        lp.setMargins(dp(ctx, 14), 0, dp(ctx, 14), dp(ctx, 6));
        return lp;
    }

    static View divider(Context ctx) {
        Tokens t = tokens(ctx);
        View v = new View(ctx);
        v.setBackgroundColor(t.divider);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(ctx, 1)));
        lp.setMargins(dp(ctx, 68), 0, dp(ctx, 16), 0);
        v.setLayoutParams(lp);
        v.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return v;
    }

    static View fullDivider(Context ctx) {
        Tokens t = tokens(ctx);
        View v = new View(ctx);
        v.setBackgroundColor(t.divider);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(ctx, 1)));
        lp.setMargins(dp(ctx, 16), 0, dp(ctx, 16), 0);
        v.setLayoutParams(lp);
        v.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return v;
    }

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
     * Modern Gboard Material 3 navigation row with circular tonal icon badge and ripple.
     */
    static NavRow navRow(Context ctx, String iconText, String titleText, String summaryText, View.OnClickListener onClick) {
        Tokens t = tokens(ctx);
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(ctx, 68));
        row.setPadding(dp(ctx, 16), dp(ctx, 12), dp(ctx, 16), dp(ctx, 12));
        row.setBackground(rippleBg(ctx, Color.TRANSPARENT, 0));
        row.setClickable(true);
        row.setFocusable(true);
        row.setOnClickListener(onClick);

        if (iconText != null && !iconText.isEmpty()) {
            TextView icon = new TextView(ctx);
            icon.setText(iconText);
            icon.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
            icon.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
            icon.setTextColor(t.onAccentContainer);
            icon.setGravity(Gravity.CENTER);
            icon.setBackground(roundedBox(ctx, t.accentContainer, Color.TRANSPARENT, 20, 0));
            icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(dp(ctx, 40), dp(ctx, 40));
            iconLp.setMargins(0, 0, dp(ctx, 14), 0);
            row.addView(icon, iconLp);
        }

        LinearLayout textCol = new LinearLayout(ctx);
        textCol.setOrientation(LinearLayout.VERTICAL);

        TextView title = new TextView(ctx);
        title.setText(titleText);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        title.setTextColor(t.textPrimary);
        title.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        textCol.addView(title);

        TextView summary = new TextView(ctx);
        summary.setText(summaryText);
        summary.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        summary.setTextColor(t.textSecondary);
        summary.setPadding(0, dp(ctx, 2), 0, 0);
        summary.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        textCol.addView(summary);

        row.addView(textCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView chevron = new TextView(ctx);
        chevron.setText("›");
        chevron.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
        chevron.setTextColor(t.textSecondary);
        chevron.setPadding(dp(ctx, 8), 0, 0, 0);
        chevron.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        row.addView(chevron);

        FeedbackHelper.applyActionLabels(row, "Open " + titleText, null);
        NavRow holder = new NavRow(row, title, summary, titleText);
        holder.setSummary(summaryText);
        return holder;
    }

    static View switchRow(Context ctx, String title, String desc, boolean initial, BoolConsumer onChange) {
        Tokens t = tokens(ctx);
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(dp(ctx, 18), dp(ctx, 10), dp(ctx, 18), dp(ctx, 12));

        Switch sw = new Switch(ctx);
        sw.setText(title);
        sw.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        sw.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        sw.setTextColor(t.textPrimary);
        sw.setChecked(initial);
        sw.setMinHeight(dp(ctx, 48));
        sw.setContentDescription(title + (desc != null && !desc.isEmpty() ? ". " + desc : ""));
        sw.setOnCheckedChangeListener((btn, isChecked) -> onChange.accept(isChecked));
        row.addView(sw, matchWrap());

        if (desc != null && !desc.isEmpty()) {
            TextView sub = new TextView(ctx);
            sub.setText(desc);
            sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
            sub.setTextColor(t.textSecondary);
            sub.setPadding(0, 0, dp(ctx, 52), 0);
            sub.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            row.addView(sub, matchWrap());
        }
        return row;
    }

    static RadioButton radioRow(Context ctx, String label, String tag) {
        Tokens t = tokens(ctx);
        RadioButton rb = new RadioButton(ctx);
        rb.setText(label);
        rb.setTag(tag);
        rb.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        rb.setTextColor(t.textPrimary);
        rb.setMinHeight(dp(ctx, 48));
        rb.setPadding(dp(ctx, 8), dp(ctx, 8), dp(ctx, 8), dp(ctx, 8));
        return rb;
    }

    static Button primaryButton(Context ctx, String text, View.OnClickListener listener) {
        Tokens t = tokens(ctx);
        Button btn = new Button(ctx);
        btn.setText(text);
        btn.setAllCaps(false);
        btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        btn.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        btn.setTextColor(t.onAccent);
        btn.setMinimumHeight(dp(ctx, 48));
        btn.setStateListAnimator(null);
        btn.setBackground(rippleBg(ctx, t.accent, 24));
        btn.setOnClickListener(listener);
        return btn;
    }

    static Button secondaryButton(Context ctx, String text, View.OnClickListener listener) {
        Tokens t = tokens(ctx);
        Button btn = new Button(ctx);
        btn.setText(text);
        btn.setAllCaps(false);
        btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        btn.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        btn.setTextColor(t.onAccentContainer);
        btn.setMinimumHeight(dp(ctx, 48));
        btn.setStateListAnimator(null);
        btn.setBackground(rippleBg(ctx, t.accentContainer, 24));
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
