package in.vaanikey.ime;

import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.inputmethodservice.InputMethodService;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputMethodManager;
import android.view.inputmethod.InputMethodSubtype;
import android.widget.Button;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.ProgressBar;
import android.widget.TextView;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Map;

/**
 * VaaniKey: TalkBack-accessible multilingual Android InputMethodService with
 * advanced continuous voice typing and automatic script separation.
 *
 * Every key is a real Android Button (never a canvas bitmap), guaranteeing
 * accurate TalkBack exploration, clear contentDescriptions, focus rings,
 * and generous touch targets.
 */
public class VaaniInputMethodService extends InputMethodService {

    private enum KeyLayer {
        ALPHA_NORMAL,
        ALPHA_SHIFTED,
        SYMBOLS_1,
        SYMBOLS_2
    }

    private enum UndoType {
        COMMIT,
        REPLACE_DELETED
    }

    private static final class UndoRecord {
        final UndoType type;
        final String text;
        final int length;

        UndoRecord(UndoType type, String text, int length) {
            this.type = type;
            this.text = text;
            this.length = length;
        }
    }

    private VaaniPrefs prefs;
    private FeedbackHelper feedback;
    private VoiceTypingController voiceController;
    private ThemePalette palette;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Deque<UndoRecord> undoStack = new ArrayDeque<>();
    private final DictationSessionBuffer dictationBuffer = new DictationSessionBuffer();

    private LinearLayout rootLayout;
    private LinearLayout toolbarRow;
    private LinearLayout quickToolsPanel;
    private LinearLayout keysContainer;
    private LinearLayout voicePanel;

    private static volatile String pendingExternalFormatted = null;
    private static volatile String pendingExternalRaw = null;
    private static volatile String pendingExternalId = null;
    private static volatile long pendingExternalEnqueuedMs = 0L;

    public static void enqueueExternalVoiceResult(String formatted, String raw) {
        enqueueExternalVoiceResult(formatted, raw, "P?");
    }

    public static void enqueueExternalVoiceResult(String formatted, String raw, String popupId) {
        pendingExternalFormatted = formatted;
        pendingExternalRaw = raw;
        pendingExternalId = popupId != null ? popupId : "P?";
        pendingExternalEnqueuedMs = System.currentTimeMillis();
        VaaniLogger.popup("ENQUEUE", pendingExternalId + " len=" + (formatted != null ? formatted.length() : 0));
    }

    private Button toolbarMenuBtn;
    private Button toolbarMicBtn;
    private Button toolbarModeBtn;
    private Button toolbarUndoBtn;
    private Button toolbarSettingsBtn;
    private Button voiceBigMicBtn;
    private Button voicePopupBtn;
    private TextView voiceStatusText;
    private TextView voicePreviewText;
    private TextView voiceMetaText;
    private ProgressBar voiceLevelBar;

    private PopupWindow altPopup;
    private KeyLayer currentLayer = KeyLayer.ALPHA_NORMAL;
    private boolean capsLock = false;
    private boolean voicePanelVisible = false;
    private boolean quickToolsVisible = false;
    private boolean isPasswordField = false;
    private boolean composingActive = false;
    private boolean composingLeadingSpace = false;
    private int currentImeAction = EditorInfo.IME_ACTION_NONE;
    private String lastPartialText = "";
    private long lastSpaceTapMs = 0L;
    private String lastInputFieldKey = "";

    private Runnable backspaceRepeatRunnable;
    private static final long PENDING_FLUSH_TIMEOUT_MS = 4500L;
    private final Runnable pendingFlushRunnable = () -> flushPendingSentence("hold-timeout");

    // Hold-to-Talk (TalkBack double-tap-and-hold / press-and-hold) state
    private boolean pushToTalkActive = false;
    private boolean pttAwaitingReleaseFlush = false;
    private long pttStartMs = 0L;
    private long lastPttReleaseMs = 0L;

    @Override
    public void onCreate() {
        super.onCreate();
        prefs = new VaaniPrefs(this);
        VaaniLogger.init(this);
        feedback = new FeedbackHelper(this);
        palette = ThemePalette.forContext(this, prefs.getThemeName());
        voiceController = new VoiceTypingController(this, new VoiceListenerImpl());
        syncVoiceConfig();
        VaaniLogger.ime("CREATE", "VaaniInputMethodService created");
    }

    @Override
    public View onCreateInputView() {
        palette = ThemePalette.forContext(this, prefs.getThemeName());

        rootLayout = new LinearLayout(this);
        rootLayout.setOrientation(LinearLayout.VERTICAL);
        rootLayout.setBackgroundColor(palette.rootBg);
        rootLayout.setPadding(dp(2), dp(4), dp(2), dp(6));
        rootLayout.setLayoutParams(new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        buildToolbar();
        buildQuickToolsPanel();

        keysContainer = new LinearLayout(this);
        keysContainer.setOrientation(LinearLayout.VERTICAL);
        rootLayout.addView(keysContainer, matchWrap());

        buildVoicePanel();

        rebuildAll();
        return rootLayout;
    }

    @Override
    public void onStartInputView(EditorInfo info, boolean restarting) {
        super.onStartInputView(info, restarting);
        VaaniLogger.syncPrefs(prefs);
        palette = ThemePalette.forContext(this, prefs.getThemeName());
        isPasswordField = checkPasswordField(info);
        currentImeAction = resolveImeAction(info);
        composingActive = false;
        composingLeadingSpace = false;
        lastSpaceTapMs = 0L;

        String newFieldKey = buildFieldKey(info);
        boolean fieldChanged = !newFieldKey.equals(lastInputFieldKey);
        lastInputFieldKey = newFieldKey;
        if (fieldChanged && !restarting && (pendingExternalFormatted == null || pendingExternalFormatted.isEmpty())) {
            handler.removeCallbacks(pendingFlushRunnable);
            dictationBuffer.resetSession();
            lastPartialText = "";
        }

        if (voiceController != null) {
            voiceController.setPasswordMode(isPasswordField);
        }
        syncVoiceConfig();

        String pkg = info != null && info.packageName != null ? info.packageName : "<unknown>";
        int inputType = info != null ? info.inputType : 0;
        boolean micGranted = checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)
                == android.content.pm.PackageManager.PERMISSION_GRANTED;
        VaaniLogger.ime("START_INPUT", "pkg=" + pkg
                + " restarting=" + restarting
                + " inputType=0x" + Integer.toHexString(inputType)
                + " action=" + currentImeAction
                + " isPwd=" + isPasswordField
                + " hasIC=" + (getCurrentInputConnection() != null)
                + " micPerm=" + micGranted
                + " lang=" + prefs.getActiveLanguage()
                + " mode=" + prefs.getScriptMode().name()
                + " cont=" + prefs.isContinuousVoice()
                + " offline=" + prefs.isPreferOffline()
                + " pauseMs=" + prefs.getPauseToleranceMs());

        if (isPasswordField && voiceController.isListening()) {
            voiceController.stop();
        }
        if (isPasswordField) {
            voicePanelVisible = false;
        }
        if (rootLayout != null) {
            rootLayout.setBackgroundColor(palette.rootBg);
            rebuildAll();
        }
        flushPendingExternalVoiceResult();
    }

    private static String buildFieldKey(EditorInfo info) {
        if (info == null) return "";
        return (info.packageName != null ? info.packageName : "")
                + ":" + info.fieldId
                + ":" + info.inputType;
    }

    private void flushPendingExternalVoiceResult() {
        if (isPasswordField) {
            if (pendingExternalFormatted != null) {
                VaaniLogger.popup("FLUSH_SKIP", (pendingExternalId != null ? pendingExternalId : "P?")
                        + " password field — external result dropped");
            }
            pendingExternalFormatted = null;
            pendingExternalRaw = null;
            pendingExternalId = null;
            pendingExternalEnqueuedMs = 0L;
            return;
        }
        final String formatted = pendingExternalFormatted;
        final String raw = pendingExternalRaw;
        final String popupId = pendingExternalId != null ? pendingExternalId : "P?";
        final long enqueuedMs = pendingExternalEnqueuedMs;
        if (formatted != null && !formatted.isEmpty()) {
            pendingExternalFormatted = null;
            pendingExternalRaw = null;
            pendingExternalId = null;
            pendingExternalEnqueuedMs = 0L;
            long waitSoFar = enqueuedMs > 0L ? Math.max(0L, System.currentTimeMillis() - enqueuedMs) : -1L;
            VaaniLogger.popup("FLUSH_SCHED", popupId + " delay=120ms wait=" + waitSoFar + "ms "
                    + VaaniLogger.describeText(formatted, isPasswordField));
            handler.postDelayed(() -> {
                boolean hasIc = getCurrentInputConnection() != null;
                long totalWait = enqueuedMs > 0L ? Math.max(0L, System.currentTimeMillis() - enqueuedMs) : -1L;
                VaaniLogger.popup("FLUSH_RUN", popupId + " hasIC=" + hasIc + " totalWait=" + totalWait + "ms "
                        + VaaniLogger.describeText(formatted, isPasswordField));
                handleFinalVoiceResult(formatted, raw != null ? raw : formatted, true);
            }, 120);
        }
    }

    @Override
    public void onWindowShown() {
        super.onWindowShown();
        VaaniLogger.ime("WINDOW_SHOW", "voicePanel=" + voicePanelVisible);
    }

    @Override
    public void onWindowHidden() {
        VaaniLogger.ime("WINDOW_HIDE", "listening=" + (voiceController != null && voiceController.isListening())
                + " ptt=" + pushToTalkActive);
        if (pushToTalkActive) {
            stopPushToTalk("window-hide");
        }
        super.onWindowHidden();
    }

    @Override
    public void onFinishInputView(boolean finishingInput) {
        VaaniLogger.ime("FINISH_INPUT", "finishing=" + finishingInput
                + " listening=" + (voiceController != null && voiceController.isListening())
                + " ptt=" + pushToTalkActive
                + " composing=" + composingActive);
        dismissAltPopup();
        stopBackspaceRepeat();
        if (pushToTalkActive) {
            stopPushToTalk("finish-input");
        } else if (voiceController != null && voiceController.isListening()) {
            voiceController.stop();
        }
        clearComposingPreview();
        VaaniLogger.flush(300L);
        super.onFinishInputView(finishingInput);
    }

    @Override
    protected void onCurrentInputMethodSubtypeChanged(InputMethodSubtype newSubtype) {
        super.onCurrentInputMethodSubtypeChanged(newSubtype);
        if (newSubtype == null) return;
        String extra = newSubtype.getExtraValue();
        String langId = null;
        if (extra != null && extra.contains("lang=")) {
            int idx = extra.indexOf("lang=") + 5;
            int end = extra.indexOf(',', idx);
            langId = end > idx ? extra.substring(idx, end) : extra.substring(idx);
        }
        if (langId != null && !langId.isEmpty()) {
            prefs.setActiveLanguage(langId);
            currentLayer = KeyLayer.ALPHA_NORMAL;
            capsLock = false;
            syncVoiceConfig();
            rebuildAll();
            VaaniLogger.ime("SUBTYPE_LANG", "lang=" + langId);
            announceSmart("Language switched to " + LanguageProfile.getById(langId).getDisplayLabel());
        }
    }

    @Override
    public void onDestroy() {
        VaaniLogger.ime("DESTROY", "VaaniInputMethodService destroying");
        dismissAltPopup();
        stopBackspaceRepeat();
        if (voiceController != null) {
            voiceController.destroy();
        }
        if (feedback != null) {
            feedback.release();
        }
        VaaniLogger.flush(400L);
        super.onDestroy();
    }

    private void syncVoiceConfig() {
        LanguageProfile profile = LanguageProfile.getById(prefs.getActiveLanguage());
        String voiceLocale = prefs.getScriptMode() == ScriptSeparatorEngine.ScriptMode.PURE_ENGLISH
                ? "en-IN"
                : profile.voiceLocale;
        boolean allowAutoSwitch = prefs.isAutoLangSwitch()
                && prefs.isMultilingualTyping()
                && prefs.getScriptMode() == ScriptSeparatorEngine.ScriptMode.MIXED;
        voiceController.configure(
                voiceLocale,
                prefs.isContinuousVoice(),
                prefs.isPreferOffline(),
                prefs.isAutoPunctuation(),
                allowAutoSwitch,
                prefs.getSpeechEngineComponent(),
                prefs.getPauseToleranceMs()
        );
    }

    private void buildToolbar() {
        toolbarRow = new LinearLayout(this);
        toolbarRow.setOrientation(LinearLayout.HORIZONTAL);
        toolbarRow.setGravity(Gravity.CENTER_VERTICAL);
        toolbarRow.setBackgroundColor(palette.toolbarBg);
        toolbarRow.setPadding(dp(6), dp(4), dp(6), dp(4));

        // 1. Features Menu Button (Gboard top-left grid icon)
        toolbarMenuBtn = createToolbarButton("⊞", dp(44), 0f);
        toolbarMenuBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 19);
        toolbarMenuBtn.setContentDescription("Open features menu");
        toolbarMenuBtn.setOnClickListener(v -> toggleQuickTools());
        toolbarRow.addView(toolbarMenuBtn);

        // 2. Undo Button (clean icon button)
        toolbarUndoBtn = createToolbarButton("↶", dp(44), 0f);
        toolbarUndoBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        toolbarUndoBtn.setOnClickListener(v -> performUndo());
        toolbarRow.addView(toolbarUndoBtn);

        // 3. Clean Script Mode Pill (strictly ASCII — no Hindi text bleeding when main language is English)
        toolbarModeBtn = createToolbarButton("Mix", 0, 1f);
        toolbarModeBtn.setOnClickListener(v -> {
            ScriptSeparatorEngine.ScriptMode next = prefs.cycleScriptMode();
            syncVoiceConfig();
            rebuildToolbarAndStrip();
            rebuildKeyboardRows();
            updateVoicePanelMeta();
            feedback.vibrateKey(prefs.isHapticEnabled());
            announceSmart(describeScriptMode(next));
        });
        toolbarRow.addView(toolbarModeBtn);

        // 4. Settings Button (clean icon button)
        toolbarSettingsBtn = createToolbarButton("⚙", dp(44), 0f);
        toolbarSettingsBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        toolbarSettingsBtn.setContentDescription("Settings");
        toolbarSettingsBtn.setOnClickListener(v -> openCompanionApp());
        toolbarRow.addView(toolbarSettingsBtn);

        // 5. Gboard-style Microphone Button on far right (Tap: continuous • Hold: speak & release)
        toolbarMicBtn = createToolbarButton("🎤", dp(46), 0f);
        toolbarMicBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        FeedbackHelper.applyActionLabels(toolbarMicBtn,
                "Start or stop voice typing",
                "Hold while speaking, release to insert text");
        attachHoldToTalkBehavior(toolbarMicBtn, "toolbar-mic", this::onMicToolbarClicked);
        toolbarRow.addView(toolbarMicBtn);

        rootLayout.addView(toolbarRow, matchWrap());
    }

    private void buildQuickToolsPanel() {
        quickToolsPanel = new LinearLayout(this);
        quickToolsPanel.setOrientation(LinearLayout.VERTICAL);
        quickToolsPanel.setBackgroundColor(palette.rootBg);
        quickToolsPanel.setPadding(dp(8), dp(8), dp(8), dp(8));
        quickToolsPanel.setVisibility(View.GONE);
        rootLayout.addView(quickToolsPanel, matchWrap());
    }

    private void toggleQuickTools() {
        quickToolsVisible = !quickToolsVisible;
        if (quickToolsVisible && voicePanelVisible) {
            voicePanelVisible = false;
            voicePanel.setVisibility(View.GONE);
        }
        rebuildQuickToolsPanel();
        quickToolsPanel.setVisibility(quickToolsVisible ? View.VISIBLE : View.GONE);
        keysContainer.setVisibility((quickToolsVisible || voicePanelVisible) ? View.GONE : View.VISIBLE);
        if (toolbarMenuBtn != null) {
            toolbarMenuBtn.setText(quickToolsVisible ? "←" : "⊞");
            toolbarMenuBtn.setContentDescription(quickToolsVisible ? "Back to keyboard" : "Open features menu");
        }
        feedback.vibrateKey(prefs.isHapticEnabled());
    }

    private void closeQuickToolsIfOpen() {
        if (!quickToolsVisible) return;
        quickToolsVisible = false;
        if (quickToolsPanel != null) quickToolsPanel.setVisibility(View.GONE);
        if (toolbarMenuBtn != null) {
            toolbarMenuBtn.setText("⊞");
            toolbarMenuBtn.setContentDescription("Open features menu");
        }
    }

    private void rebuildQuickToolsPanel() {
        if (quickToolsPanel == null) return;
        quickToolsPanel.removeAllViews();
        quickToolsPanel.setBackgroundColor(palette.rootBg);

        LinearLayout row1 = new LinearLayout(this);
        row1.setOrientation(LinearLayout.HORIZONTAL);
        row1.addView(createVoiceActionBtn("🌐 Languages", "Manage languages and layouts", v -> {
            closeQuickToolsIfOpen();
            openActivity(LanguagesActivity.class);
        }));
        row1.addView(createVoiceActionBtn("◐ Theme", "Open keyboard theme settings", v -> {
            closeQuickToolsIfOpen();
            openSettingsCategory(SettingsCategoryActivity.CAT_THEME);
        }));
        row1.addView(createVoiceActionBtn("🎙 Voice", "Open voice typing settings", v -> {
            closeQuickToolsIfOpen();
            openSettingsCategory(SettingsCategoryActivity.CAT_VOICE);
        }));
        quickToolsPanel.addView(row1, matchWrapWithMargins(0, 0, 0, dp(6)));

        LinearLayout row2 = new LinearLayout(this);
        row2.setOrientation(LinearLayout.HORIZONTAL);
        row2.addView(createVoiceActionBtn("📋 Logs", "Open diagnostic logs", v -> {
            closeQuickToolsIfOpen();
            openLogViewer();
        }));
        row2.addView(createVoiceActionBtn("⌨ Switch", "Choose input language", v -> {
            closeQuickToolsIfOpen();
            if (keysContainer != null) keysContainer.setVisibility(View.VISIBLE);
            showLanguagePickerPopup();
        }));
        row2.addView(createVoiceActionBtn("⚙ Settings", "Open VaaniKey settings", v -> {
            closeQuickToolsIfOpen();
            openCompanionApp();
        }));
        quickToolsPanel.addView(row2, matchWrap());
    }

    private void buildVoicePanel() {
        voicePanel = new LinearLayout(this);
        voicePanel.setOrientation(LinearLayout.VERTICAL);
        voicePanel.setGravity(Gravity.CENTER_HORIZONTAL);
        voicePanel.setPadding(dp(12), dp(10), dp(12), dp(8));
        voicePanel.setBackgroundColor(palette.rootBg);

        voiceStatusText = new TextView(this);
        voiceStatusText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        voiceStatusText.setTypeface(Typeface.DEFAULT_BOLD);
        voiceStatusText.setGravity(Gravity.CENTER);
        voiceStatusText.setPadding(dp(8), dp(2), dp(8), dp(2));
        voicePanel.addView(voiceStatusText, matchWrap());

        voiceMetaText = new TextView(this);
        voiceMetaText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        voiceMetaText.setGravity(Gravity.CENTER);
        voiceMetaText.setPadding(dp(8), dp(2), dp(8), dp(6));
        voicePanel.addView(voiceMetaText, matchWrap());

        // Live preview box
        voicePreviewText = new TextView(this);
        voicePreviewText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        voicePreviewText.setGravity(Gravity.CENTER);
        voicePreviewText.setMinHeight(dp(44));
        voicePreviewText.setMaxLines(2);
        voicePreviewText.setEllipsize(TextUtils.TruncateAt.START);
        voicePreviewText.setPadding(dp(12), dp(8), dp(12), dp(8));
        // Keep silent during mic capture so TalkBack doesn't echo back into the microphone
        voicePreviewText.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        voicePreviewText.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_NONE);
        voicePanel.addView(voicePreviewText, matchWrapWithMargins(0, dp(2), 0, dp(6)));

        // Animated audio level meter (purely visual — hidden from TalkBack to avoid spam)
        voiceLevelBar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        voiceLevelBar.setMax(100);
        voiceLevelBar.setProgress(0);
        voiceLevelBar.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams meterLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(10));
        meterLp.setMargins(dp(16), 0, dp(16), dp(10));
        voicePanel.addView(voiceLevelBar, meterLp);

        // Huge accessible microphone button (Tap: continuous voice • Hold: speak & release to insert)
        voiceBigMicBtn = new Button(this);
        voiceBigMicBtn.setAllCaps(false);
        voiceBigMicBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        voiceBigMicBtn.setTypeface(Typeface.DEFAULT_BOLD);
        voiceBigMicBtn.setMinHeight(dp(64));
        FeedbackHelper.applyActionLabels(voiceBigMicBtn,
                "Start or stop continuous voice typing",
                "Hold while speaking, release to insert text");
        attachHoldToTalkBehavior(voiceBigMicBtn, "voice-big-mic", this::toggleVoiceImmediately);
        LinearLayout.LayoutParams bigMicLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(64));
        bigMicLp.setMargins(dp(12), dp(2), dp(12), dp(6));
        voicePanel.addView(voiceBigMicBtn, bigMicLp);

        // Guaranteed foreground Popup Mic fallback (works on strict MIUI/ColorOS/Samsung ROMs)
        voicePopupBtn = createVoiceActionBtn(
                "🎙 Popup Mic (Single Sentence)",
                "Open foreground voice typing popup. Works on all Android phones if inline mic does not respond.",
                v -> openPopupMicFallback());
        LinearLayout.LayoutParams popupLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(48));
        popupLp.setMargins(dp(12), 0, dp(12), dp(8));
        voicePanel.addView(voicePopupBtn, popupLp);

        // Voice Editing Action Row 1
        LinearLayout row1 = new LinearLayout(this);
        row1.setOrientation(LinearLayout.HORIZONTAL);
        row1.addView(createVoiceActionBtn("↶ Undo", "Undo last voice action", v -> performUndo()));
        row1.addView(createVoiceActionBtn("⌫ Word", "Delete last word", v -> deleteLastWord()));
        row1.addView(createVoiceActionBtn("Clear", "Clear all text in this box", v -> clearAllText()));
        row1.addView(createVoiceActionBtn("📋 Logs", "Open diagnostic logs", v -> openLogViewer()));
        voicePanel.addView(row1, matchWrapWithMargins(0, 0, 0, dp(4)));

        // Voice Editing Action Row 2
        LinearLayout row2 = new LinearLayout(this);
        row2.setOrientation(LinearLayout.HORIZONTAL);
        row2.addView(createVoiceActionBtn("Space", "Insert space", v -> commitDirectText(" ")));
        row2.addView(createVoiceActionBtn("↵ Line", "Insert new line", v -> commitDirectText("\n")));
        row2.addView(createVoiceActionBtn("Send", "Send or submit", v -> performImeDoneAction()));
        row2.addView(createVoiceActionBtn("⌨ Keys", "Back to keyboard keys", v -> showKeyboardPanel()));
        voicePanel.addView(row2, matchWrap());

        voicePanel.setVisibility(View.GONE);
        rootLayout.addView(voicePanel, matchWrap());
    }

    private void rebuildAll() {
        if (rootLayout == null) return;
        toolbarRow.setBackgroundColor(palette.toolbarBg);
        voicePanel.setBackgroundColor(palette.rootBg);

        rebuildToolbarAndStrip();
        if (quickToolsVisible) {
            rebuildQuickToolsPanel();
        }
        rebuildKeyboardRows();
        updateVoicePanelMeta();
        updateVoicePanelVisualState(voiceController.isListening(),
                voiceController.isListening() ? "Listening…" : "Tap or hold button below to speak");

        quickToolsPanel.setVisibility(quickToolsVisible ? View.VISIBLE : View.GONE);
        keysContainer.setVisibility((voicePanelVisible || quickToolsVisible) ? View.GONE : View.VISIBLE);
        voicePanel.setVisibility(voicePanelVisible ? View.VISIBLE : View.GONE);
    }

    private void updateMicButtonOnly() {
        if (toolbarMicBtn == null) return;
        boolean listening = voiceController.isListening();
        if (isPasswordField || !prefs.isUseVoiceTyping()) {
            toolbarMicBtn.setText("🎤");
            toolbarMicBtn.setAlpha(0.38f);
            toolbarMicBtn.setEnabled(false);
            toolbarMicBtn.setContentDescription(isPasswordField
                    ? "Voice typing disabled in password field for privacy"
                    : "Voice typing turned off in settings");
            toolbarMicBtn.setBackground(makeKeyBg(palette.specialKeyBg, palette.keyPressedBg, palette.keyBorder, 22));
            toolbarMicBtn.setTextColor(palette.secondaryText);
        } else {
            toolbarMicBtn.setAlpha(1.0f);
            toolbarMicBtn.setEnabled(true);
            if (pushToTalkActive) {
                toolbarMicBtn.setText("🎙");
                toolbarMicBtn.setBackground(makeKeyBg(palette.micActiveBg, palette.micActiveBg, palette.focusBorder, 22));
                toolbarMicBtn.setTextColor(palette.micActiveText);
                toolbarMicBtn.setContentDescription(isHindiAnn()
                        ? "रिकॉर्डिंग चालू है। बोलते रहें, छोड़ने पर टेक्स्ट लिखा जाएगा।"
                        : "Recording while held. Release to finish and insert text.");
            } else if (listening) {
                toolbarMicBtn.setText("⏹");
                toolbarMicBtn.setBackground(makeKeyBg(palette.micActiveBg, palette.micActiveBg, palette.focusBorder, 22));
                toolbarMicBtn.setTextColor(palette.micActiveText);
                toolbarMicBtn.setContentDescription(isHindiAnn()
                        ? "वॉइस टाइपिंग चल रही है। रोकने के लिए डबल टैप करें।"
                        : "Voice typing active. Double tap to stop.");
            } else {
                toolbarMicBtn.setText("🎤");
                toolbarMicBtn.setBackground(makeKeyBg(palette.accentBg, palette.keyPressedBg, palette.keyBorder, 22));
                toolbarMicBtn.setTextColor(palette.accentText);
                toolbarMicBtn.setContentDescription(isHindiAnn()
                        ? "वॉइस टाइपिंग। चालू करने के लिए डबल टैप करें, या बोलते समय डबल टैप करके दबाए रखें।"
                        : "Voice typing. Double tap for continuous mode, or double tap and hold while speaking.");
            }
        }
    }

    private void rebuildToolbarAndStrip() {
        updateMicButtonOnly();

        if (toolbarMenuBtn != null) {
            toolbarMenuBtn.setText(quickToolsVisible ? "←" : "⊞");
            toolbarMenuBtn.setBackground(makeKeyBg(
                    quickToolsVisible ? palette.accentBg : palette.chipBg,
                    palette.keyPressedBg, palette.keyBorder, 22));
            toolbarMenuBtn.setTextColor(quickToolsVisible ? palette.accentText : palette.chipText);
        }

        // Clean script mode label (strictly English/ASCII — never injects Hindi letters into English UI)
        ScriptSeparatorEngine.ScriptMode mode = prefs.getScriptMode();
        String modeLabel;
        if (mode == ScriptSeparatorEngine.ScriptMode.MIXED) {
            modeLabel = "Mix";
        } else if (mode == ScriptSeparatorEngine.ScriptMode.PURE_NATIVE) {
            LanguageProfile profile = LanguageProfile.getById(prefs.getActiveLanguage());
            modeLabel = profile.isIndic ? "Native" : profile.englishName;
        } else {
            modeLabel = "EN";
        }
        toolbarModeBtn.setText(modeLabel);
        toolbarModeBtn.setBackground(makeKeyBg(palette.chipBg, palette.keyPressedBg, palette.keyBorder, 18));
        toolbarModeBtn.setTextColor(palette.chipText);
        toolbarModeBtn.setContentDescription(describeScriptMode(mode) + ". Double tap to change mode.");

        // Undo Button
        boolean hasUndo = !undoStack.isEmpty();
        toolbarUndoBtn.setEnabled(hasUndo);
        toolbarUndoBtn.setAlpha(hasUndo ? 1.0f : 0.4f);
        toolbarUndoBtn.setBackground(makeKeyBg(palette.chipBg, palette.keyPressedBg, palette.keyBorder, 22));
        toolbarUndoBtn.setTextColor(palette.chipText);
        toolbarUndoBtn.setContentDescription(hasUndo ? "Undo" : "Nothing to undo");

        // Settings button styling
        if (toolbarSettingsBtn != null) {
            toolbarSettingsBtn.setBackground(makeKeyBg(palette.chipBg, palette.keyPressedBg, palette.keyBorder, 22));
            toolbarSettingsBtn.setTextColor(palette.chipText);
        }
    }

    private void rebuildKeyboardRows() {
        keysContainer.removeAllViews();
        LanguageProfile profile = LanguageProfile.getById(prefs.getActiveLanguage());
        int keyHeightPx = dp(prefs.getKeyHeightDp());
        int fontSizeSp = prefs.getFontSizeSp();

        // Optional Number Row for quick entry
        if (prefs.isShowNumberRow()
                && (currentLayer == KeyLayer.ALPHA_NORMAL || currentLayer == KeyLayer.ALPHA_SHIFTED)) {
            String[] nums = {"1", "2", "3", "4", "5", "6", "7", "8", "9", "0"};
            keysContainer.addView(buildCharRow(nums, Math.max(dp(42), (int) (keyHeightPx * 0.82f)),
                    Math.max(15, fontSizeSp - 2), false), matchWrap());
        }

        String layoutId = profile.resolveLayoutId(prefs.getLanguageLayout(profile.id));
        boolean usesLatin = profile.usesLatinLayout(layoutId);

        String[][] rows;
        switch (currentLayer) {
            case ALPHA_SHIFTED:
                rows = profile.getRowsForLayout(layoutId, true);
                break;
            case SYMBOLS_1:
                rows = LanguageProfile.SYMBOL_ROWS_PAGE_1;
                break;
            case SYMBOLS_2:
                rows = LanguageProfile.SYMBOL_ROWS_PAGE_2;
                break;
            default:
                rows = profile.getRowsForLayout(layoutId, false);
                break;
        }

        boolean isLastRowWithControls = (rows.length >= 3);
        for (int r = 0; r < rows.length; r++) {
            String[] keys = rows[r];
            boolean isBottomAlphaRow = isLastRowWithControls && (r == rows.length - 1);

            if (isBottomAlphaRow && currentLayer != KeyLayer.SYMBOLS_1 && currentLayer != KeyLayer.SYMBOLS_2 && usesLatin) {
                // Latin QWERTY/QWERTZ/AZERTY bottom row with Shift + Backspace
                keysContainer.addView(buildControlWrappedRow(keys, keyHeightPx, fontSizeSp, profile), matchWrap());
            } else if (isBottomAlphaRow && (currentLayer == KeyLayer.SYMBOLS_1 || currentLayer == KeyLayer.SYMBOLS_2)) {
                // Symbol bottom row with 1/2 toggle + Backspace
                keysContainer.addView(buildSymbolWrappedRow(keys, keyHeightPx, fontSizeSp), matchWrap());
            } else {
                boolean rtlRow = profile.isRtl && !usesLatin
                        && (currentLayer == KeyLayer.ALPHA_NORMAL || currentLayer == KeyLayer.ALPHA_SHIFTED);
                keysContainer.addView(buildCharRow(keys, keyHeightPx, fontSizeSp, rtlRow), matchWrap());
            }
        }

        // For non-Latin Indic & RTL layouts add a dedicated clear row with Shift/Vowels + Space-helpers + Backspace
        if (!usesLatin && (profile.isIndic || profile.isRtl)
                && (currentLayer == KeyLayer.ALPHA_NORMAL || currentLayer == KeyLayer.ALPHA_SHIFTED)) {
            keysContainer.addView(buildIndicUtilityRow(profile, Math.max(dp(46), (int) (keyHeightPx * 0.92f)), fontSizeSp), matchWrap());
        } else if (!usesLatin && !profile.isIndic && !profile.isRtl
                && (currentLayer == KeyLayer.ALPHA_NORMAL || currentLayer == KeyLayer.ALPHA_SHIFTED)) {
            // Cyrillic / Greek / Thai utility row with Shift + Backspace
            keysContainer.addView(buildControlWrappedRow(new String[0], Math.max(dp(46), (int) (keyHeightPx * 0.9f)), fontSizeSp, profile), matchWrap());
        }

        // Bottom Action Row: 123 | Globe | Space | Punct | Enter/Send
        keysContainer.addView(buildBottomActionRow(profile, keyHeightPx), matchWrap());
    }

    private LinearLayout buildCharRow(String[] keys, int heightPx, int fontSizeSp, boolean rtl) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        row.setGravity(Gravity.CENTER);

        for (String key : keys) {
            Button btn = createKeyButton(key, false, 1.0f, heightPx, fontSizeSp);
            final String charToCommit = key;
            String spoken = LanguageProfile.getSpokenName(charToCommit, isHindiAnn());
            btn.setContentDescription(spoken);

            String[] alts = LanguageProfile.getAlternateChars(charToCommit);
            if (alts.length > 0) {
                FeedbackHelper.applyActionLabels(btn,
                        "Type " + spoken,
                        "Show alternate characters");
                btn.setOnLongClickListener(v -> {
                    showAlternatePopup(v, alts);
                    return true;
                });
            } else {
                FeedbackHelper.applyActionLabels(btn, "Type " + spoken, null);
            }

            btn.setOnClickListener(v -> onCharKeyPressed(charToCommit));
            attachOptionalLiftToType(btn, () -> onCharKeyPressed(charToCommit));
            row.addView(btn);
        }
        return row;
    }

    private LinearLayout buildControlWrappedRow(String[] keys, int heightPx, int fontSizeSp, LanguageProfile profile) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER);

        // Shift key
        String shiftLabel = capsLock ? "⇪" : (currentLayer == KeyLayer.ALPHA_SHIFTED ? "⬆" : "⇧");
        Button shiftBtn = createKeyButton(shiftLabel, true, 1.5f, heightPx, fontSizeSp);
        shiftBtn.setContentDescription(capsLock
                ? (isHindiAnn() ? "कैप्स लॉक चालू" : "Caps lock on")
                : (currentLayer == KeyLayer.ALPHA_SHIFTED
                ? (isHindiAnn() ? "शिफ्ट चालू" : "Shift on")
                : (isHindiAnn() ? "शिफ्ट बंद" : "Shift off")));
        shiftBtn.setOnClickListener(v -> {
            feedback.vibrateKey(prefs.isHapticEnabled());
            if (capsLock) {
                capsLock = false;
                currentLayer = KeyLayer.ALPHA_NORMAL;
            } else if (currentLayer == KeyLayer.ALPHA_NORMAL) {
                currentLayer = KeyLayer.ALPHA_SHIFTED;
            } else {
                currentLayer = KeyLayer.ALPHA_NORMAL;
            }
            rebuildKeyboardRows();
            announceSmart(capsLock ? "Caps lock on" : (currentLayer == KeyLayer.ALPHA_SHIFTED ? "Shift on" : "Shift off"));
        });
        shiftBtn.setOnLongClickListener(v -> {
            capsLock = !capsLock;
            currentLayer = capsLock ? KeyLayer.ALPHA_SHIFTED : KeyLayer.ALPHA_NORMAL;
            feedback.vibrateKey(prefs.isHapticEnabled());
            rebuildKeyboardRows();
            announceSmart(capsLock ? "Caps lock on" : "Caps lock off");
            return true;
        });
        row.addView(shiftBtn);

        for (String key : keys) {
            Button btn = createKeyButton(key, false, 1.0f, heightPx, fontSizeSp);
            String spoken = LanguageProfile.getSpokenName(key, isHindiAnn());
            btn.setContentDescription(spoken);
            String[] alts = LanguageProfile.getAlternateChars(key);
            if (alts.length > 0) {
                btn.setOnLongClickListener(v -> {
                    showAlternatePopup(v, alts);
                    return true;
                });
            }
            btn.setOnClickListener(v -> onCharKeyPressed(key));
            attachOptionalLiftToType(btn, () -> onCharKeyPressed(key));
            row.addView(btn);
        }

        row.addView(buildBackspaceButton(1.5f, heightPx, fontSizeSp));
        return row;
    }

    private LinearLayout buildSymbolWrappedRow(String[] keys, int heightPx, int fontSizeSp) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER);

        String toggleLabel = currentLayer == KeyLayer.SYMBOLS_1 ? "=<" : "123";
        Button pageBtn = createKeyButton(toggleLabel, true, 1.4f, heightPx, Math.max(14, fontSizeSp - 3));
        pageBtn.setContentDescription(currentLayer == KeyLayer.SYMBOLS_1 ? "More symbols" : "Numbers and common symbols");
        pageBtn.setOnClickListener(v -> {
            feedback.vibrateKey(prefs.isHapticEnabled());
            currentLayer = currentLayer == KeyLayer.SYMBOLS_1 ? KeyLayer.SYMBOLS_2 : KeyLayer.SYMBOLS_1;
            rebuildKeyboardRows();
        });
        row.addView(pageBtn);

        for (String key : keys) {
            Button btn = createKeyButton(key, false, 1.0f, heightPx, fontSizeSp);
            String spoken = LanguageProfile.getSpokenName(key, isHindiAnn());
            btn.setContentDescription(spoken);
            btn.setOnClickListener(v -> onCharKeyPressed(key));
            attachOptionalLiftToType(btn, () -> onCharKeyPressed(key));
            row.addView(btn);
        }

        row.addView(buildBackspaceButton(1.4f, heightPx, fontSizeSp));
        return row;
    }

    private LinearLayout buildIndicUtilityRow(LanguageProfile profile, int heightPx, int fontSizeSp) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER);

        // Toggle between Consonants/Matras and Independent Vowels/Digits/Conjuncts
        boolean isShifted = currentLayer == KeyLayer.ALPHA_SHIFTED;
        String layerLabel = isShifted ? "क/ख" : (profile.isRtl ? "آ/؟" : "अ/आ");
        Button layerBtn = createKeyButton(layerLabel, true, 1.7f, heightPx, Math.max(14, fontSizeSp - 2));
        layerBtn.setContentDescription(isShifted
                ? "Switch back to main letters"
                : "Switch to vowels, numbers, and extra letters");
        layerBtn.setOnClickListener(v -> {
            feedback.vibrateKey(prefs.isHapticEnabled());
            currentLayer = isShifted ? KeyLayer.ALPHA_NORMAL : KeyLayer.ALPHA_SHIFTED;
            rebuildKeyboardRows();
            announceSmart(isShifted ? "Main letters" : "Vowels and extra characters");
        });
        row.addView(layerBtn);

        // Quick-access marks for Indic scripts (anusvara, chandrabindu, nukta, halant/purnaviram)
        String[] quickMarks = profile.isRtl
                ? new String[]{"،", "؟", "!", "-"}
                : ("hi".equals(profile.id) || "mr".equals(profile.id)
                ? new String[]{"ं", "ँ", "़", "्", "₹"}
                : new String[]{"ं", "ँ", "।", "₹"});

        for (String mark : quickMarks) {
            Button mBtn = createKeyButton(mark, false, 1.0f, heightPx, fontSizeSp);
            String spoken = LanguageProfile.getSpokenName(mark, isHindiAnn());
            mBtn.setContentDescription(spoken);
            mBtn.setOnClickListener(v -> onCharKeyPressed(mark));
            attachOptionalLiftToType(mBtn, () -> onCharKeyPressed(mark));
            row.addView(mBtn);
        }

        row.addView(buildBackspaceButton(1.6f, heightPx, fontSizeSp));
        return row;
    }

    private LinearLayout buildBottomActionRow(LanguageProfile profile, int heightPx) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER);

        boolean inSymbols = currentLayer == KeyLayer.SYMBOLS_1 || currentLayer == KeyLayer.SYMBOLS_2;
        Button symBtn = createKeyButton(inSymbols ? "ABC" : "?123", true, 1.35f, heightPx, 15);
        symBtn.setContentDescription(inSymbols ? "Letters keyboard" : "Numbers and symbols");
        symBtn.setOnClickListener(v -> {
            feedback.vibrateKey(prefs.isHapticEnabled());
            currentLayer = inSymbols ? KeyLayer.ALPHA_NORMAL : KeyLayer.SYMBOLS_1;
            rebuildKeyboardRows();
            announceSmart(inSymbols ? profile.englishName + " letters" : "Symbols and numbers");
        });
        row.addView(symBtn);

        // Comma key (exact Gboard placement; long-press opens quick Settings / punctuation)
        Button commaBtn = createKeyButton(",", true, 0.85f, heightPx, 20);
        commaBtn.setContentDescription("Comma. Double tap and hold for settings or punctuation.");
        commaBtn.setOnClickListener(v -> onCharKeyPressed(","));
        commaBtn.setOnLongClickListener(v -> {
            showAlternatePopup(v, new String[]{",", "?", "!", ";", ":", "₹"});
            return true;
        });
        row.addView(commaBtn);

        // Optional Globe / Language Switch Key (exact Gboard Preferences -> Keys behavior)
        boolean showGlobe = prefs.isShowLanguageSwitchKey() && prefs.getEnabledLanguages().size() > 1;
        if (showGlobe) {
            Button globeBtn = createKeyButton("🌐", true, 0.95f, heightPx, 17);
            globeBtn.setContentDescription("Switch language. Double tap and hold to choose keyboard.");
            FeedbackHelper.applyActionLabels(globeBtn, "Switch to next language", "Choose input language");
            globeBtn.setOnClickListener(v -> cycleNextLanguage());
            globeBtn.setOnLongClickListener(v -> {
                showLanguagePickerPopup();
                return true;
            });
            row.addView(globeBtn);
        }

        // Wide Space Bar showing ONLY the clean active language name (exact Gboard style)
        Button spaceBtn = createKeyButton(profile.nativeName, false, showGlobe ? 3.55f : 4.5f, heightPx, 14);
        spaceBtn.setContentDescription("Space, " + profile.englishName + ". Double tap and hold to change language.");
        FeedbackHelper.applyActionLabels(spaceBtn, "Insert space", "Change keyboard language");
        spaceBtn.setOnClickListener(v -> {
            feedback.vibrateKey(prefs.isHapticEnabled(), prefs.getHapticStrengthMs());
            feedback.playKeyClick(prefs.isSoundOnKeypress());
            long now = System.currentTimeMillis();
            InputConnection ic = getCurrentInputConnection();
            if (prefs.isDoubleSpacePeriod() && ic != null && (now - lastSpaceTapMs) <= 450L) {
                CharSequence before = ic.getTextBeforeCursor(3, 0);
                if (before != null && before.length() >= 2 && before.charAt(before.length() - 1) == ' ') {
                    char prev = before.charAt(before.length() - 2);
                    if (Character.isLetterOrDigit(prev)) {
                        String mark = (profile.isIndic && prefs.isUsePurnaViram()) ? profile.purnaViram : ".";
                        ic.deleteSurroundingText(1, 0);
                        ic.commitText(mark + " ", 1);
                        lastSpaceTapMs = 0L;
                        return;
                    }
                }
            }
            lastSpaceTapMs = now;
            commitDirectText(" ");
        });
        spaceBtn.setOnLongClickListener(v -> {
            showLanguagePickerPopup();
            return true;
        });
        row.addView(spaceBtn);

        // Primary Punctuation Key (locale-aware)
        final String primaryPunct = (profile.isIndic && prefs.isUsePurnaViram()) ? profile.purnaViram : ".";
        Button punctBtn = createKeyButton(primaryPunct, true, 0.9f, heightPx, 20);
        punctBtn.setContentDescription(LanguageProfile.getSpokenName(primaryPunct, isHindiAnn())
                + ". Double tap and hold for more punctuation.");
        punctBtn.setOnClickListener(v -> onCharKeyPressed(primaryPunct));
        punctBtn.setOnLongClickListener(v -> {
            showAlternatePopup(v, new String[]{".", "।", "?", "!", ",", ":", ";", "₹"});
            return true;
        });
        row.addView(punctBtn);

        // Dynamic Enter / Send / Search / Done Pill Button
        String enterLabel = getImeActionLabel(currentImeAction);
        Button enterBtn = createKeyButton(enterLabel, true, 1.55f, heightPx, 15);
        enterBtn.setBackground(makeKeyBg(palette.accentBg, palette.keyPressedBg, palette.focusBorder, 20));
        enterBtn.setTextColor(palette.accentText);
        enterBtn.setContentDescription(getImeActionTalkBackLabel(currentImeAction));
        enterBtn.setOnClickListener(v -> {
            feedback.vibrateKey(prefs.isHapticEnabled());
            performImeDoneAction();
        });
        row.addView(enterBtn);

        return row;
    }

    private void showLanguagePickerPopup() {
        dismissAltPopup();
        if (keysContainer == null) return;
        LinearLayout container = new LinearLayout(this);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(dp(10), dp(10), dp(10), dp(10));
        container.setBackground(makeRoundedBg(palette.toolbarBg, palette.focusBorder, 16, 1));
        container.setMinimumWidth(dp(230));

        TextView heading = new TextView(this);
        heading.setText("Change keyboard");
        heading.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        heading.setTypeface(Typeface.DEFAULT_BOLD);
        heading.setTextColor(palette.secondaryText);
        heading.setPadding(dp(10), dp(4), dp(10), dp(8));
        container.addView(heading);

        List<String> enabled = prefs.getEnabledLanguages();
        String activeId = prefs.getActiveLanguage();
        for (String id : enabled) {
            LanguageProfile lp = LanguageProfile.getById(id);
            boolean selected = lp.id.equals(activeId);
            Button item = new Button(this);
            item.setAllCaps(false);
            item.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            item.setText((selected ? "✓  " : "    ") + lp.getDisplayLabel());
            item.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
            item.setTextColor(selected ? palette.chipSelectedText : palette.keyText);
            item.setBackground(makeKeyBg(
                    selected ? palette.chipSelectedBg : palette.keyBg,
                    palette.keyPressedBg, palette.keyBorder, 10));
            item.setPadding(dp(12), dp(8), dp(12), dp(8));
            item.setMinimumHeight(dp(46));
            item.setOnClickListener(v -> {
                dismissAltPopup();
                switchLanguage(lp.id);
            });
            LinearLayout.LayoutParams lpParams = matchWrapWithMargins(0, 0, 0, dp(4));
            container.addView(item, lpParams);
        }

        Button manageBtn = new Button(this);
        manageBtn.setAllCaps(false);
        manageBtn.setText("Language settings");
        manageBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        manageBtn.setTypeface(Typeface.DEFAULT_BOLD);
        manageBtn.setTextColor(palette.accentText);
        manageBtn.setBackground(makeKeyBg(palette.accentBg, palette.keyPressedBg, palette.focusBorder, 10));
        manageBtn.setMinimumHeight(dp(44));
        manageBtn.setOnClickListener(v -> {
            dismissAltPopup();
            openActivity(LanguagesActivity.class);
        });
        container.addView(manageBtn, matchWrapWithMargins(0, dp(4), 0, 0));

        altPopup = new PopupWindow(container,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                true);
        altPopup.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        altPopup.setOutsideTouchable(true);
        altPopup.showAtLocation(rootLayout, Gravity.CENTER, 0, 0);
    }

    private void openActivity(Class<?> cls) {
        Intent intent = new Intent(this, cls);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            startActivity(intent);
        } catch (RuntimeException e) {
            VaaniLogger.error("OPEN_ACT", cls.getSimpleName() + ": " + e.getMessage());
        }
    }

    private void openSettingsCategory(String category) {
        Intent intent = new Intent(this, SettingsCategoryActivity.class);
        intent.putExtra(SettingsCategoryActivity.EXTRA_CATEGORY, category);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            startActivity(intent);
        } catch (RuntimeException e) {
            VaaniLogger.error("OPEN_CAT", category + ": " + e.getMessage());
        }
    }

    private Button buildBackspaceButton(float weight, int heightPx, int fontSizeSp) {
        Button backBtn = createKeyButton("⌫", true, weight, heightPx, Math.max(17, fontSizeSp));
        backBtn.setContentDescription(isHindiAnn() ? "हटाएं" : "Delete");
        FeedbackHelper.applyActionLabels(backBtn,
                "Delete character",
                "Delete word or repeat delete");
        backBtn.setOnClickListener(v -> {
            feedback.vibrateKey(prefs.isHapticEnabled());
            deleteOneChar();
        });
        backBtn.setOnLongClickListener(v -> {
            deleteLastWord();
            return true;
        });
        backBtn.setOnTouchListener((v, event) -> {
            if (event.getAction() == MotionEvent.ACTION_UP
                    || event.getAction() == MotionEvent.ACTION_CANCEL) {
                stopBackspaceRepeat();
            }
            return false;
        });
        return backBtn;
    }

    private void onCharKeyPressed(String text) {
        feedback.vibrateKey(prefs.isHapticEnabled(), prefs.getHapticStrengthMs());
        feedback.playKeyClick(prefs.isSoundOnKeypress());
        lastSpaceTapMs = 0L;
        clearComposingPreview();
        InputConnection ic = getCurrentInputConnection();
        if (ic == null) return;
        ic.commitText(text, 1);

        LanguageProfile profile = LanguageProfile.getById(prefs.getActiveLanguage());
        boolean usesLatin = profile.usesLatinLayout(prefs.getLanguageLayout(profile.id));
        if (usesLatin && !capsLock && prefs.isAutoCapitalize()) {
            if (".".equals(text) || "?".equals(text) || "!".equals(text)) {
                if (currentLayer != KeyLayer.ALPHA_SHIFTED) {
                    currentLayer = KeyLayer.ALPHA_SHIFTED;
                    rebuildKeyboardRows();
                    return;
                }
            }
        }
        if (currentLayer == KeyLayer.ALPHA_SHIFTED && !capsLock && usesLatin) {
            currentLayer = KeyLayer.ALPHA_NORMAL;
            rebuildKeyboardRows();
        }
    }

    private void deleteOneChar() {
        clearComposingPreview();
        InputConnection ic = getCurrentInputConnection();
        if (ic == null) return;
        CharSequence selected = ic.getSelectedText(0);
        if (!TextUtils.isEmpty(selected)) {
            ic.commitText("", 1);
        } else {
            ic.deleteSurroundingTextInCodePoints(1, 0);
        }
    }

    private void deleteLastWord() {
        clearComposingPreview();
        InputConnection ic = getCurrentInputConnection();
        if (ic == null) return;
        CharSequence before = ic.getTextBeforeCursor(64, 0);
        if (TextUtils.isEmpty(before)) {
            deleteOneChar();
            return;
        }
        String s = before.toString();
        int end = s.length();
        while (end > 0 && Character.isWhitespace(s.charAt(end - 1))) {
            end--;
        }
        int start = end;
        while (start > 0 && !Character.isWhitespace(s.charAt(start - 1))) {
            start--;
        }
        int deleteLen = s.length() - start;
        if (deleteLen > 0) {
            String removed = s.substring(start);
            undoStack.push(new UndoRecord(UndoType.REPLACE_DELETED, removed, removed.length()));
            ic.deleteSurroundingText(deleteLen, 0);
            rebuildToolbarAndStrip();
            feedback.vibrateKey(prefs.isHapticEnabled());
            announceSmart(isHindiAnn() ? "पिछला शब्द हटाया गया" : "Deleted last word");
        }
    }

    private void clearAllText() {
        clearComposingPreview();
        InputConnection ic = getCurrentInputConnection();
        if (ic == null) return;
        CharSequence before = ic.getTextBeforeCursor(1000, 0);
        CharSequence after = ic.getTextAfterCursor(1000, 0);
        String combined = (before != null ? before.toString() : "")
                + (after != null ? after.toString() : "");
        if (!combined.isEmpty()) {
            undoStack.push(new UndoRecord(UndoType.REPLACE_DELETED, combined, combined.length()));
        }
        ic.deleteSurroundingText(
                before != null ? before.length() : 0,
                after != null ? after.length() : 0);
        rebuildToolbarAndStrip();
        feedback.vibrateKey(prefs.isHapticEnabled());
        announceSmart(isHindiAnn() ? "पूरा टेक्स्ट साफ किया गया" : "Cleared all text");
    }

    private void performUndo() {
        clearComposingPreview();
        if (undoStack.isEmpty()) {
            announceSmart(isHindiAnn() ? "वापस करने के लिए कुछ नहीं है" : "Nothing to undo");
            return;
        }
        InputConnection ic = getCurrentInputConnection();
        if (ic == null) return;
        UndoRecord rec = undoStack.pop();
        if (rec.type == UndoType.COMMIT) {
            ic.deleteSurroundingText(rec.length, 0);
        } else {
            ic.commitText(rec.text, 1);
        }
        rebuildToolbarAndStrip();
        feedback.vibrateKey(prefs.isHapticEnabled());
        announceSmart(isHindiAnn() ? "अंडू पूरा हुआ" : "Undo complete");
    }

    private void commitDictatedText(String text) {
        if (text == null || text.isEmpty()) return;
        InputConnection ic = getCurrentInputConnection();
        if (ic == null) {
            VaaniLogger.error("COMMIT", "InputConnection is null — text dropped! " + VaaniLogger.describeText(text, isPasswordField));
            composingActive = false;
            composingLeadingSpace = false;
            return;
        }

        boolean wasComposing = composingActive;
        char first = text.charAt(0);
        boolean startsWithNoSpaceChar = (first == '\n'
                || first == ','
                || first == '.'
                || first == '।'
                || first == '?'
                || first == '!'
                || first == ':'
                || first == ';'
                || first == ')');

        boolean needsLeadingSpace;
        String beforeDebug;
        if (wasComposing) {
            // Use the space decision captured BEFORE the composing span was inserted
            needsLeadingSpace = composingLeadingSpace && !startsWithNoSpaceChar;
            beforeDebug = "<before-compose leadingSpace=" + composingLeadingSpace + ">";
        } else {
            CharSequence before = ic.getTextBeforeCursor(2, 0);
            beforeDebug = VaaniLogger.describeText(before != null ? before.toString() : null, isPasswordField);
            needsLeadingSpace = false;
            if (before != null && before.length() > 0) {
                char prev = before.charAt(before.length() - 1);
                if (!Character.isWhitespace(prev) && !startsWithNoSpaceChar) {
                    needsLeadingSpace = true;
                }
            }
        }

        String finalCommit = (needsLeadingSpace ? " " : "") + text;
        boolean beginOk = ic.beginBatchEdit();
        boolean commitOk = ic.commitText(finalCommit, 1);
        boolean finishOk = ic.finishComposingText();
        boolean endOk = ic.endBatchEdit();
        composingActive = false;
        composingLeadingSpace = false;

        String commitDetails = "ok=" + commitOk
                + " wasComposing=" + wasComposing
                + " space=" + needsLeadingSpace
                + " batch=" + beginOk + "/" + finishOk + "/" + endOk
                + " before=" + beforeDebug
                + " out=" + VaaniLogger.describeText(finalCommit, isPasswordField);
        if (commitOk) {
            VaaniLogger.text("COMMIT", commitDetails);
        } else {
            VaaniLogger.error("COMMIT_FAIL", commitDetails);
        }

        undoStack.push(new UndoRecord(UndoType.COMMIT, finalCommit, finalCommit.length()));
        // Update Undo button in-place so TalkBack focus stays steady during long dictation
        if (toolbarUndoBtn != null) {
            toolbarUndoBtn.setEnabled(true);
            toolbarUndoBtn.setAlpha(1.0f);
            toolbarUndoBtn.setContentDescription(isHindiAnn() ? "पिछला बदलाव वापस करें" : "Undo last voice action");
        }
    }

    private void showLiveComposingPreview(String text) {
        if (!prefs.isLiveComposingInApp() || isPasswordField) return;
        InputConnection ic = getCurrentInputConnection();
        if (ic == null) return;
        if (text == null || text.isEmpty()) {
            clearComposingPreview();
            return;
        }
        if (!composingActive) {
            CharSequence before = ic.getTextBeforeCursor(2, 0);
            composingLeadingSpace = before != null && before.length() > 0
                    && !Character.isWhitespace(before.charAt(before.length() - 1));
        }
        char first = text.charAt(0);
        boolean startsWithPunct = (first == '\n' || first == ',' || first == '.'
                || first == '।' || first == '?' || first == '!' || first == ':'
                || first == ';' || first == ')');
        boolean addSpace = composingLeadingSpace && !startsWithPunct;
        boolean ok = ic.setComposingText((addSpace ? " " : "") + text, 1);
        composingActive = ok;
        VaaniLogger.text("COMPOSE", "ok=" + ok
                + " leadSpace=" + addSpace
                + " text=" + VaaniLogger.describeText(text, isPasswordField));
    }

    private void clearComposingPreview() {
        if (!composingActive) {
            composingLeadingSpace = false;
            return;
        }
        InputConnection ic = getCurrentInputConnection();
        composingActive = false;
        composingLeadingSpace = false;
        if (ic == null) return;
        // Erase the active composing span instead of finalizing it permanently
        ic.beginBatchEdit();
        boolean cleared = ic.setComposingText("", 1);
        boolean finished = ic.finishComposingText();
        ic.endBatchEdit();
        VaaniLogger.text("COMPOSE_CLEAR", "cleared=" + cleared + " finished=" + finished);
    }

    private void commitDirectText(String text) {
        clearComposingPreview();
        InputConnection ic = getCurrentInputConnection();
        if (ic == null) return;
        ic.commitText(text, 1);
        feedback.vibrateKey(prefs.isHapticEnabled());
    }

    private void performImeDoneAction() {
        clearComposingPreview();
        InputConnection ic = getCurrentInputConnection();
        if (ic == null) return;
        if (currentImeAction != EditorInfo.IME_ACTION_NONE
                && currentImeAction != EditorInfo.IME_ACTION_UNSPECIFIED) {
            ic.performEditorAction(currentImeAction);
        } else {
            ic.sendKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER));
            ic.sendKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ENTER));
        }
    }

    private void attachHoldToTalkBehavior(View button, String sourceTag, Runnable onTap) {
        button.setOnClickListener(v -> {
            if (pushToTalkActive) {
                // Safety hatch if TalkBack action menu triggered long-click without ACTION_UP
                stopPushToTalk("tap-release");
                return;
            }
            if (System.currentTimeMillis() - lastPttReleaseMs < 400L) {
                return;
            }
            onTap.run();
        });
        button.setOnLongClickListener(v -> {
            if (isPasswordField) {
                announceSmart("Voice typing is disabled in password fields for privacy.");
                return true;
            }
            if (!prefs.isUseVoiceTyping()) {
                announceSmart("Voice typing is turned off in settings.");
                return true;
            }
            if (pushToTalkActive) {
                return true;
            }
            if (voiceController.isListening()) {
                voiceController.stop();
                feedback.vibrateMicStop(prefs.isHapticEnabled());
                feedback.playMicStopCue(prefs.isSoundCuesEnabled());
                announceSmart(isHindiAnn() ? "वॉइस टाइपिंग रुक गई" : "Voice typing stopped");
                updateMicButtonOnly();
                return true;
            }
            startPushToTalk(sourceTag);
            return true;
        });
        button.setOnTouchListener((v, event) -> {
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                if (pushToTalkActive) {
                    stopPushToTalk(action == MotionEvent.ACTION_UP ? "touch-up" : "touch-cancel");
                }
            }
            // Always return false so Android's click, long-click, ripple & TalkBack work normally
            return false;
        });
    }

    private void startPushToTalk(String sourceTag) {
        closeQuickToolsIfOpen();
        if (!voicePanelVisible) {
            voicePanelVisible = true;
            keysContainer.setVisibility(View.GONE);
            voicePanel.setVisibility(View.VISIBLE);
        }
        pushToTalkActive = true;
        pttAwaitingReleaseFlush = false;
        pttStartMs = System.currentTimeMillis();
        voiceController.setPushToTalkMode(true);
        startVoiceIfAllowed();
        if (!voiceController.isListening()) {
            pushToTalkActive = false;
            voiceController.setPushToTalkMode(false);
            return;
        }
        VaaniLogger.voice("PTT_START", "src=" + sourceTag + " seg=" + voiceController.isSegmentedActive());
        updateMicButtonOnly();
        updateVoicePanelVisualState(true,
                voiceController.isSegmentedActive()
                        ? "HD Hold & speak — release to insert"
                        : "Hold & speak — release to insert");
    }

    private void stopPushToTalk(String reason) {
        if (!pushToTalkActive) return;
        long heldMs = Math.max(0L, System.currentTimeMillis() - pttStartMs);
        boolean wasSeg = voiceController.isSegmentedActive();
        pushToTalkActive = false;
        pttAwaitingReleaseFlush = true;
        lastPttReleaseMs = System.currentTimeMillis();
        handler.removeCallbacks(pendingFlushRunnable);
        VaaniLogger.voice("PTT_RELEASE", "reason=" + reason + " heldMs=" + heldMs + " seg=" + wasSeg);
        feedback.vibrateMicStop(prefs.isHapticEnabled());
        feedback.playMicStopCue(prefs.isSoundCuesEnabled());
        if (voiceController.isListening()) {
            updateVoicePanelVisualState(false, "Finishing & inserting text…");
            updateMicButtonOnly();
        }
        voiceController.stop();
    }

    private void onMicToolbarClicked() {
        closeQuickToolsIfOpen();
        if (isPasswordField) {
            announceSmart("Voice typing is disabled in password fields for privacy.");
            return;
        }
        if (!prefs.isUseVoiceTyping()) {
            announceSmart("Voice typing is turned off in settings.");
            return;
        }
        if (voiceController.isListening()) {
            voiceController.stop();
        } else {
            voiceController.setPushToTalkMode(false);
            if (!voicePanelVisible) {
                voicePanelVisible = true;
                keysContainer.setVisibility(View.GONE);
                voicePanel.setVisibility(View.VISIBLE);
            }
            startVoiceIfAllowed();
        }
        // Update mic button in-place so TalkBack focus stays steady
        updateMicButtonOnly();
    }

    private void toggleVoiceImmediately() {
        closeQuickToolsIfOpen();
        if (isPasswordField) {
            announceSmart("Voice typing is disabled in password fields for privacy.");
            return;
        }
        if (!prefs.isUseVoiceTyping()) {
            announceSmart("Voice typing is turned off in settings.");
            return;
        }
        if (!voicePanelVisible) {
            voicePanelVisible = true;
            keysContainer.setVisibility(View.GONE);
            voicePanel.setVisibility(View.VISIBLE);
        }
        if (voiceController.isListening()) {
            voiceController.stop();
            feedback.vibrateMicStop(prefs.isHapticEnabled());
            feedback.playMicStopCue(prefs.isSoundCuesEnabled());
            announceSmart(isHindiAnn() ? "वॉइस टाइपिंग रुक गई" : "Voice typing stopped");
        } else {
            voiceController.setPushToTalkMode(false);
            startVoiceIfAllowed();
        }
        // Update mic button in-place so TalkBack focus stays steady
        updateMicButtonOnly();
    }

    private void startVoiceIfAllowed() {
        handler.removeCallbacks(pendingFlushRunnable);
        dictationBuffer.resetSession();
        composingActive = false;
        composingLeadingSpace = false;
        if (voicePopupBtn != null) {
            voicePopupBtn.setText("🎙 Popup Mic (Single Sentence)");
            voicePopupBtn.setBackground(makeKeyBg(palette.specialKeyBg, palette.keyPressedBg, palette.keyBorder, 8));
            voicePopupBtn.setTextColor(palette.specialKeyText);
        }
        syncVoiceConfig();
        boolean started = voiceController.start();
        if (started) {
            feedback.vibrateMicStart(prefs.isHapticEnabled());
            feedback.playMicStartCue(prefs.isSoundCuesEnabled());
            lastPartialText = "";
            if (voicePreviewText != null) {
                voicePreviewText.setText("Speak naturally… (e.g. \"मुझे Android phone चाहिए\")");
            }
        }
    }

    private void openPopupMicFallback() {
        if (isPasswordField) {
            announceSmart("Voice typing is disabled in password fields for privacy.");
            return;
        }
        if (voiceController != null && voiceController.isListening()) {
            voiceController.stop();
        }
        Intent intent = new Intent(this, VoiceCaptureActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        intent.putExtra(VoiceCaptureActivity.EXTRA_LOCALE, voiceController.getActiveLocale());
        intent.putExtra(VoiceCaptureActivity.EXTRA_PREFER_OFFLINE, prefs.isPreferOffline());
        intent.putExtra(VoiceCaptureActivity.EXTRA_AUTO_FORMATTING, prefs.isAutoPunctuation());
        intent.putExtra(VoiceCaptureActivity.EXTRA_SILENCE_MS, (long) prefs.getPauseToleranceMs());
        VaaniLogger.popup("OPEN_FALLBACK", "locale=" + voiceController.getActiveLocale()
                + " offline=" + prefs.isPreferOffline()
                + " pauseMs=" + prefs.getPauseToleranceMs());
        try {
            startActivity(intent);
        } catch (RuntimeException e) {
            VaaniLogger.error("POPUP_ERR", "startActivity failed: " + e.getMessage());
            updateVoicePanelVisualState(false, "Could not open Popup Mic: " + e.getMessage());
            announceSmart("Could not open Popup Mic.");
        }
    }

    private void showKeyboardPanel() {
        if (voiceController.isListening()) {
            voiceController.stop();
        }
        clearComposingPreview();
        voicePanelVisible = false;
        voicePanel.setVisibility(View.GONE);
        keysContainer.setVisibility(View.VISIBLE);
        rebuildToolbarAndStrip();
        announceSmart(isHindiAnn() ? "कीबोर्ड कीज़ चालू" : "Keyboard keys shown");
    }

    private void switchLanguage(String langId) {
        prefs.setActiveLanguage(langId);
        currentLayer = KeyLayer.ALPHA_NORMAL;
        capsLock = false;
        VaaniLogger.ime("LANG_SWITCH", "lang=" + langId + " mode=" + prefs.getScriptMode().name());
        syncVoiceConfig();
        rebuildAll();
        feedback.vibrateKey(prefs.isHapticEnabled());
        LanguageProfile lp = LanguageProfile.getById(langId);
        announceSmart(isHindiAnn()
                ? "भाषा बदली गई: " + lp.nativeName
                : "Switched to " + lp.getDisplayLabel());
    }

    private void cycleNextLanguage() {
        List<String> enabled = prefs.getEnabledLanguages();
        if (enabled.size() <= 1) return;
        int idx = enabled.indexOf(prefs.getActiveLanguage());
        int nextIdx = (idx + 1) % enabled.size();
        switchLanguage(enabled.get(nextIdx));
    }

    private void updateVoicePanelMeta() {
        if (voiceMetaText == null) return;
        LanguageProfile lp = LanguageProfile.getById(prefs.getActiveLanguage());
        voiceMetaText.setText("Language: " + lp.getDisplayLabel()
                + "  •  " + shortModeLabel(prefs.getScriptMode())
                + (prefs.isPreferOffline() ? "  •  Offline" : ""));
        voiceMetaText.setTextColor(palette.secondaryText);
        voiceStatusText.setTextColor(palette.keyText);
        voicePreviewText.setTextColor(palette.keyText);
        voicePreviewText.setBackground(makeRoundedBg(palette.keyBg, palette.keyBorder, 10, 1));
    }

    private void updateVoicePanelVisualState(boolean listening, String status) {
        if (voiceBigMicBtn == null || voiceStatusText == null) return;
        voiceStatusText.setText(status);
        if (pushToTalkActive) {
            voiceBigMicBtn.setText("🎙  Release to Insert Text");
            voiceBigMicBtn.setBackground(makeKeyBg(palette.micActiveBg, palette.micActiveBg, palette.focusBorder, 14));
            voiceBigMicBtn.setTextColor(palette.micActiveText);
            voiceBigMicBtn.setContentDescription(isHindiAnn()
                    ? "रिकॉर्डिंग चालू है। बोलते रहें, छोड़ने पर पूरा टेक्स्ट लिखा जाएगा।"
                    : "Recording while held. Keep speaking and release to insert text.");
        } else if (listening) {
            voiceBigMicBtn.setText("⏹  Tap to Stop Listening");
            voiceBigMicBtn.setBackground(makeKeyBg(palette.micActiveBg, palette.micActiveBg, palette.focusBorder, 14));
            voiceBigMicBtn.setTextColor(palette.micActiveText);
            voiceBigMicBtn.setContentDescription(isHindiAnn()
                    ? "वॉइस टाइपिंग चल रही है। रोकने के लिए डबल टैप करें।"
                    : "Listening actively. Double tap to stop voice typing.");
        } else {
            LanguageProfile lp = LanguageProfile.getById(prefs.getActiveLanguage());
            voiceBigMicBtn.setText("🎤  Tap or Hold to Speak (" + lp.nativeName + ")");
            voiceBigMicBtn.setBackground(makeKeyBg(palette.accentBg, palette.keyPressedBg, palette.focusBorder, 14));
            voiceBigMicBtn.setTextColor(palette.accentText);
            voiceBigMicBtn.setContentDescription(isHindiAnn()
                    ? lp.nativeName + " में बोलने के लिए डबल टैप करें, या बोलते समय डबल टैप करके दबाए रखें।"
                    : "Voice ready in " + lp.englishName + ". Double tap for continuous mode, or double tap and hold while speaking.");
        }
    }

    private void showAlternatePopup(View anchor, String[] alts) {
        dismissAltPopup();
        LinearLayout container = new LinearLayout(this);
        container.setOrientation(LinearLayout.HORIZONTAL);
        container.setPadding(dp(6), dp(6), dp(6), dp(6));
        container.setBackground(makeRoundedBg(palette.toolbarBg, palette.focusBorder, 10, 2));

        for (String alt : alts) {
            Button b = new Button(this);
            b.setAllCaps(false);
            b.setText(alt);
            b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
            b.setTextColor(palette.keyText);
            b.setMinWidth(dp(48));
            b.setMinimumHeight(dp(48));
            b.setBackground(makeKeyBg(palette.keyBg, palette.keyPressedBg, palette.keyBorder, 8));
            b.setContentDescription(LanguageProfile.getSpokenName(alt, isHindiAnn()));
            b.setOnClickListener(v -> {
                onCharKeyPressed(alt);
                dismissAltPopup();
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(48), dp(48));
            lp.setMargins(dp(3), 0, dp(3), 0);
            container.addView(b, lp);
        }

        altPopup = new PopupWindow(container,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                true);
        altPopup.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        altPopup.setOutsideTouchable(true);
        altPopup.setElevation(dp(8));
        altPopup.showAsDropDown(anchor, 0, -anchor.getHeight() - dp(62));
    }

    private void dismissAltPopup() {
        if (altPopup != null) {
            try {
                altPopup.dismiss();
            } catch (RuntimeException ignored) {
            }
            altPopup = null;
        }
    }

    private void stopBackspaceRepeat() {
        if (backspaceRepeatRunnable != null) {
            handler.removeCallbacks(backspaceRepeatRunnable);
            backspaceRepeatRunnable = null;
        }
    }

    private void openCompanionApp() {
        Intent intent = new Intent(this, MainActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        startActivity(intent);
    }

    private void openLogViewer() {
        feedback.vibrateKey(prefs.isHapticEnabled());
        if (voiceController != null && voiceController.isListening()) {
            voiceController.stop();
        }
        VaaniLogger.ime("OPEN_LOG_VIEWER", "Flushing logs before launching LogActivity");
        VaaniLogger.flush(350L);
        Intent intent = new Intent(this, LogActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            startActivity(intent);
        } catch (RuntimeException e) {
            VaaniLogger.error("LOG_OPEN", "Failed to open LogActivity: " + e.getMessage());
            announceSmart("Could not open diagnostic logs.");
        }
    }

    private void attachOptionalLiftToType(View btn, Runnable action) {
        btn.setOnHoverListener((v, event) -> {
            if (!prefs.isLiftToType() || !feedback.isTalkBackActive()) {
                return false;
            }
            if (event.getAction() == MotionEvent.ACTION_HOVER_EXIT) {
                float x = event.getX();
                float y = event.getY();
                if (x >= 0 && x <= v.getWidth() && y >= 0 && y <= v.getHeight()) {
                    action.run();
                }
            }
            return false;
        });
    }

    private void announceSmart(String message) {
        if (rootLayout == null) return;
        feedback.announce(
                rootLayout,
                message,
                voiceController != null && voiceController.isListening(),
                prefs.isSilenceTalkBackDuringMic()
        );
    }

    private boolean isHindiAnn() {
        return prefs.isHindiAnnouncements();
    }

    private Button createToolbarButton(String label, int fixedWidthPx, float weight) {
        Button btn = new Button(this);
        btn.setAllCaps(false);
        btn.setText(label);
        btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        btn.setTypeface(Typeface.DEFAULT_BOLD);
        btn.setMinimumHeight(dp(44));
        btn.setPadding(dp(8), dp(2), dp(8), dp(2));
        btn.setSingleLine(true);
        btn.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams lp;
        if (fixedWidthPx > 0) {
            lp = new LinearLayout.LayoutParams(fixedWidthPx, dp(44));
        } else {
            lp = new LinearLayout.LayoutParams(0, dp(44), weight);
        }
        lp.setMargins(dp(3), 0, dp(3), 0);
        btn.setLayoutParams(lp);
        return btn;
    }

    private Button createKeyButton(String label, boolean isSpecial, float weight, int heightPx, int fontSizeSp) {
        Button btn = new Button(this);
        btn.setAllCaps(false);
        btn.setText(label);
        btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, fontSizeSp);
        btn.setPadding(0, 0, 0, 0);
        btn.setMinimumWidth(0);
        btn.setMinimumHeight(heightPx);
        btn.setSingleLine(true);
        btn.setIncludeFontPadding(false);
        btn.setGravity(Gravity.CENTER);
        btn.setTextColor(isSpecial ? palette.specialKeyText : palette.keyText);
        btn.setBackground(makeKeyBg(
                isSpecial ? palette.specialKeyBg : palette.keyBg,
                palette.keyPressedBg,
                palette.keyBorder,
                7));
        btn.setFocusable(true);
        btn.setSoundEffectsEnabled(false);
        btn.setHapticFeedbackEnabled(false);
        if (isSpecial) {
            btn.setTypeface(Typeface.DEFAULT_BOLD);
        }

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, heightPx, weight);
        lp.setMargins(dp(2), dp(3), dp(2), dp(3));
        btn.setLayoutParams(lp);
        return btn;
    }

    private Button createVoiceActionBtn(String label, String contentDesc, View.OnClickListener listener) {
        Button btn = new Button(this);
        btn.setAllCaps(false);
        btn.setText(label);
        btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        btn.setTypeface(Typeface.DEFAULT_BOLD);
        btn.setTextColor(palette.specialKeyText);
        btn.setBackground(makeKeyBg(palette.specialKeyBg, palette.keyPressedBg, palette.keyBorder, 8));
        btn.setContentDescription(contentDesc);
        btn.setMinHeight(dp(48));
        btn.setOnClickListener(v -> {
            feedback.vibrateKey(prefs.isHapticEnabled());
            listener.onClick(v);
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(48), 1f);
        lp.setMargins(dp(3), dp(2), dp(3), dp(2));
        btn.setLayoutParams(lp);
        return btn;
    }

    private StateListDrawable makeKeyBg(int normalColor, int pressedColor, int borderColor, int radiusDp) {
        StateListDrawable sld = new StateListDrawable();
        boolean bordered = prefs == null || prefs.isShowKeyBorders();
        // Visible high-contrast focus ring for TalkBack & Switch Access
        sld.addState(new int[]{android.R.attr.state_focused},
                makeRoundedBg(pressedColor, palette.focusBorder, radiusDp, 3));
        sld.addState(new int[]{android.R.attr.state_pressed},
                makeRoundedBg(pressedColor, palette.focusBorder, radiusDp, 2));
        sld.addState(new int[]{},
                makeRoundedBg(normalColor, bordered ? borderColor : android.graphics.Color.TRANSPARENT, radiusDp, bordered ? 1 : 0));
        return sld;
    }

    private GradientDrawable makeRoundedBg(int fill, int stroke, int radiusDp, int strokeDp) {
        GradientDrawable gd = new GradientDrawable();
        gd.setShape(GradientDrawable.RECTANGLE);
        gd.setColor(fill);
        gd.setCornerRadius(dp(radiusDp));
        gd.setStroke(dp(strokeDp), stroke);
        return gd;
    }

    private static boolean checkPasswordField(EditorInfo info) {
        if (info == null) return false;
        int variation = info.inputType & InputType.TYPE_MASK_VARIATION;
        int typeClass = info.inputType & InputType.TYPE_MASK_CLASS;
        if (typeClass == InputType.TYPE_CLASS_TEXT) {
            return variation == InputType.TYPE_TEXT_VARIATION_PASSWORD
                    || variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
                    || variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD;
        }
        if (typeClass == InputType.TYPE_CLASS_NUMBER) {
            return variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD;
        }
        return false;
    }

    private static int resolveImeAction(EditorInfo info) {
        if (info == null) return EditorInfo.IME_ACTION_NONE;
        if ((info.imeOptions & EditorInfo.IME_FLAG_NO_ENTER_ACTION) != 0) {
            return EditorInfo.IME_ACTION_NONE;
        }
        return info.imeOptions & EditorInfo.IME_MASK_ACTION;
    }

    private String getImeActionLabel(int action) {
        switch (action) {
            case EditorInfo.IME_ACTION_SEND: return "Send";
            case EditorInfo.IME_ACTION_SEARCH: return "Search";
            case EditorInfo.IME_ACTION_GO: return "Go";
            case EditorInfo.IME_ACTION_NEXT: return "Next";
            case EditorInfo.IME_ACTION_DONE: return "Done";
            default: return "↵";
        }
    }

    private String getImeActionTalkBackLabel(int action) {
        switch (action) {
            case EditorInfo.IME_ACTION_SEND: return "Send";
            case EditorInfo.IME_ACTION_SEARCH: return "Search";
            case EditorInfo.IME_ACTION_GO: return "Go";
            case EditorInfo.IME_ACTION_NEXT: return "Next field";
            case EditorInfo.IME_ACTION_DONE: return "Done";
            default: return isHindiAnn() ? "नई लाइन" : "New line";
        }
    }

    private String describeScriptMode(ScriptSeparatorEngine.ScriptMode mode) {
        switch (mode) {
            case MIXED:
                return isHindiAnn()
                        ? "मिक्स स्क्रिप्ट मोड: भारतीय शब्द अपनी भाषा में और अंग्रेजी शब्द English में"
                        : "Mixed script mode: native words in native script and English words in Latin script";
            case PURE_NATIVE:
                return isHindiAnn()
                        ? "शुद्ध भाषा मोड: केवल चुनी हुई भाषा की लिपि"
                        : "Pure native mode: strictly selected language script";
            default:
                return isHindiAnn()
                        ? "केवल अंग्रेजी मोड"
                        : "Pure English mode";
        }
    }

    private String shortModeLabel(ScriptSeparatorEngine.ScriptMode mode) {
        switch (mode) {
            case MIXED: return "Mixed Script";
            case PURE_NATIVE: return "Pure Native";
            default: return "English Only";
        }
    }

    private LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private LinearLayout.LayoutParams wrapWrap() {
        return new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private LinearLayout.LayoutParams matchWrapWithMargins(int l, int t, int r, int b) {
        LinearLayout.LayoutParams lp = matchWrap();
        lp.setMargins(l, t, r, b);
        return lp;
    }

    private int dp(int value) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, value, getResources().getDisplayMetrics()));
    }

    private void flushPendingSentence(String reason) {
        handler.removeCallbacks(pendingFlushRunnable);
        if (!dictationBuffer.hasPending()) return;
        String pending = dictationBuffer.consumePending();
        if (pending == null || pending.trim().isEmpty()) return;
        VaaniLogger.voice("HOLD_FLUSH", "reason=" + reason + " " + VaaniLogger.describeText(pending, isPasswordField));
        handleFinalVoiceResult(pending, pending, true);
    }

    private void handleFinalVoiceResult(String formattedText, String rawText) {
        handleFinalVoiceResult(formattedText, rawText, false, false);
    }

    private void handleFinalVoiceResult(String formattedText, String rawText, boolean forceCommit) {
        handleFinalVoiceResult(formattedText, rawText, forceCommit, false);
    }

    private void handleFinalVoiceResult(String formattedText, String rawText, boolean forceCommit, boolean isRescue) {
        if (isPasswordField) {
            handler.removeCallbacks(pendingFlushRunnable);
            dictationBuffer.consumePending();
            clearComposingPreview();
            return;
        }
        Map<String, String> customDict = prefs.getCustomDictionary();

        boolean holdAll = !forceCommit && (pushToTalkActive || pttAwaitingReleaseFlush);

        // Check top utterance (punctuation-stripped) for spoken control/edit commands.
        // Never execute destructive commands on an unconfirmed auto-rescued partial fragment or during Hold-to-Talk.
        VoiceCommandProcessor.Result rawCheck = VoiceCommandProcessor.processUtterance(
                rawText,
                prefs.getActiveLanguage(),
                prefs.getScriptMode(),
                !isRescue && !holdAll && prefs.isVoiceCommandsEnabled(),
                false,
                prefs.isUsePurnaViram(),
                false,
                false,
                customDict);

        boolean isCommand = !isRescue && !holdAll
                && rawCheck.action != VoiceCommandProcessor.Action.COMMIT_TEXT
                && rawCheck.action != VoiceCommandProcessor.Action.NONE;

        String textToProcess = formattedText;
        if (!isCommand) {
            boolean waitFull = prefs.isWaitForCompleteSentence() && prefs.isContinuousVoice();
            if (holdAll) {
                String mergedRaw = dictationBuffer.appendPendingChunk(formattedText);
                if (mergedRaw.isEmpty()) {
                    VaaniLogger.text("DEDUP_DROP", "Duplicate PTT chunk dropped: "
                            + VaaniLogger.describeText(formattedText, isPasswordField));
                    return;
                }
                handler.removeCallbacks(pendingFlushRunnable);
                voiceController.setFastRestartForHold(true);
                String preview = ScriptSeparatorEngine.process(
                        mergedRaw,
                        prefs.getActiveLanguage(),
                        prefs.getScriptMode(),
                        customDict,
                        prefs.isUsePurnaViram());
                VaaniLogger.voice("PTT_HOLD", "buffered " + VaaniLogger.describeText(mergedRaw, isPasswordField));
                if (voicePreviewText != null) {
                    voicePreviewText.setText((pttAwaitingReleaseFlush ? "⏳ Finishing… " : "🎙 Hold… ") + preview);
                }
                showLiveComposingPreview(preview);
                return;
            }
            if (waitFull && !forceCommit) {
                String mergedRaw = dictationBuffer.appendPendingChunk(formattedText);
                if (mergedRaw.isEmpty()) {
                    VaaniLogger.text("DEDUP_DROP", "Duplicate held chunk dropped: "
                            + VaaniLogger.describeText(formattedText, isPasswordField));
                    clearComposingPreview();
                    return;
                }
                if (DictationSessionBuffer.shouldHoldChunk(mergedRaw)) {
                    voiceController.setFastRestartForHold(true);
                    handler.removeCallbacks(pendingFlushRunnable);
                    handler.postDelayed(pendingFlushRunnable, PENDING_FLUSH_TIMEOUT_MS);
                    String separated = ScriptSeparatorEngine.process(
                            mergedRaw,
                            prefs.getActiveLanguage(),
                            prefs.getScriptMode(),
                            customDict,
                            prefs.isUsePurnaViram(),
                            dictationBuffer.shouldCapitalizeNextChunk());
                    String preview = dictationBuffer.previewWithoutOverlap(separated);
                    VaaniLogger.voice("HOLD", "waiting for full sentence "
                            + VaaniLogger.describeText(mergedRaw, isPasswordField));
                    if (voicePreviewText != null && !preview.isEmpty()) {
                        voicePreviewText.setText("⏳ " + preview + " …");
                    }
                    showLiveComposingPreview(preview);
                    return;
                }
                // Sentence looks complete — consume the entire merged utterance and process as one!
                handler.removeCallbacks(pendingFlushRunnable);
                textToProcess = dictationBuffer.consumePending();
            } else if (dictationBuffer.hasPending()) {
                // Force commit (e.g. stop/silence/popup): merge with any held sentence so nothing is lost
                handler.removeCallbacks(pendingFlushRunnable);
                textToProcess = dictationBuffer.appendPendingChunk(formattedText);
                dictationBuffer.consumePending();
            }
        } else {
            // Standalone voice command arrived
            if (rawCheck.action == VoiceCommandProcessor.Action.CLEAR_ALL) {
                handler.removeCallbacks(pendingFlushRunnable);
                dictationBuffer.resetSession();
            } else if (rawCheck.action != VoiceCommandProcessor.Action.UNDO
                    && rawCheck.action != VoiceCommandProcessor.Action.DELETE_LAST_WORD) {
                flushPendingSentence("before-cmd-" + rawCheck.action.name());
            }
        }

        VoiceCommandProcessor.Result res;
        if (isCommand) {
            res = rawCheck;
        } else {
            res = VoiceCommandProcessor.processUtterance(
                    textToProcess,
                    prefs.getActiveLanguage(),
                    prefs.getScriptMode(),
                    !isRescue && prefs.isVoiceCommandsEnabled(),
                    prefs.isSmartPunctuation(),
                    prefs.isUsePurnaViram(),
                    !isRescue && prefs.isAutoPunctuation(),
                    prefs.isCleanFillers(),
                    dictationBuffer.shouldCapitalizeNextChunk(),
                    customDict);
        }

        if (res.action != VoiceCommandProcessor.Action.COMMIT_TEXT) {
            VaaniLogger.text(res.action == VoiceCommandProcessor.Action.NONE ? "VOICE_NONE" : "CMD",
                    "action=" + res.action.name()
                            + " lang=" + prefs.getActiveLanguage()
                            + " input=" + VaaniLogger.describeText(textToProcess, isPasswordField));
        }

        switch (res.action) {
            case COMMIT_TEXT:
                String deduped = dictationBuffer.deduplicateAndRecord(res.text);
                VaaniLogger.text("PIPELINE", "lang=" + prefs.getActiveLanguage()
                        + " mode=" + prefs.getScriptMode().name()
                        + " force=" + forceCommit
                        + " rescue=" + isRescue
                        + " raw=" + VaaniLogger.describeText(textToProcess, isPasswordField)
                        + " proc=" + VaaniLogger.describeText(res.text, isPasswordField)
                        + " dedup=" + VaaniLogger.describeText(deduped, isPasswordField));
                if (!deduped.isEmpty()) {
                    commitDictatedText(deduped);
                    feedback.playChunkCommitCue(prefs.isSoundCuesEnabled());
                    if (voicePreviewText != null) {
                        voicePreviewText.setText("✓ " + deduped);
                    }
                } else {
                    VaaniLogger.text("DEDUP_DROP", "Duplicate echo dropped: "
                            + VaaniLogger.describeText(res.text, isPasswordField));
                    clearComposingPreview();
                }
                break;
            case DELETE_LAST_WORD:
                clearComposingPreview();
                deleteLastWord();
                break;
            case CLEAR_ALL:
                dictationBuffer.resetSession();
                clearComposingPreview();
                clearAllText();
                break;
            case UNDO:
                clearComposingPreview();
                performUndo();
                break;
            case NEW_LINE:
                clearComposingPreview();
                commitDirectText("\n");
                break;
            case SPACE:
                clearComposingPreview();
                commitDirectText(" ");
                break;
            case SEND_ACTION:
                clearComposingPreview();
                performImeDoneAction();
                break;
            case SWITCH_LANGUAGE:
                clearComposingPreview();
                if (res.targetLanguageId != null) {
                    switchLanguage(res.targetLanguageId);
                }
                break;
            case SWITCH_MODE:
                clearComposingPreview();
                if (res.targetMode != null) {
                    prefs.setScriptMode(res.targetMode);
                    syncVoiceConfig();
                    rebuildAll();
                    announceSmart(res.feedback);
                }
                break;
            case STOP_LISTENING:
                clearComposingPreview();
                voiceController.stop();
                feedback.vibrateMicStop(prefs.isHapticEnabled());
                feedback.playMicStopCue(prefs.isSoundCuesEnabled());
                announceSmart(res.feedback);
                break;
            default:
                clearComposingPreview();
                break;
        }
    }

    private final class VoiceListenerImpl implements VoiceTypingController.Listener {

        @Override
        public void onStateChanged(boolean listening, String statusMessage) {
            if (!listening) {
                boolean wasPtt = pushToTalkActive || pttAwaitingReleaseFlush;
                pushToTalkActive = false;
                pttAwaitingReleaseFlush = false;
                flushPendingSentence(wasPtt ? "ptt-release" : "state-idle");
                clearComposingPreview();
            }
            updateVoicePanelVisualState(listening, statusMessage);
            // Update mic button in-place so TalkBack focus is NOT lost mid-dictation
            updateMicButtonOnly();
        }

        @Override
        public void onSilencePause() {
            if (pushToTalkActive || pttAwaitingReleaseFlush) {
                return;
            }
            flushPendingSentence("silence-pause");
        }

        @Override
        public void onRmsChanged(float normalizedLevel) {
            if (voiceLevelBar != null) {
                voiceLevelBar.setProgress(Math.round(normalizedLevel * 100f));
            }
        }

        @Override
        public void onPartialResult(String partialText) {
            handler.removeCallbacks(pendingFlushRunnable);
            lastPartialText = partialText;
            dictationBuffer.updatePartial(partialText);
            String combined = dictationBuffer.previewWithPartial(partialText);
            String separated = ScriptSeparatorEngine.process(
                    combined,
                    prefs.getActiveLanguage(),
                    prefs.getScriptMode(),
                    prefs.getCustomDictionary(),
                    prefs.isUsePurnaViram(),
                    dictationBuffer.shouldCapitalizeNextChunk());
            String preview = dictationBuffer.previewWithoutOverlap(separated);
            if (voicePreviewText != null && !preview.isEmpty()) {
                if (pushToTalkActive) {
                    voicePreviewText.setText("🎙 Hold… " + preview);
                } else {
                    voicePreviewText.setText(dictationBuffer.hasPending() ? ("⏳ " + preview) : preview);
                }
            }
            // Write deduplicated live preview straight into target app via composing span (TalkBack-safe)
            showLiveComposingPreview(preview);
        }

        @Override
        public void onRescuePartial(String partialText) {
            if (partialText == null || partialText.trim().isEmpty()) {
                if (!pushToTalkActive && !pttAwaitingReleaseFlush) {
                    flushPendingSentence("rescue-empty");
                }
                return;
            }
            VaaniLogger.voice("RESCUE_DISPATCH", VaaniLogger.describeText(partialText, isPasswordField));
            if (pushToTalkActive || pttAwaitingReleaseFlush) {
                // Keep buffered until onStateChanged(false) flushes everything once cleanly
                dictationBuffer.appendPendingChunk(partialText);
                return;
            }
            handleFinalVoiceResult(partialText, partialText, true, true);
        }

        @Override
        public void onFinalResult(String formattedText, String rawText) {
            handleFinalVoiceResult(formattedText, rawText, false, false);
        }

        @Override
        public void onLanguageDetected(String languageTag) {
            if (voiceMetaText != null && languageTag != null && !languageTag.isEmpty()) {
                LanguageProfile lp = LanguageProfile.getById(prefs.getActiveLanguage());
                voiceMetaText.setText("Detected: " + languageTag
                        + "  •  " + lp.nativeName
                        + "  •  " + shortModeLabel(prefs.getScriptMode()));
            }
        }

        @Override
        public void onError(String message, boolean suggestPopupFallback) {
            VaaniLogger.error("VOICE_UI_ERR", "popupFallback=" + suggestPopupFallback + " msg=" + message);
            pushToTalkActive = false;
            pttAwaitingReleaseFlush = false;
            flushPendingSentence("error");
            clearComposingPreview();
            feedback.vibrateError(prefs.isHapticEnabled());
            feedback.playErrorCue(prefs.isSoundCuesEnabled());
            updateVoicePanelVisualState(false, message);
            updateMicButtonOnly();
            if (voicePopupBtn != null && suggestPopupFallback) {
                voicePopupBtn.setBackground(makeKeyBg(palette.accentBg, palette.keyPressedBg, palette.focusBorder, 8));
                voicePopupBtn.setTextColor(palette.accentText);
                voicePopupBtn.setText("🎙 Tap Here: Popup Mic (Always Works)");
            }
            announceSmart(message);
        }

        @Override
        public void onPermissionMissing() {
            VaaniLogger.error("VOICE_UI_PERM", "Microphone permission missing; opening setup");
            pushToTalkActive = false;
            pttAwaitingReleaseFlush = false;
            handler.removeCallbacks(pendingFlushRunnable);
            dictationBuffer.resetSession();
            clearComposingPreview();
            updateVoicePanelVisualState(false, "Microphone permission required. Opening VaaniKey setup…");
            updateMicButtonOnly();
            announceSmart("Microphone permission is required for voice typing. Opening setup.");
            openCompanionApp();
        }
    }
}
