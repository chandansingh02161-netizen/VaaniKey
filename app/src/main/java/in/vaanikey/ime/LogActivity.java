package in.vaanikey.ime;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * Material 3 TalkBack-accessible local diagnostic log viewer (full Light / Dark / Dynamic).
 * Preserves crash report recovery, untruncated UTF-8 file export via LogExportProvider,
 * Storage Access Framework Save File, scope picker, and Binder-safe Clipboard copy.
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
        SettingsUi.Tokens t = SettingsUi.tokens(this);
        boolean dark = ThemePalette.isDarkMode(this);

        LinearLayout shell = new LinearLayout(this);
        shell.setOrientation(LinearLayout.VERTICAL);
        shell.setBackgroundColor(t.pageBg);
        shell.addView(SettingsUi.buildTopBar(this,
                "Diagnostic logs",
                "Local only • Password fields always redacted"),
                SettingsUi.matchWrap());

        ScrollView outerScroll = new ScrollView(this);
        outerScroll.setBackgroundColor(t.pageBg);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(0, SettingsUi.dp(this, 6), 0, SettingsUi.dp(this, 28));

        // Saved Crash Report card (shown only when vaanikey_crash.log exists)
        crashCard = SettingsUi.contentCard(this);
        int crashBg = dark ? Color.parseColor("#3B1212") : Color.parseColor("#FEF2F2");
        int crashStroke = dark ? Color.parseColor("#F87171") : Color.parseColor("#DC2626");
        int crashTitleCol = dark ? Color.parseColor("#FCA5A5") : Color.parseColor("#991B1B");
        int crashBodyCol = dark ? Color.parseColor("#FECACA") : Color.parseColor("#7F1D1D");
        crashCard.setBackground(SettingsUi.roundedBox(this, crashBg, crashStroke, 20, 1));

        TextView crashTitle = new TextView(this);
        crashTitle.setText("Saved crash report");
        crashTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        crashTitle.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        crashTitle.setTextColor(crashTitleCol);
        SettingsUi.setHeading(crashTitle);
        crashCard.addView(crashTitle);

        crashBodyText = new TextView(this);
        crashBodyText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        crashBodyText.setTypeface(Typeface.MONOSPACE);
        crashBodyText.setTextColor(crashBodyCol);
        crashBodyText.setTextIsSelectable(true);
        crashBodyText.setPadding(0, SettingsUi.dp(this, 6), 0, 0);
        crashCard.addView(crashBodyText);
        crashCard.setVisibility(View.GONE);
        root.addView(crashCard, SettingsUi.cardMargins(this));

        // Controls card
        root.addView(SettingsUi.groupHeader(this, "Logging"));
        LinearLayout controlsCard = SettingsUi.groupCard(this);
        controlsCard.addView(SettingsUi.switchRow(this,
                "Enable diagnostic logging",
                "Records local voice timeline, errors, and crash reports",
                prefs.isDiagnosticLoggingEnabled(), checked -> {
                    VaaniLogger.setEnabled(this, checked);
                    Toast.makeText(this, checked ? "Logging enabled" : "Logging paused", Toast.LENGTH_SHORT).show();
                    refreshView();
                }));
        controlsCard.addView(SettingsUi.fullDivider(this));
        controlsCard.addView(SettingsUi.switchRow(this,
                "Include dictated text in logs",
                "Helps debug script separation (password fields are always redacted)",
                prefs.isLogIncludeText(), checked -> {
                    VaaniLogger.setIncludeText(this, checked);
                    refreshView();
                }));
        root.addView(controlsCard, SettingsUi.cardMargins(this));

        // Device summary + export actions card
        LinearLayout exportCard = SettingsUi.contentCard(this);
        summaryText = new TextView(this);
        summaryText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        summaryText.setTypeface(Typeface.MONOSPACE);
        summaryText.setTextColor(t.textPrimary);
        summaryText.setTextIsSelectable(true);
        summaryText.setPadding(SettingsUi.dp(this, 10), SettingsUi.dp(this, 10),
                SettingsUi.dp(this, 10), SettingsUi.dp(this, 10));
        summaryText.setBackground(SettingsUi.roundedBox(this, t.pageBg, t.cardBorder, 12, 1));
        exportCard.addView(summaryText, SettingsUi.matchWrapMargin(0, 0, 0, SettingsUi.dp(this, 10)));

        LinearLayout actions1 = new LinearLayout(this);
        actions1.setOrientation(LinearLayout.HORIZONTAL);
        shareBtn = SettingsUi.primaryButton(this, "Share log file",
                v -> chooseScopeAndRun("Share", this::shareLogWithScope));
        shareBtn.setContentDescription("Share full diagnostic log file");
        saveBtn = SettingsUi.secondaryButton(this, "Save file",
                v -> chooseScopeAndRun("Save", this::saveLogWithScope));
        saveBtn.setContentDescription("Save full diagnostic log as a text file");
        actions1.addView(shareBtn, SettingsUi.weightLp(1f, 0, SettingsUi.dp(this, 4)));
        actions1.addView(saveBtn, SettingsUi.weightLp(1f, SettingsUi.dp(this, 4), 0));
        exportCard.addView(actions1, SettingsUi.matchWrapMargin(0, 0, 0, SettingsUi.dp(this, 8)));

        LinearLayout actions2 = new LinearLayout(this);
        actions2.setOrientation(LinearLayout.HORIZONTAL);
        copyBtn = SettingsUi.secondaryButton(this, "Copy",
                v -> chooseScopeAndRun("Copy", this::copyLogWithScope));
        copyBtn.setContentDescription("Copy diagnostic log to clipboard");
        Button refreshBtn = SettingsUi.secondaryButton(this, "Refresh", v -> {
            VaaniLogger.syncFromDisk(this);
            refreshView();
            Toast.makeText(this, "Logs refreshed", Toast.LENGTH_SHORT).show();
        });
        Button clearBtn = dangerBtn(dark, "Clear", v -> confirmClear());
        actions2.addView(copyBtn, SettingsUi.weightLp(1f, 0, SettingsUi.dp(this, 3)));
        actions2.addView(refreshBtn, SettingsUi.weightLp(1f, SettingsUi.dp(this, 3), SettingsUi.dp(this, 3)));
        actions2.addView(clearBtn, SettingsUi.weightLp(1f, SettingsUi.dp(this, 3), 0));
        exportCard.addView(actions2, SettingsUi.matchWrap());
        root.addView(exportCard, SettingsUi.cardMargins(this));

        // Filter chips
        root.addView(SettingsUi.groupHeader(this, "Entries (newest first)"));
        HorizontalScrollView hsv = new HorizontalScrollView(this);
        hsv.setHorizontalScrollBarEnabled(false);
        hsv.setPadding(SettingsUi.dp(this, 14), 0, SettingsUi.dp(this, 14), SettingsUi.dp(this, 8));
        filterRow = new LinearLayout(this);
        filterRow.setOrientation(LinearLayout.HORIZONTAL);
        hsv.addView(filterRow, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(hsv, SettingsUi.matchWrap());

        entriesContainer = new LinearLayout(this);
        entriesContainer.setOrientation(LinearLayout.VERTICAL);
        entriesContainer.setPadding(SettingsUi.dp(this, 14), 0, SettingsUi.dp(this, 14), 0);
        root.addView(entriesContainer, SettingsUi.matchWrap());

        outerScroll.addView(root);
        shell.addView(outerScroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(shell);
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
                "Full log — ALL (" + VaaniLogger.getTotalCount() + " entries, recommended)",
                "Filtered only — " + activeFilter.name() + " (" + VaaniLogger.getCount(activeFilter) + " entries)"
        };
        new AlertDialog.Builder(this)
                .setTitle(actionLabel + " which entries?")
                .setItems(options, (d, which) -> action.run(
                        which == 0 ? DiagnosticLogBuffer.Category.ALL : activeFilter))
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void rebuildFilterChips() {
        SettingsUi.Tokens t = SettingsUi.tokens(this);
        boolean dark = ThemePalette.isDarkMode(this);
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
            chip.setStateListAnimator(null);
            chip.setMinHeight(SettingsUi.dp(this, 42));
            chip.setPadding(SettingsUi.dp(this, 14), 0, SettingsUi.dp(this, 14), 0);

            boolean isErr = (cat == DiagnosticLogBuffer.Category.CRASH || cat == DiagnosticLogBuffer.Category.ERROR);
            int accent = isErr
                    ? (dark ? Color.parseColor("#F87171") : Color.parseColor("#B91C1C"))
                    : t.accent;
            chip.setTextColor(selected ? (isErr ? (dark ? Color.BLACK : Color.WHITE) : t.onAccent) : t.textPrimary);
            chip.setBackground(SettingsUi.roundedBox(this,
                    selected ? accent : t.cardBg,
                    selected ? accent : t.cardBorder,
                    18, 1));
            chip.setSelected(selected);
            chip.setContentDescription(cat.name() + " filter, " + count + " entries" + (selected ? ", selected" : ""));
            chip.setOnClickListener(v -> {
                activeFilter = cat;
                refreshView();
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, SettingsUi.dp(this, 40));
            lp.setMargins(0, 0, SettingsUi.dp(this, 6), 0);
            filterRow.addView(chip, lp);
        }
    }

    private void refreshView() {
        SettingsUi.Tokens t = SettingsUi.tokens(this);
        boolean dark = ThemePalette.isDarkMode(this);
        summaryText.setText(VaaniLogger.buildDeviceHeader(this));

        String crashText = VaaniLogger.getCrashReportText();
        if (!crashText.isEmpty()) {
            crashCard.setVisibility(View.VISIBLE);
            String preview = crashText.length() > 3500
                    ? crashText.substring(0, 3500) + "\n…(Share/Save file for full stack trace)"
                    : crashText.trim();
            crashBodyText.setText(preview);
        } else {
            crashCard.setVisibility(View.GONE);
        }

        rebuildFilterChips();

        entriesContainer.removeAllViews();
        List<DiagnosticLogBuffer.Entry> entries = VaaniLogger.getEntries(activeFilter, true);

        if (entries.isEmpty()) {
            LinearLayout emptyCard = SettingsUi.contentCard(this);
            TextView empty = new TextView(this);
            empty.setText("No log entries yet for " + activeFilter.name()
                    + ".\n\nUse the keyboard voice mic or Popup Mic, then tap Refresh to inspect every event.");
            empty.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            empty.setTextColor(t.textSecondary);
            emptyCard.addView(empty);
            entriesContainer.addView(emptyCard, SettingsUi.matchWrapMargin(0, 0, 0, SettingsUi.dp(this, 8)));
            return;
        }

        int maxUi = Math.min(entries.size(), 150);
        if (entries.size() > maxUi) {
            TextView notice = new TextView(this);
            notice.setText("Showing latest " + maxUi + " of " + entries.size()
                    + " entries. Use Share log file or Save file for all " + entries.size() + ".");
            notice.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            notice.setTextColor(t.textSecondary);
            notice.setPadding(SettingsUi.dp(this, 4), 0, 0, SettingsUi.dp(this, 6));
            entriesContainer.addView(notice);
        }

        for (int i = 0; i < maxUi; i++) {
            DiagnosticLogBuffer.Entry e = entries.get(i);
            int strokeColor = colorForCategory(e.category, dark, t);
            boolean isErr = (e.category == DiagnosticLogBuffer.Category.ERROR
                    || e.category == DiagnosticLogBuffer.Category.CRASH);
            int bgColor = isErr
                    ? (dark ? Color.parseColor("#331313") : Color.parseColor("#FFF5F5"))
                    : t.cardBg;

            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(SettingsUi.dp(this, 12), SettingsUi.dp(this, 8),
                    SettingsUi.dp(this, 12), SettingsUi.dp(this, 8));
            row.setBackground(SettingsUi.roundedBox(this, bgColor, strokeColor, 12, 1));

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
            body.setTextColor(t.textPrimary);
            body.setTextIsSelectable(true);
            body.setPadding(0, SettingsUi.dp(this, 3), 0, 0);
            row.addView(body);

            entriesContainer.addView(row, SettingsUi.matchWrapMargin(0, 0, 0, SettingsUi.dp(this, 6)));
        }
    }

    private void copyLogWithScope(DiagnosticLogBuffer.Category scope) {
        String report = VaaniLogger.buildFullReport(this, scope);
        byte[] utf8 = report.getBytes(StandardCharsets.UTF_8);
        boolean truncated = false;
        if (utf8.length > MAX_CLIPBOARD_BYTES) {
            int approxChars = MAX_CLIPBOARD_BYTES / 2;
            int start = Math.max(0, report.length() - approxChars);
            int nl = report.indexOf('\n', start);
            if (nl > start && nl + 1 < report.length()) {
                start = nl + 1;
            }
            report = "[NOTE: Log exceeded clipboard limit; showing latest entries only. Use Share log file or Save file for the complete log.]\n\n"
                    + report.substring(start);
            truncated = true;
        }
        ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        if (cm != null) {
            try {
                cm.setPrimaryClip(ClipData.newPlainText("VaaniKey Diagnostic Log", report));
                String msg = truncated
                        ? "Copied latest entries (use Share/Save file for full log)"
                        : ("Copied " + VaaniLogger.getCount(scope) + " log entries (" + scope.name() + ")!");
                Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
                if (copyBtn != null) {
                    copyBtn.announceForAccessibility(msg);
                }
            } catch (RuntimeException e) {
                Toast.makeText(this, "Clipboard too large. Use Share log file or Save file.", Toast.LENGTH_LONG).show();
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
                report = "[NOTE: Truncated fallback — use Save file for complete log]\n"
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
                .setTitle("Clear logs & crash report?")
                .setMessage("This will permanently delete all saved diagnostic log entries, the saved crash report, and exported log files from your device.")
                .setPositiveButton("Clear all", (d, w) -> {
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

    private int colorForCategory(DiagnosticLogBuffer.Category cat, boolean dark, SettingsUi.Tokens t) {
        switch (cat) {
            case CRASH:
            case ERROR:
                return dark ? Color.parseColor("#F87171") : Color.parseColor("#B91C1C");
            case VOICE:
                return t.accent;
            case TEXT:
                return dark ? Color.parseColor("#81C995") : Color.parseColor("#137333");
            case POPUP:
                return dark ? Color.parseColor("#C4B5FD") : Color.parseColor("#6D28D9");
            default:
                return t.textSecondary;
        }
    }

    private Button dangerBtn(boolean dark, String label, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        b.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        b.setStateListAnimator(null);
        int bg = dark ? Color.parseColor("#3B1212") : Color.parseColor("#FEE2E2");
        int fg = dark ? Color.parseColor("#FCA5A5") : Color.parseColor("#B91C1C");
        b.setTextColor(fg);
        b.setMinimumHeight(SettingsUi.dp(this, 48));
        b.setBackground(SettingsUi.rippleBg(this, bg, 24));
        b.setOnClickListener(l);
        return b;
    }
}
