package in.vaanikey.ime;

import android.Manifest;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.speech.RecognitionListener;
import android.speech.RecognitionService;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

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
 *
 * v1.3.3 Logging Improvements:
 * - Recognizer generation guard drops and logs stale callbacks from destroyed recognizers.
 * - Explicit state machine logging (IDLE -> STARTING -> READY -> SPEAKING -> PROCESSING -> ...).
 * - Unique attempt IDs, pre-start SESSION_START ordering, full intent summary & engine list.
 * - Per-session RMS audio energy & partial stability summary (zero log spam).
 * - Logs onEvent, Bundle keys, late/ignored callbacks, and cancel/destroy exceptions.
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
        default void onSilencePause() {}
    }

    public static final class EngineInfo {
        public final String label;
        public final String componentFlat;

        public EngineInfo(String label, String componentFlat) {
            this.label = label;
            this.componentFlat = componentFlat;
        }
    }

    private enum VoiceState {
        IDLE,
        STARTING,
        READY,
        SPEAKING,
        PROCESSING,
        RETRYING,
        STOPPING,
        ERROR
    }

    private static final class SessionStats {
        final String attemptId;
        final long startMs;
        boolean didReady = false;
        boolean didBeginSpeech = false;
        boolean didEndSpeech = false;
        int dupEndSpeechCount = 0;
        int langDetectCount = 0;
        int langDetectChangeCount = 0;
        String lastDetectedLang = "";
        int lastDetectedConfLevel = -999;
        int partialCount = 0;
        int partialEmptyCount = 0;
        int partialRewriteCount = 0;
        int rmsCount = 0;
        int rmsNonZeroCount = 0;
        float rmsMin = Float.POSITIVE_INFINITY;
        float rmsMax = Float.NEGATIVE_INFINITY;
        double rmsSum = 0d;

        SessionStats(String attemptId, long startMs) {
            this.attemptId = attemptId;
            this.startMs = startMs;
        }

        void recordRms(float rmsdB) {
            rmsCount++;
            if (rmsdB > 0.1f) {
                rmsNonZeroCount++;
            }
            if (rmsdB < rmsMin) rmsMin = rmsdB;
            if (rmsdB > rmsMax) rmsMax = rmsdB;
            rmsSum += rmsdB;
        }

        long elapsedMs() {
            return Math.max(0L, System.currentTimeMillis() - startMs);
        }

        String summary() {
            String rmsStr;
            if (rmsCount == 0) {
                rmsStr = "rms=0";
            } else {
                float avg = (float) (rmsSum / rmsCount);
                rmsStr = String.format(Locale.ROOT,
                        "rms(n=%d,nz=%d,min=%.1f,max=%.1f,avg=%.1f)",
                        rmsCount, rmsNonZeroCount, rmsMin, rmsMax, avg);
            }
            String extra = "";
            if (dupEndSpeechCount > 0) {
                extra += " dupEos=" + dupEndSpeechCount;
            }
            if (langDetectCount > 0) {
                extra += " ld=" + langDetectCount + "(chg=" + langDetectChangeCount
                        + ",last=" + lastDetectedLang + "@" + lastDetectedConfLevel + ")";
            }
            return "dur=" + elapsedMs() + "ms"
                    + " ready=" + didReady
                    + " beg=" + didBeginSpeech
                    + " end=" + didEndSpeech
                    + " p=" + partialCount
                    + "(empty=" + partialEmptyCount + ",rw=" + partialRewriteCount + ") "
                    + rmsStr
                    + extra;
        }
    }

    private final Context context;
    private final Listener listener;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final String instanceTag;

    private SpeechRecognizer recognizer;
    private String preferredEngineFlat = "";
    private String activeEngineFlat = "";
    private boolean userWantsListening = false;
    private boolean passwordMode = false;
    private boolean continuousMode = true;
    private boolean preferOffline = false;
    private boolean enableAutoFormatting = true;
    private boolean enableAutoLangSwitch = false;
    private boolean autoLangSwitchDisabledForRun = false;
    private ArrayList<String> allowedDetectionLocales = new ArrayList<>();
    private boolean configuredOnce = false;
    private String activeLocale = "hi-IN";
    private int silenceTimeoutMs = 3500;
    private String rerankLanguageId = "en-us";
    private ScriptSeparatorEngine.ScriptMode rerankMode = ScriptSeparatorEngine.ScriptMode.MIXED;
    private Map<String, String> rerankCustomDict = new HashMap<>();

    public void setRerankContext(
            String languageId,
            ScriptSeparatorEngine.ScriptMode mode,
            Map<String, String> customDictionary) {
        this.rerankLanguageId = languageId != null ? languageId : "en-us";
        this.rerankMode = mode != null ? mode : ScriptSeparatorEngine.ScriptMode.MIXED;
        this.rerankCustomDict = customDictionary != null ? customDictionary : new HashMap<>();
    }

    // Multi-tier fallback & partial rescue state
    private boolean useMinimalIntent = false;
    private boolean useOnDeviceRecognizer = false;
    private boolean onDeviceMinimalTried = false;
    private int altEngineIndex = -1;
    private List<String> alternateEngines = new ArrayList<>();
    private int consecutiveHardErrors = 0;
    private int sameEngineTransientRetries = 0;
    private int consecutiveEmptySessions = 0;
    private String lastSessionPartial = "";
    private boolean partialRescuedOrCommitted = false;

    // API 33+ continuous mic-owned segmented streaming (EXTRA_AUDIO_SOURCE + EXTRA_SEGMENTED_SESSION)
    private static final int AUDIO_SAMPLE_RATE = 16000;
    private static final long SEGMENTED_EOF_WAIT_MS = 900L;
    private static final long NON_SEG_STOP_WAIT_MS = 1200L;
    private static final int SEGMENTED_MAX_FAILURES = 2;
    private final Set<String> segmentedUnsupportedEngines = new HashSet<>();
    private final Map<String, Integer> segmentedFailureCounts = new HashMap<>();
    private volatile boolean segmentedSessionActive = false;
    private volatile boolean awaitingSegmentedEof = false;
    private volatile boolean awaitingNonSegFinal = false;
    private volatile boolean audioPumpRunning = false;
    private int segmentResultCount = 0;
    private AudioRecord audioRecord;
    private ParcelFileDescriptor audioReadFd;
    private Thread audioPumpThread;

    private VoiceState state = VoiceState.IDLE;
    private long recognizerGeneration = 0L;
    private int sessionCounter = 0;
    private String currentAttemptId = "none";
    private SessionStats activeStats = new SessionStats("none", System.currentTimeMillis());
    private String pendingRestartReason = "";

    private final Runnable segmentedStopTimeoutRunnable = () -> {
        if (awaitingSegmentedEof) {
            VaaniLogger.voice("SEG_EOF_TIMEOUT", currentAttemptId + " finalizing stop after " + SEGMENTED_EOF_WAIT_MS + "ms");
            finalizeSegmentedStop("eof-timeout");
        }
    };

    private final Runnable nonSegStopTimeoutRunnable = () -> {
        if (awaitingNonSegFinal) {
            VaaniLogger.voice("NONSEG_STOP_TIMEOUT", currentAttemptId + " finalizing stop after " + NON_SEG_STOP_WAIT_MS + "ms");
            finalizeNonSegStop("nonseg-stop-timeout");
        }
    };

    private final Runnable restartRunnable = new Runnable() {
        @Override
        public void run() {
            String reason = pendingRestartReason;
            pendingRestartReason = "";
            if (userWantsListening) {
                VaaniLogger.voice("RESTART_RUN", "prev=" + currentAttemptId + " reason=" + reason);
                startSessionInternal();
            } else {
                VaaniLogger.voice("RESTART_SKIP", "prev=" + currentAttemptId + " reason=" + reason + " (user stopped)");
            }
        }
    };

    public VoiceTypingController(Context context, Listener listener) {
        // Keep the IME service context rather than forcing applicationContext for safer service binding
        this.context = context;
        this.listener = listener;
        this.instanceTag = "C" + Long.toString(System.currentTimeMillis() % 10000L);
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
        } catch (RuntimeException e) {
            VaaniLogger.error("ENGINES_ERR", "queryIntentServices failed: " + e.getClass().getSimpleName() + ":" + e.getMessage());
        }
        return engines;
    }

    public static boolean isOnDeviceAvailable(Context context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            try {
                return SpeechRecognizer.isOnDeviceRecognitionAvailable(context);
            } catch (RuntimeException e) {
                VaaniLogger.error("ONDEV_ERR", "isOnDeviceRecognitionAvailable failed: " + e.getMessage());
            }
        }
        return false;
    }

    public void setPasswordMode(boolean isPassword) {
        this.passwordMode = isPassword;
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

    private void setState(VoiceState next, String reason) {
        VoiceState prev = this.state;
        this.state = next;
        if (prev != next) {
            VaaniLogger.voice("STATE", currentAttemptId + " " + prev.name() + "->" + next.name() + " (" + reason + ")");
        }
    }

    private volatile boolean fastRestartForHold = false;
    private volatile boolean pushToTalkMode = false;

    public void setFastRestartForHold(boolean fast) {
        this.fastRestartForHold = fast;
    }

    public void setPushToTalkMode(boolean ptt) {
        this.pushToTalkMode = ptt;
    }

    public boolean isPushToTalkMode() {
        return pushToTalkMode;
    }

    public void configure(
            String locale,
            boolean continuous,
            boolean preferOffline,
            boolean autoFormatting,
            boolean autoLangSwitch,
            String engineComponentFlat,
            int silenceTimeoutMs) {
        configure(locale, continuous, preferOffline, autoFormatting, autoLangSwitch,
                engineComponentFlat, silenceTimeoutMs, null);
    }

    public void configure(
            String locale,
            boolean continuous,
            boolean preferOffline,
            boolean autoFormatting,
            boolean autoLangSwitch,
            String engineComponentFlat,
            int silenceTimeoutMs,
            List<String> allowedLocales) {
        String cleanLocale = (locale != null && !locale.isEmpty()) ? locale : "hi-IN";
        String cleanEngine = engineComponentFlat != null ? engineComponentFlat : "";

        boolean localeChanged = !this.activeLocale.equals(cleanLocale);
        boolean engineChanged = !this.preferredEngineFlat.equals(cleanEngine);

        this.activeLocale = cleanLocale;
        this.continuousMode = continuous;
        this.preferOffline = preferOffline;
        this.enableAutoFormatting = autoFormatting;
        this.enableAutoLangSwitch = autoLangSwitch;
        this.allowedDetectionLocales = new ArrayList<>();
        if (allowedLocales != null) {
            for (String loc : allowedLocales) {
                if (loc != null && !loc.trim().isEmpty() && !this.allowedDetectionLocales.contains(loc.trim())) {
                    this.allowedDetectionLocales.add(loc.trim());
                }
            }
        }
        this.silenceTimeoutMs = Math.max(1800, Math.min(8000, silenceTimeoutMs));

        boolean isInitial = !this.configuredOnce;
        this.configuredOnce = true;

        if (isInitial) {
            this.preferredEngineFlat = cleanEngine;
            this.activeEngineFlat = cleanEngine;
            resetFallbackState();
            VaaniLogger.voice("CONFIG_INIT", "locale=" + cleanLocale
                    + " engine=" + (cleanEngine.isEmpty() ? "<default>" : cleanEngine));
        } else if (engineChanged) {
            this.preferredEngineFlat = cleanEngine;
            this.activeEngineFlat = cleanEngine;
            resetFallbackState();
            destroyRecognizerOnly("engine-change");
            VaaniLogger.voice("CONFIG", "engine changed -> " + (cleanEngine.isEmpty() ? "<default>" : cleanEngine));
        } else if (localeChanged) {
            resetFallbackState();
            VaaniLogger.voice("CONFIG", "locale changed -> " + cleanLocale);
        }

        if (!isInitial && userWantsListening && (localeChanged || engineChanged)) {
            rescuePartialIfAny("config-change");
            mainHandler.removeCallbacks(restartRunnable);
            destroyRecognizerOnly("config-restart");
            scheduleRestart(280, localeChanged ? "locale-change" : "engine-change");
        }
    }

    private void resetFallbackState() {
        this.autoLangSwitchDisabledForRun = false;
        this.useMinimalIntent = false;
        this.useOnDeviceRecognizer = false;
        this.onDeviceMinimalTried = false;
        this.altEngineIndex = -1;
        this.consecutiveHardErrors = 0;
        this.sameEngineTransientRetries = 0;
        this.consecutiveEmptySessions = 0;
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
            VaaniLogger.voice("RESCUE", currentAttemptId + " reason=" + reason
                    + " text=" + VaaniLogger.describeText(rescued, passwordMode));
            listener.onRescuePartial(rescued);
        }
    }

    public boolean start() {
        if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED) {
            VaaniLogger.error("PERM", "RECORD_AUDIO permission missing");
            setState(VoiceState.ERROR, "permission-missing");
            listener.onPermissionMissing();
            return false;
        }

        resetFallbackState();
        refreshAlternateEngines();
        boolean sysAvail = SpeechRecognizer.isRecognitionAvailable(context);
        boolean onDevAvail = isOnDeviceAvailable(context);
        if (preferredEngineFlat.isEmpty()
                && !sysAvail
                && alternateEngines.isEmpty()
                && !onDevAvail) {
            VaaniLogger.error("START", "No speech engine available (sysAvail=false, onDev=false, alts=0)");
            setState(VoiceState.ERROR, "no-engine");
            listener.onError("No background speech engine found. Use Popup Mic below.", true);
            return false;
        }

        userWantsListening = true;
        mainHandler.removeCallbacks(restartRunnable);
        destroyRecognizerOnly("user-start");
        VaaniLogger.voice("USER_START", "inst=" + instanceTag
                + " locale=" + activeLocale
                + " cont=" + continuousMode
                + " ptt=" + pushToTalkMode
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

    private String engineCacheKey() {
        if (useOnDeviceRecognizer) return "<on-device>";
        return (activeEngineFlat != null && !activeEngineFlat.isEmpty()) ? activeEngineFlat : "<default>";
    }

    private boolean shouldUseSegmentedMode() {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && (continuousMode || pushToTalkMode)
                && !useMinimalIntent
                && !segmentedUnsupportedEngines.contains(engineCacheKey());
    }

    public boolean isSegmentedActive() {
        return segmentedSessionActive;
    }

    private void finalizeSegmentedStop(String reason) {
        mainHandler.removeCallbacks(segmentedStopTimeoutRunnable);
        mainHandler.removeCallbacks(nonSegStopTimeoutRunnable);
        awaitingSegmentedEof = false;
        awaitingNonSegFinal = false;
        segmentedSessionActive = false;
        pushToTalkMode = false;
        stopAudioPump();
        rescuePartialIfAny(reason);
        cancelAndDestroy(reason);
        setState(VoiceState.IDLE, "stopped");
        listener.onRmsChanged(0f);
        listener.onStateChanged(false, "Voice paused");
    }

    private void finalizeNonSegStop(String reason) {
        mainHandler.removeCallbacks(nonSegStopTimeoutRunnable);
        awaitingNonSegFinal = false;
        pushToTalkMode = false;
        rescuePartialIfAny(reason);
        cancelAndDestroy(reason);
        setState(VoiceState.IDLE, "stopped");
        listener.onRmsChanged(0f);
        listener.onStateChanged(false, "Voice paused");
    }

    private boolean recordSegmentedFailure(String reason) {
        String key = engineCacheKey();
        int count = (segmentedFailureCounts.containsKey(key) ? segmentedFailureCounts.get(key) : 0) + 1;
        segmentedFailureCounts.put(key, count);
        if (count >= SEGMENTED_MAX_FAILURES) {
            segmentedUnsupportedEngines.add(key);
            VaaniLogger.voice("SEG_DISABLE", key + " disabled after " + count + " failures (" + reason + ")");
            return true;
        }
        VaaniLogger.voice("SEG_RETRY_ALLOWED", key + " fail " + count + "/" + SEGMENTED_MAX_FAILURES + " (" + reason + ")");
        return false;
    }

    private static boolean sharesOpeningWord(String prev, String next) {
        if (prev == null || next == null) return false;
        String[] pw = prev.trim().toLowerCase(Locale.ROOT).split("\\s+");
        String[] nw = next.trim().toLowerCase(Locale.ROOT).split("\\s+");
        if (pw.length == 0 || nw.length == 0) return false;
        return pw[0].equals(nw[0]) || prev.trim().toLowerCase(Locale.ROOT).startsWith(next.trim().toLowerCase(Locale.ROOT));
    }

    private ParcelFileDescriptor startAudioPipe(String attemptId, long gen) {
        stopAudioPump();
        closeReadPipe();
        int minBuf = AudioRecord.getMinBufferSize(
                AUDIO_SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT);
        if (minBuf <= 0) {
            minBuf = 6400;
        }
        final int bufSize = Math.max(minBuf * 2, 6400);
        AudioRecord rec = null;
        try {
            rec = new AudioRecord(
                    MediaRecorder.AudioSource.VOICE_RECOGNITION,
                    AUDIO_SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    bufSize);
            if (rec.getState() != AudioRecord.STATE_INITIALIZED) {
                rec.release();
                rec = new AudioRecord(
                        MediaRecorder.AudioSource.MIC,
                        AUDIO_SAMPLE_RATE,
                        AudioFormat.CHANNEL_IN_MONO,
                        AudioFormat.ENCODING_PCM_16BIT,
                        bufSize);
            }
            if (rec.getState() != AudioRecord.STATE_INITIALIZED) {
                VaaniLogger.error("SEG_AUDIO", attemptId + " AudioRecord failed to initialize");
                rec.release();
                return null;
            }
            ParcelFileDescriptor[] pipe = ParcelFileDescriptor.createPipe();
            final ParcelFileDescriptor readFd = pipe[0];
            final ParcelFileDescriptor writeFd = pipe[1];
            audioRecord = rec;
            audioReadFd = readFd;
            audioPumpRunning = true;
            rec.startRecording();
            if (rec.getRecordingState() != AudioRecord.RECORDSTATE_RECORDING) {
                VaaniLogger.error("SEG_AUDIO", attemptId + " AudioRecord not recording");
                stopAudioPump();
                closeReadPipe();
                return null;
            }
            final AudioRecord activeRec = rec;
            final boolean[] recReleased = {false};
            final Object recLock = new Object();
            audioPumpThread = new Thread(() -> {
                byte[] buf = new byte[1280]; // 40ms @ 16kHz PCM16 mono
                long lastRmsPostMs = 0L;
                try (ParcelFileDescriptor.AutoCloseOutputStream out =
                             new ParcelFileDescriptor.AutoCloseOutputStream(writeFd)) {
                    while (audioPumpRunning) {
                        int read = activeRec.read(buf, 0, buf.length);
                        if (read > 0) {
                            out.write(buf, 0, read);
                            // Compute real mic energy & throttle UI updates to ~10 Hz
                            long now = System.currentTimeMillis();
                            if (now - lastRmsPostMs >= 100L) {
                                lastRmsPostMs = now;
                                double sumSq = 0d;
                                int samples = read / 2;
                                for (int i = 0; i + 1 < read; i += 2) {
                                    short s = (short) ((buf[i] & 0xFF) | (buf[i + 1] << 8));
                                    double v = s / 32768.0;
                                    sumSq += v * v;
                                }
                                if (samples > 0) {
                                    double rms = Math.sqrt(sumSq / samples);
                                    float rmsDb = (float) (20.0 * Math.log10(Math.max(rms, 1e-4)));
                                    // Map -55dB..-12dB -> -2..10 to match SpeechRecognizer scale
                                    final float mapped = Math.max(-2f, Math.min(10f, (rmsDb + 45f) * (12f / 35f) - 2f));
                                    if (gen == recognizerGeneration && (userWantsListening || awaitingSegmentedEof)) {
                                        activeStats.recordRms(mapped);
                                        final float norm = Math.max(0f, Math.min(1f, (mapped + 2f) / 12f));
                                        mainHandler.post(() -> {
                                            if (gen == recognizerGeneration) {
                                                listener.onRmsChanged(norm);
                                            }
                                        });
                                    }
                                }
                            }
                        } else if (read < 0) {
                            VaaniLogger.error("SEG_AUDIO", attemptId + " AudioRecord read err=" + read);
                            break;
                        }
                    }
                    out.flush();
                } catch (IOException e) {
                    if (audioPumpRunning) {
                        VaaniLogger.voice("SEG_PIPE_CLOSED", attemptId + " " + e.getMessage());
                    }
                } finally {
                    synchronized (recLock) {
                        if (!recReleased[0]) {
                            recReleased[0] = true;
                            try {
                                activeRec.stop();
                            } catch (RuntimeException ignored) {
                            }
                            try {
                                activeRec.release();
                            } catch (RuntimeException ignored) {
                            }
                        }
                    }
                }
            }, "vaanikey-audio-pipe-" + attemptId);
            audioPumpThread.setDaemon(true);
            audioPumpThread.start();
            VaaniLogger.voice("SEG_PIPE_START", attemptId + " sr=" + AUDIO_SAMPLE_RATE + " buf=" + bufSize);
            return readFd;
        } catch (IOException | RuntimeException e) {
            VaaniLogger.error("SEG_AUDIO_EX", attemptId + " " + e.getClass().getSimpleName() + ":" + e.getMessage());
            if (rec != null) {
                try {
                    rec.release();
                } catch (RuntimeException ignored) {
                }
            }
            stopAudioPump();
            closeReadPipe();
            return null;
        }
    }

    private void stopAudioPump() {
        audioPumpRunning = false;
        AudioRecord rec = audioRecord;
        audioRecord = null;
        if (rec != null) {
            try {
                if (rec.getRecordingState() == AudioRecord.RECORDSTATE_RECORDING) {
                    rec.stop();
                }
            } catch (RuntimeException ignored) {
            }
        }
        Thread t = audioPumpThread;
        audioPumpThread = null;
        if (t != null && t != Thread.currentThread()) {
            t.interrupt();
        }
    }

    private void closeReadPipe() {
        ParcelFileDescriptor fd = audioReadFd;
        audioReadFd = null;
        if (fd != null) {
            try {
                fd.close();
            } catch (IOException ignored) {
            }
        }
    }

    public void stop() {
        boolean wasListening = userWantsListening;
        boolean hasPartial = !partialRescuedOrCommitted && !lastSessionPartial.isEmpty();
        VaaniLogger.voice("USER_STOP", currentAttemptId
                + " wasListening=" + wasListening
                + " seg=" + segmentedSessionActive
                + " ptt=" + pushToTalkMode
                + " hasPartial=" + hasPartial
                + " " + activeStats.summary());
        mainHandler.removeCallbacks(restartRunnable);
        pendingRestartReason = "";
        if (segmentedSessionActive && wasListening && recognizer != null && !awaitingSegmentedEof) {
            setState(VoiceState.STOPPING, "user-stop-seg-eof");
            userWantsListening = false;
            awaitingSegmentedEof = true;
            // Close mic + write end of pipe so recognizer flushes the last spoken words cleanly!
            stopAudioPump();
            mainHandler.removeCallbacks(segmentedStopTimeoutRunnable);
            mainHandler.postDelayed(segmentedStopTimeoutRunnable, SEGMENTED_EOF_WAIT_MS);
            return;
        }
        if (!segmentedSessionActive && wasListening && recognizer != null
                && !awaitingNonSegFinal && (activeStats.didBeginSpeech || hasPartial)) {
            setState(VoiceState.STOPPING, "user-stop-nonseg-wait");
            userWantsListening = false;
            awaitingNonSegFinal = true;
            mainHandler.removeCallbacks(nonSegStopTimeoutRunnable);
            mainHandler.postDelayed(nonSegStopTimeoutRunnable, NON_SEG_STOP_WAIT_MS);
            try {
                recognizer.stopListening();
            } catch (RuntimeException e) {
                VaaniLogger.error("REC_STOP_EX", currentAttemptId + " " + e.getClass().getSimpleName() + ":" + e.getMessage());
                finalizeNonSegStop("nonseg-stop-ex");
            }
            return;
        }
        setState(VoiceState.STOPPING, "user-stop");
        userWantsListening = false;
        awaitingSegmentedEof = false;
        awaitingNonSegFinal = false;
        segmentedSessionActive = false;
        pushToTalkMode = false;
        mainHandler.removeCallbacks(segmentedStopTimeoutRunnable);
        mainHandler.removeCallbacks(nonSegStopTimeoutRunnable);
        stopAudioPump();
        rescuePartialIfAny("user-stop");
        cancelAndDestroy("user-stop");
        setState(VoiceState.IDLE, "stopped");
        listener.onRmsChanged(0f);
        listener.onStateChanged(false, "Voice paused");
    }

    public void destroy() {
        if (userWantsListening || recognizer != null) {
            VaaniLogger.voice("CTRL_DESTROY", currentAttemptId
                    + " wasListening=" + userWantsListening
                    + " seg=" + segmentedSessionActive
                    + " ptt=" + pushToTalkMode
                    + " " + activeStats.summary());
        }
        userWantsListening = false;
        awaitingSegmentedEof = false;
        awaitingNonSegFinal = false;
        segmentedSessionActive = false;
        pushToTalkMode = false;
        mainHandler.removeCallbacks(restartRunnable);
        mainHandler.removeCallbacks(segmentedStopTimeoutRunnable);
        mainHandler.removeCallbacks(nonSegStopTimeoutRunnable);
        pendingRestartReason = "";
        stopAudioPump();
        rescuePartialIfAny("destroy");
        cancelAndDestroy("destroy");
        setState(VoiceState.IDLE, "destroyed");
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
        VaaniLogger.voice("ENGINES", "alts=" + alternateEngines.size() + " " + alternateEngines.toString());
    }

    private static void safeCancelAndDestroy(SpeechRecognizer target, String reason) {
        if (target == null) return;
        try {
            target.cancel();
        } catch (RuntimeException e) {
            VaaniLogger.error("REC_CANCEL_EX", reason + " " + e.getClass().getSimpleName() + ":" + e.getMessage());
        }
        try {
            target.destroy();
        } catch (RuntimeException e) {
            VaaniLogger.error("REC_DESTROY_EX", reason + " " + e.getClass().getSimpleName() + ":" + e.getMessage());
        }
    }

    private void cancelAndDestroy(String reason) {
        recognizerGeneration++;
        stopAudioPump();
        segmentedSessionActive = false;
        SpeechRecognizer old = recognizer;
        recognizer = null;
        safeCancelAndDestroy(old, reason);
        closeReadPipe();
    }

    /**
     * Detaches the active recognizer and destroys it on the next main-loop tick.
     * Avoids re-entrant destroy() inside RecognitionListener callbacks, which can
     * deadlock or crash OEM speech service bindings.
     */
    private void detachAndDestroyAsync(String reason) {
        recognizerGeneration++;
        stopAudioPump();
        segmentedSessionActive = false;
        final SpeechRecognizer old = recognizer;
        recognizer = null;
        final ParcelFileDescriptor oldReadFd = audioReadFd;
        audioReadFd = null;
        if (old != null) {
            mainHandler.post(() -> {
                safeCancelAndDestroy(old, reason);
                closePipeQuietly(oldReadFd);
            });
        } else {
            closePipeQuietly(oldReadFd);
        }
    }

    private static void closePipeQuietly(ParcelFileDescriptor fd) {
        if (fd != null) {
            try {
                fd.close();
            } catch (IOException ignored) {
            }
        }
    }

    private void destroyRecognizerOnly(String reason) {
        recognizerGeneration++;
        stopAudioPump();
        segmentedSessionActive = false;
        SpeechRecognizer old = recognizer;
        recognizer = null;
        if (old != null) {
            try {
                old.destroy();
            } catch (RuntimeException e) {
                VaaniLogger.error("REC_DESTROY_EX", reason + " " + e.getClass().getSimpleName() + ":" + e.getMessage());
            }
        }
        closeReadPipe();
    }

    private void ensureRecognizer(long gen, String attemptId) {
        if (recognizer != null) {
            // Re-bind listener with the new attemptId/gen for clean session attribution
            recognizer.setRecognitionListener(new InternalRecognitionListener(gen, attemptId));
            return;
        }

        String creationMode;
        if (useOnDeviceRecognizer && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                && isOnDeviceAvailable(context)) {
            recognizer = SpeechRecognizer.createOnDeviceSpeechRecognizer(context);
            creationMode = "on-device";
        } else if (activeEngineFlat != null && !activeEngineFlat.isEmpty()) {
            ComponentName customCn = ComponentName.unflattenFromString(activeEngineFlat);
            if (customCn != null) {
                recognizer = SpeechRecognizer.createSpeechRecognizer(context, customCn);
                creationMode = "custom=" + activeEngineFlat;
            } else {
                recognizer = SpeechRecognizer.createSpeechRecognizer(context);
                creationMode = "custom-invalid-fallback-default(" + activeEngineFlat + ")";
            }
        } else {
            recognizer = SpeechRecognizer.createSpeechRecognizer(context);
            creationMode = "system-default";
        }
        recognizer.setRecognitionListener(new InternalRecognitionListener(gen, attemptId));
        VaaniLogger.voice("REC_CREATE", attemptId + " gen=" + gen + " mode=" + creationMode);
    }

    private Intent buildRecognitionIntent(ParcelFileDescriptor audioPipe) {
        Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, activeLocale);
        intent.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);
        intent.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5);

        if (useMinimalIntent) {
            // Bare-minimum maximally compatible intent (still keeps long-pause timeout so sentences aren't cut off)
            if (useOnDeviceRecognizer) {
                intent.putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true);
            }
            intent.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, (long) silenceTimeoutMs);
            return intent;
        }

        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, activeLocale);

        if (preferOffline || useOnDeviceRecognizer) {
            intent.putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true);
        }

        // Android 13+ (API 33): Continuous mic-owned segmented streaming!
        // The OS/Google VAD CANNOT cut off the microphone early; session ends ONLY when we close the pipe on Stop.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && audioPipe != null) {
            intent.putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE, audioPipe);
            intent.putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_CHANNEL_COUNT, 1);
            intent.putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_ENCODING, AudioFormat.ENCODING_PCM_16BIT);
            intent.putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_SAMPLING_RATE, AUDIO_SAMPLE_RATE);
            intent.putExtra(RecognizerIntent.EXTRA_SEGMENTED_SESSION, RecognizerIntent.EXTRA_AUDIO_SOURCE);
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

        // Android 13+ (API 33): Lightweight biasing strings for common Indic-English/tech terms
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && (activeLocale.startsWith("hi") || activeLocale.startsWith("gu") || activeLocale.startsWith("mr"))) {
            intent.putStringArrayListExtra(
                    RecognizerIntent.EXTRA_BIASING_STRINGS,
                    new ArrayList<>(Arrays.asList(
                            "VaaniKey", "Android", "WhatsApp", "YouTube", "Google", "TalkBack",
                            "priority", "accurate", "accuracy", "content", "separation", "mix", "mixed",
                            "example", "achieve", "intelligence", "motive", "use", "implement",
                            "clarity", "previous", "perfection", "text input", "voice typing", "voice input",
                            "keyboard", "settings", "options", "features", "languages", "language",
                            "sentence", "sentences", "paragraph", "message", "function", "structure",
                            "design", "process", "logic", "model", "quota", "limit", "free tier",
                            "open source", "Rambler", "Standard", "Whisper", "Gemini", "Gboard",
                            "update", "release", "build", "log", "logs", "screen", "button",
                            "space", "backspace", "enter", "Hindi", "English", "Gujarati", "Marathi")));
        }

        // Android 14+ (API 34): Automatic language detection & switch across enabled locales.
        // Safely skipped for the current run if the engine reports error 12/13 (missing offline pack).
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE
                && enableAutoLangSwitch && !autoLangSwitchDisabledForRun) {
            ArrayList<String> allowed = new ArrayList<>();
            if (allowedDetectionLocales != null && !allowedDetectionLocales.isEmpty()) {
                for (String loc : allowedDetectionLocales) {
                    if (loc != null && !loc.isEmpty() && !allowed.contains(loc)) {
                        allowed.add(loc);
                    }
                }
            }
            if (!allowed.contains(activeLocale)) {
                allowed.add(0, activeLocale);
            }
            boolean isIndianLocale = activeLocale.toUpperCase(Locale.ROOT).endsWith("-IN")
                    || activeLocale.startsWith("ne-") || activeLocale.startsWith("sa-");
            if (isIndianLocale && !allowed.contains("en-IN")) {
                allowed.add("en-IN");
            } else if (!isIndianLocale && !activeLocale.toLowerCase(Locale.ROOT).startsWith("en-")
                    && !allowed.contains("en-US")) {
                allowed.add("en-US");
            }
            if (allowed.size() >= 2) {
                intent.putExtra(RecognizerIntent.EXTRA_ENABLE_LANGUAGE_DETECTION, true);
                intent.putExtra(
                        RecognizerIntent.EXTRA_ENABLE_LANGUAGE_SWITCH,
                        RecognizerIntent.LANGUAGE_SWITCH_BALANCED);
                intent.putStringArrayListExtra(
                        RecognizerIntent.EXTRA_LANGUAGE_DETECTION_ALLOWED_LANGUAGES,
                        allowed);
            }
        }

        // Match Android RecognizerIntent spec: MINIMUM as int, silence lengths as long
        intent.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 6000);
        intent.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, (long) silenceTimeoutMs);
        intent.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS,
                (long) Math.max(2000, silenceTimeoutMs - 500));

        return intent;
    }

    private String summarizeIntent(Intent intent) {
        StringBuilder sb = new StringBuilder();
        sb.append("lang=").append(activeLocale);
        sb.append(" minimal=").append(useMinimalIntent);
        sb.append(" seg=").append(segmentedSessionActive);
        if (!useMinimalIntent) {
            sb.append(" offline=").append(intent.getBooleanExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, false));
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                sb.append(" fmt=").append(intent.getStringExtra(RecognizerIntent.EXTRA_ENABLE_FORMATTING) != null);
                sb.append(" hideP=").append(intent.getBooleanExtra(RecognizerIntent.EXTRA_HIDE_PARTIAL_TRAILING_PUNCTUATION, false));
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                sb.append(" langDet=").append(intent.getBooleanExtra(RecognizerIntent.EXTRA_ENABLE_LANGUAGE_DETECTION, false));
                if (intent.getBooleanExtra(RecognizerIntent.EXTRA_ENABLE_LANGUAGE_DETECTION, false)) {
                    sb.append(" langSw=").append(intent.getStringExtra(RecognizerIntent.EXTRA_ENABLE_LANGUAGE_SWITCH));
                    sb.append(" allowed=").append(intent.getStringArrayListExtra(RecognizerIntent.EXTRA_LANGUAGE_DETECTION_ALLOWED_LANGUAGES));
                }
            }
            sb.append(" minMs=").append(intent.getIntExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 0));
            sb.append(" posMs=").append(intent.getLongExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 0L));
        }
        sb.append(" cmpMs=").append(intent.getLongExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 0L));
        sb.append(" maxRes=").append(intent.getIntExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 0));
        return sb.toString();
    }

    private void startSessionInternal() {
        if (!userWantsListening) return;
        mainHandler.removeCallbacks(segmentedStopTimeoutRunnable);
        mainHandler.removeCallbacks(nonSegStopTimeoutRunnable);
        awaitingSegmentedEof = false;
        awaitingNonSegFinal = false;
        sessionCounter++;
        recognizerGeneration++;
        final long gen = recognizerGeneration;
        final String attemptId = instanceTag + "-S" + sessionCounter;
        currentAttemptId = attemptId;
        activeStats = new SessionStats(attemptId, System.currentTimeMillis());
        lastSessionPartial = "";
        partialRescuedOrCommitted = false;
        segmentResultCount = 0;

        try {
            setState(VoiceState.STARTING, "startListening");
            ensureRecognizer(gen, attemptId);
            ParcelFileDescriptor audioPipe = null;
            if (shouldUseSegmentedMode()) {
                audioPipe = startAudioPipe(attemptId, gen);
                segmentedSessionActive = (audioPipe != null);
                if (!segmentedSessionActive) {
                    VaaniLogger.voice("SEG_FALLBACK", attemptId + " AudioRecord pipe unavailable; using standard mic");
                }
            } else {
                segmentedSessionActive = false;
            }
            Intent intent = buildRecognitionIntent(audioPipe);
            // Log SESSION_START BEFORE calling startListening() so synchronous callbacks appear AFTER it!
            VaaniLogger.voice("SESSION_START", attemptId
                    + " gen=" + gen
                    + " " + getActiveTierDescription()
                    + " " + summarizeIntent(intent));
            listener.onStateChanged(true, buildListeningLabel());
            // Keep audioReadFd open until session teardown: SpeechRecognizer queues startListening()
            // while bindService() connects asynchronously, so closing readFd here causes instant EPIPE!
            recognizer.startListening(intent);
        } catch (RuntimeException e) {
            VaaniLogger.error("START_EX", attemptId
                    + " seg=" + segmentedSessionActive
                    + " " + getActiveTierDescription()
                    + " ex=" + e.getClass().getSimpleName() + ":" + e.getMessage());
            if (segmentedSessionActive) {
                recordSegmentedFailure("start-ex-" + e.getClass().getSimpleName());
                cancelAndDestroy("seg-start-ex");
                scheduleRestart(180, "seg-start-fallback", true);
                return;
            }
            rescuePartialIfAny("start-exception");
            if (!tryAdvanceFallback("Start exception: " + e.getMessage(), false, false)) {
                userWantsListening = false;
                setState(VoiceState.ERROR, "start-exception-exhausted");
                listener.onError("Could not start inline mic (" + e.getMessage() + "). Tap Popup Mic below.", true);
            }
        }
    }

    private String buildListeningLabel() {
        if (pushToTalkMode) {
            return segmentedSessionActive
                    ? "HD Hold & speak (" + activeLocale + ") — release to insert"
                    : "Hold & speak (" + activeLocale + ") — release to insert";
        }
        if (segmentedSessionActive) return "HD Stream (" + activeLocale + ") — tap Stop when done";
        if (useOnDeviceRecognizer) return "Listening on-device (" + activeLocale + ")…";
        if (useMinimalIntent) return "Listening safe mode (" + activeLocale + ")…";
        return "Listening (" + activeLocale + ")…";
    }

    /**
     * Automatically advances through fallback tiers when an OEM / speech engine fails:
     *   1) Minimal safe intent on same engine (unless skipSameEngineMinimal is true)
     *   2) Next alternate installed RecognitionService
     *   3) Android 12+ on-device recognizer (rich intent first, then minimal)
     * Returns true if another fallback tier was scheduled, false if exhausted.
     */
    private boolean tryAdvanceFallback(String reason, boolean destroyAsync, boolean skipSameEngineMinimal) {
        if (!userWantsListening) return false;

        // Tier 1: retry same engine with bare-minimum intent
        if (!useMinimalIntent && !skipSameEngineMinimal && !useOnDeviceRecognizer) {
            useMinimalIntent = true;
            VaaniLogger.voice("FALLBACK", currentAttemptId + " " + reason + " -> " + getActiveTierDescription());
            if (destroyAsync) detachAndDestroyAsync("fallback-t1"); else cancelAndDestroy("fallback-t1");
            scheduleRestart(300, "fallback-t1", true);
            return true;
        }

        // Tier 2: try next alternate installed RecognitionService
        if (!useOnDeviceRecognizer && altEngineIndex + 1 < alternateEngines.size()) {
            altEngineIndex++;
            activeEngineFlat = alternateEngines.get(altEngineIndex);
            useMinimalIntent = true;
            sameEngineTransientRetries = 0;
            VaaniLogger.voice("FALLBACK", currentAttemptId + " " + reason + " -> " + getActiveTierDescription());
            if (destroyAsync) detachAndDestroyAsync("fallback-t2"); else cancelAndDestroy("fallback-t2");
            scheduleRestart(350, "fallback-t2", true);
            return true;
        }

        // Tier 3: try Android 12+ on-device recognizer with full intent first
        if (!useOnDeviceRecognizer && isOnDeviceAvailable(context)) {
            useOnDeviceRecognizer = true;
            useMinimalIntent = false;
            onDeviceMinimalTried = false;
            sameEngineTransientRetries = 0;
            VaaniLogger.voice("FALLBACK", currentAttemptId + " " + reason + " -> " + getActiveTierDescription());
            if (destroyAsync) detachAndDestroyAsync("fallback-t3"); else cancelAndDestroy("fallback-t3");
            scheduleRestart(350, "fallback-t3", true);
            return true;
        }

        // Tier 3b: retry on-device recognizer with minimal intent once if rich extras failed
        if (useOnDeviceRecognizer && !onDeviceMinimalTried && !skipSameEngineMinimal) {
            onDeviceMinimalTried = true;
            useMinimalIntent = true;
            sameEngineTransientRetries = 0;
            VaaniLogger.voice("FALLBACK", currentAttemptId + " " + reason + " -> T3b:on-device-minimal");
            if (destroyAsync) detachAndDestroyAsync("fallback-t3b"); else cancelAndDestroy("fallback-t3b");
            scheduleRestart(350, "fallback-t3b", true);
            return true;
        }

        VaaniLogger.error("FALLBACK_EXHAUSTED", currentAttemptId + " " + reason
                + " (no more tiers) " + activeStats.summary());
        return false;
    }

    private void scheduleRestart(long delayMs, String reason) {
        scheduleRestart(delayMs, reason, false);
    }

    private void scheduleRestart(long delayMs, String reason, boolean isFallbackRetry) {
        if (userWantsListening && (isFallbackRetry || continuousMode || pushToTalkMode)) {
            pendingRestartReason = reason;
            setState(VoiceState.RETRYING, reason + " +" + delayMs + "ms");
            VaaniLogger.voice("RESTART_SCHED", currentAttemptId + " delay=" + delayMs + "ms reason=" + reason + " fb=" + isFallbackRetry);
            mainHandler.removeCallbacks(restartRunnable);
            mainHandler.postDelayed(restartRunnable, delayMs);
        } else {
            VaaniLogger.voice("RESTART_NO", currentAttemptId + " reason=" + reason
                    + " cont=" + continuousMode + " ptt=" + pushToTalkMode + " fb=" + isFallbackRetry);
            userWantsListening = false;
            pushToTalkMode = false;
            setState(VoiceState.IDLE, "no-restart");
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

    private static String bundleKeys(Bundle bundle) {
        if (bundle == null) return "null";
        Set<String> keys = bundle.keySet();
        if (keys == null || keys.isEmpty()) return "[]";
        return keys.toString();
    }

    private final class InternalRecognitionListener implements RecognitionListener {

        private final long listenerGen;
        private final String attemptId;

        InternalRecognitionListener(long listenerGen, String attemptId) {
            this.listenerGen = listenerGen;
            this.attemptId = attemptId;
        }

        private boolean isStale(String callbackName) {
            if (listenerGen != recognizerGeneration) {
                VaaniLogger.voice("STALE_CB", attemptId + " gen=" + listenerGen
                        + " activeGen=" + recognizerGeneration + " cb=" + callbackName);
                return true;
            }
            return false;
        }

        @Override
        public void onReadyForSpeech(Bundle params) {
            if (isStale("onReadyForSpeech")) return;
            if (!userWantsListening) {
                VaaniLogger.voice("READY_IGNORED", attemptId + " (stopped)");
                return;
            }
            activeStats.didReady = true;
            setState(VoiceState.READY, "onReadyForSpeech");
            VaaniLogger.voice("READY", attemptId + " +" + activeStats.elapsedMs() + "ms "
                    + getActiveTierDescription() + " keys=" + bundleKeys(params));
            listener.onStateChanged(true, "Speak now (" + activeLocale + ")");
        }

        @Override
        public void onBeginningOfSpeech() {
            if (isStale("onBeginningOfSpeech")) return;
            if (!userWantsListening) {
                VaaniLogger.voice("BEGIN_IGNORED", attemptId + " (stopped)");
                return;
            }
            consecutiveEmptySessions = 0;
            activeStats.didBeginSpeech = true;
            setState(VoiceState.SPEAKING, "onBeginningOfSpeech");
            VaaniLogger.voice("SPEECH_BEGIN", attemptId + " +" + activeStats.elapsedMs() + "ms");
            listener.onStateChanged(true, "Listening…");
        }

        @Override
        public void onRmsChanged(float rmsdB) {
            if (isStale("onRmsChanged")) return;
            if (!userWantsListening) {
                listener.onRmsChanged(0f);
                return;
            }
            activeStats.recordRms(rmsdB);
            float normalized = Math.max(0f, Math.min(1f, (rmsdB + 2f) / 12f));
            listener.onRmsChanged(normalized);
        }

        @Override
        public void onBufferReceived(byte[] buffer) {
        }

        @Override
        public void onEndOfSpeech() {
            if (isStale("onEndOfSpeech")) return;
            if (activeStats.didEndSpeech
                    || (state != VoiceState.READY && state != VoiceState.SPEAKING && state != VoiceState.STARTING)) {
                activeStats.dupEndSpeechCount++;
                return;
            }
            listener.onRmsChanged(0f);
            activeStats.didEndSpeech = true;
            VaaniLogger.voice("SPEECH_END", attemptId + " partialLen=" + lastSessionPartial.length()
                    + " " + activeStats.summary());
            if (userWantsListening) {
                setState(VoiceState.PROCESSING, "onEndOfSpeech");
                listener.onStateChanged(true, "Processing…");
            }
        }

        @Override
        public void onLanguageDetection(Bundle results) {
            if (isStale("onLanguageDetection")) return;
            if (!userWantsListening
                    || (state != VoiceState.STARTING && state != VoiceState.READY && state != VoiceState.SPEAKING)) {
                return;
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && results != null) {
                String detected = results.getString(SpeechRecognizer.DETECTED_LANGUAGE);
                int confLevel = results.getInt(SpeechRecognizer.LANGUAGE_DETECTION_CONFIDENCE_LEVEL, -1);
                ArrayList<String> topAlts = results.getStringArrayList(SpeechRecognizer.TOP_LOCALE_ALTERNATIVES);
                String safeDetected = detected != null ? detected : "";
                boolean langChanged = !safeDetected.isEmpty() && !safeDetected.equals(activeStats.lastDetectedLang);
                boolean confChanged = confLevel != activeStats.lastDetectedConfLevel;

                activeStats.langDetectCount++;
                if (langChanged || confChanged) {
                    activeStats.langDetectChangeCount++;
                    // Cap raw change logs per session to prevent ring-buffer eviction on oscillating engines
                    if (activeStats.langDetectChangeCount <= 12) {
                        VaaniLogger.voice("LANG_DETECT", attemptId
                                + " #" + activeStats.langDetectCount
                                + " detected=" + safeDetected
                                + " confLevel=" + confLevel
                                + " alts=" + (topAlts != null ? topAlts.toString() : "null"));
                    }
                    activeStats.lastDetectedConfLevel = confLevel;
                    if (langChanged) {
                        activeStats.lastDetectedLang = safeDetected;
                        listener.onLanguageDetected(safeDetected);
                    }
                }
            }
        }

        @Override
        public void onError(int error) {
            if (isStale("onError:" + error)) return;
            listener.onRmsChanged(0f);
            boolean hadPartial = !partialRescuedOrCommitted && !lastSessionPartial.isEmpty();
            String errDesc = describeError(error);
            if (awaitingSegmentedEof) {
                VaaniLogger.voice("SEG_EOF_ERR", attemptId + " " + errDesc);
                finalizeSegmentedStop("seg-eof-err-" + error);
                return;
            }
            if (awaitingNonSegFinal) {
                VaaniLogger.voice("NONSEG_STOP_ERR", attemptId + " " + errDesc);
                finalizeNonSegStop("nonseg-stop-err-" + error);
                return;
            }
            if (!userWantsListening) {
                VaaniLogger.voice("ERROR_IGNORED", attemptId + " " + errDesc + " (stopped) " + activeStats.summary());
                return;
            }
            // Fall back to standard mic if segmented streaming is rejected OR silently ignored despite real audio
            boolean segUnsupportedErr = (error == SpeechRecognizer.ERROR_CLIENT
                    || error == SpeechRecognizer.ERROR_AUDIO
                    || error == SpeechRecognizer.ERROR_SERVER
                    || error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY
                    || error == 12
                    || error == 13);
            boolean segSilentAudioMismatch = (error == SpeechRecognizer.ERROR_NO_MATCH
                    || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT)
                    && activeStats.rmsNonZeroCount >= 6;
            if (segmentedSessionActive && segmentResultCount == 0
                    && (segUnsupportedErr || segSilentAudioMismatch)) {
                VaaniLogger.voice("SEG_FALLBACK", attemptId + " engine rejected/ignored segmented mode: "
                        + errDesc + " nzRms=" + activeStats.rmsNonZeroCount + " -> standard mic");
                recordSegmentedFailure("err-" + error);
                rescuePartialIfAny("seg-fallback-" + error);
                detachAndDestroyAsync("seg-fallback");
                scheduleRestart(180, "seg-fallback-" + error, true);
                return;
            }
            if (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) {
                VaaniLogger.voice("SILENCE_ERR", attemptId + " " + errDesc
                        + " hadPartial=" + hadPartial
                        + " emptySeq=" + consecutiveEmptySessions
                        + " " + getActiveTierDescription()
                        + " " + activeStats.summary());
            } else {
                VaaniLogger.error("VOICE_ERR", attemptId + " " + errDesc
                        + " hadPartial=" + hadPartial
                        + " retries=" + sameEngineTransientRetries
                        + " hard=" + consecutiveHardErrors
                        + " " + getActiveTierDescription()
                        + " " + activeStats.summary());
            }

            // Always save any speech recognized so far before retrying/stopping!
            rescuePartialIfAny("error-" + error);

            if (error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) {
                userWantsListening = false;
                setState(VoiceState.ERROR, "insufficient-permissions");
                detachAndDestroyAsync("perm-error");
                listener.onPermissionMissing();
                return;
            }

            // Normal silence / pause between sentences with graduated backoff to avoid rate-limits (error 10)
            if (error == SpeechRecognizer.ERROR_NO_MATCH
                    || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) {
                listener.onSilencePause();
                if (continuousMode || pushToTalkMode) {
                    consecutiveEmptySessions++;
                    if (!pushToTalkMode && consecutiveEmptySessions >= 8) {
                        userWantsListening = false;
                        setState(VoiceState.IDLE, "silence-auto-pause");
                        detachAndDestroyAsync("silence-auto-pause");
                        listener.onStateChanged(false, "Paused after silence. Tap mic to continue.");
                        return;
                    }
                    if (consecutiveEmptySessions >= 3 || segmentedSessionActive) {
                        detachAndDestroyAsync("silence-recreate");
                    } else if (recognizer != null) {
                        try {
                            recognizer.cancel();
                        } catch (RuntimeException e) {
                            VaaniLogger.error("REC_CANCEL_EX", "silence-reset " + e.getMessage());
                        }
                    }
                    long backoffMs = pushToTalkMode ? 150L : (consecutiveEmptySessions <= 2 ? 260L : 650L);
                    scheduleRestart(backoffMs, "silence-" + error, false);
                } else {
                    userWantsListening = false;
                    setState(VoiceState.IDLE, "no-speech-single");
                    listener.onStateChanged(false, "No speech detected. Tap mic to retry.");
                }
                return;
            }

            // Network hiccup: retry once online, then try on-device fallback
            if (error == SpeechRecognizer.ERROR_NETWORK
                    || error == SpeechRecognizer.ERROR_NETWORK_TIMEOUT) {
                if (sameEngineTransientRetries < 1) {
                    sameEngineTransientRetries++;
                    VaaniLogger.voice("RETRY", attemptId + " network retry #1 on " + getActiveTierDescription());
                    detachAndDestroyAsync("network-retry");
                    scheduleRestart(600, "network-retry", true);
                    return;
                }
                if (!useOnDeviceRecognizer && isOnDeviceAvailable(context)) {
                    useOnDeviceRecognizer = true;
                    useMinimalIntent = false;
                    onDeviceMinimalTried = false;
                    sameEngineTransientRetries = 0;
                    VaaniLogger.voice("FALLBACK", attemptId + " " + errDesc + " -> " + getActiveTierDescription());
                    detachAndDestroyAsync("network-ondev");
                    scheduleRestart(400, "network-ondev", true);
                    return;
                }
                userWantsListening = false;
                setState(VoiceState.ERROR, "network-failed");
                detachAndDestroyAsync("network-failed");
                listener.onError(errDesc + ". Check internet or tap Popup Mic.", true);
                return;
            }

            // Rate-limit (10): back off longer once instead of spamming restarts
            if (error == 10) {
                if (sameEngineTransientRetries < 1) {
                    sameEngineTransientRetries++;
                    VaaniLogger.voice("RETRY", attemptId + " rate-limit backoff on " + getActiveTierDescription());
                    detachAndDestroyAsync("rate-limit-retry");
                    scheduleRestart(1500, "rate-limit-retry", true);
                    return;
                }
                userWantsListening = false;
                setState(VoiceState.ERROR, "rate-limit");
                detachAndDestroyAsync("rate-limit");
                listener.onError(errDesc + ". Wait a moment or tap Popup Mic.", true);
                return;
            }

            // Language not supported / missing offline pack (12/13):
            // First try disabling API 34+ multi-language detection so primary locale still works seamlessly!
            if (error == 12 || error == 13) {
                if (enableAutoLangSwitch && !autoLangSwitchDisabledForRun) {
                    autoLangSwitchDisabledForRun = true;
                    VaaniLogger.voice("LANG_DET_FALLBACK", attemptId + " " + errDesc
                            + " -> retrying without langDet on locale=" + activeLocale);
                    detachAndDestroyAsync("langdet-fallback");
                    scheduleRestart(220, "langdet-fallback-" + error, true);
                    return;
                }
                consecutiveHardErrors++;
                if (tryAdvanceFallback(errDesc, true, true)) {
                    return;
                }
                userWantsListening = false;
                setState(VoiceState.ERROR, "lang-unsupported");
                detachAndDestroyAsync("lang-unsupported");
                String hint = useOnDeviceRecognizer
                        ? ". Download offline voice pack or turn off Prefer Offline."
                        : ". Tap Popup Mic below.";
                listener.onError(errDesc + hint, true);
                return;
            }

            // Busy engine (8): wait longer and recreate recognizer cleanly
            if (error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY && sameEngineTransientRetries < 2) {
                sameEngineTransientRetries++;
                VaaniLogger.voice("RETRY", attemptId + " busy retry #" + sameEngineTransientRetries + " on " + getActiveTierDescription());
                detachAndDestroyAsync("busy-retry");
                scheduleRestart(850, "busy-retry", true);
                return;
            }

            // Transient client / server / disconnect (11) hiccup mid-long-dictation:
            // retry the same healthy engine once before downgrading fallback tiers!
            if ((error == SpeechRecognizer.ERROR_CLIENT
                    || error == SpeechRecognizer.ERROR_SERVER
                    || error == 11)
                    && sameEngineTransientRetries < 1) {
                sameEngineTransientRetries++;
                VaaniLogger.voice("RETRY", attemptId + " transient retry #1 after " + errDesc + " on " + getActiveTierDescription());
                detachAndDestroyAsync("transient-retry");
                scheduleRestart(600, "transient-" + error, true);
                return;
            }

            // Hard engine errors: destroy recognizer asynchronously and advance fallback tier
            consecutiveHardErrors++;
            if (tryAdvanceFallback(errDesc, true, false)) {
                return;
            }

            // All inline tiers exhausted -> stop cleanly and guide to guaranteed Popup Mic
            userWantsListening = false;
            setState(VoiceState.ERROR, "all-tiers-exhausted");
            detachAndDestroyAsync("all-tiers-exhausted");
            listener.onError(errDesc + ". Tap Popup Mic below (works on all phones).", true);
        }

        @Override
        public void onResults(Bundle results) {
            if (isStale("onResults")) return;
            listener.onRmsChanged(0f);
            ArrayList<String> matches = results != null
                    ? results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    : null;
            float[] scores = results != null
                    ? results.getFloatArray(SpeechRecognizer.CONFIDENCE_SCORES)
                    : null;

            if (!userWantsListening && !awaitingSegmentedEof && !awaitingNonSegFinal) {
                VaaniLogger.voice("FINAL_IGNORED", attemptId + " (stopped) "
                        + " keys=" + bundleKeys(results)
                        + " candidates=" + VaaniLogger.describeCandidates(matches, scores, passwordMode));
                return;
            }
            if (awaitingSegmentedEof) {
                VaaniLogger.voice("SEG_FINAL", attemptId + " trailing onResults during stop EOF: "
                        + VaaniLogger.describeCandidates(matches, scores, passwordMode));
                if (matches != null && !matches.isEmpty() && matches.get(0) != null && !matches.get(0).trim().isEmpty()) {
                    partialRescuedOrCommitted = true;
                    lastSessionPartial = "";
                    listener.onFinalResult(matches.get(0), matches.get(0));
                }
                finalizeSegmentedStop("seg-eof-onresults");
                return;
            }
            if (awaitingNonSegFinal) {
                VaaniLogger.voice("NONSEG_FINAL", attemptId + " trailing onResults during stop wait: "
                        + VaaniLogger.describeCandidates(matches, scores, passwordMode));
                if (matches != null && !matches.isEmpty() && matches.get(0) != null && !matches.get(0).trim().isEmpty()) {
                    partialRescuedOrCommitted = true;
                    lastSessionPartial = "";
                    listener.onFinalResult(matches.get(0), matches.get(0));
                }
                finalizeNonSegStop("nonseg-stop-onresults");
                return;
            }
            boolean wasSegmented = segmentedSessionActive;
            int segCountBefore = segmentResultCount;
            consecutiveHardErrors = 0;
            sameEngineTransientRetries = 0;
            consecutiveEmptySessions = 0;

            String scoreMeta = scores == null ? "none" : ("len=" + scores.length);
            VaaniLogger.voice("FINAL", attemptId
                    + " " + getActiveTierDescription()
                    + " prevPartialLen=" + lastSessionPartial.length()
                    + " scores=" + scoreMeta
                    + " keys=" + bundleKeys(results)
                    + " " + activeStats.summary()
                    + " candidates=" + VaaniLogger.describeCandidates(matches, scores, passwordMode));

            if (!activeStats.didEndSpeech) {
                VaaniLogger.voice("NO_EOS", attemptId + " onResults arrived without onEndOfSpeech");
            }

            fastRestartForHold = false;
            if (matches != null && !matches.isEmpty() && matches.get(0) != null && !matches.get(0).trim().isEmpty()) {
                String top = CandidateReranker.pickBest(
                        matches, scores, rerankLanguageId, rerankMode, rerankCustomDict);
                if (top.isEmpty()) {
                    top = matches.get(0);
                }
                if (!top.equals(matches.get(0))) {
                    VaaniLogger.voice("RERANK", attemptId + " picked candidate over #0");
                }
                String prevPartial = lastSessionPartial;
                if (!prevPartial.isEmpty() && top.trim().length() + 3 <= prevPartial.trim().length()) {
                    VaaniLogger.error("TRUNCATED?", attemptId
                            + " final shorter than partial! partial=" + VaaniLogger.describeText(prevPartial, passwordMode)
                            + " final=" + VaaniLogger.describeText(top, passwordMode));
                }
                partialRescuedOrCommitted = true;
                lastSessionPartial = "";
                // Pass top candidate as both formatted and raw so alternative hypotheses (#1+)
                // never accidentally trigger destructive voice commands (send/undo/stop/clear).
                listener.onFinalResult(top, top);
            } else {
                VaaniLogger.error("FINAL_EMPTY", attemptId + " empty final results; attempting partial rescue");
                rescuePartialIfAny("empty-final-results");
            }

            if (userWantsListening && (continuousMode || pushToTalkMode)) {
                // If an engine ended a segmented session via onResults instead of onSegmentResults,
                // tear down the old AudioRecord pipe cleanly and switch to standard mic if it keeps doing so.
                if (wasSegmented) {
                    if (segCountBefore == 0) {
                        recordSegmentedFailure("onresults-instead-of-segment");
                        VaaniLogger.voice("SEG_FALLBACK", attemptId + " engine returned onResults instead of onSegmentResults -> standard mic");
                    }
                    detachAndDestroyAsync("seg-onresults-reset");
                }
                long restartDelay = (fastRestartForHold || pushToTalkMode) ? 120L : 240L;
                String reason = pushToTalkMode
                        ? "ptt-continue"
                        : (fastRestartForHold ? "continue-held-sentence" : "next-utterance");
                fastRestartForHold = false;
                scheduleRestart(restartDelay, reason, false);
            } else {
                fastRestartForHold = false;
                pushToTalkMode = false;
                userWantsListening = false;
                setState(VoiceState.IDLE, "single-utterance-done");
                listener.onStateChanged(false, "Tap mic to speak");
            }
        }

        @Override
        public void onPartialResults(Bundle partialResults) {
            if (isStale("onPartialResults")) return;
            ArrayList<String> matches = partialResults != null
                    ? partialResults.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    : null;
            if (!userWantsListening) {
                if ((awaitingSegmentedEof || awaitingNonSegFinal)
                        && matches != null && !matches.isEmpty() && matches.get(0) != null) {
                    String tail = matches.get(0).trim();
                    if (tail.length() > lastSessionPartial.length()) {
                        lastSessionPartial = tail;
                        partialRescuedOrCommitted = false;
                    }
                }
                if (matches != null && !matches.isEmpty()) {
                    VaaniLogger.voice("PARTIAL_IGNORED", attemptId + " (stopped) len="
                            + (matches.get(0) != null ? matches.get(0).length() : 0));
                }
                return;
            }
            if (matches == null || matches.isEmpty() || matches.get(0) == null) {
                activeStats.partialEmptyCount++;
                return;
            }
            String p = matches.get(0).trim();
            if (p.isEmpty()) {
                activeStats.partialEmptyCount++;
                return;
            }
            if (!p.equals(lastSessionPartial)) {
                if (!lastSessionPartial.isEmpty() && p.length() < lastSessionPartial.length()) {
                    activeStats.partialRewriteCount++;
                    // In non-segmented mode, some Google TTS builds reset partial text mid-sentence
                    // after a pause (e.g. "तो चलो आप देखते है" -> "सही") and then return null onResults!
                    // Bank the previous partial before overwriting so the first half is NEVER lost.
                    if (!segmentedSessionActive
                            && lastSessionPartial.length() >= 8
                            && p.length() * 2 <= lastSessionPartial.length()
                            && !sharesOpeningWord(lastSessionPartial, p)) {
                        String banked = lastSessionPartial;
                        VaaniLogger.voice("PARTIAL_RESET_SAVE", attemptId
                                + " saving=" + VaaniLogger.describeText(banked, passwordMode)
                                + " before=" + VaaniLogger.describeText(p, passwordMode));
                        listener.onRescuePartial(banked);
                    }
                }
                consecutiveHardErrors = 0;
                consecutiveEmptySessions = 0;
                lastSessionPartial = p;
                partialRescuedOrCommitted = false;
                activeStats.partialCount++;
                VaaniLogger.voice("PARTIAL", attemptId + " #" + activeStats.partialCount
                        + " +" + activeStats.elapsedMs() + "ms "
                        + VaaniLogger.describeText(p, passwordMode));
                listener.onPartialResult(p);
            }
        }

        @Override
        public void onEvent(int eventType, Bundle params) {
            if (isStale("onEvent:" + eventType)) return;
            VaaniLogger.voice("ENGINE_EVENT", attemptId + " type=" + eventType + " keys=" + bundleKeys(params));
        }

        @Override
        public void onSegmentResults(Bundle segmentResults) {
            if (isStale("onSegmentResults")) return;
            ArrayList<String> matches = segmentResults != null
                    ? segmentResults.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    : null;
            float[] scores = segmentResults != null
                    ? segmentResults.getFloatArray(SpeechRecognizer.CONFIDENCE_SCORES)
                    : null;
            if (!userWantsListening && !awaitingSegmentedEof) {
                VaaniLogger.voice("SEG_IGNORED", attemptId + " (stopped) candidates="
                        + VaaniLogger.describeCandidates(matches, scores, passwordMode));
                return;
            }
            segmentResultCount++;
            segmentedFailureCounts.remove(engineCacheKey());
            consecutiveHardErrors = 0;
            sameEngineTransientRetries = 0;
            consecutiveEmptySessions = 0;
            VaaniLogger.voice("SEGMENT", attemptId + " seg#" + segmentResultCount
                    + " eofWait=" + awaitingSegmentedEof
                    + " keys=" + bundleKeys(segmentResults)
                    + " " + activeStats.summary()
                    + " candidates=" + VaaniLogger.describeCandidates(matches, scores, passwordMode));
            if (matches != null && !matches.isEmpty() && matches.get(0) != null && !matches.get(0).trim().isEmpty()) {
                String top = CandidateReranker.pickBest(
                        matches, scores, rerankLanguageId, rerankMode, rerankCustomDict);
                if (top.isEmpty()) {
                    top = matches.get(0);
                }
                if (!top.equals(matches.get(0))) {
                    VaaniLogger.voice("RERANK_SEG", attemptId + " picked candidate over #0");
                }
                partialRescuedOrCommitted = true;
                lastSessionPartial = "";
                listener.onFinalResult(top, top);
            } else {
                rescuePartialIfAny("empty-segment");
            }
            // Keep mic streaming uninterrupted — do NOT restart session!
            if (userWantsListening) {
                setState(VoiceState.READY, "segment-continue");
                listener.onStateChanged(true, buildListeningLabel());
            }
        }

        @Override
        public void onEndOfSegmentedSession() {
            if (isStale("onEndOfSegmentedSession")) return;
            VaaniLogger.voice("SEG_END", attemptId + " segs=" + segmentResultCount
                    + " eofWait=" + awaitingSegmentedEof
                    + " " + activeStats.summary());
            if (awaitingSegmentedEof) {
                finalizeSegmentedStop("seg-eof-clean");
            } else if (userWantsListening && (continuousMode || pushToTalkMode)) {
                detachAndDestroyAsync("seg-unexpected-end");
                scheduleRestart(180, "seg-end-restart", false);
            } else {
                finalizeSegmentedStop("seg-end-idle");
            }
        }
    }
}
