package in.vaanikey.ime;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * Focused Gboard-style settings sub-screen hosting one organized category at a time:
 *   languages | preferences | theme | voice | accessibility | test_pad | updates
 */
public class SettingsCategoryActivity extends Activity {

    public static final String EXTRA_CATEGORY = "extra_category";

    public static final String CAT_LANGUAGES = "languages";
    public static final String CAT_PREFERENCES = "preferences";
    public static final String CAT_THEME = "theme";
    public static final String CAT_TEXT_CORRECTION = "text_correction";
    public static final String CAT_VOICE = "voice";
    public static final String CAT_CLIPBOARD = "clipboard";
    public static final String CAT_EMOJIS = "emojis";
    public static final String CAT_ACCESSIBILITY = "accessibility";
    public static final String CAT_TEST_PAD = "test_pad";
    public static final String CAT_UPDATES = "updates";

    private static final int REQ_VOICE_TEST = 2001;

    private VaaniPrefs prefs;
    private String category;

    // Test pad references
    private EditText testPad;
    private TextView demoPreview;
    private Button inlineTestVoiceBtn;
    private VoiceTypingController testVoiceController;
    private final DictationSessionBuffer testDictationBuffer = new DictationSessionBuffer();
    private boolean testPushToTalkActive = false;
    private boolean testPttAwaitingFlush = false;
    private long testPttStartMs = 0L;
    private long testLastPttReleaseMs = 0L;

    // Update page references
    private TextView updateStatusText;
    private Button checkUpdateBtn;
    private static File pendingDownloadedApk;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = new VaaniPrefs(this);
        VaaniLogger.init(this);
        category = getIntent() != null ? getIntent().getStringExtra(EXTRA_CATEGORY) : CAT_PREFERENCES;
        if (category == null) category = CAT_PREFERENCES;
        if (CAT_LANGUAGES.equals(category)) {
            startActivity(new Intent(this, LanguagesActivity.class));
            finish();
            return;
        }
        buildScreen();
    }

    @Override
    protected void onResume() {
        super.onResume();
        VaaniLogger.syncPrefs(prefs);
        if (pendingDownloadedApk != null && pendingDownloadedApk.exists()
                && AppUpdater.canInstallPackages(this)) {
            File apk = pendingDownloadedApk;
            pendingDownloadedApk = null;
            verifyAndLaunchInstaller(this, apk, AppUpdater.RELEASES_PAGE_URL);
        }
    }

    @Override
    protected void onPause() {
        if (testVoiceController != null && testVoiceController.isListening()) {
            testVoiceController.stop();
        }
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        if (testVoiceController != null) {
            testVoiceController.destroy();
            testVoiceController = null;
        }
        super.onDestroy();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_VOICE_TEST) {
            ArrayList<String> results = (data != null)
                    ? data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                    : null;
            float[] scores = (data != null)
                    ? data.getFloatArrayExtra(RecognizerIntent.EXTRA_CONFIDENCE_SCORES)
                    : null;
            VaaniLogger.popup("TEST_RESULT", "result=" + VoiceCaptureActivity.describeResultCode(resultCode)
                    + " hasData=" + (data != null)
                    + " candidates=" + VaaniLogger.describeCandidates(results, scores, false));

            if (resultCode == RESULT_OK && results != null && !results.isEmpty() && results.get(0) != null) {
                String raw = results.get(0);
                VoiceCommandProcessor.Result res = VoiceCommandProcessor.processUtterance(
                        raw,
                        ScriptSeparatorEngine.detectEffectiveLanguageId(raw, prefs.getActiveLanguage()),
                        prefs.getScriptMode(),
                        true,
                        prefs.isSmartPunctuation(),
                        prefs.isUsePurnaViram(),
                        prefs.isAutoPunctuation(),
                        prefs.isCleanFillers(),
                        prefs.getCustomDictionary());
                String out = (res.text != null && !res.text.isEmpty()) ? res.text : raw;
                VaaniLogger.text("TEST_PIPELINE", "raw=" + VaaniLogger.describeText(raw, false)
                        + " out=" + VaaniLogger.describeText(out, false));
                if (testPad != null) testPad.setText(out);
                if (demoPreview != null) {
                    demoPreview.setText("Spoken (raw):\n" + raw + "\n\nProcessed output:\n" + out);
                }
                Toast.makeText(this, "Voice test captured!", Toast.LENGTH_SHORT).show();
            }
        }
    }

    private void buildScreen() {
        String title;
        String subtitle;
        switch (category) {
            case CAT_LANGUAGES:
                title = "Languages";
                subtitle = LanguageProfile.getAll().size() + " keyboards available";
                break;
            case CAT_THEME:
                title = "Theme";
                subtitle = "Material You, contrast & key borders";
                break;
            case CAT_TEXT_CORRECTION:
                title = "Text correction";
                subtitle = "Punctuation, capitalization & smart cleanup";
                break;
            case CAT_VOICE:
                title = "Voice typing";
                subtitle = "Multi-script dictation, commands & engine";
                break;
            case CAT_CLIPBOARD:
                title = "Clipboard";
                subtitle = "Recent clips, pinning & privacy";
                break;
            case CAT_EMOJIS:
                title = "Emojis";
                subtitle = "Emoji key & recents";
                break;
            case CAT_ACCESSIBILITY:
                title = "Accessibility & TalkBack";
                subtitle = "Screen reader comfort & spoken guides";
                break;
            case CAT_TEST_PAD:
                title = "Test keyboard";
                subtitle = "Try typing, voice input & script separation";
                break;
            case CAT_UPDATES:
                title = "App updates";
                subtitle = "Check, download & verify official releases";
                break;
            default:
                title = "Preferences";
                subtitle = "Keys, layout, sound & vibration";
                break;
        }

        SettingsUi.Tokens t = SettingsUi.tokens(this);
        LinearLayout shell = new LinearLayout(this);
        shell.setOrientation(LinearLayout.VERTICAL);
        shell.setBackgroundColor(t.pageBg);
        shell.addView(SettingsUi.buildTopBar(this, title, subtitle), SettingsUi.matchWrap());

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(t.pageBg);

        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(0, SettingsUi.dp(this, 6), 0, SettingsUi.dp(this, 28));

        switch (category) {
            case CAT_THEME:
                populateTheme(body);
                break;
            case CAT_TEXT_CORRECTION:
                populateTextCorrection(body);
                break;
            case CAT_VOICE:
                populateVoice(body);
                break;
            case CAT_CLIPBOARD:
                populateClipboard(body);
                break;
            case CAT_EMOJIS:
                populateEmojis(body);
                break;
            case CAT_ACCESSIBILITY:
                populateAccessibility(body);
                break;
            case CAT_TEST_PAD:
                populateTestPad(body);
                break;
            case CAT_UPDATES:
                populateUpdates(body);
                break;
            default:
                populatePreferences(body);
                break;
        }

        scroll.addView(body);
        shell.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(shell);
    }

    private void populateClipboard(LinearLayout body) {
        SettingsUi.Tokens t = SettingsUi.tokens(this);
        body.addView(SettingsUi.groupHeader(this, "Clipboard"));
        LinearLayout card = SettingsUi.groupCard(this);
        card.addView(SettingsUi.switchRow(this,
                "Show recently copied text",
                "Saves up to " + ClipboardHistoryHelper.MAX_ENTRIES + " recent text clips locally for quick paste from the keyboard menu",
                prefs.isClipboardEnabled(), prefs::setClipboardEnabled));
        body.addView(card, SettingsUi.cardMargins(this));

        body.addView(SettingsUi.groupHeader(this, "Manage saved clips"));
        LinearLayout manageCard = SettingsUi.contentCard(this);
        TextView countInfo = new TextView(this);
        int total = prefs.getClipboardHistory().size();
        countInfo.setText("Currently saved: " + total + (total == 1 ? " clip" : " clips")
                + " (pinned clips stay until you delete or unpin them).");
        countInfo.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        countInfo.setTextColor(t.textSecondary);
        countInfo.setPadding(0, 0, 0, SettingsUi.dp(this, 10));
        manageCard.addView(countInfo);

        manageCard.addView(SettingsUi.secondaryButton(this, "Clear unpinned clips", v -> {
            List<ClipboardHistoryHelper.ClipEntry> kept = ClipboardHistoryHelper.clearUnpinned(prefs.getClipboardHistory());
            prefs.setClipboardHistory(kept);
            int remaining = kept.size();
            countInfo.setText("Currently saved: " + remaining + (remaining == 1 ? " clip" : " clips")
                    + " (pinned clips stay until you delete or unpin them).");
            Toast.makeText(this, "Cleared unpinned clips", Toast.LENGTH_SHORT).show();
        }), SettingsUi.matchWrapMargin(0, 0, 0, SettingsUi.dp(this, 8)));

        manageCard.addView(SettingsUi.secondaryButton(this, "Clear all clips", v -> {
            prefs.setClipboardHistory(new ArrayList<>());
            countInfo.setText("Currently saved: 0 clips.");
            Toast.makeText(this, "All clips cleared", Toast.LENGTH_SHORT).show();
        }));
        body.addView(manageCard, SettingsUi.cardMargins(this));

        body.addView(SettingsUi.groupHeader(this, "Privacy"));
        LinearLayout privCard = SettingsUi.contentCard(this);
        TextView privNote = new TextView(this);
        privNote.setText("• Clipboard history stays strictly on your device.\n• Clips marked sensitive (such as passwords on Android 13+) are automatically skipped.");
        privNote.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        privNote.setTextColor(t.textSecondary);
        privNote.setLineSpacing(SettingsUi.dp(this, 3), 1f);
        privCard.addView(privNote);
        body.addView(privCard, SettingsUi.cardMargins(this));
    }

    private void populateEmojis(LinearLayout body) {
        SettingsUi.Tokens t = SettingsUi.tokens(this);
        body.addView(SettingsUi.groupHeader(this, "Layout"));
        LinearLayout card = SettingsUi.groupCard(this);
        card.addView(SettingsUi.switchRow(this,
                "Show emoji switch key",
                "Displays an emoji button on the bottom row of the keyboard",
                prefs.isShowEmojiKey(), prefs::setShowEmojiKey));
        body.addView(card, SettingsUi.cardMargins(this));

        body.addView(SettingsUi.groupHeader(this, "Recent emojis"));
        LinearLayout recentCard = SettingsUi.contentCard(this);
        TextView info = new TextView(this);
        int count = prefs.getRecentEmojis().size();
        info.setText("Saved recent emojis: " + count + ". Emojis are also always accessible inside the keyboard menu (⊞).");
        info.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        info.setTextColor(t.textSecondary);
        info.setPadding(0, 0, 0, SettingsUi.dp(this, 10));
        recentCard.addView(info);

        recentCard.addView(SettingsUi.secondaryButton(this, "Clear recent emojis", v -> {
            prefs.clearRecentEmojis();
            info.setText("Saved recent emojis: 0.");
            Toast.makeText(this, "Recent emojis cleared", Toast.LENGTH_SHORT).show();
        }));
        body.addView(recentCard, SettingsUi.cardMargins(this));
    }

    private void populatePreferences(LinearLayout body) {
        SettingsUi.Tokens t = SettingsUi.tokens(this);
        body.addView(SettingsUi.groupHeader(this, "Keys"));
        LinearLayout keysCard = SettingsUi.groupCard(this);
        keysCard.addView(SettingsUi.switchRow(this,
                "Number row",
                "Always display number row above letters",
                prefs.isShowNumberRow(), prefs::setShowNumberRow));
        keysCard.addView(SettingsUi.fullDivider(this));
        keysCard.addView(SettingsUi.switchRow(this,
                "Show emoji switch key",
                "Displays emoji button on the bottom row",
                prefs.isShowEmojiKey(), prefs::setShowEmojiKey));
        keysCard.addView(SettingsUi.fullDivider(this));
        keysCard.addView(SettingsUi.switchRow(this,
                "Show language switch key",
                "Displays globe key on the bottom row to switch keyboards",
                prefs.isShowLanguageSwitchKey(), prefs::setShowLanguageSwitchKey));
        keysCard.addView(SettingsUi.fullDivider(this));
        keysCard.addView(SettingsUi.switchRow(this,
                "Show key borders",
                "Show outlines around keys",
                prefs.isShowKeyBorders(), prefs::setShowKeyBorders));
        body.addView(keysCard, SettingsUi.cardMargins(this));

        body.addView(SettingsUi.groupHeader(this, "Layout"));
        LinearLayout layoutCard = SettingsUi.contentCard(this);

        TextView heightLabel = new TextView(this);
        heightLabel.setText("Keyboard height");
        heightLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        heightLabel.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        heightLabel.setTextColor(t.textPrimary);
        heightLabel.setPadding(SettingsUi.dp(this, 4), SettingsUi.dp(this, 2), SettingsUi.dp(this, 4), SettingsUi.dp(this, 4));
        layoutCard.addView(heightLabel);

        RadioGroup heightGroup = new RadioGroup(this);
        int[] heights = {46, 52, 60, 68};
        String[] labels = {"Short (46dp)", "Normal (52dp)", "Tall (60dp)", "Extra-tall (68dp)"};
        for (int i = 0; i < heights.length; i++) {
            RadioButton rb = SettingsUi.radioRow(this, labels[i], String.valueOf(heights[i]));
            rb.setChecked(prefs.getKeyHeightDp() == heights[i]);
            heightGroup.addView(rb);
        }
        heightGroup.setOnCheckedChangeListener((g, id) -> {
            RadioButton b = g.findViewById(id);
            if (b != null) prefs.setKeyHeightDp(Integer.parseInt(b.getTag().toString()));
        });
        layoutCard.addView(heightGroup);

        layoutCard.addView(SettingsUi.fullDivider(this));

        TextView ohLabel = new TextView(this);
        ohLabel.setText("One-handed mode");
        ohLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        ohLabel.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        ohLabel.setTextColor(t.textPrimary);
        ohLabel.setPadding(SettingsUi.dp(this, 4), SettingsUi.dp(this, 12), SettingsUi.dp(this, 4), SettingsUi.dp(this, 4));
        layoutCard.addView(ohLabel);

        RadioGroup ohGroup = new RadioGroup(this);
        String[] ohVals = {"OFF", "LEFT", "RIGHT"};
        String[] ohLabels = {"Off (full width)", "Left-handed", "Right-handed"};
        String curOh = prefs.getOneHandedMode();
        for (int i = 0; i < ohVals.length; i++) {
            RadioButton rb = SettingsUi.radioRow(this, ohLabels[i], ohVals[i]);
            rb.setChecked(ohVals[i].equals(curOh));
            ohGroup.addView(rb);
        }
        ohGroup.setOnCheckedChangeListener((g, id) -> {
            RadioButton b = g.findViewById(id);
            if (b != null) prefs.setOneHandedMode(b.getTag().toString());
        });
        layoutCard.addView(ohGroup);

        layoutCard.addView(SettingsUi.fullDivider(this));

        TextView fontLabel = new TextView(this);
        fontLabel.setText("Key label size");
        fontLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        fontLabel.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        fontLabel.setTextColor(t.textPrimary);
        fontLabel.setPadding(SettingsUi.dp(this, 4), SettingsUi.dp(this, 12), SettingsUi.dp(this, 4), SettingsUi.dp(this, 4));
        layoutCard.addView(fontLabel);

        RadioGroup fontGroup = new RadioGroup(this);
        int[] fontVals = {17, 19, 22, 24};
        String[] fontLabels = {"Small (17sp)", "Normal (19sp)", "Large (22sp)", "Extra-large (24sp)"};
        int curFont = prefs.getFontSizeSp();
        boolean fontMatched = false;
        for (int i = 0; i < fontVals.length; i++) {
            RadioButton rb = SettingsUi.radioRow(this, fontLabels[i], String.valueOf(fontVals[i]));
            if (curFont == fontVals[i]) {
                rb.setChecked(true);
                fontMatched = true;
            }
            fontGroup.addView(rb);
        }
        if (!fontMatched) ((RadioButton) fontGroup.getChildAt(1)).setChecked(true);
        fontGroup.setOnCheckedChangeListener((g, id) -> {
            RadioButton b = g.findViewById(id);
            if (b != null) prefs.setFontSizeSp(Integer.parseInt(b.getTag().toString()));
        });
        layoutCard.addView(fontGroup);
        body.addView(layoutCard, SettingsUi.cardMargins(this));

        body.addView(SettingsUi.groupHeader(this, "Key press"));
        LinearLayout pressCard = SettingsUi.groupCard(this);
        pressCard.addView(SettingsUi.switchRow(this,
                "Sound on keypress",
                "Play subtle system click sound when tapping keys",
                prefs.isSoundOnKeypress(), prefs::setSoundOnKeypress));
        pressCard.addView(SettingsUi.fullDivider(this));
        pressCard.addView(SettingsUi.switchRow(this,
                "Haptic feedback on keypress",
                "Short vibration on keys and voice start/stop",
                prefs.isHapticEnabled(), prefs::setHapticEnabled));
        pressCard.addView(SettingsUi.fullDivider(this));

        TextView vibLabel = new TextView(this);
        vibLabel.setText("Vibration strength");
        vibLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        vibLabel.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        vibLabel.setTextColor(t.textPrimary);
        vibLabel.setPadding(SettingsUi.dp(this, 18), SettingsUi.dp(this, 12), SettingsUi.dp(this, 18), SettingsUi.dp(this, 4));
        pressCard.addView(vibLabel);

        RadioGroup vibGroup = new RadioGroup(this);
        vibGroup.setPadding(SettingsUi.dp(this, 12), 0, SettingsUi.dp(this, 12), SettingsUi.dp(this, 8));
        int[] vibMs = {8, 18, 32};
        String[] vibLabels = {"Light (8ms)", "Default (18ms)", "Strong (32ms)"};
        int curVib = prefs.getHapticStrengthMs();
        boolean vibMatched = false;
        for (int i = 0; i < vibMs.length; i++) {
            RadioButton rb = SettingsUi.radioRow(this, vibLabels[i], String.valueOf(vibMs[i]));
            if (curVib == vibMs[i]) {
                rb.setChecked(true);
                vibMatched = true;
            }
            vibGroup.addView(rb);
        }
        if (!vibMatched) ((RadioButton) vibGroup.getChildAt(1)).setChecked(true);
        vibGroup.setOnCheckedChangeListener((g, id) -> {
            RadioButton b = g.findViewById(id);
            if (b != null) prefs.setHapticStrengthMs(Integer.parseInt(b.getTag().toString()));
        });
        pressCard.addView(vibGroup);
        pressCard.addView(SettingsUi.fullDivider(this));
        pressCard.addView(SettingsUi.switchRow(this,
                "Pop-up on keypress",
                "Shows a floating preview bubble above tapped letter keys (auto-disabled under TalkBack)",
                prefs.isPopupOnKeypress(), prefs::setPopupOnKeypress));
        pressCard.addView(SettingsUi.fullDivider(this));
        pressCard.addView(SettingsUi.switchRow(this,
                "Audio cue tones for mic",
                "Subtle beep when voice listening starts, commits, or stops",
                prefs.isSoundCuesEnabled(), prefs::setSoundCuesEnabled));
        body.addView(pressCard, SettingsUi.cardMargins(this));
    }

    private void populateTheme(LinearLayout body) {
        body.addView(SettingsUi.groupHeader(this, "Choose keyboard theme"));
        LinearLayout card = SettingsUi.contentCard(this);

        RadioGroup group = new RadioGroup(this);
        RadioButton tDyn = SettingsUi.radioRow(this,
                "Material You (System Dynamic) — Matches phone wallpaper & dark mode", "SYSTEM_DYNAMIC");
        RadioButton tLight = SettingsUi.radioRow(this, "Light — Gboard Material 3 light", "LIGHT");
        RadioButton tDark = SettingsUi.radioRow(this, "Dark — OLED-friendly low glare", "DARK");
        RadioButton tHc = SettingsUi.radioRow(this, "High-Contrast — Yellow on black (low vision)", "HIGH_CONTRAST");
        group.addView(tDyn);
        group.addView(tLight);
        group.addView(tDark);
        group.addView(tHc);

        String cur = prefs.getThemeName();
        if ("DARK".equalsIgnoreCase(cur)) tDark.setChecked(true);
        else if ("HIGH_CONTRAST".equalsIgnoreCase(cur)) tHc.setChecked(true);
        else if ("LIGHT".equalsIgnoreCase(cur)) tLight.setChecked(true);
        else tDyn.setChecked(true);

        group.setOnCheckedChangeListener((g, id) -> {
            RadioButton b = g.findViewById(id);
            if (b != null) prefs.setThemeName(b.getTag().toString());
        });
        card.addView(group);
        body.addView(card, SettingsUi.cardMargins(this));

        LinearLayout borderCard = SettingsUi.groupCard(this);
        borderCard.addView(SettingsUi.switchRow(this,
                "Key borders",
                "Show subtle outlines around keys for higher clarity",
                prefs.isShowKeyBorders(), prefs::setShowKeyBorders));
        body.addView(borderCard, SettingsUi.cardMargins(this));

        // Visual theme preview strip
        body.addView(SettingsUi.groupHeader(this, "Preview swatches"));
        LinearLayout swatches = new LinearLayout(this);
        swatches.setOrientation(LinearLayout.HORIZONTAL);
        ThemePalette dyn = ThemePalette.forContext(this, "SYSTEM_DYNAMIC");
        swatches.addView(makeSwatchColor("Auto", dyn.rootBg, dyn.keyText, dyn.focusBorder),
                SettingsUi.weightLp(1f, 0, SettingsUi.dp(this, 4)));
        swatches.addView(makeSwatch("Light", "#EBEEF3", "#1F1F1F", "#1A73E8"),
                SettingsUi.weightLp(1f, SettingsUi.dp(this, 2), SettingsUi.dp(this, 2)));
        swatches.addView(makeSwatch("Dark", "#131314", "#E3E3E3", "#A8C7FA"),
                SettingsUi.weightLp(1f, SettingsUi.dp(this, 2), SettingsUi.dp(this, 2)));
        swatches.addView(makeSwatch("Contrast", "#000000", "#FFEA00", "#FFEA00"),
                SettingsUi.weightLp(1f, SettingsUi.dp(this, 4), 0));
        LinearLayout.LayoutParams swLp = SettingsUi.matchWrap();
        swLp.setMargins(SettingsUi.dp(this, 14), 0, SettingsUi.dp(this, 14), SettingsUi.dp(this, 12));
        body.addView(swatches, swLp);
    }

    private View makeSwatch(String name, String bgHex, String textHex, String strokeHex) {
        return makeSwatchColor(name, Color.parseColor(bgHex), Color.parseColor(textHex), Color.parseColor(strokeHex));
    }

    private View makeSwatchColor(String name, int bg, int textColor, int strokeColor) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        box.setPadding(SettingsUi.dp(this, 6), SettingsUi.dp(this, 14), SettingsUi.dp(this, 6), SettingsUi.dp(this, 14));
        box.setBackground(SettingsUi.roundedBox(this, bg, strokeColor, 16, 2));
        box.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);

        TextView sample = new TextView(this);
        sample.setText("अ A");
        sample.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        sample.setTypeface(Typeface.DEFAULT_BOLD);
        sample.setTextColor(textColor);
        box.addView(sample);

        TextView label = new TextView(this);
        label.setText(name);
        label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        label.setTextColor(textColor);
        label.setPadding(0, SettingsUi.dp(this, 4), 0, 0);
        box.addView(label);
        return box;
    }

    private void populateTextCorrection(LinearLayout body) {
        body.addView(SettingsUi.groupHeader(this, "Corrections"));
        LinearLayout corrCard = SettingsUi.groupCard(this);
        corrCard.addView(SettingsUi.switchRow(this,
                "Auto-capitalization",
                "Capitalize the first word of each sentence on Latin layouts",
                prefs.isAutoCapitalize(), prefs::setAutoCapitalize));
        corrCard.addView(SettingsUi.fullDivider(this));
        corrCard.addView(SettingsUi.switchRow(this,
                "Double-space period",
                "Double-tap spacebar to insert . or । followed by a space",
                prefs.isDoubleSpacePeriod(), prefs::setDoubleSpacePeriod));
        body.addView(corrCard, SettingsUi.cardMargins(this));

        body.addView(SettingsUi.groupHeader(this, "Voice formatting"));
        LinearLayout voiceFmtCard = SettingsUi.groupCard(this);
        voiceFmtCard.addView(SettingsUi.switchRow(this,
                "Auto-punctuation & capitalization",
                "Adds commas, ।, ?, and caps automatically with zero API cost",
                prefs.isAutoPunctuation(), prefs::setAutoPunctuation));
        voiceFmtCard.addView(SettingsUi.fullDivider(this));
        voiceFmtCard.addView(SettingsUi.switchRow(this,
                "Clean fillers & accidental repeats",
                "Removes 'umm'/'अम्म' and stutters while keeping 'धीरे धीरे', 'बार बार'",
                prefs.isCleanFillers(), prefs::setCleanFillers));
        voiceFmtCard.addView(SettingsUi.fullDivider(this));
        voiceFmtCard.addView(SettingsUi.switchRow(this,
                "Smart spoken punctuation",
                "Say 'comma'/'कॉमा', 'full stop'/'पूर्ण विराम', 'question mark', 'new line'",
                prefs.isSmartPunctuation(), prefs::setSmartPunctuation));
        body.addView(voiceFmtCard, SettingsUi.cardMargins(this));
    }

    private void populateVoice(LinearLayout body) {
        SettingsUi.Tokens t = SettingsUi.tokens(this);
        // Group 0: Master toggle (Gboard "Use voice typing")
        LinearLayout masterCard = SettingsUi.groupCard(this);
        masterCard.addView(SettingsUi.switchRow(this,
                "Use voice typing",
                "Show and enable microphone button on keyboard toolbar",
                prefs.isUseVoiceTyping(), prefs::setUseVoiceTyping));
        body.addView(masterCard, SettingsUi.cardMargins(this));

        // Group 1: Pixel-style Dictation type (Standard vs Rambler)
        body.addView(SettingsUi.groupHeader(this, "Dictation type"));
        LinearLayout aiCard = SettingsUi.groupCard(this);

        RadioGroup dtGroup = new RadioGroup(this);
        dtGroup.setPadding(SettingsUi.dp(this, 12), SettingsUi.dp(this, 6), SettingsUi.dp(this, 12), SettingsUi.dp(this, 6));
        RadioButton rbStandard = SettingsUi.radioRow(this,
                "Standard — Word-for-word live voice typing",
                VaaniPrefs.DICTATION_STANDARD);
        RadioButton rbRambler = SettingsUi.radioRow(this,
                "Rambler — Smart continuous speech: removes filler words, auto-punctuates, and separates Hindi / Gujarati / Marathi / English mid-sentence",
                VaaniPrefs.DICTATION_RAMBLER);
        dtGroup.addView(rbStandard);
        dtGroup.addView(rbRambler);
        if (prefs.isRamblerMode()) {
            rbRambler.setChecked(true);
        } else {
            rbStandard.setChecked(true);
        }
        dtGroup.setOnCheckedChangeListener((g, id) -> {
            RadioButton b = g.findViewById(id);
            if (b != null && b.getTag() != null) {
                prefs.setDictationType(b.getTag().toString());
            }
        });
        aiCard.addView(dtGroup);
        aiCard.addView(SettingsUi.divider(this));

        LinearLayout keyRow = new LinearLayout(this);
        keyRow.setOrientation(LinearLayout.VERTICAL);
        keyRow.setPadding(SettingsUi.dp(this, 18), SettingsUi.dp(this, 12), SettingsUi.dp(this, 18), SettingsUi.dp(this, 12));

        TextView keyStatus = new TextView(this);
        boolean hasKey = !prefs.getGeminiApiKey().isEmpty();
        keyStatus.setText(hasKey
                ? "Gemini API key: Saved (••••" + prefs.getGeminiApiKey().substring(Math.max(0, prefs.getGeminiApiKey().length() - 4)) + ")"
                : "Gemini API key: Not set (Rambler uses built-in voice + smart local cleanup)");
        keyStatus.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        keyStatus.setTextColor(t.textPrimary);
        keyStatus.setPadding(0, 0, 0, SettingsUi.dp(this, 8));
        keyRow.addView(keyStatus);

        keyRow.addView(SettingsUi.secondaryButton(this,
                hasKey ? "Update / Clear Gemini API Key" : "Set Gemini API Key (For Full Multi-Script AI)",
                v -> showGeminiKeyDialog(keyStatus)));

        TextView aiPrivacy = new TextView(this);
        aiPrivacy.setText("Privacy: Audio is sent to Google Gemini only when Rambler is selected with a saved key. Your key stays on this device.");
        aiPrivacy.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        aiPrivacy.setTextColor(t.textSecondary);
        aiPrivacy.setPadding(0, SettingsUi.dp(this, 8), 0, 0);
        keyRow.addView(aiPrivacy);

        aiCard.addView(keyRow);
        body.addView(aiCard, SettingsUi.cardMargins(this));

        // Group 1b: 100% Free Offline Open-Source Model (Sherpa-ONNX + Whisper, Zero Quota)
        body.addView(SettingsUi.groupHeader(this, "Offline open-source model (No API limit)"));
        LinearLayout offlineCard = SettingsUi.groupCard(this);
        offlineCard.addView(SettingsUi.switchRow(this,
                "Use offline Whisper model when downloaded",
                "100% free, unlimited on-device multilingual voice typing (no API key or quota)",
                prefs.isUseOfflineModel(),
                prefs::setUseOfflineModel));
        offlineCard.addView(SettingsUi.divider(this));

        LinearLayout modelRow = new LinearLayout(this);
        modelRow.setOrientation(LinearLayout.VERTICAL);
        modelRow.setPadding(SettingsUi.dp(this, 18), SettingsUi.dp(this, 12), SettingsUi.dp(this, 18), SettingsUi.dp(this, 12));

        TextView modelStatus = new TextView(this);
        String activeModelId = OfflineModelManager.resolveActiveModelId(this, prefs.getOfflineModelId());
        modelStatus.setText(activeModelId != null
                ? ("Installed: " + OfflineModelManager.findSpec(activeModelId).displayName)
                : "No offline model downloaded yet (tap below to download)");
        modelStatus.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        modelStatus.setTextColor(t.textPrimary);
        modelStatus.setPadding(0, 0, 0, SettingsUi.dp(this, 8));
        modelRow.addView(modelStatus);

        modelRow.addView(SettingsUi.secondaryButton(this,
                activeModelId != null ? "Manage / Switch Offline Models" : "Download Free Offline Whisper Model",
                v -> showOfflineModelsDialog(modelStatus)));
        offlineCard.addView(modelRow);
        body.addView(offlineCard, SettingsUi.cardMargins(this));

        // Group 2: Voice options (clean Pixel Gboard toggles)
        body.addView(SettingsUi.groupHeader(this, "Voice options"));
        LinearLayout inputCard = SettingsUi.groupCard(this);
        inputCard.addView(SettingsUi.switchRow(this,
                "Faster voice typing",
                "Uses on-device speech recognition when available",
                prefs.isPreferOffline(), prefs::setPreferOffline));
        inputCard.addView(SettingsUi.fullDivider(this));
        inputCard.addView(SettingsUi.switchRow(this,
                "Auto-detect voice language",
                "Automatically switches spoken language across enabled keyboards",
                prefs.isAutoLangSwitch(), prefs::setAutoLangSwitch));
        inputCard.addView(SettingsUi.fullDivider(this));
        inputCard.addView(SettingsUi.switchRow(this,
                "Voice editing commands",
                "Say 'delete last word', 'undo', 'clear all', 'switch to english'",
                prefs.isVoiceCommandsEnabled(), prefs::setVoiceCommandsEnabled));
        body.addView(inputCard, SettingsUi.cardMargins(this));

        // Group 3: Voice typing language
        body.addView(SettingsUi.groupHeader(this, "Voice typing language"));
        LinearLayout voiceLangCard = SettingsUi.contentCard(this);
        TextView vlDesc = new TextView(this);
        vlDesc.setText("Keep your manual keyboard on English while speaking Hindi, Gujarati, Marathi, or mixed-script automatically.");
        vlDesc.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        vlDesc.setTextColor(t.textSecondary);
        vlDesc.setPadding(SettingsUi.dp(this, 4), 0, SettingsUi.dp(this, 4), SettingsUi.dp(this, 6));
        voiceLangCard.addView(vlDesc);

        RadioGroup vlGroup = new RadioGroup(this);
        String savedVl = prefs.getVoiceLanguageMode();
        RadioButton rbAuto = SettingsUi.radioRow(this,
                "Auto-detect from enabled languages (Recommended)",
                VoiceLocaleResolver.MODE_AUTO);
        vlGroup.addView(rbAuto);
        boolean vlMatched = VoiceLocaleResolver.MODE_AUTO.equalsIgnoreCase(savedVl);
        rbAuto.setChecked(vlMatched);
        for (String id : prefs.getEnabledLanguages()) {
            LanguageProfile lp = LanguageProfile.getById(id);
            RadioButton rb = SettingsUi.radioRow(this,
                    "Always use " + lp.getDisplayLabel() + " (" + lp.voiceLocale + ")",
                    lp.id);
            if (lp.id.equals(savedVl)) {
                rb.setChecked(true);
                vlMatched = true;
            }
            vlGroup.addView(rb);
        }
        if (!vlMatched) rbAuto.setChecked(true);
        vlGroup.setOnCheckedChangeListener((g, id) -> {
            RadioButton b = g.findViewById(id);
            if (b != null && b.getTag() != null) {
                prefs.setVoiceLanguageMode(b.getTag().toString());
            }
        });
        voiceLangCard.addView(vlGroup);
        body.addView(voiceLangCard, SettingsUi.cardMargins(this));
    }

    private void populateAccessibility(LinearLayout body) {
        body.addView(SettingsUi.groupHeader(this, "TalkBack"));
        LinearLayout tbCard = SettingsUi.groupCard(this);
        tbCard.addView(SettingsUi.switchRow(this,
                "Silence TalkBack while mic is listening",
                "Prevents TalkBack speech from being captured by the microphone (Recommended)",
                prefs.isSilenceTalkBackDuringMic(), prefs::setSilenceTalkBackDuringMic));
        tbCard.addView(SettingsUi.divider(this));
        tbCard.addView(SettingsUi.switchRow(this,
                "Single-tap / Lift-to-type mode",
                "Types key immediately when you lift your finger under TalkBack",
                prefs.isLiftToType(), prefs::setLiftToType));
        tbCard.addView(SettingsUi.divider(this));
        tbCard.addView(SettingsUi.switchRow(this,
                "Hindi TalkBack announcements",
                "Speaks matra names & key feedback in Hindi (off = English)",
                prefs.isHindiAnnouncements(), prefs::setHindiAnnouncements));
        body.addView(tbCard, SettingsUi.cardMargins(this));

        body.addView(SettingsUi.groupHeader(this, "Reference"));
        LinearLayout refCard = SettingsUi.groupCard(this);
        refCard.addView(SettingsUi.navRow(this, "?", "Voice commands guide",
                "Spoken punctuation, editing & language switches (HI/EN)",
                v -> startActivity(new Intent(this, CommandsGuideActivity.class))).root);
        body.addView(refCard, SettingsUi.cardMargins(this));
    }

    private void populateTestPad(LinearLayout body) {
        body.addView(SettingsUi.groupHeader(this, "Live typing & voice sandbox"));
        LinearLayout card = SettingsUi.contentCard(this);

        testPad = new EditText(this);
        testPad.setHint("Tap here to test VaaniKey keyboard & voice typing…");
        testPad.setContentDescription("Keyboard and voice typing test box");
        testPad.setMinLines(4);
        testPad.setGravity(Gravity.TOP | Gravity.START);
        testPad.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        testPad.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        testPad.setPadding(SettingsUi.dp(this, 12), SettingsUi.dp(this, 12), SettingsUi.dp(this, 12), SettingsUi.dp(this, 12));
        SettingsUi.Tokens padTok = SettingsUi.tokens(this);
        testPad.setTextColor(padTok.textPrimary);
        testPad.setHintTextColor(padTok.textSecondary);
        testPad.setBackground(SettingsUi.roundedBox(this, padTok.pageBg, padTok.cardBorder, 12, 1));
        card.addView(testPad, SettingsUi.matchWrapMargin(0, SettingsUi.dp(this, 4), 0, SettingsUi.dp(this, 10)));

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.addView(SettingsUi.secondaryButton(this, "Copy", v -> {
            ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            if (cm != null && testPad != null) {
                cm.setPrimaryClip(ClipData.newPlainText("VaaniKey text", testPad.getText().toString()));
                Toast.makeText(this, "Copied!", Toast.LENGTH_SHORT).show();
            }
        }), SettingsUi.weightLp(1f, 0, SettingsUi.dp(this, 4)));
        row.addView(SettingsUi.secondaryButton(this, "Clear", v -> {
            if (testPad != null) testPad.setText("");
        }), SettingsUi.weightLp(1f, SettingsUi.dp(this, 4), 0));
        card.addView(row, SettingsUi.matchWrapMargin(0, 0, 0, SettingsUi.dp(this, 8)));

        inlineTestVoiceBtn = SettingsUi.primaryButton(this, "Tap: Continuous Voice  •  Hold: Speak & Release", v -> {
            if (testPushToTalkActive) {
                stopInlinePushToTalk("tap-release");
                return;
            }
            if (System.currentTimeMillis() - testLastPttReleaseMs < 400L) {
                return;
            }
            toggleInlineVoiceTest(false);
        });
        FeedbackHelper.applyActionLabels(inlineTestVoiceBtn,
                "Start or stop continuous voice test",
                "Hold while speaking, release to insert text");
        inlineTestVoiceBtn.setOnLongClickListener(v -> {
            if (testPushToTalkActive) return true;
            if (testVoiceController != null && testVoiceController.isListening()) {
                testVoiceController.stop();
                return true;
            }
            startInlinePushToTalk();
            return true;
        });
        inlineTestVoiceBtn.setOnTouchListener((v, event) -> {
            int action = event.getActionMasked();
            if ((action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) && testPushToTalkActive) {
                stopInlinePushToTalk(action == MotionEvent.ACTION_UP ? "touch-up" : "touch-cancel");
            }
            return false;
        });
        card.addView(inlineTestVoiceBtn, SettingsUi.matchWrapMargin(0, 0, 0, SettingsUi.dp(this, 8)));

        card.addView(SettingsUi.secondaryButton(this, "Popup Mic (Single Sentence Fallback)", v -> launchVoiceTest()),
                SettingsUi.matchWrapMargin(0, 0, 0, SettingsUi.dp(this, 8)));
        card.addView(SettingsUi.secondaryButton(this, "Run Script Separation Demo", v -> runSeparationDemo()));

        demoPreview = new TextView(this);
        SettingsUi.Tokens t = padTok;
        demoPreview.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        demoPreview.setTextColor(t.textSecondary);
        demoPreview.setPadding(SettingsUi.dp(this, 2), SettingsUi.dp(this, 10), SettingsUi.dp(this, 2), 0);
        card.addView(demoPreview);
        body.addView(card, SettingsUi.cardMargins(this));
    }

    private void populateUpdates(LinearLayout body) {
        SettingsUi.Tokens t = SettingsUi.tokens(this);
        body.addView(SettingsUi.groupHeader(this, "Software update"));
        LinearLayout card = SettingsUi.contentCard(this);

        String curVer = AppUpdater.getCurrentVersionName(this);
        long curCode = AppUpdater.getCurrentVersionCode(this);
        updateStatusText = new TextView(this);
        updateStatusText.setText("Installed: v" + curVer + " (build " + curCode + ")\nReady to check GitHub Releases.");
        updateStatusText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        updateStatusText.setTextColor(t.textPrimary);
        updateStatusText.setPadding(0, 0, 0, SettingsUi.dp(this, 10));
        card.addView(updateStatusText);

        checkUpdateBtn = SettingsUi.primaryButton(this, "Check for Updates Now", v -> runManualUpdateCheck());
        card.addView(checkUpdateBtn, SettingsUi.matchWrapMargin(0, 0, 0, SettingsUi.dp(this, 8)));

        card.addView(SettingsUi.secondaryButton(this, "Open GitHub Releases Page", v ->
                startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(AppUpdater.RELEASES_PAGE_URL)))));
        body.addView(card, SettingsUi.cardMargins(this));

        LinearLayout autoCard = SettingsUi.groupCard(this);
        autoCard.addView(SettingsUi.switchRow(this,
                "Auto-check updates when app opens",
                "Checks GitHub Releases once every 12 hours (zero background battery drain)",
                prefs.isAutoCheckUpdates(), prefs::setAutoCheckUpdates));
        body.addView(autoCard, SettingsUi.cardMargins(this));

        body.addView(SettingsUi.groupHeader(this, "Privacy & build info"));
        LinearLayout aboutCard = SettingsUi.contentCard(this);
        TextView info = new TextView(this);
        info.setText("• 100% free & zero ads\n• Diagnostic logs stay strictly local on your device\n• Password fields are always redacted\n• Signed with VaaniKey permanent release key");
        info.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        info.setTextColor(t.textSecondary);
        info.setLineSpacing(SettingsUi.dp(this, 3), 1f);
        aboutCard.addView(info);
        body.addView(aboutCard, SettingsUi.cardMargins(this));
    }

    private void runSeparationDemo() {
        String raw = "नमस्ते उम्म क्या आप मुझे एंड्रॉयड फोन में वॉइस टाइपिंग के साथ ऑटोमैटिक पंक्चुएशन दे सकते हैं लेकिन बिना पैसा खर्च किए";
        VoiceCommandProcessor.Result res = VoiceCommandProcessor.processUtterance(
                raw,
                "hi",
                ScriptSeparatorEngine.ScriptMode.MIXED,
                true,
                true,
                prefs.isUsePurnaViram(),
                prefs.isAutoPunctuation(),
                prefs.isCleanFillers(),
                prefs.getCustomDictionary());
        if (demoPreview != null) {
            demoPreview.setText("Spoken (raw):\n" + raw + "\n\nTyped (Auto-Punctuation + Mixed Script):\n" + res.text);
        }
        if (testPad != null) {
            testPad.setText(res.text);
        }
    }

    private void startInlinePushToTalk() {
        testPushToTalkActive = true;
        testPttAwaitingFlush = false;
        testPttStartMs = System.currentTimeMillis();
        toggleInlineVoiceTest(true);
        if (testVoiceController == null || !testVoiceController.isListening()) {
            testPushToTalkActive = false;
            return;
        }
        VaaniLogger.voice("TEST_PTT_START", "seg=" + testVoiceController.isSegmentedActive());
        if (inlineTestVoiceBtn != null) {
            inlineTestVoiceBtn.setText("🎙 Hold & Speak — Release to Insert");
        }
    }

    private void stopInlinePushToTalk(String reason) {
        if (!testPushToTalkActive) return;
        long heldMs = Math.max(0L, System.currentTimeMillis() - testPttStartMs);
        boolean wasSeg = testVoiceController != null && testVoiceController.isSegmentedActive();
        testPushToTalkActive = false;
        testPttAwaitingFlush = true;
        testLastPttReleaseMs = System.currentTimeMillis();
        VaaniLogger.voice("TEST_PTT_RELEASE", "reason=" + reason + " heldMs=" + heldMs + " seg=" + wasSeg);
        if (inlineTestVoiceBtn != null && wasSeg) {
            inlineTestVoiceBtn.setText("⏳ Finishing & inserting text…");
        }
        if (testVoiceController != null) {
            testVoiceController.stop();
        }
    }

    private void toggleInlineVoiceTest(boolean pttMode) {
        if (testVoiceController != null && testVoiceController.isListening()) {
            testVoiceController.stop();
            return;
        }
        testDictationBuffer.resetSession();
        if (testVoiceController == null) {
            testVoiceController = new VoiceTypingController(this, new VoiceTypingController.Listener() {
                @Override
                public void onStateChanged(boolean listening, String statusMessage) {
                    if (inlineTestVoiceBtn != null) {
                        if (testPushToTalkActive) {
                            inlineTestVoiceBtn.setText("🎙 Hold & Speak — Release to Insert");
                        } else if (listening) {
                            inlineTestVoiceBtn.setText("⏹ Stop Continuous Voice Test");
                        } else {
                            inlineTestVoiceBtn.setText("Tap: Continuous Voice  •  Hold: Speak & Release");
                        }
                    }
                    if (!listening) {
                        boolean wasPtt = testPushToTalkActive || testPttAwaitingFlush;
                        testPushToTalkActive = false;
                        testPttAwaitingFlush = false;
                        flushInlineTestPending(wasPtt ? "ptt-release" : "stop");
                    }
                    if (demoPreview != null && listening) {
                        demoPreview.setText("Status: " + statusMessage);
                    }
                }

                @Override
                public void onRmsChanged(float normalizedLevel) {
                }

                @Override
                public void onPartialResult(String partialText) {
                    testDictationBuffer.updatePartial(partialText);
                    String merged = testDictationBuffer.previewWithPartial(partialText);
                    String preview = ScriptSeparatorEngine.process(
                            merged,
                            prefs.getActiveLanguage(),
                            prefs.getScriptMode(),
                            prefs.getCustomDictionary(),
                            prefs.isUsePurnaViram());
                    if (demoPreview != null) {
                        String tag = testPushToTalkActive
                                ? "Hold"
                                : (testVoiceController != null && testVoiceController.isSegmentedActive()
                                ? "HD Stream" : "Standard");
                        demoPreview.setText(tag + " (live):\n" + preview);
                    }
                }

                @Override
                public void onRescuePartial(String partialText) {
                    if (testPushToTalkActive || testPttAwaitingFlush) {
                        testDictationBuffer.appendPendingChunk(partialText);
                        return;
                    }
                    handleInlineTestChunk(partialText, true);
                }

                @Override
                public void onFinalResult(String formattedText, String rawText) {
                    handleInlineTestChunk(formattedText, false);
                }

                @Override
                public void onSilencePause() {
                    if (testPushToTalkActive || testPttAwaitingFlush) return;
                    flushInlineTestPending("silence");
                }

                @Override
                public void onLanguageDetected(String languageTag) {
                }

                @Override
                public void onError(String message, boolean suggestPopupFallback) {
                    testPushToTalkActive = false;
                    testPttAwaitingFlush = false;
                    flushInlineTestPending("error");
                    if (demoPreview != null) {
                        demoPreview.setText("Error: " + message);
                    }
                    Toast.makeText(SettingsCategoryActivity.this, message, Toast.LENGTH_LONG).show();
                }

                @Override
                public void onPermissionMissing() {
                    testPushToTalkActive = false;
                    testPttAwaitingFlush = false;
                    Toast.makeText(SettingsCategoryActivity.this,
                            "Grant Microphone permission from VaaniKey home screen.", Toast.LENGTH_LONG).show();
                }
            });
        }
        VoiceLocaleResolver.ResolvedVoiceConfig resolved = VoiceLocaleResolver.resolve(
                prefs.getActiveLanguage(),
                prefs.getEnabledLanguages(),
                prefs.getScriptMode(),
                prefs.isMultilingualTyping(),
                prefs.isAutoLangSwitch(),
                prefs.getVoiceLanguageMode());
        testVoiceController.setPushToTalkMode(pttMode);
        testVoiceController.configure(
                resolved.primaryLocale,
                true,
                prefs.isPreferOffline(),
                prefs.isAutoPunctuation(),
                resolved.allowAutoSwitch,
                prefs.getSpeechEngineComponent(),
                prefs.getPauseToleranceMs(),
                resolved.allowedLocales);
        testVoiceController.start();
    }

    private void handleInlineTestChunk(String rawChunk, boolean force) {
        if (rawChunk == null || rawChunk.trim().isEmpty()) return;
        String textToProcess = rawChunk;
        boolean holdAll = !force && (testPushToTalkActive || testPttAwaitingFlush);
        if (holdAll) {
            String merged = testDictationBuffer.appendPendingChunk(rawChunk);
            if (testVoiceController != null) testVoiceController.setFastRestartForHold(true);
            if (demoPreview != null) {
                demoPreview.setText((testPttAwaitingFlush ? "⏳ Finishing:\n" : "🎙 Hold (buffering):\n") + merged);
            }
            return;
        }
        if (!force && prefs.isWaitForCompleteSentence()) {
            String merged = testDictationBuffer.appendPendingChunk(rawChunk);
            if (DictationSessionBuffer.shouldHoldChunk(merged)) {
                if (testVoiceController != null) testVoiceController.setFastRestartForHold(true);
                if (demoPreview != null) {
                    demoPreview.setText("⏳ Holding incomplete sentence:\n" + merged + " …");
                }
                return;
            }
            textToProcess = testDictationBuffer.consumePending();
        } else if (testDictationBuffer.hasPending()) {
            textToProcess = testDictationBuffer.appendPendingChunk(rawChunk);
            testDictationBuffer.consumePending();
        }
        VoiceCommandProcessor.Result res = VoiceCommandProcessor.processUtterance(
                textToProcess,
                prefs.getActiveLanguage(),
                prefs.getScriptMode(),
                false,
                prefs.isSmartPunctuation(),
                prefs.isUsePurnaViram(),
                prefs.isAutoPunctuation(),
                prefs.isCleanFillers(),
                prefs.getCustomDictionary());
        String out = (res.text != null && !res.text.isEmpty()) ? res.text : textToProcess;
        String deduped = testDictationBuffer.deduplicateAndRecord(out);
        if (!deduped.isEmpty() && testPad != null) {
            String existing = testPad.getText().toString();
            String sep = existing.isEmpty() || existing.endsWith(" ") || existing.endsWith("\n") ? "" : " ";
            testPad.append(sep + deduped);
        }
        VaaniLogger.text("TEST_INLINE_PIPE", "raw=" + VaaniLogger.describeText(textToProcess, false)
                + " out=" + VaaniLogger.describeText(deduped, false));
        if (demoPreview != null) {
            demoPreview.setText("Spoken (raw):\n" + textToProcess + "\n\nProcessed output:\n" + deduped);
        }
    }

    private void flushInlineTestPending(String reason) {
        if (!testDictationBuffer.hasPending()) return;
        String pending = testDictationBuffer.consumePending();
        if (pending != null && !pending.trim().isEmpty()) {
            VaaniLogger.voice("TEST_HOLD_FLUSH", "reason=" + reason + " " + VaaniLogger.describeText(pending, false));
            handleInlineTestChunk(pending, true);
        }
    }

    private void launchVoiceTest() {
        Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        VoiceLocaleResolver.ResolvedVoiceConfig resolved = VoiceLocaleResolver.resolve(
                prefs.getActiveLanguage(),
                prefs.getEnabledLanguages(),
                prefs.getScriptMode(),
                prefs.isMultilingualTyping(),
                prefs.isAutoLangSwitch(),
                prefs.getVoiceLanguageMode());
        LanguageProfile lp = LanguageProfile.getById(resolved.scriptLanguageId);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, resolved.primaryLocale);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, resolved.primaryLocale);
        intent.putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak now (" + lp.englishName + " / Mixed)…");
        intent.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5);
        long silenceMs = prefs.getPauseToleranceMs();
        intent.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 4000L);
        intent.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, silenceMs);
        intent.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS,
                Math.max(1500L, silenceMs - 1000L));
        try {
            startActivityForResult(intent, REQ_VOICE_TEST);
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, "No speech recognition app found. Enable Google App or install FUTO Voice Input.", Toast.LENGTH_LONG).show();
        }
    }

    private void runManualUpdateCheck() {
        if (checkUpdateBtn != null) {
            checkUpdateBtn.setEnabled(false);
            checkUpdateBtn.setText("Checking…");
        }
        if (updateStatusText != null) {
            updateStatusText.setText("Checking GitHub Releases for new version…");
            updateStatusText.setTextColor(SettingsUi.tokens(this).textPrimary);
        }
        AppUpdater.checkForUpdate(this, new AppUpdater.CheckCallback() {
            @Override
            public void onUpdateAvailable(AppUpdater.UpdateInfo info) {
                prefs.setLastUpdateCheckMs(System.currentTimeMillis());
                if (checkUpdateBtn != null) {
                    checkUpdateBtn.setEnabled(true);
                    checkUpdateBtn.setText("Check for Updates Now");
                }
                if (updateStatusText != null) {
                    updateStatusText.setText("Update available: " + info.tagName
                            + " (" + VersionUtils.formatBytes(info.apkSizeBytes) + ")");
                    updateStatusText.setTextColor(SettingsUi.OK_GREEN);
                }
                showUpdateAvailableDialog(SettingsCategoryActivity.this, info);
            }

            @Override
            public void onUpToDate(String currentVersion) {
                prefs.setLastUpdateCheckMs(System.currentTimeMillis());
                if (checkUpdateBtn != null) {
                    checkUpdateBtn.setEnabled(true);
                    checkUpdateBtn.setText("Check for Updates Now");
                }
                if (updateStatusText != null) {
                    updateStatusText.setText("Up to date ✓  (v" + currentVersion + ")");
                    updateStatusText.setTextColor(SettingsUi.OK_GREEN);
                }
                Toast.makeText(SettingsCategoryActivity.this,
                        "You are on the latest version (v" + currentVersion + ").",
                        Toast.LENGTH_SHORT).show();
            }

            @Override
            public void onError(String message) {
                if (checkUpdateBtn != null) {
                    checkUpdateBtn.setEnabled(true);
                    checkUpdateBtn.setText("Check for Updates Now");
                }
                if (updateStatusText != null) {
                    updateStatusText.setText(message);
                    updateStatusText.setTextColor(SettingsUi.WARN_AMBER);
                }
                Toast.makeText(SettingsCategoryActivity.this, message, Toast.LENGTH_LONG).show();
            }
        });
    }

    static void showUpdateAvailableDialog(Activity activity, AppUpdater.UpdateInfo info) {
        if (activity.isFinishing()) return;
        String sizeStr = info.apkSizeBytes > 0 ? VersionUtils.formatBytes(info.apkSizeBytes) : "Unknown size";
        String body = (info.notes != null && !info.notes.trim().isEmpty())
                ? info.notes.trim()
                : "New improvements and bug fixes.";
        if (body.length() > 700) {
            body = body.substring(0, 700) + "…";
        }
        String message = "New version: " + info.tagName + " (" + sizeStr + ")\n\n" + body;

        new AlertDialog.Builder(activity)
                .setTitle("VaaniKey Update Available")
                .setMessage(message)
                .setPositiveButton("Download & Install", (d, w) -> startApkDownload(activity, info))
                .setNeutralButton("Open Page", (d, w) ->
                        activity.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(info.releaseUrl))))
                .setNegativeButton("Later", null)
                .show();
    }

    static void startApkDownload(Activity activity, AppUpdater.UpdateInfo info) {
        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(SettingsUi.dp(activity, 20), SettingsUi.dp(activity, 14),
                SettingsUi.dp(activity, 20), SettingsUi.dp(activity, 10));

        TextView msg = new TextView(activity);
        msg.setText("Downloading " + info.tagName + "…");
        msg.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        box.addView(msg);

        ProgressBar bar = new ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(100);
        bar.setProgress(0);
        bar.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        box.addView(bar, SettingsUi.matchWrapMargin(0, SettingsUi.dp(activity, 12), 0, SettingsUi.dp(activity, 4)));

        AlertDialog dialog = new AlertDialog.Builder(activity)
                .setTitle("Downloading Update")
                .setView(box)
                .setCancelable(false)
                .create();
        dialog.show();

        AppUpdater.downloadApk(activity, info, new AppUpdater.DownloadCallback() {
            @Override
            public void onProgress(int percent, long downloadedBytes, long totalBytes) {
                if (percent >= 0) {
                    bar.setProgress(percent);
                    msg.setText("Downloading " + info.tagName + " (" + percent + "%) • "
                            + VersionUtils.formatBytes(downloadedBytes));
                } else {
                    msg.setText("Downloading " + info.tagName + " • "
                            + VersionUtils.formatBytes(downloadedBytes));
                }
            }

            @Override
            public void onCompleted(File apkFile) {
                if (dialog.isShowing()) dialog.dismiss();
                if (!AppUpdater.canInstallPackages(activity)) {
                    pendingDownloadedApk = apkFile;
                    new AlertDialog.Builder(activity)
                            .setTitle("Allow App Updates")
                            .setMessage("To install the downloaded update (" + info.tagName
                                    + "), please allow VaaniKey to install unknown apps, then return here.")
                            .setPositiveButton("Open Settings", (d, w) ->
                                    AppUpdater.openUnknownSourcesSettings(activity))
                            .setNegativeButton("Cancel", null)
                            .show();
                    return;
                }
                verifyAndLaunchInstaller(activity, apkFile, info.releaseUrl);
            }

            @Override
            public void onError(String message) {
                if (dialog.isShowing()) dialog.dismiss();
                Toast.makeText(activity, message, Toast.LENGTH_LONG).show();
            }
        });
    }

    static void verifyAndLaunchInstaller(Activity activity, File apkFile, String releaseUrl) {
        if (activity.isFinishing()) return;
        AppUpdater.InstallCheckResult check = AppUpdater.verifyApkBeforeInstall(activity, apkFile);
        if (check.status == AppUpdater.InstallCheckStatus.SIGNATURE_MISMATCH) {
            new AlertDialog.Builder(activity)
                    .setTitle("Signing Key Mismatch")
                    .setMessage(check.message)
                    .setPositiveButton("Open App Info", (d, w) ->
                            AppUpdater.openAppInfoSettings(activity))
                    .setNeutralButton("Open Release", (d, w) ->
                            activity.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(
                                    releaseUrl != null && !releaseUrl.isEmpty() ? releaseUrl : AppUpdater.RELEASES_PAGE_URL))))
                    .setNegativeButton("Close", null)
                    .show();
            return;
        }
        if (check.status != AppUpdater.InstallCheckStatus.OK) {
            new AlertDialog.Builder(activity)
                    .setTitle("Cannot Install Update")
                    .setMessage(check.message)
                    .setPositiveButton("OK", null)
                    .show();
            return;
        }
        try {
            AppUpdater.launchInstaller(activity, apkFile);
        } catch (RuntimeException e) {
            Toast.makeText(activity, "Could not launch installer: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private void showGeminiKeyDialog(TextView keyStatus) {
        EditText input = new EditText(this);
        input.setHint("AIza...");
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        input.setSingleLine(true);
        String existing = prefs.getGeminiApiKey();
        if (!existing.isEmpty()) {
            input.setText(existing);
            input.setSelection(existing.length());
        }
        int pad = SettingsUi.dp(this, 20);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(pad, SettingsUi.dp(this, 10), pad, 0);
        box.addView(input);

        new AlertDialog.Builder(this)
                .setTitle("Gemini API Key")
                .setMessage("Paste your Google AI Studio Gemini API key. It is stored only on this device.")
                .setView(box)
                .setPositiveButton("Save", (d, w) -> {
                    String val = input.getText() != null ? input.getText().toString().trim() : "";
                    prefs.setGeminiApiKey(val);
                    if (val.isEmpty()) {
                        keyStatus.setText("Gemini API key: Not set (free built-in voice is active)");
                    } else {
                        String tail = val.substring(Math.max(0, val.length() - 4));
                        keyStatus.setText("Gemini API key: Saved on device (••••" + tail + ")");
                    }
                    Toast.makeText(this, val.isEmpty() ? "Gemini API key cleared" : "Gemini API key saved", Toast.LENGTH_SHORT).show();
                })
                .setNeutralButton("Clear", (d, w) -> {
                    prefs.setGeminiApiKey("");
                    keyStatus.setText("Gemini API key: Not set (free built-in voice is active)");
                    Toast.makeText(this, "Gemini API key cleared", Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void showOfflineModelsDialog(TextView modelStatus) {
        List<OfflineModelManager.ModelSpec> catalog = OfflineModelManager.getCatalog();
        String[] labels = new String[catalog.size()];
        int checked = 0;
        String current = prefs.getOfflineModelId();
        for (int i = 0; i < catalog.size(); i++) {
            OfflineModelManager.ModelSpec spec = catalog.get(i);
            boolean installed = OfflineModelManager.isModelInstalled(this, spec.id);
            labels[i] = spec.displayName + (installed ? "  [Installed ✓]" : "");
            if (spec.id.equals(current)) {
                checked = i;
            }
        }
        final int[] selectedIdx = {checked};
        new AlertDialog.Builder(this)
                .setTitle("Offline Open-Source Voice Models")
                .setSingleChoiceItems(labels, checked, (d, which) -> selectedIdx[0] = which)
                .setPositiveButton("Download / Use", (d, w) -> {
                    OfflineModelManager.ModelSpec chosen = catalog.get(selectedIdx[0]);
                    prefs.setOfflineModelId(chosen.id);
                    prefs.setUseOfflineModel(true);
                    if (OfflineModelManager.isModelInstalled(this, chosen.id)) {
                        modelStatus.setText("Installed: " + chosen.displayName);
                        Toast.makeText(this, "Selected " + chosen.displayName, Toast.LENGTH_SHORT).show();
                        return;
                    }
                    android.widget.ProgressBar bar = new android.widget.ProgressBar(
                            this, null, android.R.attr.progressBarStyleHorizontal);
                    bar.setMax(100);
                    bar.setProgress(0);
                    TextView msg = new TextView(this);
                    msg.setText("Starting download…");
                    msg.setPadding(0, 0, 0, SettingsUi.dp(this, 8));
                    LinearLayout box = new LinearLayout(this);
                    box.setOrientation(LinearLayout.VERTICAL);
                    int p = SettingsUi.dp(this, 20);
                    box.setPadding(p, SettingsUi.dp(this, 12), p, SettingsUi.dp(this, 8));
                    box.addView(msg);
                    box.addView(bar);

                    AlertDialog progDlg = new AlertDialog.Builder(this)
                            .setTitle("Downloading " + chosen.id)
                            .setView(box)
                            .setCancelable(false)
                            .setNegativeButton("Cancel", (dd, ww) -> OfflineModelManager.cancelDownload())
                            .create();
                    progDlg.show();

                    OfflineModelManager.downloadModelAsync(this, chosen.id, new OfflineModelManager.ProgressListener() {
                        @Override
                        public void onProgress(String stage, int percent) {
                            runOnUiThread(() -> {
                                msg.setText(stage + " (" + percent + "%)");
                                bar.setProgress(percent);
                            });
                        }

                        @Override
                        public void onComplete(String modelId) {
                            runOnUiThread(() -> {
                                if (progDlg.isShowing()) progDlg.dismiss();
                                modelStatus.setText("Installed: " + chosen.displayName);
                                Toast.makeText(SettingsCategoryActivity.this,
                                        "Offline model ready! No API limit.", Toast.LENGTH_LONG).show();
                            });
                        }

                        @Override
                        public void onError(String message) {
                            runOnUiThread(() -> {
                                if (progDlg.isShowing()) progDlg.dismiss();
                                Toast.makeText(SettingsCategoryActivity.this, message, Toast.LENGTH_LONG).show();
                            });
                        }
                    });
                })
                .setNeutralButton("Delete Selected", (d, w) -> {
                    OfflineModelManager.ModelSpec chosen = catalog.get(selectedIdx[0]);
                    OfflineModelManager.deleteModel(this, chosen.id);
                    String active = OfflineModelManager.resolveActiveModelId(this, prefs.getOfflineModelId());
                    modelStatus.setText(active != null
                            ? ("Installed: " + OfflineModelManager.findSpec(active).displayName)
                            : "No offline model downloaded yet (tap below to download)");
                    Toast.makeText(this, "Deleted " + chosen.id, Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("Close", null)
                .show();
    }
}
