package in.vaanikey.ime;

import android.Manifest;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.RecognitionListener;
import android.speech.RecognitionService;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;

import java.util.ArrayList;
import java.util.List;

/**
 * Hardened multi-tier SpeechRecognizer controller for Android InputMethodServices:
 *
 * 1. Never passes forbidden EXTRA_CALLING_PACKAGE (fixes ERROR_CLIENT / ERROR_INSUFFICIENT_PERMISSIONS).
 * 2. Keeps risky EXTRA_ENABLE_LANGUAGE_SWITCH opt-in (requires offline packs on Android 14+).
 * 3. Uses clean cancel() + full destroy/recreate on errors (avoids ERROR_RECOGNIZER_BUSY races).
 * 4. Automatic multi-tier fallback:
 *      Tier 0: Preferred engine / System default with API 33+ EXTRA_ENABLE_FORMATTING
 *      Tier 1: Same engine with bare-minimum safe RecognizerIntent (zero extra flags)
 *      Tier 2: Alternate installed RecognitionService (e.g. Google TTS / Google App)
 *      Tier 3: Android 12+ on-device recognizer (createOnDeviceSpeechRecognizer)
 *      Tier 4: Signals IME to offer/launch foreground VoiceCaptureActivity popup fallback
 */
public final class VoiceTypingController {

    public interface Listener {
        void onStateChanged(boolean listening, String statusMessage);
        void onRmsChanged(float normalizedLevel);
        void onPartialResult(String partialText);
        void onRescuePartial(String partialText);
        void onFinalResult(String formattedText, String rawText);
        void onLanguageDetected(String languageTag);
        void onError(String message, boolean suggestPopupFallback);
        void onPermissionMissing();
    }

    public static final class EngineInfo {
        public final String label;
        public final String componentFlat;

        public EngineInfo(String label, String componentFlat) {
            this.label = label;
            this.componentFlat = componentFlat;
        }
    }

    private final Context context;
    private final Listener listener;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private SpeechRecognizer recognizer;
    private String preferredEngineFlat = "";
    private String activeEngineFlat = "";
    private boolean userWantsListening = false;
    private boolean continuousMode = true;
    private boolean preferOffline = false;
    private boolean enableAutoFormatting = true;
    private boolean enableAutoLangSwitch = false;
    private String activeLocale = "hi-IN";
    private int silenceTimeoutMs = 3500;

    // Multi-tier fallback & partial rescue state
    private boolean useMinimalIntent = false;
    private boolean useOnDeviceRecognizer = false;
    private int altEngineIndex = -1;
    private List<String> alternateEngines = new ArrayList<>();
    private int consecutiveHardErrors = 0;
    private int sameEngineTransientRetries = 0;
    private String lastSessionPartial = "";
    private boolean partialRescuedOrCommitted = false;

    private long sessionStartMs = 0L;
    private int sessionCounter = 0;

    private final Runnable restartRunnable = new Runnable() {
        @Override
        public void run() {
            if (userWantsListening) {
                startSessionInternal();
            }
        }
    };

    public VoiceTypingController(Context context, Listener listener) {
        // Keep the IME service context rather than forcing applicationContext for safer service binding
        this.context = context;
        this.listener = listener;
        VaaniLogger.init(context);
    }

    public static List<EngineInfo> listAvailableEngines(Context context) {
        List<EngineInfo> engines = new ArrayList<>();
        engines.add(new EngineInfo("System Default (Recommended)", ""));
        try {
            PackageManager pm = context.getPackageManager();
            Intent intent = new Intent(RecognitionService.SERVICE_INTERFACE);
            List<ResolveInfo> resolved = pm.queryIntentServices(intent, 0);
            if (resolved != null) {
                for (ResolveInfo ri : resolved) {
                    if (ri.serviceInfo != null) {
                        ComponentName cn = new ComponentName(
                                ri.serviceInfo.packageName, ri.serviceInfo.name);
                        CharSequence appLabel = ri.loadLabel(pm);
                        String display = (appLabel != null && appLabel.length() > 0)
                                ? appLabel.toString() + " (" + ri.serviceInfo.packageName + ")"
                                : ri.serviceInfo.packageName;
                        engines.add(new EngineInfo(display, cn.flattenToString()));
                    }
                }
            }
        } catch (RuntimeException ignored) {
        }
        return engines;
    }

    public static boolean isOnDeviceAvailable(Context context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            try {
                return SpeechRecognizer.isOnDeviceRecognitionAvailable(context);
            } catch (RuntimeException ignored) {
            }
        }
        return false;
    }

    public boolean isListening() {
        return userWantsListening;
    }

    public String getActiveLocale() {
        return activeLocale;
    }

    public String getActiveTierDescription() {
        if (useOnDeviceRecognizer) return "T3:on-device";
        if (altEngineIndex >= 0) return "T2:alt[" + altEngineIndex + "]=" + activeEngineFlat;
        if (useMinimalIntent) return "T1:minimal(" + (activeEngineFlat.isEmpty() ? "default" : activeEngineFlat) + ")";
        return "T0:full(" + (activeEngineFlat.isEmpty() ? "default" : activeEngineFlat) + ")";
    }

    public void configure(
            String locale,
            boolean continuous,
            boolean preferOffline,
            boolean autoFormatting,
            boolean autoLangSwitch,
            String engineComponentFlat,
            int silenceTimeoutMs) {
        String cleanLocale = (locale != null && !locale.isEmpty()) ? locale : "hi-IN";
        String cleanEngine = engineComponentFlat != null ? engineComponentFlat : "";

        boolean localeChanged = !this.activeLocale.equals(cleanLocale);
        boolean engineChanged = !this.preferredEngineFlat.equals(cleanEngine);

        this.activeLocale = cleanLocale;
        this.continuousMode = continuous;
        this.preferOffline = preferOffline;
        this.enableAutoFormatting = autoFormatting;
        this.enableAutoLangSwitch = autoLangSwitch;
        this.silenceTimeoutMs = Math.max(1800, Math.min(6000, silenceTimeoutMs));

        if (engineChanged) {
            this.preferredEngineFlat = cleanEngine;
            this.activeEngineFlat = cleanEngine;
            resetFallbackState();
            destroyRecognizerOnly();
            VaaniLogger.voice("CONFIG", "engine changed -> " + (cleanEngine.isEmpty() ? "<default>" : cleanEngine));
        } else if (localeChanged) {
            resetFallbackState();
            VaaniLogger.voice("CONFIG", "locale changed -> " + cleanLocale);
        }

        if (userWantsListening && (localeChanged || engineChanged)) {
            rescuePartialIfAny("config-change");
            mainHandler.removeCallbacks(restartRunnable);
            destroyRecognizerOnly();
            mainHandler.postDelayed(restartRunnable, 280);
        }
    }

    private void resetFallbackState() {
        this.useMinimalIntent = false;
        this.useOnDeviceRecognizer = false;
        this.altEngineIndex = -1;
        this.consecutiveHardErrors = 0;
        this.sameEngineTransientRetries = 0;
        this.lastSessionPartial = "";
        this.partialRescuedOrCommitted = false;
        this.activeEngineFlat = this.preferredEngineFlat;
        this.alternateEngines.clear();
    }

    private void rescuePartialIfAny(String reason) {
        if (!partialRescuedOrCommitted && !lastSessionPartial.isEmpty()) {
            String rescued = lastSessionPartial;
            partialRescuedOrCommitted = true;
            lastSessionPartial = "";
            VaaniLogger.voice("RESCUE", "reason=" + reason + " text=" + VaaniLogger.describeText(rescued, false));
            listener.onRescuePartial(rescued);
        }
    }

    public boolean start() {
        if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED) {
            VaaniLogger.error("PERM", "RECORD_AUDIO permission missing");
            listener.onPermissionMissing();
            return false;
        }

        refreshAlternateEngines();
        boolean sysAvail = SpeechRecognizer.isRecognitionAvailable(context);
        boolean onDevAvail = isOnDeviceAvailable(context);
        if (preferredEngineFlat.isEmpty()
                && !sysAvail
                && alternateEngines.isEmpty()
                && !onDevAvail) {
            VaaniLogger.error("START", "No speech engine available (sysAvail=false, onDev=false, alts=0)");
            listener.onError("No background speech engine found. Use Popup Mic below.", true);
            return false;
        }

        userWantsListening = true;
        resetFallbackState();
        mainHandler.removeCallbacks(restartRunnable);
        destroyRecognizerOnly();
        VaaniLogger.voice("USER_START", "locale=" + activeLocale
                + " cont=" + continuousMode
                + " offline=" + preferOffline
                + " autoFmt=" + enableAutoFormatting
                + " autoLang=" + enableAutoLangSwitch
                + " silenceMs=" + silenceTimeoutMs
                + " sysAvail=" + sysAvail
                + " onDev=" + onDevAvail
                + " alts=" + alternateEngines.size()
                + " prefEngine=" + (preferredEngineFlat.isEmpty() ? "<default>" : preferredEngineFlat));
        startSessionInternal();
        return true;
    }

    public void stop() {
        VaaniLogger.voice("USER_STOP", "wasListening=" + userWantsListening
                + " hasPartial=" + (!partialRescuedOrCommitted && !lastSessionPartial.isEmpty()));
        userWantsListening = false;
        mainHandler.removeCallbacks(restartRunnable);
        rescuePartialIfAny("user-stop");
        cancelAndDestroy();
        listener.onRmsChanged(0f);
        listener.onStateChanged(false, "Voice paused");
    }

    public void destroy() {
        userWantsListening = false;
        mainHandler.removeCallbacks(restartRunnable);
        rescuePartialIfAny("destroy");
        cancelAndDestroy();
    }

    private void refreshAlternateEngines() {
        alternateEngines.clear();
        List<EngineInfo> all = listAvailableEngines(context);
        // Prefer Google TTS / Google Quick Search Box first if present
        for (EngineInfo info : all) {
            if (info.componentFlat.isEmpty() || info.componentFlat.equals(preferredEngineFlat)) {
                continue;
            }
            if (info.componentFlat.contains("googlequicksearchbox")
                    || info.componentFlat.contains("com.google.android.tts")) {
                alternateEngines.add(0, info.componentFlat);
            } else {
                alternateEngines.add(info.componentFlat);
            }
        }
    }

    private void cancelAndDestroy() {
        if (recognizer != null) {
            try {
                recognizer.cancel();
            } catch (RuntimeException ignored) {
            }
            try {
                recognizer.destroy();
            } catch (RuntimeException ignored) {
            }
            recognizer = null;
        }
    }

    private void destroyRecognizerOnly() {
        if (recognizer != null) {
            try {
                recognizer.destroy();
            } catch (RuntimeException ignored) {
            }
            recognizer = null;
        }
    }

    private void ensureRecognizer() {
        if (recognizer != null) return;

        if (useOnDeviceRecognizer && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                && isOnDeviceAvailable(context)) {
            recognizer = SpeechRecognizer.createOnDeviceSpeechRecognizer(context);
        } else if (activeEngineFlat != null && !activeEngineFlat.isEmpty()) {
            ComponentName customCn = ComponentName.unflattenFromString(activeEngineFlat);
            recognizer = (customCn != null)
                    ? SpeechRecognizer.createSpeechRecognizer(context, customCn)
                    : SpeechRecognizer.createSpeechRecognizer(context);
        } else {
            recognizer = SpeechRecognizer.createSpeechRecognizer(context);
        }
        recognizer.setRecognitionListener(new InternalRecognitionListener());
    }

    private Intent buildRecognitionIntent() {
        Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, activeLocale);
        intent.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);
        intent.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5);

        if (useMinimalIntent) {
            // Bare-minimum maximally compatible intent (still keeps long-pause timeout so sentences aren't cut off)
            intent.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, (long) silenceTimeoutMs);
            return intent;
        }

        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, activeLocale);

        if (preferOffline || useOnDeviceRecognizer) {
            intent.putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true);
        }

        // Android 13+ (API 33): Native unspoken auto-punctuation & capitalization
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && enableAutoFormatting) {
            intent.putExtra(
                    RecognizerIntent.EXTRA_ENABLE_FORMATTING,
                    RecognizerIntent.FORMATTING_OPTIMIZE_QUALITY);
            intent.putExtra(
                    RecognizerIntent.EXTRA_HIDE_PARTIAL_TRAILING_PUNCTUATION,
                    true);
        }

        // Android 14+ (API 34): Opt-in auto language switch (requires downloaded offline packs)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && enableAutoLangSwitch) {
            ArrayList<String> allowed = new ArrayList<>();
            allowed.add(activeLocale);
            if (!"en-IN".equalsIgnoreCase(activeLocale)) allowed.add("en-IN");
            if (!"hi-IN".equalsIgnoreCase(activeLocale)) allowed.add("hi-IN");
            intent.putExtra(RecognizerIntent.EXTRA_ENABLE_LANGUAGE_DETECTION, true);
            intent.putExtra(
                    RecognizerIntent.EXTRA_ENABLE_LANGUAGE_SWITCH,
                    RecognizerIntent.LANGUAGE_SWITCH_BALANCED);
            intent.putStringArrayListExtra(
                    RecognizerIntent.EXTRA_LANGUAGE_DETECTION_ALLOWED_LANGUAGES,
                    allowed);
        }

        // Pass long values per Android RecognizerIntent spec so modern engines honor silence tolerances
        intent.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 4500L);
        intent.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, (long) silenceTimeoutMs);
        intent.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS,
                (long) Math.max(1500, silenceTimeoutMs - 1000));

        return intent;
    }

    private void startSessionInternal() {
        if (!userWantsListening) return;
        try {
            sessionCounter++;
            sessionStartMs = System.currentTimeMillis();
            lastSessionPartial = "";
            partialRescuedOrCommitted = false;
            ensureRecognizer();
            Intent intent = buildRecognitionIntent();
            recognizer.startListening(intent);
            VaaniLogger.voice("SESSION_START", "#" + sessionCounter
                    + " " + getActiveTierDescription()
                    + " locale=" + activeLocale
                    + " minimal=" + useMinimalIntent
                    + " silenceMs=" + silenceTimeoutMs);
            listener.onStateChanged(true, buildListeningLabel());
        } catch (RuntimeException e) {
            VaaniLogger.error("START_EX", "#" + sessionCounter + " " + getActiveTierDescription()
                    + " ex=" + e.getClass().getSimpleName() + ":" + e.getMessage());
            rescuePartialIfAny("start-exception");
            if (!tryAdvanceFallback("Start exception: " + e.getMessage())) {
                userWantsListening = false;
                listener.onError("Could not start inline mic (" + e.getMessage() + "). Tap Popup Mic below.", true);
            }
        }
    }

    private String buildListeningLabel() {
        if (useOnDeviceRecognizer) return "Listening on-device (" + activeLocale + ")…";
        if (useMinimalIntent) return "Listening safe mode (" + activeLocale + ")…";
        return "Listening (" + activeLocale + ")…";
    }

    /**
     * Automatically advances through fallback tiers when an OEM / speech engine fails:
     *   1) Minimal safe intent on same engine
     *   2) Next alternate installed RecognitionService
     *   3) Android 12+ on-device recognizer
     * Returns true if another fallback tier was scheduled, false if exhausted.
     */
    private boolean tryAdvanceFallback(String reason) {
        if (!userWantsListening) return false;

        // Tier 1: retry same engine with bare-minimum intent
        if (!useMinimalIntent) {
            useMinimalIntent = true;
            VaaniLogger.voice("FALLBACK", reason + " -> " + getActiveTierDescription());
            cancelAndDestroy();
            scheduleRestart(300);
            return true;
        }

        // Tier 2: try next alternate installed RecognitionService
        if (altEngineIndex + 1 < alternateEngines.size()) {
            altEngineIndex++;
            activeEngineFlat = alternateEngines.get(altEngineIndex);
            useOnDeviceRecognizer = false;
            useMinimalIntent = true;
            VaaniLogger.voice("FALLBACK", reason + " -> " + getActiveTierDescription());
            cancelAndDestroy();
            scheduleRestart(350);
            return true;
        }

        // Tier 3: try Android 12+ on-device recognizer
        if (!useOnDeviceRecognizer && isOnDeviceAvailable(context)) {
            useOnDeviceRecognizer = true;
            useMinimalIntent = true;
            VaaniLogger.voice("FALLBACK", reason + " -> " + getActiveTierDescription());
            cancelAndDestroy();
            scheduleRestart(350);
            return true;
        }

        VaaniLogger.error("FALLBACK_EXHAUSTED", reason + " (no more tiers)");
        return false;
    }

    private void scheduleRestart(long delayMs) {
        if (userWantsListening && (continuousMode || consecutiveHardErrors == 0)) {
            mainHandler.removeCallbacks(restartRunnable);
            mainHandler.postDelayed(restartRunnable, delayMs);
        } else {
            userWantsListening = false;
            listener.onRmsChanged(0f);
            listener.onStateChanged(false, "Tap mic to speak");
        }
    }

    public static String describeError(int error) {
        switch (error) {
            case SpeechRecognizer.ERROR_NETWORK_TIMEOUT: return "Network timeout (1)";
            case SpeechRecognizer.ERROR_NETWORK: return "No internet for online voice (2)";
            case SpeechRecognizer.ERROR_AUDIO: return "Mic busy / blocked in background (3)";
            case SpeechRecognizer.ERROR_SERVER: return "Speech server error (4)";
            case SpeechRecognizer.ERROR_CLIENT: return "Speech engine rejected request (5)";
            case SpeechRecognizer.ERROR_SPEECH_TIMEOUT: return "No speech heard (6)";
            case SpeechRecognizer.ERROR_NO_MATCH: return "Could not match words (7)";
            case SpeechRecognizer.ERROR_RECOGNIZER_BUSY: return "Speech engine busy (8)";
            case SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS: return "Microphone permission denied (9)";
            case 10: return "Too many requests (10)";
            case 11: return "Speech service disconnected (11)";
            case 12: return "Language not supported (12)";
            case 13: return "Language pack unavailable (13)";
            default: return "Voice error (" + error + ")";
        }
    }

    private long elapsedMs() {
        return sessionStartMs > 0 ? Math.max(0L, System.currentTimeMillis() - sessionStartMs) : 0L;
    }

    private final class InternalRecognitionListener implements RecognitionListener {

        @Override
        public void onReadyForSpeech(Bundle params) {
            if (!userWantsListening) return;
            consecutiveHardErrors = 0;
            VaaniLogger.voice("READY", "#" + sessionCounter + " +" + elapsedMs() + "ms " + getActiveTierDescription());
            listener.onStateChanged(true, "Speak now (" + activeLocale + ")");
        }

        @Override
        public void onBeginningOfSpeech() {
            if (!userWantsListening) return;
            VaaniLogger.voice("SPEECH_BEGIN", "#" + sessionCounter + " +" + elapsedMs() + "ms");
            listener.onStateChanged(true, "Listening…");
        }

        @Override
        public void onRmsChanged(float rmsdB) {
            if (!userWantsListening) {
                listener.onRmsChanged(0f);
                return;
            }
            float normalized = Math.max(0f, Math.min(1f, (rmsdB + 2f) / 12f));
            listener.onRmsChanged(normalized);
        }

        @Override
        public void onBufferReceived(byte[] buffer) {
        }

        @Override
        public void onEndOfSpeech() {
            listener.onRmsChanged(0f);
            VaaniLogger.voice("SPEECH_END", "#" + sessionCounter + " +" + elapsedMs() + "ms partialLen=" + lastSessionPartial.length());
            if (userWantsListening) {
                listener.onStateChanged(true, "Processing…");
            }
        }

        @Override
        public void onLanguageDetection(Bundle results) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && results != null) {
                String detected = results.getString(SpeechRecognizer.DETECTED_LANGUAGE);
                if (detected != null && !detected.isEmpty()) {
                    VaaniLogger.voice("LANG_DETECT", "#" + sessionCounter + " detected=" + detected);
                    listener.onLanguageDetected(detected);
                }
            }
        }

        @Override
        public void onError(int error) {
            listener.onRmsChanged(0f);
            boolean hadPartial = !partialRescuedOrCommitted && !lastSessionPartial.isEmpty();
            String errDesc = describeError(error);
            if (!userWantsListening) {
                VaaniLogger.voice("ERROR_IGNORED", "#" + sessionCounter + " " + errDesc + " (stopped)");
                return;
            }
            if (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) {
                VaaniLogger.voice("SILENCE_ERR", "#" + sessionCounter + " +" + elapsedMs() + "ms "
                        + errDesc + " hadPartial=" + hadPartial + " " + getActiveTierDescription());
            } else {
                VaaniLogger.error("VOICE_ERR", "#" + sessionCounter + " +" + elapsedMs() + "ms "
                        + errDesc + " hadPartial=" + hadPartial + " retries=" + sameEngineTransientRetries
                        + " hard=" + consecutiveHardErrors + " " + getActiveTierDescription());
            }

            // Always save any speech recognized so far before retrying/stopping!
            rescuePartialIfAny("error-" + error);

            if (error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) {
                userWantsListening = false;
                cancelAndDestroy();
                listener.onPermissionMissing();
                return;
            }

            // Normal silence / pause between sentences — cancel stale session cleanly before restarting
            if (error == SpeechRecognizer.ERROR_NO_MATCH
                    || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) {
                if (continuousMode) {
                    if (recognizer != null) {
                        try {
                            recognizer.cancel();
                        } catch (RuntimeException ignored) {
                        }
                    }
                    scheduleRestart(320);
                } else {
                    userWantsListening = false;
                    listener.onStateChanged(false, "No speech detected. Tap mic to retry.");
                }
                return;
            }

            // Network hiccup: retry once online if continuous, then try on-device fallback
            if (error == SpeechRecognizer.ERROR_NETWORK
                    || error == SpeechRecognizer.ERROR_NETWORK_TIMEOUT) {
                if (sameEngineTransientRetries < 1 && continuousMode) {
                    sameEngineTransientRetries++;
                    VaaniLogger.voice("RETRY", "network retry #1 on " + getActiveTierDescription());
                    cancelAndDestroy();
                    scheduleRestart(500);
                    return;
                }
                if (!useOnDeviceRecognizer && isOnDeviceAvailable(context)) {
                    useOnDeviceRecognizer = true;
                    useMinimalIntent = true;
                    VaaniLogger.voice("FALLBACK", errDesc + " -> " + getActiveTierDescription());
                    cancelAndDestroy();
                    scheduleRestart(350);
                    return;
                }
                userWantsListening = false;
                cancelAndDestroy();
                listener.onError(errDesc + ". Check internet or tap Popup Mic.", true);
                return;
            }

            // Transient busy / client / server hiccup mid-long-dictation:
            // retry the same healthy engine once before downgrading fallback tiers!
            if ((error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY
                    || error == SpeechRecognizer.ERROR_CLIENT
                    || error == SpeechRecognizer.ERROR_SERVER)
                    && sameEngineTransientRetries < 1) {
                sameEngineTransientRetries++;
                VaaniLogger.voice("RETRY", "transient retry #1 after " + errDesc + " on " + getActiveTierDescription());
                cancelAndDestroy();
                scheduleRestart(550);
                return;
            }

            // Hard engine errors: destroy recognizer and advance fallback tier
            consecutiveHardErrors++;
            if (tryAdvanceFallback(errDesc)) {
                return;
            }

            // All inline tiers exhausted -> stop cleanly and guide to guaranteed Popup Mic
            userWantsListening = false;
            cancelAndDestroy();
            listener.onError(errDesc + ". Tap Popup Mic below (works on all phones).", true);
        }

        @Override
        public void onResults(Bundle results) {
            listener.onRmsChanged(0f);
            if (!userWantsListening) return;
            consecutiveHardErrors = 0;
            sameEngineTransientRetries = 0;

            ArrayList<String> matches = results != null
                    ? results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    : null;
            float[] scores = results != null
                    ? results.getFloatArray(SpeechRecognizer.CONFIDENCE_SCORES)
                    : null;

            VaaniLogger.voice("FINAL", "#" + sessionCounter + " +" + elapsedMs() + "ms "
                    + getActiveTierDescription()
                    + " prevPartialLen=" + lastSessionPartial.length()
                    + " candidates=" + VaaniLogger.describeCandidates(matches, scores, false));

            if (matches != null && !matches.isEmpty() && matches.get(0) != null && !matches.get(0).trim().isEmpty()) {
                String top = matches.get(0);
                String prevPartial = lastSessionPartial;
                if (!prevPartial.isEmpty() && top.trim().length() + 6 < prevPartial.trim().length()) {
                    VaaniLogger.error("TRUNCATED?", "#" + sessionCounter
                            + " final shorter than partial! partial=" + VaaniLogger.describeText(prevPartial, false)
                            + " final=" + VaaniLogger.describeText(top, false));
                }
                partialRescuedOrCommitted = true;
                lastSessionPartial = "";
                // Pass top candidate as both formatted and raw so alternative hypotheses (#1+)
                // never accidentally trigger destructive voice commands (send/undo/stop/clear).
                listener.onFinalResult(top, top);
            } else {
                rescuePartialIfAny("empty-final-results");
            }

            if (userWantsListening && continuousMode) {
                scheduleRestart(260);
            } else {
                userWantsListening = false;
                listener.onStateChanged(false, "Tap mic to speak");
            }
        }

        @Override
        public void onPartialResults(Bundle partialResults) {
            if (!userWantsListening) return;
            ArrayList<String> matches = partialResults != null
                    ? partialResults.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    : null;
            if (matches != null && !matches.isEmpty() && matches.get(0) != null) {
                String p = matches.get(0).trim();
                if (!p.isEmpty() && !p.equals(lastSessionPartial)) {
                    lastSessionPartial = p;
                    partialRescuedOrCommitted = false;
                    VaaniLogger.voice("PARTIAL", "#" + sessionCounter + " +" + elapsedMs() + "ms "
                            + VaaniLogger.describeText(p, false));
                    listener.onPartialResult(p);
                }
            }
        }

        @Override
        public void onEvent(int eventType, Bundle params) {
        }
    }
}
