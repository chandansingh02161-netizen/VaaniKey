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
 * Manages continuous hands-free SpeechRecognizer sessions with:
 * - Android 13+ (API 33) native auto-punctuation (EXTRA_ENABLE_FORMATTING)
 * - Android 13+ flicker suppression (EXTRA_HIDE_PARTIAL_TRAILING_PUNCTUATION)
 * - Android 14+ (API 34) automatic Hindi/English language detection & switching
 * - Safe automatic fallback if a device's speech engine lacks language-switch packs
 * - Support for choosing any installed RecognitionService (Google, Samsung, FUTO Voice Input / Whisper)
 */
public final class VoiceTypingController {

    public interface Listener {
        void onStateChanged(boolean listening, String statusMessage);
        void onRmsChanged(float normalizedLevel);
        void onPartialResult(String partialText);
        void onFinalResult(String formattedText, String rawText);
        void onLanguageDetected(String languageTag);
        void onError(String message, boolean recoverable);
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
    private String currentEngineFlat = "";
    private boolean userWantsListening = false;
    private boolean continuousMode = true;
    private boolean preferOffline = false;
    private boolean enableAutoFormatting = true;
    private boolean enableAutoLangSwitch = true;
    private String activeLocale = "hi-IN";
    private boolean disableLangSwitchFallback = false;
    private int consecutiveErrors = 0;

    private final Runnable restartRunnable = new Runnable() {
        @Override
        public void run() {
            if (userWantsListening) {
                startSessionInternal();
            }
        }
    };

    public VoiceTypingController(Context context, Listener listener) {
        this.context = context.getApplicationContext();
        this.listener = listener;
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
                                ? appLabel.toString()
                                : ri.serviceInfo.packageName;
                        engines.add(new EngineInfo(display, cn.flattenToString()));
                    }
                }
            }
        } catch (RuntimeException ignored) {
        }
        return engines;
    }

    public boolean isListening() {
        return userWantsListening;
    }

    public void configure(
            String locale,
            boolean continuous,
            boolean preferOffline,
            boolean autoFormatting,
            boolean autoLangSwitch,
            String engineComponentFlat) {
        String cleanLocale = (locale != null && !locale.isEmpty()) ? locale : "hi-IN";
        String cleanEngine = engineComponentFlat != null ? engineComponentFlat : "";

        boolean localeChanged = !this.activeLocale.equals(cleanLocale);
        boolean engineChanged = !this.currentEngineFlat.equals(cleanEngine);

        this.activeLocale = cleanLocale;
        this.continuousMode = continuous;
        this.preferOffline = preferOffline;
        this.enableAutoFormatting = autoFormatting;
        this.enableAutoLangSwitch = autoLangSwitch;

        if (localeChanged || engineChanged) {
            this.disableLangSwitchFallback = false;
        }
        if (engineChanged) {
            this.currentEngineFlat = cleanEngine;
            destroyRecognizerOnly();
        }

        if (userWantsListening && (localeChanged || engineChanged)) {
            mainHandler.removeCallbacks(restartRunnable);
            stopSessionInternal();
            mainHandler.postDelayed(restartRunnable, 180);
        }
    }

    public boolean start() {
        if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED) {
            listener.onPermissionMissing();
            return false;
        }
        if (currentEngineFlat.isEmpty() && !SpeechRecognizer.isRecognitionAvailable(context)) {
            listener.onError("No speech recognition service found on this device. Install Google Speech Services or FUTO Voice Input.", false);
            return false;
        }
        userWantsListening = true;
        consecutiveErrors = 0;
        disableLangSwitchFallback = false;
        mainHandler.removeCallbacks(restartRunnable);
        startSessionInternal();
        return true;
    }

    public void stop() {
        userWantsListening = false;
        mainHandler.removeCallbacks(restartRunnable);
        stopSessionInternal();
        listener.onRmsChanged(0f);
        listener.onStateChanged(false, "Voice paused");
    }

    public void destroy() {
        userWantsListening = false;
        mainHandler.removeCallbacks(restartRunnable);
        destroyRecognizerOnly();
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
        if (recognizer == null) {
            ComponentName customCn = currentEngineFlat.isEmpty()
                    ? null
                    : ComponentName.unflattenFromString(currentEngineFlat);
            if (customCn != null) {
                recognizer = SpeechRecognizer.createSpeechRecognizer(context, customCn);
            } else {
                recognizer = SpeechRecognizer.createSpeechRecognizer(context);
            }
            recognizer.setRecognitionListener(new InternalRecognitionListener());
        }
    }

    private void startSessionInternal() {
        if (!userWantsListening) return;
        try {
            ensureRecognizer();
            Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
            intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                    RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
            intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, activeLocale);
            intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, activeLocale);
            intent.putExtra(RecognizerIntent.EXTRA_ONLY_RETURN_LANGUAGE_PREFERENCE, false);
            intent.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);
            intent.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 2);
            intent.putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.getPackageName());

            if (preferOffline) {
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

            // Android 14+ (API 34): Automatic language detection & switching (e.g. hi-IN <-> en-IN)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE
                    && enableAutoLangSwitch
                    && !disableLangSwitchFallback) {
                ArrayList<String> allowed = new ArrayList<>();
                allowed.add(activeLocale);
                if (!"en-IN".equalsIgnoreCase(activeLocale)) {
                    allowed.add("en-IN");
                }
                if (!"hi-IN".equalsIgnoreCase(activeLocale)) {
                    allowed.add("hi-IN");
                }
                intent.putExtra(RecognizerIntent.EXTRA_ENABLE_LANGUAGE_DETECTION, true);
                intent.putExtra(
                        RecognizerIntent.EXTRA_ENABLE_LANGUAGE_SWITCH,
                        RecognizerIntent.LANGUAGE_SWITCH_BALANCED);
                intent.putStringArrayListExtra(
                        RecognizerIntent.EXTRA_LANGUAGE_DETECTION_ALLOWED_LANGUAGES,
                        allowed);
            }

            intent.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 2000L);
            intent.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1500L);

            recognizer.startListening(intent);
            listener.onStateChanged(true, "Listening (" + activeLocale + ")…");
        } catch (RuntimeException e) {
            userWantsListening = false;
            listener.onError("Could not start microphone: " + e.getMessage(), false);
        }
    }

    private void stopSessionInternal() {
        if (recognizer != null) {
            try {
                recognizer.stopListening();
                recognizer.cancel();
            } catch (RuntimeException ignored) {
            }
        }
    }

    private void scheduleRestart(long delayMs) {
        if (userWantsListening && continuousMode) {
            mainHandler.removeCallbacks(restartRunnable);
            mainHandler.postDelayed(restartRunnable, delayMs);
        } else {
            userWantsListening = false;
            listener.onRmsChanged(0f);
            listener.onStateChanged(false, "Tap mic to speak");
        }
    }

    private final class InternalRecognitionListener implements RecognitionListener {

        @Override
        public void onReadyForSpeech(Bundle params) {
            if (!userWantsListening) return;
            consecutiveErrors = 0;
            listener.onStateChanged(true, "Speak now (" + activeLocale + ")");
        }

        @Override
        public void onBeginningOfSpeech() {
            if (!userWantsListening) return;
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
            if (userWantsListening) {
                listener.onStateChanged(true, "Processing…");
            }
        }

        @Override
        public void onLanguageDetection(Bundle results) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && results != null) {
                String detected = results.getString(SpeechRecognizer.DETECTED_LANGUAGE);
                if (detected != null && !detected.isEmpty()) {
                    listener.onLanguageDetected(detected);
                }
            }
        }

        @Override
        public void onError(int error) {
            listener.onRmsChanged(0f);
            if (!userWantsListening) return;

            // API 31+ language-switch fallback (12 = LANGUAGE_NOT_SUPPORTED, 13 = LANGUAGE_UNAVAILABLE)
            if ((error == 12 || error == 13) && !disableLangSwitchFallback && enableAutoLangSwitch) {
                disableLangSwitchFallback = true;
                stopSessionInternal();
                scheduleRestart(220);
                return;
            }

            switch (error) {
                case SpeechRecognizer.ERROR_NO_MATCH:
                case SpeechRecognizer.ERROR_SPEECH_TIMEOUT:
                    if (continuousMode) {
                        scheduleRestart(200);
                    } else {
                        userWantsListening = false;
                        listener.onStateChanged(false, "No speech detected. Tap mic to retry.");
                    }
                    break;

                case SpeechRecognizer.ERROR_RECOGNIZER_BUSY:
                    consecutiveErrors++;
                    if (consecutiveErrors <= 3) {
                        stopSessionInternal();
                        scheduleRestart(450L * consecutiveErrors);
                    } else {
                        userWantsListening = false;
                        listener.onError("Speech engine is busy. Tap mic again.", true);
                    }
                    break;

                case SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS:
                    userWantsListening = false;
                    listener.onPermissionMissing();
                    break;

                case SpeechRecognizer.ERROR_NETWORK:
                case SpeechRecognizer.ERROR_NETWORK_TIMEOUT:
                    userWantsListening = false;
                    listener.onError("Network issue for voice typing. Enable Offline Voice in Settings or install FUTO Voice Input.", true);
                    break;

                case SpeechRecognizer.ERROR_AUDIO:
                    userWantsListening = false;
                    listener.onError("Microphone busy or audio recording error.", true);
                    break;

                case SpeechRecognizer.ERROR_CLIENT:
                    consecutiveErrors++;
                    if (consecutiveErrors <= 2 && continuousMode) {
                        scheduleRestart(350);
                    } else {
                        userWantsListening = false;
                        listener.onError("Voice service reset. Tap mic to restart.", true);
                    }
                    break;

                default:
                    userWantsListening = false;
                    listener.onError("Voice error (" + error + "). Tap mic to retry.", true);
                    break;
            }
        }

        @Override
        public void onResults(Bundle results) {
            listener.onRmsChanged(0f);
            if (!userWantsListening) return;
            ArrayList<String> matches = results != null
                    ? results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    : null;
            if (matches != null && !matches.isEmpty() && matches.get(0) != null) {
                String formatted = matches.get(0);
                // Per Android API 33 docs, when EXTRA_ENABLE_FORMATTING is set,
                // index 0 is formatted text and index 1 is raw unformatted text.
                String raw = (matches.size() > 1 && matches.get(1) != null)
                        ? matches.get(1)
                        : formatted;
                listener.onFinalResult(formatted, raw);
            }
            if (userWantsListening && continuousMode) {
                scheduleRestart(180);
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
                listener.onPartialResult(matches.get(0));
            }
        }

        @Override
        public void onEvent(int eventType, Bundle params) {
        }
    }
}
