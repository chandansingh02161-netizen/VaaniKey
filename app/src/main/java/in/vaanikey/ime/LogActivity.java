package in.vaanikey.ime;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;

/**
 * TalkBack-accessible local diagnostic log viewer.
 * Helps investigate voice typing, script separation, punctuation, and
 * InputConnection text-commit issues directly on the user's device.
 */
public class LogActivity extends Activity {

    private VaaniPrefs prefs;
    private DiagnosticLogBuffer.Category activeFilter = DiagnosticLogBuffer.Category.ALL;

    private TextView summaryText;
    private LinearLayout filterRow;
    private LinearLayout entriesContainer;
    private Button copyBtn;
    private Button shareBtn;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = new VaaniPrefs(this);
        VaaniLogger.init(this);
        buildUi();
        refreshView();
    }

    @Override
    protected void onResume() {
        super.onResume();
        VaaniLogger.syncPrefs(prefs);
        refreshView();
    }

    private void buildUi() {
        ScrollView outerScroll = new ScrollView(this);
        outerScroll.setBackgroundColor(Color.parseColor("#F4F7F8"));

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(14), dp(14), dp(14), dp(28));

        // Header card
        LinearLayout headerCard = makeCard(Color.parseColor("#0F5C6E"), Color.parseColor("#093E4A"));
        TextView title = new TextView(this);
        title.setText("Diagnostic Logs (डायग्नोस्टिक लॉग)");
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setTextColor(Color.WHITE);
        setHeading(title);
        headerCard.addView(title);

        TextView subtitle = new TextView(this);
        subtitle.setText("100% local on your phone • Never uploaded • Password fields are always redacted. Share this log to diagnose typing or voice issues.");
        subtitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        subtitle.setTextColor(Color.parseColor("#E0F2F7"));
        subtitle.setPadding(0, dp(4), 0, 0);
        headerCard.addView(subtitle);
        root.addView(headerCard, cardLp());

        // Controls card
        LinearLayout controlsCard = makeCard(Color.WHITE, Color.parseColor("#D0DCE2"));

        Switch enableSw = new Switch(this);
        enableSw.setText("Enable Diagnostic Logging (लॉग चालू रखें)");
        enableSw.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        enableSw.setMinHeight(dp(48));
        enableSw.setChecked(prefs.isDiagnosticLoggingEnabled());
        enableSw.setOnCheckedChangeListener((b, checked) -> {
            VaaniLogger.setEnabled(this, checked);
            Toast.makeText(this, checked ? "Logging enabled" : "Logging paused", Toast.LENGTH_SHORT).show();
            refreshView();
        });
        controlsCard.addView(enableSw, matchWrap());

        Switch textSw = new Switch(this);
        textSw.setText("Include dictated text in logs (बोले गए शब्द जोड़ें)");
        textSw.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        textSw.setMinHeight(dp(48));
        textSw.setChecked(prefs.isLogIncludeText());
        textSw.setOnCheckedChangeListener((b, checked) -> {
            VaaniLogger.setIncludeText(this, checked);
            refreshView();
        });
        controlsCard.addView(textSw, matchWrap());

        summaryText = new TextView(this);
        summaryText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        summaryText.setTypeface(Typeface.MONOSPACE);
        summaryText.setTextColor(Color.parseColor("#334E58"));
        summaryText.setPadding(dp(8), dp(8), dp(8), dp(8));
        summaryText.setBackground(roundedBox(Color.parseColor("#F1F5F7"), Color.parseColor("#CFDCE2"), 8, 1));
        controlsCard.addView(summaryText, matchWrapMargin(0, dp(6), 0, dp(10)));

        // Action Buttons Row 1: Copy + Share
        LinearLayout actions1 = new LinearLayout(this);
        actions1.setOrientation(LinearLayout.HORIZONTAL);
        copyBtn = primaryBtn("Copy Log", "Copy full diagnostic log to clipboard", v -> copyFullLog());
        shareBtn = secondaryBtn("Share Log", "Share diagnostic log via WhatsApp, Gmail, or another app", v -> shareFullLog());
        actions1.addView(copyBtn, weightLp(1f, 0, dp(4)));
        actions1.addView(shareBtn, weightLp(1f, dp(4), 0));
        controlsCard.addView(actions1, matchWrapMargin(0, 0, 0, dp(6)));

        // Action Buttons Row 2: Refresh + Clear
        LinearLayout actions2 = new LinearLayout(this);
        actions2.setOrientation(LinearLayout.HORIZONTAL);
        Button refreshBtn = secondaryBtn("Refresh", "Reload latest log entries", v -> refreshView());
        Button clearBtn = dangerBtn("Clear Log", "Delete all stored diagnostic log entries", v -> confirmClear());
        actions2.addView(refreshBtn, weightLp(1f, 0, dp(4)));
        actions2.addView(clearBtn, weightLp(1f, dp(4), 0));
        controlsCard.addView(actions2, matchWrap());

        root.addView(controlsCard, cardLp());

        // Filter chips row
        TextView filterLabel = new TextView(this);
        filterLabel.setText("Filter Entries (newest first):");
        filterLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        filterLabel.setTypeface(Typeface.DEFAULT_BOLD);
        filterLabel.setTextColor(Color.parseColor("#122026"));
        filterLabel.setPadding(dp(2), dp(4), 0, dp(6));
        setHeading(filterLabel);
        root.addView(filterLabel);

        HorizontalScrollView hsv = new HorizontalScrollView(this);
        hsv.setHorizontalScrollBarEnabled(false);
        filterRow = new LinearLayout(this);
        filterRow.setOrientation(LinearLayout.HORIZONTAL);
        hsv.addView(filterRow, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(hsv, matchWrapMargin(0, 0, 0, dp(10)));

        // Entries container
        entriesContainer = new LinearLayout(this);
        entriesContainer.setOrientation(LinearLayout.VERTICAL);
        root.addView(entriesContainer, matchWrap());

        outerScroll.addView(root);
        setContentView(outerScroll);
    }

    private void rebuildFilterChips() {
        filterRow.removeAllViews();
        DiagnosticLogBuffer.Category[] cats = {
                DiagnosticLogBuffer.Category.ALL,
                DiagnosticLogBuffer.Category.VOICE,
                DiagnosticLogBuffer.Category.TEXT,
                DiagnosticLogBuffer.Category.ERROR,
                DiagnosticLogBuffer.Category.POPUP,
                DiagnosticLogBuffer.Category.IME
        };
        for (DiagnosticLogBuffer.Category cat : cats) {
            boolean selected = (cat == activeFilter);
            int count = VaaniLogger.getCount(cat);
            Button chip = new Button(this);
            chip.setAllCaps(false);
            chip.setText(cat.name() + " (" + count + ")");
            chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
            chip.setTypeface(selected ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
            chip.setMinHeight(dp(44));
            chip.setPadding(dp(12), dp(2), dp(12), dp(2));
            chip.setTextColor(selected ? Color.WHITE : Color.parseColor("#0F5C6E"));
            chip.setBackground(roundedBox(
                    selected ? Color.parseColor("#0F5C6E") : Color.WHITE,
                    selected ? Color.parseColor("#093E4A") : Color.parseColor("#9DB4BF"),
                    18, 1));
            chip.setSelected(selected);
            chip.setContentDescription(cat.name() + " filter, " + count + " entries" + (selected ? ", selected" : ""));
            chip.setOnClickListener(v -> {
                activeFilter = cat;
                refreshView();
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, dp(42));
            lp.setMargins(0, 0, dp(6), 0);
            filterRow.addView(chip, lp);
        }
    }

    private void refreshView() {
        summaryText.setText(VaaniLogger.buildDeviceHeader(this));
        rebuildFilterChips();

        entriesContainer.removeAllViews();
        List<DiagnosticLogBuffer.Entry> entries = VaaniLogger.getEntries(activeFilter, true);

        if (entries.isEmpty()) {
            LinearLayout emptyCard = makeCard(Color.WHITE, Color.parseColor("#D0DCE2"));
            TextView empty = new TextView(this);
            empty.setText("No log entries yet for " + activeFilter.name()
                    + ".\n\nUse the keyboard voice mic or Popup Mic, then tap Refresh to inspect every step (partial text, final candidates, script separation, punctuation, commit result, and errors).");
            empty.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            empty.setTextColor(Color.parseColor("#4A606A"));
            emptyCard.addView(empty);
            entriesContainer.addView(emptyCard, cardLp());
            return;
        }

        // Render up to 150 newest entries in UI for smooth scrolling & TalkBack speed;
        // Copy / Share always includes the full buffer (up to 600 entries).
        int maxUi = Math.min(entries.size(), 150);
        if (entries.size() > maxUi) {
            TextView notice = new TextView(this);
            notice.setText("Showing latest " + maxUi + " of " + entries.size()
                    + " entries. Use Copy Log or Share Log for all " + entries.size() + ".");
            notice.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            notice.setTextColor(Color.parseColor("#546E7A"));
            notice.setPadding(dp(2), 0, 0, dp(6));
            entriesContainer.addView(notice);
        }

        for (int i = 0; i < maxUi; i++) {
            DiagnosticLogBuffer.Entry e = entries.get(i);
            int strokeColor = colorForCategory(e.category);
            int bgColor = (e.category == DiagnosticLogBuffer.Category.ERROR)
                    ? Color.parseColor("#FFF5F5")
                    : Color.WHITE;

            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(dp(10), dp(8), dp(10), dp(8));
            row.setBackground(roundedBox(bgColor, strokeColor, 8, 1));

            TextView meta = new TextView(this);
            meta.setText(e.timeText + "  •  " + e.category.name() + " / " + e.tag);
            meta.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
            meta.setTypeface(Typeface.DEFAULT_BOLD);
            meta.setTextColor(strokeColor);
            row.addView(meta);

            TextView body = new TextView(this);
            body.setText(e.message);
            body.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            body.setTypeface(Typeface.MONOSPACE);
            body.setTextColor(Color.parseColor("#122026"));
            body.setTextIsSelectable(true);
            body.setPadding(0, dp(3), 0, 0);
            row.addView(body);

            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMargins(0, 0, 0, dp(6));
            entriesContainer.addView(row, lp);
        }
    }

    private void copyFullLog() {
        String report = VaaniLogger.buildFullReport(this, activeFilter);
        ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        if (cm != null) {
            cm.setPrimaryClip(ClipData.newPlainText("VaaniKey Diagnostic Log", report));
            Toast.makeText(this,
                    "Copied " + VaaniLogger.getCount(activeFilter) + " log entries!",
                    Toast.LENGTH_SHORT).show();
            if (copyBtn != null) {
                copyBtn.announceForAccessibility("Diagnostic log copied to clipboard.");
            }
        }
    }

    private void shareFullLog() {
        String report = VaaniLogger.buildFullReport(this, activeFilter);
        Intent send = new Intent(Intent.ACTION_SEND);
        send.setType("text/plain");
        send.putExtra(Intent.EXTRA_SUBJECT, "VaaniKey Diagnostic Log");
        send.putExtra(Intent.EXTRA_TEXT, report);
        try {
            startActivity(Intent.createChooser(send, "Share VaaniKey Log"));
        } catch (RuntimeException e) {
            Toast.makeText(this, "Could not share log: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private void confirmClear() {
        new AlertDialog.Builder(this)
                .setTitle("Clear Diagnostic Logs?")
                .setMessage("This will delete all saved log entries from your device.")
                .setPositiveButton("Clear", (d, w) -> {
                    VaaniLogger.clear(this);
                    Toast.makeText(this, "Logs cleared", Toast.LENGTH_SHORT).show();
                    refreshView();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private int colorForCategory(DiagnosticLogBuffer.Category cat) {
        switch (cat) {
            case ERROR: return Color.parseColor("#B91C1C");
            case VOICE: return Color.parseColor("#0F5C6E");
            case TEXT: return Color.parseColor("#15803D");
            case POPUP: return Color.parseColor("#7C3AED");
            default: return Color.parseColor("#64748B");
        }
    }

    private LinearLayout makeCard(int fill, int stroke) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(14), dp(12), dp(14), dp(12));
        card.setBackground(roundedBox(fill, stroke, 12, 1));
        return card;
    }

    private Button primaryBtn(String label, String cd, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setTextColor(Color.WHITE);
        b.setMinimumHeight(dp(48));
        b.setContentDescription(cd);
        b.setBackground(roundedBox(Color.parseColor("#0F5C6E"), Color.parseColor("#093E4A"), 10, 1));
        b.setOnClickListener(l);
        return b;
    }

    private Button secondaryBtn(String label, String cd, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setTextColor(Color.parseColor("#0F5C6E"));
        b.setMinimumHeight(dp(48));
        b.setContentDescription(cd);
        b.setBackground(roundedBox(Color.parseColor("#E6F2F5"), Color.parseColor("#0F5C6E"), 10, 1));
        b.setOnClickListener(l);
        return b;
    }

    private Button dangerBtn(String label, String cd, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setTextColor(Color.parseColor("#B91C1C"));
        b.setMinimumHeight(dp(48));
        b.setContentDescription(cd);
        b.setBackground(roundedBox(Color.parseColor("#FEE2E2"), Color.parseColor("#B91C1C"), 10, 1));
        b.setOnClickListener(l);
        return b;
    }

    private GradientDrawable roundedBox(int fill, int stroke, int radiusDp, int strokeDp) {
        GradientDrawable gd = new GradientDrawable();
        gd.setShape(GradientDrawable.RECTANGLE);
        gd.setColor(fill);
        gd.setCornerRadius(dp(radiusDp));
        gd.setStroke(dp(strokeDp), stroke);
        return gd;
    }

    private void setHeading(View view) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            view.setAccessibilityHeading(true);
        }
    }

    private LinearLayout.LayoutParams cardLp() {
        LinearLayout.LayoutParams lp = matchWrap();
        lp.setMargins(0, 0, 0, dp(12));
        return lp;
    }

    private LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private LinearLayout.LayoutParams matchWrapMargin(int l, int t, int r, int b) {
        LinearLayout.LayoutParams lp = matchWrap();
        lp.setMargins(l, t, r, b);
        return lp;
    }

    private LinearLayout.LayoutParams weightLp(float w, int left, int right) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, w);
        lp.gravity = Gravity.CENTER_VERTICAL;
        lp.setMargins(left, 0, right, 0);
        return lp;
    }

    private int dp(int value) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, value, getResources().getDisplayMetrics()));
    }
}
