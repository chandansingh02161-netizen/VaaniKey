package in.vaanikey.ime;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;

/**
 * Clean Google Gboard-style Settings home screen for VaaniKey.
 * Groups all settings into clear, accessible categories with live summaries
 * instead of dumping every control onto a single crowded page.
 */
public class MainActivity extends Activity {

    private static final int REQ_RECORD_AUDIO = 1001;
    private static final long AUTO_CHECK_INTERVAL_MS = 12L * 60L * 60L * 1000L; // 12 hours

    private VaaniPrefs prefs;

    // Compact smart setup banner
    private LinearLayout setupBannerCard;
    private LinearLayout setupStepsContainer;
    private TextView setupHeadline;
    private TextView micStatusBadge;
    private TextView enableStatusBadge;
    private TextView selectStatusBadge;
    private Button micActionBtn;

    // Gboard-style category rows with live summaries
    private SettingsUi.NavRow languagesRow;
    private SettingsUi.NavRow preferencesRow;
    private SettingsUi.NavRow themeRow;
    private SettingsUi.NavRow textCorrectionRow;
    private SettingsUi.NavRow voiceRow;
    private SettingsUi.NavRow clipboardRow;
    private SettingsUi.NavRow dictionaryRow;
    private SettingsUi.NavRow emojisRow;
    private SettingsUi.NavRow accessibilityRow;
    private SettingsUi.NavRow testRow;
    private SettingsUi.NavRow logsRow;
    private SettingsUi.NavRow updatesRow;
    private SettingsUi.NavRow aboutRow;

    private String lastUpdateBanner = null;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = new VaaniPrefs(this);
        VaaniLogger.init(this);
        buildUi();
        refreshAll();
        maybeAutoCheckUpdates();
    }

    @Override
    protected void onResume() {
        super.onResume();
        VaaniLogger.syncFromDisk(this);
        refreshAll();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_RECORD_AUDIO) {
            refreshAll();
            boolean granted = grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED;
            VaaniLogger.ime("PERM_RESULT", "RECORD_AUDIO granted=" + granted);
            Toast.makeText(this,
                    granted ? "Microphone permission granted!" : "Microphone permission is needed for voice typing.",
                    Toast.LENGTH_SHORT).show();
        }
    }

    private void buildUi() {
        SettingsUi.Tokens t = SettingsUi.tokens(this);
        LinearLayout shell = new LinearLayout(this);
        shell.setOrientation(LinearLayout.VERTICAL);
        shell.setBackgroundColor(t.pageBg);

        // Clean Material You Gboard-style header bar
        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setBackgroundColor(t.pageBg);
        topBar.setPadding(SettingsUi.dp(this, 20), SettingsUi.dp(this, 18),
                SettingsUi.dp(this, 16), SettingsUi.dp(this, 12));

        LinearLayout titleCol = new LinearLayout(this);
        titleCol.setOrientation(LinearLayout.VERTICAL);

        TextView appTitle = new TextView(this);
        appTitle.setText("Settings");
        appTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 28);
        appTitle.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        appTitle.setTextColor(t.textPrimary);
        SettingsUi.setHeading(appTitle);
        titleCol.addView(appTitle);

        TextView appSub = new TextView(this);
        appSub.setText("VaaniKey");
        appSub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        appSub.setTextColor(t.textSecondary);
        titleCol.addView(appSub);

        topBar.addView(titleCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView versionBadge = new TextView(this);
        versionBadge.setText("v" + AppUpdater.getCurrentVersionName(this));
        versionBadge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        versionBadge.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        versionBadge.setTextColor(t.onAccentContainer);
        versionBadge.setBackground(SettingsUi.roundedBox(this, t.accentContainer, Color.TRANSPARENT, 16, 0));
        versionBadge.setPadding(SettingsUi.dp(this, 12), SettingsUi.dp(this, 5),
                SettingsUi.dp(this, 12), SettingsUi.dp(this, 5));
        topBar.addView(versionBadge);

        shell.addView(topBar, SettingsUi.matchWrap());

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(t.pageBg);

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(0, SettingsUi.dp(this, 4), 0, SettingsUi.dp(this, 28));

        // Smart compact Setup Banner (hidden completely once all 3 steps are done, like Gboard)
        setupBannerCard = SettingsUi.contentCard(this);
        setupHeadline = new TextView(this);
        setupHeadline.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        setupHeadline.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        SettingsUi.setHeading(setupHeadline);
        setupBannerCard.addView(setupHeadline);

        setupStepsContainer = new LinearLayout(this);
        setupStepsContainer.setOrientation(LinearLayout.VERTICAL);
        setupStepsContainer.setPadding(0, SettingsUi.dp(this, 8), 0, 0);

        micStatusBadge = statusText();
        setupStepsContainer.addView(micStatusBadge);
        micActionBtn = SettingsUi.primaryButton(this, "Grant Microphone Permission", v ->
                requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQ_RECORD_AUDIO));
        setupStepsContainer.addView(micActionBtn,
                SettingsUi.matchWrapMargin(0, SettingsUi.dp(this, 4), 0, SettingsUi.dp(this, 10)));

        enableStatusBadge = statusText();
        setupStepsContainer.addView(enableStatusBadge);
        Button enableBtn = SettingsUi.primaryButton(this, "Enable VaaniKey in Settings", v ->
                startActivity(new Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)));
        setupStepsContainer.addView(enableBtn,
                SettingsUi.matchWrapMargin(0, SettingsUi.dp(this, 4), 0, SettingsUi.dp(this, 10)));

        selectStatusBadge = statusText();
        setupStepsContainer.addView(selectStatusBadge);
        Button selectBtn = SettingsUi.primaryButton(this, "Choose VaaniKey as Active Keyboard", v -> {
            InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            if (imm != null) {
                imm.showInputMethodPicker();
            }
        });
        setupStepsContainer.addView(selectBtn,
                SettingsUi.matchWrapMargin(0, SettingsUi.dp(this, 4), 0, SettingsUi.dp(this, 2)));

        setupBannerCard.addView(setupStepsContainer);
        content.addView(setupBannerCard, SettingsUi.cardMargins(this));

        // ─── Exact Gboard Settings category order ───────────────────────────
        LinearLayout settingsGroup = SettingsUi.groupCard(this);

        languagesRow = SettingsUi.navRow(this, "🌐", "Languages", "",
                v -> startActivity(new Intent(this, LanguagesActivity.class)));
        settingsGroup.addView(languagesRow.root);
        settingsGroup.addView(SettingsUi.divider(this));

        preferencesRow = SettingsUi.navRow(this, "≡", "Preferences", "",
                v -> openCategory(SettingsCategoryActivity.CAT_PREFERENCES));
        settingsGroup.addView(preferencesRow.root);
        settingsGroup.addView(SettingsUi.divider(this));

        themeRow = SettingsUi.navRow(this, "◐", "Theme", "",
                v -> openCategory(SettingsCategoryActivity.CAT_THEME));
        settingsGroup.addView(themeRow.root);
        settingsGroup.addView(SettingsUi.divider(this));

        textCorrectionRow = SettingsUi.navRow(this, "✓", "Text correction", "",
                v -> openCategory(SettingsCategoryActivity.CAT_TEXT_CORRECTION));
        settingsGroup.addView(textCorrectionRow.root);
        settingsGroup.addView(SettingsUi.divider(this));

        voiceRow = SettingsUi.navRow(this, "🎙", "Voice typing", "",
                v -> openCategory(SettingsCategoryActivity.CAT_VOICE));
        settingsGroup.addView(voiceRow.root);
        settingsGroup.addView(SettingsUi.divider(this));

        clipboardRow = SettingsUi.navRow(this, "📋", "Clipboard", "",
                v -> openCategory(SettingsCategoryActivity.CAT_CLIPBOARD));
        settingsGroup.addView(clipboardRow.root);
        settingsGroup.addView(SettingsUi.divider(this));

        dictionaryRow = SettingsUi.navRow(this, "Aa", "Dictionary", "",
                v -> startActivity(new Intent(this, DictionaryActivity.class)));
        settingsGroup.addView(dictionaryRow.root);
        settingsGroup.addView(SettingsUi.divider(this));

        emojisRow = SettingsUi.navRow(this, "☺", "Emojis", "",
                v -> openCategory(SettingsCategoryActivity.CAT_EMOJIS));
        settingsGroup.addView(emojisRow.root);
        settingsGroup.addView(SettingsUi.divider(this));

        accessibilityRow = SettingsUi.navRow(this, "♿", "Accessibility & TalkBack", "",
                v -> openCategory(SettingsCategoryActivity.CAT_ACCESSIBILITY));
        settingsGroup.addView(accessibilityRow.root);

        content.addView(settingsGroup, SettingsUi.cardMargins(this));

        // ─── Tools, Logs & Updates ──────────────────────────────────────────
        content.addView(SettingsUi.groupHeader(this, "Advanced"));
        LinearLayout aboutGroup = SettingsUi.groupCard(this);

        testRow = SettingsUi.navRow(this, "⌨", "Test keyboard",
                "Try typing and voice input",
                v -> openCategory(SettingsCategoryActivity.CAT_TEST_PAD));
        aboutGroup.addView(testRow.root);
        aboutGroup.addView(SettingsUi.divider(this));

        logsRow = SettingsUi.navRow(this, "📋", "Diagnostic logs", "",
                v -> startActivity(new Intent(this, LogActivity.class)));
        aboutGroup.addView(logsRow.root);
        aboutGroup.addView(SettingsUi.divider(this));

        updatesRow = SettingsUi.navRow(this, "↻", "App updates", "",
                v -> openCategory(SettingsCategoryActivity.CAT_UPDATES));
        aboutGroup.addView(updatesRow.root);
        aboutGroup.addView(SettingsUi.divider(this));

        aboutRow = SettingsUi.navRow(this, "i", "About",
                "Version, privacy & licenses",
                v -> showAboutDialog());
        aboutGroup.addView(aboutRow.root);

        content.addView(aboutGroup, SettingsUi.cardMargins(this));

        scroll.addView(content);
        shell.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(shell);
    }

    private void openCategory(String category) {
        Intent intent = new Intent(this, SettingsCategoryActivity.class);
        intent.putExtra(SettingsCategoryActivity.EXTRA_CATEGORY, category);
        startActivity(intent);
    }

    private void refreshAll() {
        refreshSetupBanner();
        refreshSummaries();
    }

    private void refreshSetupBanner() {
        SettingsUi.Tokens t = SettingsUi.tokens(this);
        boolean micGranted = checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                == PackageManager.PERMISSION_GRANTED;
        boolean imeEnabled = isVaaniKeyEnabled();
        boolean imeSelected = isVaaniKeySelected();

        if (micGranted && imeEnabled && imeSelected) {
            setupBannerCard.setVisibility(View.GONE);
            return;
        }
        setupBannerCard.setVisibility(View.VISIBLE);

        setupBannerCard.setBackground(SettingsUi.roundedBox(
                this, t.warnBg, t.warnBorder, 20, 1));
        setupHeadline.setText("Finish setup (3 quick steps)");
        setupHeadline.setTextColor(t.warnText);
        setupStepsContainer.setVisibility(View.VISIBLE);

        setBadge(micStatusBadge, micGranted,
                "1. Microphone: Granted ✓",
                "1. Microphone: Permission needed");
        micActionBtn.setVisibility(micGranted ? View.GONE : View.VISIBLE);

        setBadge(enableStatusBadge, imeEnabled,
                "2. Enable keyboard: Enabled ✓",
                "2. Enable keyboard: Not enabled yet");

        setBadge(selectStatusBadge, imeSelected,
                "3. Active keyboard: Selected ✓",
                "3. Active keyboard: Switch to VaaniKey");
    }

    private void refreshSummaries() {
        // Languages summary
        List<String> enabled = prefs.getEnabledLanguages();
        StringBuilder langNames = new StringBuilder();
        int maxShown = Math.min(3, enabled.size());
        for (int i = 0; i < maxShown; i++) {
            if (i > 0) langNames.append(", ");
            langNames.append(LanguageProfile.getById(enabled.get(i)).nativeName);
        }
        if (enabled.size() > 3) {
            langNames.append(" +").append(enabled.size() - 3);
        }
        languagesRow.setSummary(langNames + "  •  " + LanguageProfile.getAll().size() + " available");

        // Preferences summary
        String heightName = prefs.getKeyHeightDp() <= 46 ? "Short"
                : (prefs.getKeyHeightDp() <= 52 ? "Normal"
                : (prefs.getKeyHeightDp() <= 60 ? "Tall" : "Extra-tall"));
        String oneHand = prefs.getOneHandedMode();
        preferencesRow.setSummary("Height: " + heightName
                + (prefs.isShowNumberRow() ? " • Number row" : "")
                + (!"OFF".equals(oneHand) ? (" • One-handed (" + ("LEFT".equals(oneHand) ? "Left" : "Right") + ")") : "")
                + (prefs.isSoundOnKeypress() ? " • Sound" : "")
                + (prefs.isHapticEnabled() ? " • Vibration" : ""));

        // Theme summary
        String theme = prefs.getThemeName();
        String themeLabel = "SYSTEM_DYNAMIC".equalsIgnoreCase(theme) ? "Material You (Dynamic)"
                : ("DARK".equalsIgnoreCase(theme) ? "Dark (OLED)"
                : ("HIGH_CONTRAST".equalsIgnoreCase(theme) ? "High-Contrast (Yellow on Black)" : "Light"));
        themeRow.setSummary(themeLabel + (prefs.isShowKeyBorders() ? " • Key borders" : " • Borderless"));

        // Text correction summary
        textCorrectionRow.setSummary(
                (prefs.isAutoPunctuation() ? "Auto-punct" : "Manual punct")
                + (prefs.isDoubleSpacePeriod() ? " • Double-space ." : "")
                + (prefs.isCleanFillers() ? " • Clean fillers" : ""));

        // Voice typing summary
        if (!prefs.isUseVoiceTyping()) {
            voiceRow.setSummary("Off");
        } else {
            String engine = prefs.getSpeechEngineComponent().isEmpty() ? "System default" : "Custom engine";
            String pauseSec = String.format(java.util.Locale.ROOT, "%.1fs pause", prefs.getPauseToleranceMs() / 1000f);
            voiceRow.setSummary(engine
                    + " • " + (prefs.isContinuousVoice() ? "Continuous" : "Single tap")
                    + " • " + pauseSec
                    + (prefs.isPreferOffline() ? " • Offline" : ""));
        }

        // Clipboard summary
        int clipCount = prefs.getClipboardHistory().size();
        clipboardRow.setSummary(prefs.isClipboardEnabled()
                ? ("On • " + clipCount + (clipCount == 1 ? " saved clip" : " saved clips"))
                : "Off");

        // Dictionary summary
        int customCount = prefs.getCustomDictionary().size();
        dictionaryRow.setSummary(customCount + " custom • "
                + ScriptSeparatorEngine.getTotalBuiltInDictionarySize() + " built-in ("
                + MultiScriptDictionaries.getSupportedScriptCount() + " scripts)");

        // Emojis summary
        int recentEmojiCount = prefs.getRecentEmojis().size();
        emojisRow.setSummary((prefs.isShowEmojiKey() ? "Emoji key on" : "In menu only")
                + " • " + recentEmojiCount + " recent");

        // Accessibility summary
        accessibilityRow.setSummary((prefs.isSilenceTalkBackDuringMic() ? "Silence during mic" : "TalkBack normal")
                + " • " + (prefs.isHindiAnnouncements() ? "Hindi cues" : "English cues")
                + (prefs.isLiftToType() ? " • Lift-to-type" : ""));

        // Logs summary
        int totalLogs = VaaniLogger.getTotalCount();
        int errLogs = VaaniLogger.getCount(DiagnosticLogBuffer.Category.ERROR);
        int crashLogs = VaaniLogger.getCount(DiagnosticLogBuffer.Category.CRASH);
        boolean hasCrashFile = VaaniLogger.hasCrashReport();
        StringBuilder logSum = new StringBuilder();
        logSum.append(prefs.isDiagnosticLoggingEnabled() ? "On" : "Paused")
                .append(" • ").append(totalLogs).append(" entries");
        if (crashLogs > 0 || hasCrashFile) {
            logSum.append(" • CRASH saved");
        } else if (errLogs > 0) {
            logSum.append(" (").append(errLogs).append(" errors)");
        }
        logsRow.setSummary(logSum.toString());

        // Updates summary
        String curVer = AppUpdater.getCurrentVersionName(this);
        updatesRow.setSummary(lastUpdateBanner != null
                ? lastUpdateBanner
                : ("Installed v" + curVer + "  •  Tap to check"));
    }

    private void showAboutDialog() {
        String curVer = AppUpdater.getCurrentVersionName(this);
        long curCode = AppUpdater.getCurrentVersionCode(this);
        new AlertDialog.Builder(this)
                .setTitle("VaaniKey")
                .setMessage("Version: v" + curVer + " (build " + curCode + ")\n\n"
                        + "• Material You & TalkBack-first multilingual voice keyboard\n"
                        + "• " + LanguageProfile.getAll().size() + " working keyboards including all 22 official Indian languages & Hinglish\n"
                        + "• Mixed-script voice typing across " + MultiScriptDictionaries.getSupportedScriptCount() + " Indian/Urdu scripts\n"
                        + "• Local clipboard history, emoji picker, one-handed mode & inline resize\n"
                        + "• 100% free, zero ads, no cloud tracking\n"
                        + "• Diagnostic logs stay strictly local; password fields are always redacted\n\n"
                        + "Note: Real-world code-mixed ASR uses Android's SpeechRecognizer + on-device script dictionaries.")
                .setPositiveButton("OK", null)
                .show();
    }

    private void maybeAutoCheckUpdates() {
        if (!prefs.isAutoCheckUpdates()) return;
        long now = System.currentTimeMillis();
        if (now - prefs.getLastUpdateCheckMs() >= AUTO_CHECK_INTERVAL_MS) {
            AppUpdater.checkForUpdate(this, new AppUpdater.CheckCallback() {
                @Override
                public void onUpdateAvailable(AppUpdater.UpdateInfo info) {
                    prefs.setLastUpdateCheckMs(System.currentTimeMillis());
                    lastUpdateBanner = "Update available: " + info.tagName;
                    refreshSummaries();
                    SettingsCategoryActivity.showUpdateAvailableDialog(MainActivity.this, info);
                }

                @Override
                public void onUpToDate(String currentVersion) {
                    prefs.setLastUpdateCheckMs(System.currentTimeMillis());
                    lastUpdateBanner = "Up to date ✓ (v" + currentVersion + ")";
                    refreshSummaries();
                }

                @Override
                public void onError(String message) {
                    // Stay quiet on background auto-check errors
                }
            });
        }
    }

    private boolean isVaaniKeyEnabled() {
        InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (imm == null) return false;
        String pkg = getPackageName();
        for (InputMethodInfo info : imm.getEnabledInputMethodList()) {
            if (pkg.equals(info.getPackageName())) {
                return true;
            }
        }
        return false;
    }

    private boolean isVaaniKeySelected() {
        String current = Settings.Secure.getString(getContentResolver(), Settings.Secure.DEFAULT_INPUT_METHOD);
        if (current == null) return false;
        ComponentName cn = ComponentName.unflattenFromString(current);
        return cn != null && getPackageName().equals(cn.getPackageName());
    }

    private TextView statusText() {
        TextView tv = new TextView(this);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setPadding(0, SettingsUi.dp(this, 2), 0, SettingsUi.dp(this, 2));
        return tv;
    }

    private void setBadge(TextView tv, boolean ok, String okText, String pendingText) {
        SettingsUi.Tokens t = SettingsUi.tokens(this);
        tv.setText(ok ? okText : pendingText);
        tv.setTextColor(ok ? t.okText : t.warnText);
    }
}
