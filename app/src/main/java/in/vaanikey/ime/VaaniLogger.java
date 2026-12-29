package in.vaanikey.ime;

import android.content.Context;
import android.os.Build;
import android.speech.SpeechRecognizer;
import android.view.accessibility.AccessibilityManager;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Local-only diagnostic logger for investigating voice typing, script separation,
 * punctuation, and InputConnection text-commit behavior on real devices.
 *
 * - Stores logs strictly inside app-private filesDir/vaanikey_debug.log (never uploaded).
 * - Rotates/trims automatically so storage stays under ~250 KB.
 * - Never logs text typed or spoken in password fields.
 */
public final class VaaniLogger {

    private static final String LOG_FILE_NAME = "vaanikey_debug.log";
    private static final long MAX_FILE_BYTES = 250L * 1024L;
    private static final int TRIM_KEEP_LINES = 350;

    private static final DiagnosticLogBuffer BUFFER = new DiagnosticLogBuffer(600);
    private static final ExecutorService IO_EXECUTOR = Executors.newSingleThreadExecutor();
    private static final Object LOCK = new Object();

    private static volatile boolean loadedFromDisk = false;
    private static volatile boolean enabled = true;
    private static volatile boolean includeText = true;
    private static volatile File logFileRef = null;

    private VaaniLogger() {
    }

    public static void init(Context context) {
        if (context == null) return;
        Context appCtx = context.getApplicationContext();
        VaaniPrefs prefs = new VaaniPrefs(appCtx);
        enabled = prefs.isDiagnosticLoggingEnabled();
        includeText = prefs.isLogIncludeText();
        File file = new File(appCtx.getFilesDir(), LOG_FILE_NAME);
        logFileRef = file;

        if (!loadedFromDisk) {
            synchronized (LOCK) {
                if (!loadedFromDisk) {
                    loadedFromDisk = true;
                    loadFromFileLocked(file);
                }
            }
        }
    }

    public static void syncPrefs(VaaniPrefs prefs) {
        if (prefs == null) return;
        enabled = prefs.isDiagnosticLoggingEnabled();
        includeText = prefs.isLogIncludeText();
    }

    public static boolean isEnabled() {
        return enabled;
    }

    public static boolean isIncludeText() {
        return includeText;
    }

    public static void setEnabled(Context context, boolean value) {
        enabled = value;
        if (context != null) {
            new VaaniPrefs(context).setDiagnosticLoggingEnabled(value);
        }
    }

    public static void setIncludeText(Context context, boolean value) {
        includeText = value;
        if (context != null) {
            new VaaniPrefs(context).setLogIncludeText(value);
        }
    }

    public static void voice(String tag, String message) {
        log(DiagnosticLogBuffer.Category.VOICE, tag, message);
    }

    public static void text(String tag, String message) {
        log(DiagnosticLogBuffer.Category.TEXT, tag, message);
    }

    public static void error(String tag, String message) {
        log(DiagnosticLogBuffer.Category.ERROR, tag, message);
    }

    public static void ime(String tag, String message) {
        log(DiagnosticLogBuffer.Category.IME, tag, message);
    }

    public static void popup(String tag, String message) {
        log(DiagnosticLogBuffer.Category.POPUP, tag, message);
    }

    public static String describeText(String text, boolean isPasswordField) {
        return DiagnosticLogBuffer.describeText(text, includeText, isPasswordField);
    }

    public static String describeCandidates(List<String> matches, float[] scores, boolean isPasswordField) {
        return DiagnosticLogBuffer.describeCandidates(matches, scores, includeText, isPasswordField);
    }

    public static void log(DiagnosticLogBuffer.Category category, String tag, String message) {
        if (!enabled) return;
        final DiagnosticLogBuffer.Entry entry = BUFFER.add(category, tag, message);
        final File target = logFileRef;
        if (target != null) {
            final String line = entry.formatLine() + "\n";
            IO_EXECUTOR.execute(() -> appendLineSafe(target, line));
        }
    }

    public static List<DiagnosticLogBuffer.Entry> getEntries(
            DiagnosticLogBuffer.Category filter, boolean newestFirst) {
        return BUFFER.getEntries(filter, newestFirst);
    }

    public static int getTotalCount() {
        return BUFFER.size();
    }

    public static int getCount(DiagnosticLogBuffer.Category category) {
        return BUFFER.countByCategory(category);
    }

    public static String buildFullReport(Context context, DiagnosticLogBuffer.Category filter) {
        String header = buildDeviceHeader(context);
        return BUFFER.formatReport(header, filter);
    }

    public static void clear(Context context) {
        if (context != null) {
            init(context);
        }
        BUFFER.clear();
        final File target = logFileRef;
        if (target != null) {
            IO_EXECUTOR.execute(() -> {
                synchronized (LOCK) {
                    if (target.exists()) {
                        //noinspection ResultOfMethodCallIgnored
                        target.delete();
                    }
                }
            });
        }
    }

    public static String buildDeviceHeader(Context context) {
        StringBuilder sb = new StringBuilder();
        String now = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.ROOT).format(new Date());
        sb.append("VaaniKey Diagnostic Log\n");
        sb.append("Generated: ").append(now).append('\n');
        sb.append("Device: ").append(Build.MANUFACTURER).append(' ').append(Build.MODEL)
                .append(" | Android ").append(Build.VERSION.RELEASE)
                .append(" (API ").append(Build.VERSION.SDK_INT).append(")\n");
        if (context != null) {
            VaaniPrefs prefs = new VaaniPrefs(context);
            sb.append("App: v").append(AppUpdater.getCurrentVersionName(context)).append('\n');
            sb.append("Settings: lang=").append(prefs.getActiveLanguage())
                    .append(" mode=").append(prefs.getScriptMode().name())
                    .append(" continuous=").append(prefs.isContinuousVoice())
                    .append(" liveComposing=").append(prefs.isLiveComposingInApp())
                    .append(" autoPunct=").append(prefs.isAutoPunctuation())
                    .append(" smartPunct=").append(prefs.isSmartPunctuation())
                    .append(" fillers=").append(prefs.isCleanFillers())
                    .append(" viram=").append(prefs.isUsePurnaViram())
                    .append(" offline=").append(prefs.isPreferOffline())
                    .append(" autoLang=").append(prefs.isAutoLangSwitch())
                    .append(" pauseMs=").append(prefs.getPauseToleranceMs())
                    .append(" voiceCmd=").append(prefs.isVoiceCommandsEnabled())
                    .append(" engine=").append(prefs.getSpeechEngineComponent().isEmpty() ? "<default>" : prefs.getSpeechEngineComponent())
                    .append('\n');
            boolean recAvail = false;
            try {
                recAvail = SpeechRecognizer.isRecognitionAvailable(context);
            } catch (RuntimeException ignored) {
            }
            boolean onDevice = VoiceTypingController.isOnDeviceAvailable(context);
            List<VoiceTypingController.EngineInfo> engines = VoiceTypingController.listAvailableEngines(context);
            AccessibilityManager am = (AccessibilityManager) context.getSystemService(Context.ACCESSIBILITY_SERVICE);
            boolean talkBack = am != null && am.isEnabled() && am.isTouchExplorationEnabled();
            sb.append("Speech: sysAvail=").append(recAvail)
                    .append(" onDevice=").append(onDevice)
                    .append(" engines=").append(Math.max(0, engines.size() - 1))
                    .append(" talkBack=").append(talkBack)
                    .append(" includeText=").append(includeText)
                    .append('\n');
            sb.append("Total Entries: ").append(BUFFER.size())
                    .append(" (Errors=").append(BUFFER.countByCategory(DiagnosticLogBuffer.Category.ERROR)).append(")");
        }
        return sb.toString();
    }

    private static void loadFromFileLocked(File file) {
        if (!file.exists() || !file.isFile()) return;
        List<String> lines = new ArrayList<>();
        try (BufferedReader br = new BufferedReader(
                new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8))) {
            String line;
            while ((line = br.readLine()) != null) {
                if (!line.trim().isEmpty()) {
                    lines.add(line);
                }
            }
        } catch (IOException ignored) {
            return;
        }
        int start = Math.max(0, lines.size() - 600);
        for (int i = start; i < lines.size(); i++) {
            DiagnosticLogBuffer.Entry parsed = DiagnosticLogBuffer.parseLine(lines.get(i));
            if (parsed != null) {
                BUFFER.addAt(parsed.timestampMs, parsed.timeText, parsed.category, parsed.tag, parsed.message);
            }
        }
    }

    private static void appendLineSafe(File file, String line) {
        synchronized (LOCK) {
            try {
                if (file.exists() && file.length() > MAX_FILE_BYTES) {
                    trimFileLocked(file);
                }
                try (FileOutputStream fos = new FileOutputStream(file, true)) {
                    fos.write(line.getBytes(StandardCharsets.UTF_8));
                }
            } catch (IOException ignored) {
            }
        }
    }

    private static void trimFileLocked(File file) {
        List<String> lines = new ArrayList<>();
        try (BufferedReader br = new BufferedReader(
                new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8))) {
            String l;
            while ((l = br.readLine()) != null) {
                if (!l.trim().isEmpty()) lines.add(l);
            }
        } catch (IOException ignored) {
            return;
        }
        int start = Math.max(0, lines.size() - TRIM_KEEP_LINES);
        StringBuilder sb = new StringBuilder();
        for (int i = start; i < lines.size(); i++) {
            sb.append(lines.get(i)).append('\n');
        }
        try (FileOutputStream fos = new FileOutputStream(file, false)) {
            fos.write(sb.toString().getBytes(StandardCharsets.UTF_8));
        } catch (IOException ignored) {
        }
    }
}
