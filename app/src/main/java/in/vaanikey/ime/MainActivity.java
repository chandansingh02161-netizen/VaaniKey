package in.vaanikey.ime;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ComponentName;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * Companion Setup, Live Test Pad, Language Manager, and TalkBack Accessibility Settings app.
 */
public class MainActivity extends Activity {

    private static final int REQ_RECORD_AUDIO = 1001;
    private static final int REQ_VOICE_TEST = 1002;
    private static final long AUTO_CHECK_INTERVAL_MS = 12L * 60L * 60L * 1000L; // 12 hours

    private VaaniPrefs prefs;
    private TextView micStatusBadge;
    private TextView enableStatusBadge;
    private TextView selectStatusBadge;
    private Button micActionBtn;
    private EditText testPad;
    private TextView demoPreview;
    private TextView updateStatusText;
    private Button checkUpdateBtn;
    private File pendingDownloadedApk;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = new VaaniPrefs(this);
        VaaniLogger.init(this);
        buildUi();
        maybeAutoCheckUpdates();
    }

    @Override
    protected void onResume() {
        super.onResume();
        VaaniLogger.syncPrefs(prefs);
        refreshSetupStatus();
        if (pendingDownloadedApk != null && pendingDownloadedApk.exists()
                && AppUpdater.canInstallPackages(this)) {
            File apk = pendingDownloadedApk;
            pendingDownloadedApk = null;
            verifyAndLaunchInstaller(apk, AppUpdater.RELEASES_PAGE_URL);
        }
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
            VaaniLogger.popup("TEST_RESULT", "resultCode=" + resultCode
                    + " candidates=" + VaaniLogger.describeCandidates(results, scores, false));

            if (resultCode == RESULT_OK && results != null && !results.isEmpty() && results.get(0) != null) {
                String raw = results.get(0);
                VoiceCommandProcessor.Result res = VoiceCommandProcessor.processUtterance(
                        raw,
                        prefs.getActiveLanguage(),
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
                testPad.setText(out);
                demoPreview.setText("Voice Test Raw:\n" + raw + "\n\nProcessed Output:\n" + out);
                Toast.makeText(this, "Voice typing works!", Toast.LENGTH_SHORT).show();
            }
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_RECORD_AUDIO) {
            refreshSetupStatus();
            boolean granted = grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED;
            Toast.makeText(this,
                    granted ? "Microphone permission granted!" : "Microphone permission is needed for voice typing.",
                    Toast.LENGTH_SHORT).show();
        }
    }

    private void buildUi() {
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(Color.parseColor("#F4F7F8"));

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(16), dp(16), dp(16), dp(28));

        // Hero header card
        LinearLayout hero = createCard(Color.parseColor("#0F5C6E"), Color.parseColor("#093E4A"));
        TextView title = new TextView(this);
        title.setText("VaaniKey (वाणी की)");
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setTextColor(Color.WHITE);
        setHeading(title);
        hero.addView(title);

        TextView subtitle = new TextView(this);
        subtitle.setText("TalkBack-accessible multilingual voice keyboard • 11 languages separately + smart Hindi/English mixed script typing.");
        subtitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        subtitle.setTextColor(Color.parseColor("#E0F2F7"));
        subtitle.setPadding(0, dp(4), 0, 0);
        hero.addView(subtitle);
        content.addView(hero, cardLp());

        // 1. Setup Steps Card
        LinearLayout setupCard = createCard(Color.WHITE, Color.parseColor("#D0DCE2"));
        setupCard.addView(sectionHeading("1. Setup VaaniKey (3 Quick Steps)"));

        // Step 1: Mic permission
        micStatusBadge = statusText("");
        setupCard.addView(micStatusBadge);
        micActionBtn = primaryButton("Grant Microphone Permission", v ->
                requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQ_RECORD_AUDIO));
        setupCard.addView(micActionBtn, matchWrapMargin(0, dp(4), 0, dp(10)));

        // Step 2: Enable IME
        enableStatusBadge = statusText("");
        setupCard.addView(enableStatusBadge);
        Button enableBtn = primaryButton("Open Keyboard Settings (Enable VaaniKey)", v -> {
            startActivity(new Intent(Settings.ACTION_INPUT_METHOD_SETTINGS));
        });
        setupCard.addView(enableBtn, matchWrapMargin(0, dp(4), 0, dp(10)));

        // Step 3: Select Active IME
        selectStatusBadge = statusText("");
        setupCard.addView(selectStatusBadge);
        Button selectBtn = primaryButton("Choose VaaniKey as Active Keyboard", v -> {
            InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            if (imm != null) {
                imm.showInputMethodPicker();
            }
        });
        setupCard.addView(selectBtn, matchWrapMargin(0, dp(4), 0, dp(4)));
        content.addView(setupCard, cardLp());

        // 2. Live Test Pad Card
        LinearLayout testCard = createCard(Color.WHITE, Color.parseColor("#D0DCE2"));
        testCard.addView(sectionHeading("2. Try Typing & Voice Typing Here"));
        testPad = new EditText(this);
        testPad.setHint("Tap here to test VaaniKey keyboard & voice typing…");
        testPad.setMinLines(3);
        testPad.setGravity(Gravity.TOP | Gravity.START);
        testPad.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        testPad.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        testPad.setPadding(dp(12), dp(12), dp(12), dp(12));
        testPad.setBackground(roundedBox(Color.parseColor("#F8FAFB"), Color.parseColor("#9DB4BF"), 10, 1));
        testCard.addView(testPad, matchWrapMargin(0, dp(6), 0, dp(8)));

        LinearLayout testBtns = new LinearLayout(this);
        testBtns.setOrientation(LinearLayout.HORIZONTAL);
        Button copyBtn = secondaryButton("Copy", v -> {
            ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            if (cm != null) {
                cm.setPrimaryClip(ClipData.newPlainText("VaaniKey text", testPad.getText().toString()));
                Toast.makeText(this, "Copied!", Toast.LENGTH_SHORT).show();
            }
        });
        Button clearBtn = secondaryButton("Clear", v -> testPad.setText(""));
        testBtns.addView(copyBtn, weightLp(1f, 0, dp(4)));
        testBtns.addView(clearBtn, weightLp(1f, dp(4), 0));
        testCard.addView(testBtns, matchWrap());

        Button demoBtn = secondaryButton("Test Script Separation Demo", v -> runSeparationDemo());
        testCard.addView(demoBtn, matchWrapMargin(0, dp(8), 0, dp(4)));

        demoPreview = new TextView(this);
        demoPreview.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        demoPreview.setTextColor(Color.parseColor("#334E58"));
        demoPreview.setPadding(dp(4), dp(4), dp(4), 0);
        testCard.addView(demoPreview);
        content.addView(testCard, cardLp());

        // 3. Script Separation Mode Card
        LinearLayout modeCard = createCard(Color.WHITE, Color.parseColor("#D0DCE2"));
        modeCard.addView(sectionHeading("3. Script & Voice Mode (हर भाषा अलग लिपि में)"));
        RadioGroup modeGroup = new RadioGroup(this);
        RadioButton rbMixed = makeRadio("Mixed Script (Recommended): Hindi/Indic + English separately (जैसे: मुझे Android phone चाहिए)", "MIXED");
        RadioButton rbNative = makeRadio("Pure Native Script: Strictly selected language's own script", "PURE_NATIVE");
        RadioButton rbEn = makeRadio("Pure English: Strictly English Latin script", "PURE_ENGLISH");
        modeGroup.addView(rbMixed);
        modeGroup.addView(rbNative);
        modeGroup.addView(rbEn);
        ScriptSeparatorEngine.ScriptMode activeMode = prefs.getScriptMode();
        if (activeMode == ScriptSeparatorEngine.ScriptMode.PURE_NATIVE) rbNative.setChecked(true);
        else if (activeMode == ScriptSeparatorEngine.ScriptMode.PURE_ENGLISH) rbEn.setChecked(true);
        else rbMixed.setChecked(true);

        modeGroup.setOnCheckedChangeListener((group, checkedId) -> {
            RadioButton chosen = group.findViewById(checkedId);
            if (chosen != null && chosen.getTag() != null) {
                prefs.setScriptMode(ScriptSeparatorEngine.ScriptMode.fromString(chosen.getTag().toString()));
            }
        });
        modeCard.addView(modeGroup);
        content.addView(modeCard, cardLp());

        // 4. Voice Typing Settings Card
        LinearLayout voiceCard = createCard(Color.WHITE, Color.parseColor("#D0DCE2"));
        voiceCard.addView(sectionHeading("4. Advanced Free Voice Typing"));
        voiceCard.addView(makeSwitch("Auto-punctuation & capitalization",
                "Uses Android 13+ formatting + on-device rules (?, ,, ।, .) with zero API cost",
                prefs.isAutoPunctuation(), prefs::setAutoPunctuation));
        voiceCard.addView(makeSwitch("Clean fillers & accidental repeats",
                "Removes 'umm'/'अम्म' and stutters while keeping 'धीरे धीरे', 'बार बार'",
                prefs.isCleanFillers(), prefs::setCleanFillers));
        voiceCard.addView(makeSwitch("Auto language switch (hi-IN ↔ en-IN)",
                "Optional: enable only if both Hindi & English offline voice packs are downloaded",
                prefs.isAutoLangSwitch(), prefs::setAutoLangSwitch));
        voiceCard.addView(makeSwitch("Continuous hands-free listening",
                "Auto-restarts mic after pauses until you tap Stop",
                prefs.isContinuousVoice(), prefs::setContinuousVoice));
        voiceCard.addView(makeSwitch("Live dictation text inside app",
                "Shows words live inside the text box while speaking so long sentences don't vanish",
                prefs.isLiveComposingInApp(), prefs::setLiveComposingInApp));
        voiceCard.addView(subLabel("Pause Tolerance (For Long Dictation)"));
        RadioGroup pauseGroup = new RadioGroup(this);
        pauseGroup.setOrientation(LinearLayout.HORIZONTAL);
        int[] pauseVals = {2200, 3500, 5500};
        String[] pauseLabels = {"Short (2.2s)", "Normal (3.5s)", "Long (5.5s)"};
        int curPause = prefs.getPauseToleranceMs();
        boolean pauseMatched = false;
        for (int i = 0; i < pauseVals.length; i++) {
            RadioButton rb = makeRadio(pauseLabels[i], String.valueOf(pauseVals[i]));
            if (curPause == pauseVals[i]) {
                rb.setChecked(true);
                pauseMatched = true;
            }
            pauseGroup.addView(rb);
        }
        if (!pauseMatched) ((RadioButton) pauseGroup.getChildAt(1)).setChecked(true);
        pauseGroup.setOnCheckedChangeListener((g, id) -> {
            RadioButton b = g.findViewById(id);
            if (b != null) prefs.setPauseToleranceMs(Integer.parseInt(b.getTag().toString()));
        });
        voiceCard.addView(pauseGroup);
        voiceCard.addView(makeSwitch("Smart spoken punctuation",
                "Say 'comma'/'कॉमा', 'full stop'/'पूर्ण विराम', 'question mark', 'new line'",
                prefs.isSmartPunctuation(), prefs::setSmartPunctuation));
        voiceCard.addView(makeSwitch("Voice editing & language commands",
                "Say 'delete last word', 'undo', 'clear all', 'switch to english'",
                prefs.isVoiceCommandsEnabled(), prefs::setVoiceCommandsEnabled));
        voiceCard.addView(makeSwitch("Prefer offline speech recognition",
                "Uses downloaded on-device voice packs when available",
                prefs.isPreferOffline(), prefs::setPreferOffline));
        voiceCard.addView(makeSwitch("Use Purna Viram (।) for Hindi/Indic",
                "Turn off to use standard period (.) instead",
                prefs.isUsePurnaViram(), prefs::setUsePurnaViram));

        // Speech Recognition Engine Selector (supports Google, Samsung, FUTO Voice Input / Whisper)
        voiceCard.addView(subLabel("Speech Recognition Engine (100% Free)"));
        RadioGroup engineGroup = new RadioGroup(this);
        String savedEngine = prefs.getSpeechEngineComponent();
        List<VoiceTypingController.EngineInfo> engines = VoiceTypingController.listAvailableEngines(this);
        boolean matchedSaved = false;
        for (VoiceTypingController.EngineInfo info : engines) {
            RadioButton rb = makeRadio(info.label, info.componentFlat);
            if (info.componentFlat.equals(savedEngine)) {
                rb.setChecked(true);
                matchedSaved = true;
            }
            engineGroup.addView(rb);
        }
        if (!matchedSaved && engineGroup.getChildCount() > 0) {
            ((RadioButton) engineGroup.getChildAt(0)).setChecked(true);
        }
        engineGroup.setOnCheckedChangeListener((g, id) -> {
            RadioButton b = g.findViewById(id);
            if (b != null && b.getTag() != null) {
                prefs.setSpeechEngineComponent(b.getTag().toString());
            }
        });
        voiceCard.addView(engineGroup);

        boolean recAvail = SpeechRecognizer.isRecognitionAvailable(this);
        boolean onDeviceAvail = VoiceTypingController.isOnDeviceAvailable(this);
        TextView diagText = new TextView(this);
        diagText.setText("Voice Diagnostics: System Recognizer = " + (recAvail ? "Available ✓" : "Missing ✗")
                + "  •  On-Device = " + (onDeviceAvail ? "Yes ✓" : "No")
                + "  •  Installed Engines = " + Math.max(0, engines.size() - 1));
        diagText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        diagText.setTextColor(Color.parseColor("#334E58"));
        diagText.setPadding(dp(2), dp(8), dp(2), dp(6));
        voiceCard.addView(diagText);

        Button testVoiceBtn = secondaryButton("Test Voice Input Now (Popup Mic)", v -> {
            Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
            intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
            LanguageProfile lp = LanguageProfile.getById(prefs.getActiveLanguage());
            intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, lp.voiceLocale);
            intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, lp.voiceLocale);
            intent.putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak now (" + lp.nativeName + ")…");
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
        });
        voiceCard.addView(testVoiceBtn, matchWrapMargin(0, dp(2), 0, dp(6)));

        TextView engineTip = new TextView(this);
        engineTip.setText("Tip: System Default (Google Speech Services) gives the best free Hinglish accuracy. If your phone blocks background mic capture, VaaniKey's Popup Mic fallback works on every Android phone.");
        engineTip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        engineTip.setTextColor(Color.parseColor("#546E7A"));
        engineTip.setPadding(dp(2), dp(2), dp(2), 0);
        voiceCard.addView(engineTip);
        content.addView(voiceCard, cardLp());

        // 5. TalkBack & Accessibility Card
        LinearLayout a11yCard = createCard(Color.WHITE, Color.parseColor("#D0DCE2"));
        a11yCard.addView(sectionHeading("5. TalkBack & Accessibility"));
        a11yCard.addView(makeSwitch("Silence TalkBack while mic is listening",
                "Prevents TalkBack speech from being captured by the microphone (Recommended)",
                prefs.isSilenceTalkBackDuringMic(), prefs::setSilenceTalkBackDuringMic));
        a11yCard.addView(makeSwitch("Single-tap / Lift-to-type mode",
                "Types key immediately when you lift your finger under TalkBack",
                prefs.isLiftToType(), prefs::setLiftToType));
        a11yCard.addView(makeSwitch("Hindi TalkBack announcements",
                "Speaks matra names & key feedback in Hindi (off = English)",
                prefs.isHindiAnnouncements(), prefs::setHindiAnnouncements));
        a11yCard.addView(makeSwitch("Vibration (Haptic) feedback",
                "Short vibration on key press and voice start/stop",
                prefs.isHapticEnabled(), prefs::setHapticEnabled));
        a11yCard.addView(makeSwitch("Audio cue tones for mic",
                "Subtle beep when voice listening starts or stops",
                prefs.isSoundCuesEnabled(), prefs::setSoundCuesEnabled));
        a11yCard.addView(makeSwitch("Show top number row (1-0)",
                "Always display digits above letters",
                prefs.isShowNumberRow(), prefs::setShowNumberRow));

        a11yCard.addView(subLabel("Key Height (Touch Target Size)"));
        RadioGroup heightGroup = new RadioGroup(this);
        heightGroup.setOrientation(LinearLayout.HORIZONTAL);
        int[] heights = {46, 52, 60, 68};
        String[] heightLabels = {"Compact", "Normal", "Large", "XL"};
        for (int i = 0; i < heights.length; i++) {
            RadioButton rb = makeRadio(heightLabels[i], String.valueOf(heights[i]));
            rb.setChecked(prefs.getKeyHeightDp() == heights[i]);
            heightGroup.addView(rb);
        }
        heightGroup.setOnCheckedChangeListener((g, id) -> {
            RadioButton b = g.findViewById(id);
            if (b != null) prefs.setKeyHeightDp(Integer.parseInt(b.getTag().toString()));
        });
        a11yCard.addView(heightGroup);

        a11yCard.addView(subLabel("Keyboard Theme"));
        RadioGroup themeGroup = new RadioGroup(this);
        RadioButton tLight = makeRadio("Light (High clarity)", "LIGHT");
        RadioButton tDark = makeRadio("Dark (OLED friendly)", "DARK");
        RadioButton tHc = makeRadio("High-Contrast Yellow on Black (Low vision)", "HIGH_CONTRAST");
        themeGroup.addView(tLight);
        themeGroup.addView(tDark);
        themeGroup.addView(tHc);
        String theme = prefs.getThemeName();
        if ("DARK".equalsIgnoreCase(theme)) tDark.setChecked(true);
        else if ("HIGH_CONTRAST".equalsIgnoreCase(theme)) tHc.setChecked(true);
        else tLight.setChecked(true);
        themeGroup.setOnCheckedChangeListener((g, id) -> {
            RadioButton b = g.findViewById(id);
            if (b != null) prefs.setThemeName(b.getTag().toString());
        });
        a11yCard.addView(themeGroup);
        content.addView(a11yCard, cardLp());

        // 6. Enabled Languages Card
        LinearLayout langCard = createCard(Color.WHITE, Color.parseColor("#D0DCE2"));
        langCard.addView(sectionHeading("6. Languages in Quick Bar (11 Supported)"));
        TextView langHint = new TextView(this);
        langHint.setText("Select which languages appear in VaaniKey's top language switcher. Each language has its own separate layout & voice locale.");
        langHint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        langHint.setTextColor(Color.parseColor("#4A606A"));
        langHint.setPadding(0, dp(2), 0, dp(6));
        langCard.addView(langHint);

        List<String> enabled = new ArrayList<>(prefs.getEnabledLanguages());
        for (LanguageProfile lp : LanguageProfile.getAll()) {
            CheckBox cb = new CheckBox(this);
            cb.setText(lp.getDisplayLabel() + "  [" + lp.voiceLocale + "]");
            cb.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
            cb.setMinHeight(dp(48));
            cb.setChecked(enabled.contains(lp.id));
            cb.setOnCheckedChangeListener((btn, isChecked) -> {
                List<String> current = new ArrayList<>(prefs.getEnabledLanguages());
                if (isChecked) {
                    if (!current.contains(lp.id)) current.add(lp.id);
                } else {
                    if (current.size() <= 1) {
                        btn.setChecked(true);
                        Toast.makeText(this, "Keep at least one language enabled.", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    current.remove(lp.id);
                }
                prefs.setEnabledLanguages(current);
            });
            langCard.addView(cb);
        }
        content.addView(langCard, cardLp());

        // 7. Tools & Reference Card
        LinearLayout toolsCard = createCard(Color.WHITE, Color.parseColor("#D0DCE2"));
        toolsCard.addView(sectionHeading("7. Dictionary, Commands & Diagnostic Logs"));
        Button dictBtn = secondaryButton(
                "Custom Script Dictionary (" + ScriptSeparatorEngine.getBuiltInDictionarySize() + "+ built-in)",
                v -> startActivity(new Intent(this, DictionaryActivity.class)));
        toolsCard.addView(dictBtn, matchWrapMargin(0, dp(4), 0, dp(8)));

        Button cmdBtn = secondaryButton(
                "View Voice Commands Guide (Hindi & English)",
                v -> startActivity(new Intent(this, CommandsGuideActivity.class)));
        toolsCard.addView(cmdBtn, matchWrapMargin(0, 0, 0, dp(8)));

        toolsCard.addView(makeSwitch("Enable diagnostic logging (लॉग चालू रखें)",
                "Saves local voice/typing logs on device to investigate accuracy issues (password fields redacted)",
                prefs.isDiagnosticLoggingEnabled(),
                val -> VaaniLogger.setEnabled(this, val)));

        Button logBtn = primaryButton(
                "📋 Open Diagnostic Logs (लॉग देखें)",
                v -> startActivity(new Intent(this, LogActivity.class)));
        toolsCard.addView(logBtn, matchWrapMargin(0, dp(4), 0, dp(4)));
        content.addView(toolsCard, cardLp());

        // 8. In-App Updates Card (powered by GitHub Releases)
        LinearLayout updateCard = createCard(Color.WHITE, Color.parseColor("#D0DCE2"));
        updateCard.addView(sectionHeading("8. App Updates (इन-ऐप अपडेट)"));

        String curVer = AppUpdater.getCurrentVersionName(this);
        updateStatusText = new TextView(this);
        updateStatusText.setText("Installed Version: v" + curVer + "  •  Ready to check updates");
        updateStatusText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        updateStatusText.setTextColor(Color.parseColor("#334E58"));
        updateStatusText.setPadding(0, dp(2), 0, dp(8));
        updateCard.addView(updateStatusText);

        checkUpdateBtn = primaryButton("Check for Updates Now", v -> runUpdateCheck(true));
        updateCard.addView(checkUpdateBtn, matchWrapMargin(0, dp(2), 0, dp(8)));

        updateCard.addView(makeSwitch("Auto-check updates when app opens",
                "Checks GitHub Releases once every 12 hours (zero background battery drain)",
                prefs.isAutoCheckUpdates(), prefs::setAutoCheckUpdates));

        Button releasesBtn = secondaryButton("Open GitHub Releases Page", v -> {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(AppUpdater.RELEASES_PAGE_URL)));
        });
        updateCard.addView(releasesBtn, matchWrapMargin(0, dp(4), 0, dp(2)));
        content.addView(updateCard, cardLp());

        scroll.addView(content);
        setContentView(scroll);
    }

    private void maybeAutoCheckUpdates() {
        if (!prefs.isAutoCheckUpdates()) return;
        long now = System.currentTimeMillis();
        if (now - prefs.getLastUpdateCheckMs() >= AUTO_CHECK_INTERVAL_MS) {
            runUpdateCheck(false);
        }
    }

    private void runUpdateCheck(boolean manual) {
        if (checkUpdateBtn != null) {
            checkUpdateBtn.setEnabled(false);
            checkUpdateBtn.setText("Checking…");
        }
        if (updateStatusText != null) {
            updateStatusText.setText("Checking GitHub Releases for new version…");
            updateStatusText.setTextColor(Color.parseColor("#334E58"));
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
                    updateStatusText.setText("Update Available: " + info.tagName
                            + " (" + VersionUtils.formatBytes(info.apkSizeBytes) + ")!");
                    updateStatusText.setTextColor(Color.parseColor("#15803D"));
                    updateStatusText.announceForAccessibility("VaaniKey update " + info.tagName + " is available.");
                }
                showUpdateAvailableDialog(info);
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
                    updateStatusText.setTextColor(Color.parseColor("#15803D"));
                }
                if (manual) {
                    Toast.makeText(MainActivity.this,
                            "You are on the latest version (v" + currentVersion + ").",
                            Toast.LENGTH_SHORT).show();
                }
            }

            @Override
            public void onError(String message) {
                if (checkUpdateBtn != null) {
                    checkUpdateBtn.setEnabled(true);
                    checkUpdateBtn.setText("Check for Updates Now");
                }
                if (updateStatusText != null) {
                    updateStatusText.setText(message);
                    updateStatusText.setTextColor(Color.parseColor("#B45309"));
                }
                if (manual) {
                    Toast.makeText(MainActivity.this, message, Toast.LENGTH_LONG).show();
                }
            }
        });
    }

    private void showUpdateAvailableDialog(AppUpdater.UpdateInfo info) {
        if (isFinishing()) return;
        String sizeStr = info.apkSizeBytes > 0 ? VersionUtils.formatBytes(info.apkSizeBytes) : "Unknown size";
        String body = (info.notes != null && !info.notes.trim().isEmpty())
                ? info.notes.trim()
                : "New improvements and bug fixes.";
        if (body.length() > 700) {
            body = body.substring(0, 700) + "…";
        }
        String message = "New version: " + info.tagName + " (" + sizeStr + ")\n\n" + body;

        new AlertDialog.Builder(this)
                .setTitle("VaaniKey Update Available")
                .setMessage(message)
                .setPositiveButton("Download & Install", (d, w) -> startApkDownload(info))
                .setNeutralButton("Open Page", (d, w) ->
                        startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(info.releaseUrl))))
                .setNegativeButton("Later", null)
                .show();
    }

    private void startApkDownload(AppUpdater.UpdateInfo info) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(14), dp(20), dp(10));

        TextView msg = new TextView(this);
        msg.setText("Downloading " + info.tagName + "…");
        msg.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        box.addView(msg);

        ProgressBar bar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(100);
        bar.setProgress(0);
        bar.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams lp = matchWrapMargin(0, dp(12), 0, dp(4));
        box.addView(bar, lp);

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("Downloading Update")
                .setView(box)
                .setCancelable(false)
                .create();
        dialog.show();

        AppUpdater.downloadApk(this, info, new AppUpdater.DownloadCallback() {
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
                if (!AppUpdater.canInstallPackages(MainActivity.this)) {
                    pendingDownloadedApk = apkFile;
                    new AlertDialog.Builder(MainActivity.this)
                            .setTitle("Allow App Updates")
                            .setMessage("To install the downloaded update (" + info.tagName
                                    + "), please allow VaaniKey to install unknown apps, then return here.")
                            .setPositiveButton("Open Settings", (d, w) ->
                                    AppUpdater.openUnknownSourcesSettings(MainActivity.this))
                            .setNegativeButton("Cancel", null)
                            .show();
                    return;
                }
                verifyAndLaunchInstaller(apkFile, info.releaseUrl);
            }

            @Override
            public void onError(String message) {
                if (dialog.isShowing()) dialog.dismiss();
                Toast.makeText(MainActivity.this, message, Toast.LENGTH_LONG).show();
            }
        });
    }

    private void verifyAndLaunchInstaller(File apkFile, String releaseUrl) {
        if (isFinishing()) return;
        AppUpdater.InstallCheckResult check = AppUpdater.verifyApkBeforeInstall(this, apkFile);
        if (check.status == AppUpdater.InstallCheckStatus.SIGNATURE_MISMATCH) {
            new AlertDialog.Builder(this)
                    .setTitle("Signing Key Mismatch (एक बार reinstall करें)")
                    .setMessage(check.message)
                    .setPositiveButton("Open App Info", (d, w) ->
                            AppUpdater.openAppInfoSettings(this))
                    .setNeutralButton("Open Release", (d, w) ->
                            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(
                                    releaseUrl != null && !releaseUrl.isEmpty() ? releaseUrl : AppUpdater.RELEASES_PAGE_URL))))
                    .setNegativeButton("Close", null)
                    .show();
            return;
        }
        if (check.status != AppUpdater.InstallCheckStatus.OK) {
            new AlertDialog.Builder(this)
                    .setTitle("Cannot Install Update")
                    .setMessage(check.message)
                    .setPositiveButton("OK", null)
                    .show();
            return;
        }
        try {
            AppUpdater.launchInstaller(this, apkFile);
        } catch (RuntimeException e) {
            Toast.makeText(this, "Could not launch installer: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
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
        demoPreview.setText("Spoken (raw):\n" + raw + "\n\nTyped (Auto-Punctuation + Mixed Script):\n" + res.text);
        testPad.setText(res.text);
    }

    private void refreshSetupStatus() {
        boolean micGranted = checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                == PackageManager.PERMISSION_GRANTED;
        boolean imeEnabled = isVaaniKeyEnabled();
        boolean imeSelected = isVaaniKeySelected();

        setBadge(micStatusBadge, micGranted,
                "Step 1 — Microphone: Granted ✓",
                "Step 1 — Microphone: Permission needed");
        micActionBtn.setVisibility(micGranted ? View.GONE : View.VISIBLE);

        setBadge(enableStatusBadge, imeEnabled,
                "Step 2 — Enable VaaniKey: Enabled ✓",
                "Step 2 — Enable VaaniKey: Not enabled yet");

        setBadge(selectStatusBadge, imeSelected,
                "Step 3 — Active Keyboard: VaaniKey selected ✓",
                "Step 3 — Active Keyboard: Switch to VaaniKey");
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

    private void setBadge(TextView tv, boolean ok, String okText, String pendingText) {
        tv.setText(ok ? okText : pendingText);
        tv.setTextColor(ok ? Color.parseColor("#15803D") : Color.parseColor("#B45309"));
        tv.setTypeface(Typeface.DEFAULT_BOLD);
    }

    private LinearLayout createCard(int fill, int stroke) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(16), dp(14), dp(16), dp(14));
        card.setBackground(roundedBox(fill, stroke, 12, 1));
        return card;
    }

    private TextView sectionHeading(String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setTextColor(Color.parseColor("#0F5C6E"));
        tv.setPadding(0, 0, 0, dp(8));
        setHeading(tv);
        return tv;
    }

    private TextView subLabel(String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setTextColor(Color.parseColor("#122026"));
        tv.setPadding(0, dp(10), 0, dp(4));
        return tv;
    }

    private TextView statusText(String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        tv.setPadding(0, dp(4), 0, dp(2));
        return tv;
    }

    private Button primaryButton(String text, View.OnClickListener listener) {
        Button btn = new Button(this);
        btn.setText(text);
        btn.setAllCaps(false);
        btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        btn.setTypeface(Typeface.DEFAULT_BOLD);
        btn.setTextColor(Color.WHITE);
        btn.setMinimumHeight(dp(48));
        btn.setBackground(roundedBox(Color.parseColor("#0F5C6E"), Color.parseColor("#093E4A"), 10, 1));
        btn.setOnClickListener(listener);
        return btn;
    }

    private Button secondaryButton(String text, View.OnClickListener listener) {
        Button btn = new Button(this);
        btn.setText(text);
        btn.setAllCaps(false);
        btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        btn.setTypeface(Typeface.DEFAULT_BOLD);
        btn.setTextColor(Color.parseColor("#0F5C6E"));
        btn.setMinimumHeight(dp(48));
        btn.setBackground(roundedBox(Color.parseColor("#E6F2F5"), Color.parseColor("#0F5C6E"), 10, 1));
        btn.setOnClickListener(listener);
        return btn;
    }

    private RadioButton makeRadio(String text, String tag) {
        RadioButton rb = new RadioButton(this);
        rb.setText(text);
        rb.setTag(tag);
        rb.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        rb.setMinHeight(dp(48));
        rb.setPadding(dp(4), dp(4), dp(8), dp(4));
        return rb;
    }

    private interface BoolConsumer {
        void accept(boolean value);
    }

    private View makeSwitch(String title, String desc, boolean initial, BoolConsumer onChange) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(0, dp(4), 0, dp(6));

        Switch sw = new Switch(this);
        sw.setText(title);
        sw.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        sw.setChecked(initial);
        sw.setMinHeight(dp(48));
        sw.setContentDescription(title + ". " + desc);
        sw.setOnCheckedChangeListener((buttonView, isChecked) -> onChange.accept(isChecked));
        row.addView(sw, matchWrap());

        TextView sub = new TextView(this);
        sub.setText(desc);
        sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        sub.setTextColor(Color.parseColor("#546E7A"));
        sub.setPadding(dp(2), 0, dp(2), dp(2));
        sub.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        row.addView(sub, matchWrap());
        return row;
    }

    private void setHeading(View view) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            view.setAccessibilityHeading(true);
        }
    }

    private GradientDrawable roundedBox(int fill, int stroke, int radiusDp, int strokeDp) {
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(fill);
        gd.setCornerRadius(dp(radiusDp));
        gd.setStroke(dp(strokeDp), stroke);
        return gd;
    }

    private LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private LinearLayout.LayoutParams matchWrapMargin(int l, int t, int r, int b) {
        LinearLayout.LayoutParams lp = matchWrap();
        lp.setMargins(l, t, r, b);
        return lp;
    }

    private LinearLayout.LayoutParams cardLp() {
        return matchWrapMargin(0, 0, 0, dp(14));
    }

    private LinearLayout.LayoutParams weightLp(float weight, int l, int r) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, weight);
        lp.setMargins(l, 0, r, 0);
        return lp;
    }

    private int dp(int value) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, value, getResources().getDisplayMetrics()));
    }
}
