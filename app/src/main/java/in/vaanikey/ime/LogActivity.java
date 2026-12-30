package in.vaanikey.ime;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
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

import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * TalkBack-accessible local diagnostic log viewer (v1.3.3).
 *
 * - Syncs and flushes logs from disk before rendering/exporting.
 * - Shows saved crash report card prominently when a crash occurred.
 * - Shares untruncated UTF-8 .txt files via LogExportProvider (zero Binder limit truncation).
 * - Supports Save File via Storage Access Framework (ACTION_CREATE_DOCUMENT).
 * - Prompts Full vs Filtered when a non-ALL filter is active so context is never lost.
 * - Guards Clipboard Copy against Android's Binder transaction limit.
 */
public class LogActivity extends Activity {

    private static final int REQ_SAVE_LOG = 5101;
    private static final int MAX_CLIPBOARD_BYTES = 180 * 1024;

    private VaaniPrefs prefs;
    private DiagnosticLogBuffer.Category activeFilter = DiagnosticLogBuffer.Category.ALL;
    private DiagnosticLogBuffer.Category pendingSaveFilter = DiagnosticLogBuffer.Category.ALL;

    private TextView summaryText;
    private LinearLayout crashCard;
    private TextView crashBodyText;
    private LinearLayout filterRow;
    private LinearLayout entriesContainer;
    private Button copyBtn;
    private Button shareBtn;
    private Button saveBtn;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = new VaaniPrefs(this);
        VaaniLogger.init(this);
        buildUi();
        VaaniLogger.syncFromDisk(this);
        refreshView();
    }

    @Override
    protected void onResume() {
        super.onResume();
        VaaniLogger.syncPrefs(prefs);
        VaaniLogger.syncFromDisk(this);
        refreshView();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_SAVE_LOG && resultCode == RESULT_OK && data != null && data.getData() != null) {
            Uri uri = data.getData();
            String report = VaaniLogger.buildFullReport(this, pendingSaveFilter);
            try (OutputStream os = getContentResolver().openOutputStream(uri)) {
                if (os == null) {
                    throw new IOException("Could not open output stream");
                }
                os.write(report.getBytes(StandardCharsets.UTF_8));
                os.flush();
                Toast.makeText(this, "Full log saved successfully!", Toast.LENGTH_SHORT).show();
                if (saveBtn != null) {
                    saveBtn.announceForAccessibility("Diagnostic log file saved.");
                }
            } catch (IOException | SecurityException e) {
                VaaniLogger.error("LOG_SAVE_ERR", "SAF save failed: " + e.getMessage());
                Toast.makeText(this, "Could not save log: " + e.getMessage(), Toast.LENGTH_LONG).show();
            }
        }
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
        subtitle.setText("100% local • Includes voice timeline, errors & crash report • Password fields redacted. Share or Save sends a complete untruncated text file.");
        subtitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        subtitle.setTextColor(Color.parseColor("#E0F2F7"));
        subtitle.setPadding(0, dp(4), 0, 0);
        headerCard.addView(subtitle);
        root.addView(headerCard, cardLp());

        // Saved Crash Report card (shown only when vaanikey_crash.log exists)
        crashCard = makeCard(Color.parseColor("#FEF2F2"), Color.parseColor("#DC2626"));
        TextView crashTitle = new TextView(this);
        crashTitle.setText("⚠ Saved Crash Report (क्रैश रिपोर्ट)");
        crashTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        crashTitle.setTypeface(Typeface.DEFAULT_BOLD);
        crashTitle.setTextColor(Color.parseColor("#991B1B"));
        setHeading(crashTitle);
        crashCard.addView(crashTitle);

        crashBodyText = new TextView(this);
        crashBodyText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        crashBodyText.setTypeface(Typeface.MONOSPACE);
        crashBodyText.setTextColor(Color.parseColor("#7F1D1D"));
        crashBodyText.setTextIsSelectable(true);
        crashBodyText.setPadding(0, dp(6), 0, 0);
        crashCard.addView(crashBodyText);
        crashCard.setVisibility(View.GONE);
        root.addView(crashCard, cardLp());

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
        summaryText.setTextIsSelectable(true);
        summaryText.setPadding(dp(8), dp(8), dp(8), dp(8));
        summaryText.setBackground(roundedBox(Color.parseColor("#F1F5F7"), Color.parseColor("#CFDCE2"), 8, 1));
        controlsCard.addView(summaryText, matchWrapMargin(0, dp(6), 0, dp(10)));

        // Action Buttons Row 1: Share File + Save File
        LinearLayout actions1 = new LinearLayout(this);
        actions1.setOrientation(LinearLayout.HORIZONTAL);
        shareBtn = primaryBtn("Share Log File", "Share full diagnostic log file via WhatsApp, Gmail, or another app",
                v -> chooseScopeAndRun("Share", this::shareLogWithScope));
        saveBtn = secondaryBtn("Save File", "Save full diagnostic log as a text file to device storage",
                v -> chooseScopeAndRun("Save", this::saveLogWithScope));
        actions1.addView(shareBtn, weightLp(1f, 0, dp(4)));
        actions1.addView(saveBtn, weightLp(1f, dp(4), 0));
        controlsCard.addView(actions1, matchWrapMargin(0, 0, 0, dp(6)));

        // Action Buttons Row 2: Copy + Refresh + Clear
        LinearLayout actions2 = new LinearLayout(this);
        actions2.setOrientation(LinearLayout.HORIZONTAL);
        copyBtn = secondaryBtn("Copy", "Copy diagnostic log to clipboard",
                v -> chooseScopeAndRun("Copy", this::copyLogWithScope));
        Button refreshBtn = secondaryBtn("Refresh", "Flush and reload latest log entries from disk", v -> {
            VaaniLogger.syncFromDisk(this);
            refreshView();
            Toast.makeText(this, "Logs refreshed", Toast.LENGTH_SHORT).show();
        });
        Button clearBtn = dangerBtn("Clear", "Delete all stored diagnostic logs and crash report", v -> confirmClear());
        actions2.addView(copyBtn, weightLp(1f, 0, dp(3)));
        actions2.addView(refreshBtn, weightLp(1f, dp(3), dp(3)));
        actions2.addView(clearBtn, weightLp(1f, dp(3), 0));
        controlsCard.addView(actions2, matchWrap());

        root.addView(controlsCard, cardLp());

        // Filter chips row
        TextView filterLabel = new TextView(this);
        filterLabel.setText("Filter Entries (view newest first • file is oldest → newest):");
        filterLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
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

    private interface ScopeAction {
        void run(DiagnosticLogBuffer.Category scope);
    }

    private void chooseScopeAndRun(String actionLabel, ScopeAction action) {
        if (activeFilter == DiagnosticLogBuffer.Category.ALL) {
            action.run(DiagnosticLogBuffer.Category.ALL);
            return;
        }
        String[] options = {
                "Full Log — ALL (" + VaaniLogger.getTotalCount() + " entries, recommended)",
                "Filtered Only — " + activeFilter.name() + " (" + VaaniLogger.getCount(activeFilter) + " entries)"
        };
        new AlertDialog.Builder(this)
                .setTitle(actionLabel + " which entries?")
                .setItems(options, (d, which) -> action.run(
                        which == 0 ? DiagnosticLogBuffer.Category.ALL : activeFilter))
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void rebuildFilterChips() {
        filterRow.removeAllViews();
        DiagnosticLogBuffer.Category[] cats = {
                DiagnosticLogBuffer.Category.ALL,
                DiagnosticLogBuffer.Category.CRASH,
                DiagnosticLogBuffer.Category.ERROR,
                DiagnosticLogBuffer.Category.VOICE,
                DiagnosticLogBuffer.Category.TEXT,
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
            int accent = (cat == DiagnosticLogBuffer.Category.CRASH || cat == DiagnosticLogBuffer.Category.ERROR)
                    ? Color.parseColor("#B91C1C")
                    : Color.parseColor("#0F5C6E");
            chip.setTextColor(selected ? Color.WHITE : accent);
            chip.setBackground(roundedBox(
                    selected ? accent : Color.WHITE,
                    selected ? accent : Color.parseColor("#9DB4BF"),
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

        String crashText = VaaniLogger.getCrashReportText();
        if (!crashText.isEmpty()) {
            crashCard.setVisibility(View.VISIBLE);
            String preview = crashText.length() > 3500
                    ? crashText.substring(0, 3500) + "\n…(Share/Save File for full stack trace)"
                    : crashText.trim();
            crashBodyText.setText(preview);
        } else {
            crashCard.setVisibility(View.GONE);
        }

        rebuildFilterChips();

        entriesContainer.removeAllViews();
        List<DiagnosticLogBuffer.Entry> entries = VaaniLogger.getEntries(activeFilter, true);

        if (entries.isEmpty()) {
            LinearLayout emptyCard = makeCard(Color.WHITE, Color.parseColor("#D0DCE2"));
            TextView empty = new TextView(this);
            empty.setText("No log entries yet for " + activeFilter.name()
                    + ".\n\nUse the keyboard voice mic or Popup Mic, then tap Refresh to inspect every step (state transitions, audio RMS summary, partial text, final candidates, script separation, commit result, errors, and crashes).");
            empty.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            empty.setTextColor(Color.parseColor("#4A606A"));
            emptyCard.addView(empty);
            entriesContainer.addView(emptyCard, cardLp());
            return;
        }

        int maxUi = Math.min(entries.size(), 150);
        if (entries.size() > maxUi) {
            TextView notice = new TextView(this);
            notice.setText("Showing latest " + maxUi + " of " + entries.size()
                    + " entries. Use Share Log File or Save File for all " + entries.size() + ".");
            notice.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            notice.setTextColor(Color.parseColor("#546E7A"));
            notice.setPadding(dp(2), 0, 0, dp(6));
            entriesContainer.addView(notice);
        }

        for (int i = 0; i < maxUi; i++) {
            DiagnosticLogBuffer.Entry e = entries.get(i);
            int strokeColor = colorForCategory(e.category);
            int bgColor = (e.category == DiagnosticLogBuffer.Category.ERROR
                    || e.category == DiagnosticLogBuffer.Category.CRASH)
                    ? Color.parseColor("#FFF5F5")
                    : Color.WHITE;

            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(dp(10), dp(8), dp(10), dp(8));
            row.setBackground(roundedBox(bgColor, strokeColor, 8, 1));

            TextView meta = new TextView(this);
            meta.setText(e.timeText + "  •  #" + e.seq + "  •  " + e.category.name() + " / " + e.tag + "  [" + e.thread + "]");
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

    private void copyLogWithScope(DiagnosticLogBuffer.Category scope) {
        String report = VaaniLogger.buildFullReport(this, scope);
        byte[] utf8 = report.getBytes(StandardCharsets.UTF_8);
        boolean truncated = false;
        if (utf8.length > MAX_CLIPBOARD_BYTES) {
            // Keep the newest tail within Android's safe Binder clipboard limit
            int approxChars = MAX_CLIPBOARD_BYTES / 2;
            int start = Math.max(0, report.length() - approxChars);
            int nl = report.indexOf('\n', start);
            if (nl > start && nl + 1 < report.length()) {
                start = nl + 1;
            }
            report = "[NOTE: Log exceeded clipboard limit; showing latest entries only. Use Share Log File or Save File for the complete log.]\n\n"
                    + report.substring(start);
            truncated = true;
        }
        ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        if (cm != null) {
            try {
                cm.setPrimaryClip(ClipData.newPlainText("VaaniKey Diagnostic Log", report));
                String msg = truncated
                        ? "Copied latest entries (use Share/Save File for full log)"
                        : ("Copied " + VaaniLogger.getCount(scope) + " log entries (" + scope.name() + ")!");
                Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
                if (copyBtn != null) {
                    copyBtn.announceForAccessibility(msg);
                }
            } catch (RuntimeException e) {
                Toast.makeText(this, "Clipboard too large. Use Share Log File or Save File.", Toast.LENGTH_LONG).show();
            }
        }
    }

    private void shareLogWithScope(DiagnosticLogBuffer.Category scope) {
        try {
            File exported = VaaniLogger.exportReportToFile(this, scope);
            Uri uri = LogExportProvider.getUriForLog(exported);
            Intent send = new Intent(Intent.ACTION_SEND);
            send.setType("text/plain");
            send.putExtra(Intent.EXTRA_SUBJECT, "VaaniKey Diagnostic Log (" + exported.getName() + ")");
            send.putExtra(Intent.EXTRA_STREAM, uri);
            send.setClipData(ClipData.newUri(getContentResolver(), "VaaniKey Log", uri));
            send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(send, "Share VaaniKey Log File"));
        } catch (IOException | RuntimeException e) {
            VaaniLogger.error("LOG_SHARE_ERR", "File share failed, falling back to text: " + e.getMessage());
            String report = VaaniLogger.buildFullReport(this, scope);
            if (report.length() > 80_000) {
                report = "[NOTE: Truncated fallback — use Save File for complete log]\n"
                        + report.substring(report.length() - 80_000);
            }
            Intent send = new Intent(Intent.ACTION_SEND);
            send.setType("text/plain");
            send.putExtra(Intent.EXTRA_SUBJECT, "VaaniKey Diagnostic Log");
            send.putExtra(Intent.EXTRA_TEXT, report);
            try {
                startActivity(Intent.createChooser(send, "Share VaaniKey Log"));
            } catch (RuntimeException e2) {
                Toast.makeText(this, "Could not share log: " + e2.getMessage(), Toast.LENGTH_LONG).show();
            }
        }
    }

    private void saveLogWithScope(DiagnosticLogBuffer.Category scope) {
        pendingSaveFilter = scope;
        Intent create = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        create.addCategory(Intent.CATEGORY_OPENABLE);
        create.setType("text/plain");
        create.putExtra(Intent.EXTRA_TITLE, VaaniLogger.buildSuggestedExportName(scope));
        try {
            startActivityForResult(create, REQ_SAVE_LOG);
        } catch (RuntimeException e) {
            Toast.makeText(this, "No file saver available: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private void confirmClear() {
        new AlertDialog.Builder(this)
                .setTitle("Clear Logs & Crash Report?")
                .setMessage("This will permanently delete all saved diagnostic log entries, the saved crash report, and exported log files from your device.")
                .setPositiveButton("Clear All", (d, w) -> {
                    VaaniLogger.clear(this);
                    Toast.makeText(this, "Logs and crash report cleared", Toast.LENGTH_SHORT).show();
                    refreshView();
                    if (summaryText != null) {
                        summaryText.announceForAccessibility("Diagnostic logs and crash report cleared.");
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private int colorForCategory(DiagnosticLogBuffer.Category cat) {
        switch (cat) {
            case CRASH: return Color.parseColor("#991B1B");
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
