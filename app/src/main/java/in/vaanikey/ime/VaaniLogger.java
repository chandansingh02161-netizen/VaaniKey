package in.vaanikey.ime;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;
import android.speech.SpeechRecognizer;
import android.view.accessibility.AccessibilityManager;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * Local-only, crash-safe diagnostic logger for investigating voice typing,
 * script separation, punctuation, and InputConnection text-commit behavior.
 *
 * Improvements in v1.3.3:
 * - Synchronous global UncaughtExceptionHandler saving full stack traces to vaanikey_crash.log
 *   and mirroring a [CRASH/UNCAUGHT] line into vaanikey_debug.log with fsync.
 * - Pre-init buffering so entries logged before init(context) are never dropped.
 * - Atomic temp-file + rename rotation (never truncates log file to 0 bytes on kill/crash).
 * - Explicit flush(timeoutMs) for lifecycle boundaries, Refresh, Copy, Share, Save, and Clear.
 * - Disk change detection so entries written across restarts/crashes are reloaded accurately.
 * - Write-error tracking surfaced in the report header (no silent swallowing).
 * - File export helper for untruncated Share/Save via LogExportProvider / SAF.
 */
public final class VaaniLogger {

    public static final String LOG_FILE_NAME = "vaanikey_debug.log";
    public static final String CRASH_FILE_NAME = "vaanikey_crash.log";
    public static final String EXPORTS_DIR_NAME = "exports";

    private static final long MAX_FILE_BYTES = 512L * 1024L;
    private static final int TRIM_KEEP_LINES = 900;
    private static final int MAX_EXPORT_FILES = 5;
    private static final int MAX_CRASH_BYTES = 64 * 1024;

    private static final DiagnosticLogBuffer BUFFER = new DiagnosticLogBuffer(DiagnosticLogBuffer.DEFAULT_MAX_ENTRIES);
    private static final ExecutorService IO_EXECUTOR = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "vaanikey-log-io");
        t.setDaemon(true);
        return t;
    });
    private static final Object FILE_LOCK = new Object();
    private static final Object PRE_INIT_LOCK = new Object();
    private static final List<String> PRE_INIT_LINES = new ArrayList<>();

    private static volatile Context appContextRef = null;
    private static volatile boolean loadedFromDisk = false;
    private static volatile boolean enabled = true;
    private static volatile boolean includeText = true;
    private static volatile File logFileRef = null;
    private static volatile File crashFileRef = null;
    private static volatile long lastKnownFileSize = -1L;
    private static volatile long lastKnownFileMtime = -1L;

    private static volatile String lastWriteError = "";
    private static volatile int writeErrorCount = 0;

    private static volatile boolean crashHandlerInstalled = false;
    private static volatile Thread.UncaughtExceptionHandler previousCrashHandler = null;

    private VaaniLogger() {
    }

    public static void init(Context context) {
        if (context == null) return;
        Context appCtx = context.getApplicationContext();
        appContextRef = appCtx;
        VaaniPrefs prefs = new VaaniPrefs(appCtx);
        enabled = prefs.isDiagnosticLoggingEnabled();
        includeText = prefs.isLogIncludeText();

        File filesDir = appCtx.getFilesDir();
        File file = new File(filesDir, LOG_FILE_NAME);
        File crashFile = new File(filesDir, CRASH_FILE_NAME);
        logFileRef = file;
        crashFileRef = crashFile;

        installCrashHandler(appCtx);

        boolean shouldLoad = false;
        synchronized (FILE_LOCK) {
            if (!loadedFromDisk) {
                loadedFromDisk = true;
                shouldLoad = true;
            }
        }
        if (shouldLoad) {
            synchronized (FILE_LOCK) {
                loadFromFileLocked(file);
            }
        }

        flushPreInitLines(file);
    }

    public static void installCrashHandler(Context context) {
        if (context != null && appContextRef == null) {
            appContextRef = context.getApplicationContext();
        }
        if (crashHandlerInstalled) return;
        synchronized (VaaniLogger.class) {
            if (crashHandlerInstalled) return;
            previousCrashHandler = Thread.getDefaultUncaughtExceptionHandler();
            Thread.setDefaultUncaughtExceptionHandler((thread, throwable) -> {
                try {
                    recordCrashSync(thread, throwable);
                } catch (Throwable ignored) {
                    // Never mask the original crash
                } finally {
                    Thread.UncaughtExceptionHandler prev = previousCrashHandler;
                    if (prev != null) {
                        prev.uncaughtException(thread, throwable);
                    }
                }
            });
            crashHandlerInstalled = true;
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
        if (value) {
            ime("LOG_STATE", "Diagnostic logging enabled");
        }
    }

    public static void setIncludeText(Context context, boolean value) {
        includeText = value;
        if (context != null) {
            new VaaniPrefs(context).setLogIncludeText(value);
        }
        ime("LOG_STATE", "includeText=" + value);
    }

    public static void voice(String tag, String message) {
        log(DiagnosticLogBuffer.Category.VOICE, tag, message, false);
    }

    public static void text(String tag, String message) {
        log(DiagnosticLogBuffer.Category.TEXT, tag, message, false);
    }

    public static void error(String tag, String message) {
        log(DiagnosticLogBuffer.Category.ERROR, tag, message, true);
    }

    public static void crash(String tag, String message) {
        log(DiagnosticLogBuffer.Category.CRASH, tag, message, true);
    }

    public static void ime(String tag, String message) {
        log(DiagnosticLogBuffer.Category.IME, tag, message, false);
    }

    public static void popup(String tag, String message) {
        log(DiagnosticLogBuffer.Category.POPUP, tag, message, false);
    }

    public static String describeText(String text, boolean isPasswordField) {
        return DiagnosticLogBuffer.describeText(text, includeText, isPasswordField);
    }

    public static String describeCandidates(List<String> matches, float[] scores, boolean isPasswordField) {
        return DiagnosticLogBuffer.describeCandidates(matches, scores, includeText, isPasswordField);
    }

    public static void log(DiagnosticLogBuffer.Category category, String tag, String message) {
        boolean important = (category == DiagnosticLogBuffer.Category.ERROR
                || category == DiagnosticLogBuffer.Category.CRASH);
        log(category, tag, message, important);
    }

    public static void log(DiagnosticLogBuffer.Category category, String tag, String message, boolean fsync) {
        if (!enabled && category != DiagnosticLogBuffer.Category.CRASH) return;
        final String threadName = Thread.currentThread().getName();
        final DiagnosticLogBuffer.Entry entry = BUFFER.add(category, tag, threadName, message);
        final String line = entry.formatLine() + "\n";
        final File target = logFileRef;
        if (target == null) {
            synchronized (PRE_INIT_LOCK) {
                if (PRE_INIT_LINES.size() < 200) {
                    PRE_INIT_LINES.add(line);
                }
            }
            return;
        }
        if (category == DiagnosticLogBuffer.Category.CRASH) {
            appendLineSync(target, line, true);
            return;
        }
        IO_EXECUTOR.execute(() -> appendLineSync(target, line, fsync));
    }

    /**
     * Waits for queued async log writes to complete on disk.
     * Safe to call from lifecycle hooks and LogActivity actions.
     */
    public static boolean flush(long timeoutMs) {
        final File target = logFileRef;
        if (target != null) {
            flushPreInitLines(target);
        }
        final CountDownLatch latch = new CountDownLatch(1);
        try {
            IO_EXECUTOR.execute(latch::countDown);
            return latch.await(Math.max(50L, timeoutMs), TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        } catch (RuntimeException e) {
            return false;
        }
    }

    /**
     * Ensures in-memory buffer stays synced with disk (e.g. after crash/restart or external write).
     */
    public static void syncFromDisk(Context context) {
        if (context != null) {
            init(context);
        }
        flush(1000L);
        File file = logFileRef;
        if (file == null) return;
        synchronized (FILE_LOCK) {
            if (!file.exists()) {
                if (BUFFER.size() > 0 && lastKnownFileSize > 0L) {
                    BUFFER.clear();
                }
                lastKnownFileSize = 0L;
                lastKnownFileMtime = 0L;
                return;
            }
            long len = file.length();
            long mtime = file.lastModified();
            if (len != lastKnownFileSize || mtime != lastKnownFileMtime) {
                loadFromFileLocked(file);
            }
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

    public static boolean hasCrashReport() {
        File cf = crashFileRef;
        return cf != null && cf.exists() && cf.length() > 0L;
    }

    public static String getCrashReportText() {
        File cf = crashFileRef;
        if (cf == null || !cf.exists() || !cf.isFile()) return "";
        synchronized (FILE_LOCK) {
            try (FileInputStream fis = new FileInputStream(cf)) {
                byte[] buf = new byte[(int) Math.min(cf.length(), MAX_CRASH_BYTES)];
                int total = 0;
                while (total < buf.length) {
                    int n = fis.read(buf, total, buf.length - total);
                    if (n <= 0) break;
                    total += n;
                }
                return new String(buf, 0, total, StandardCharsets.UTF_8);
            } catch (IOException e) {
                return "(Failed to read crash report: " + e.getMessage() + ")";
            }
        }
    }

    public static long getLogFileSizeBytes() {
        File f = logFileRef;
        return (f != null && f.exists()) ? f.length() : 0L;
    }

    public static String getWriteErrorSummary() {
        if (writeErrorCount == 0 && (lastWriteError == null || lastWriteError.isEmpty())) {
            return "OK";
        }
        return "ERRORS=" + writeErrorCount + " (" + lastWriteError + ")";
    }

    public static String buildFullReport(Context context, DiagnosticLogBuffer.Category filter) {
        if (context != null) {
            syncFromDisk(context);
        } else {
            flush(1000L);
        }
        StringBuilder sb = new StringBuilder();
        sb.append(buildDeviceHeader(context)).append('\n');
        String crashText = getCrashReportText();
        if (!crashText.isEmpty()) {
            sb.append("========================================\n");
            sb.append("SAVED CRASH REPORT (vaanikey_crash.log)\n");
            sb.append("========================================\n");
            sb.append(crashText.trim()).append("\n\n");
        }
        sb.append(BUFFER.formatReport(null, filter));
        return sb.toString();
    }

    public static File getExportsDir(Context context) {
        File dir = new File(context.getFilesDir(), EXPORTS_DIR_NAME);
        if (!dir.exists()) {
            //noinspection ResultOfMethodCallIgnored
            dir.mkdirs();
        }
        return dir;
    }

    public static String buildSuggestedExportName(DiagnosticLogBuffer.Category filter) {
        String stamp = new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.ROOT).format(new Date());
        String suffix = (filter != null && filter != DiagnosticLogBuffer.Category.ALL)
                ? ("-" + filter.name().toLowerCase(Locale.ROOT))
                : "";
        return "vaanikey-log-" + stamp + suffix + ".txt";
    }

    /**
     * Writes the complete UTF-8 diagnostic report to <filesDir>/exports/ so it can be
     * shared cleanly via LogExportProvider (avoiding Android Binder TransactionTooLargeException).
     */
    public static File exportReportToFile(Context context, DiagnosticLogBuffer.Category filter) throws IOException {
        String report = buildFullReport(context, filter);
        File dir = getExportsDir(context);
        pruneOldExports(dir);
        File out = new File(dir, buildSuggestedExportName(filter));
        File tmp = new File(dir, out.getName() + ".tmp");
        try (FileOutputStream fos = new FileOutputStream(tmp, false)) {
            fos.write(report.getBytes(StandardCharsets.UTF_8));
            fos.flush();
            try {
                fos.getFD().sync();
            } catch (IOException ignored) {
            }
        }
        if (out.exists()) {
            //noinspection ResultOfMethodCallIgnored
            out.delete();
        }
        if (!tmp.renameTo(out)) {
            try (FileOutputStream fos = new FileOutputStream(out, false)) {
                fos.write(report.getBytes(StandardCharsets.UTF_8));
                fos.flush();
            }
            //noinspection ResultOfMethodCallIgnored
            tmp.delete();
        }
        return out;
    }

    private static void pruneOldExports(File dir) {
        File[] files = dir.listFiles((d, name) -> name.endsWith(".txt") || name.endsWith(".tmp"));
        if (files == null || files.length < MAX_EXPORT_FILES) return;
        Arrays.sort(files, Comparator.comparingLong(File::lastModified));
        int toDelete = files.length - MAX_EXPORT_FILES + 1;
        for (int i = 0; i < toDelete; i++) {
            //noinspection ResultOfMethodCallIgnored
            files[i].delete();
        }
    }

    public static void clear(Context context) {
        if (context != null) {
            init(context);
        }
        // Wait for any in-flight async writes to finish BEFORE deleting files so nothing reappears.
        flush(1500L);
        synchronized (PRE_INIT_LOCK) {
            PRE_INIT_LINES.clear();
        }
        final File target = logFileRef;
        final File crash = crashFileRef;
        synchronized (FILE_LOCK) {
            BUFFER.clear();
            writeErrorCount = 0;
            lastWriteError = "";
            if (target != null) {
                File tmp = new File(target.getParentFile(), target.getName() + ".tmp");
                if (tmp.exists()) {
                    //noinspection ResultOfMethodCallIgnored
                    tmp.delete();
                }
                if (target.exists()) {
                    //noinspection ResultOfMethodCallIgnored
                    target.delete();
                }
            }
            if (crash != null && crash.exists()) {
                //noinspection ResultOfMethodCallIgnored
                crash.delete();
            }
            lastKnownFileSize = 0L;
            lastKnownFileMtime = 0L;
        }
        if (context != null) {
            File exportsDir = new File(context.getFilesDir(), EXPORTS_DIR_NAME);
            File[] exports = exportsDir.listFiles();
            if (exports != null) {
                for (File f : exports) {
                    //noinspection ResultOfMethodCallIgnored
                    f.delete();
                }
            }
        }
    }

    public static String buildDeviceHeader(Context context) {
        StringBuilder sb = new StringBuilder();
        SimpleDateFormat fmt = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS Z", Locale.ROOT);
        String now = fmt.format(new Date());
        sb.append("VaaniKey Diagnostic Log\n");
        sb.append("Generated: ").append(now)
                .append(" (tz=").append(TimeZone.getDefault().getID()).append(")\n");
        sb.append("Device: ").append(Build.MANUFACTURER).append(' ').append(Build.MODEL)
                .append(" | Android ").append(Build.VERSION.RELEASE)
                .append(" (API ").append(Build.VERSION.SDK_INT).append(")\n");
        if (context != null) {
            VaaniPrefs prefs = new VaaniPrefs(context);
            long verCode = AppUpdater.getCurrentVersionCode(context);
            sb.append("App: v").append(AppUpdater.getCurrentVersionName(context))
                    .append(" (code ").append(verCode).append(")\n");
            boolean micGranted = context.checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                    == PackageManager.PERMISSION_GRANTED;
            sb.append("Permissions: RECORD_AUDIO=").append(micGranted ? "GRANTED" : "DENIED").append('\n');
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
                    .append(" logEnabled=").append(enabled)
                    .append('\n');
            StringBuilder engList = new StringBuilder();
            for (VoiceTypingController.EngineInfo ei : engines) {
                if (ei.componentFlat == null || ei.componentFlat.isEmpty()) continue;
                if (engList.length() > 0) engList.append(", ");
                engList.append(ei.componentFlat);
            }
            sb.append("Engines: ").append(engList.length() > 0 ? engList.toString() : "<none>").append('\n');
        }
        sb.append("Buffer: ").append(BUFFER.size()).append('/').append(BUFFER.getMaxEntries())
                .append(" (Crash=").append(BUFFER.countByCategory(DiagnosticLogBuffer.Category.CRASH))
                .append(", Error=").append(BUFFER.countByCategory(DiagnosticLogBuffer.Category.ERROR))
                .append(", Evicted=").append(BUFFER.getDroppedCount())
                .append(", CrashFile=").append(hasCrashReport() ? "PRESENT" : "none")
                .append(")\n");
        sb.append("Storage: fileBytes=").append(getLogFileSizeBytes())
                .append(" writeStatus=").append(getWriteErrorSummary())
                .append(" crashHandler=").append(crashHandlerInstalled ? "ON" : "OFF");
        return sb.toString();
    }

    private static void recordCrashSync(Thread thread, Throwable throwable) {
        StringWriter sw = new StringWriter();
        PrintWriter pw = new PrintWriter(sw);
        if (throwable != null) {
            throwable.printStackTrace(pw);
        } else {
            pw.println("null throwable");
        }
        pw.flush();
        String trace = sw.toString();
        String threadName = thread != null ? thread.getName() : "unknown";
        String summary = (throwable != null ? throwable.getClass().getName() + ": " + throwable.getMessage() : "unknown")
                + " | trace=" + DiagnosticLogBuffer.escapeForLog(trace);

        String now = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS Z", Locale.ROOT).format(new Date());
        StringBuilder crashDoc = new StringBuilder();
        crashDoc.append("Time: ").append(now).append('\n');
        crashDoc.append("Thread: ").append(threadName).append('\n');
        Context ctx = appContextRef;
        if (ctx != null) {
            crashDoc.append("App: v").append(AppUpdater.getCurrentVersionName(ctx))
                    .append(" (code ").append(AppUpdater.getCurrentVersionCode(ctx)).append(")\n");
        }
        crashDoc.append("Device: ").append(Build.MANUFACTURER).append(' ').append(Build.MODEL)
                .append(" | Android ").append(Build.VERSION.RELEASE)
                .append(" (API ").append(Build.VERSION.SDK_INT).append(")\n");
        crashDoc.append("Exception:\n").append(trace).append('\n');

        File cf = crashFileRef;
        if (cf == null && ctx != null) {
            cf = new File(ctx.getFilesDir(), CRASH_FILE_NAME);
            crashFileRef = cf;
        }
        if (cf != null) {
            writeFileAtomic(cf, crashDoc.toString().getBytes(StandardCharsets.UTF_8));
        }

        // Flush queued async log lines quickly before appending the fatal crash entry.
        flush(400L);
        DiagnosticLogBuffer.Entry entry = BUFFER.add(
                DiagnosticLogBuffer.Category.CRASH, "UNCAUGHT", threadName, summary);
        File lf = logFileRef;
        if (lf == null && ctx != null) {
            lf = new File(ctx.getFilesDir(), LOG_FILE_NAME);
            logFileRef = lf;
        }
        if (lf != null) {
            appendLineSync(lf, entry.formatLine() + "\n", true);
        }
    }

    private static void flushPreInitLines(File file) {
        List<String> pending;
        synchronized (PRE_INIT_LOCK) {
            if (PRE_INIT_LINES.isEmpty()) return;
            pending = new ArrayList<>(PRE_INIT_LINES);
            PRE_INIT_LINES.clear();
        }
        StringBuilder sb = new StringBuilder();
        for (String s : pending) {
            sb.append(s);
        }
        appendLineSync(file, sb.toString(), false);
    }

    private static void loadFromFileLocked(File file) {
        if (file == null || !file.exists() || !file.isFile()) {
            lastKnownFileSize = 0L;
            lastKnownFileMtime = 0L;
            return;
        }
        List<String> lines = new ArrayList<>();
        try (BufferedReader br = new BufferedReader(
                new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8))) {
            String line;
            while ((line = br.readLine()) != null) {
                if (!line.trim().isEmpty()) {
                    lines.add(line);
                }
            }
        } catch (IOException e) {
            recordWriteError("read:" + e.getClass().getSimpleName() + ":" + e.getMessage());
            return;
        }
        BUFFER.clear();
        int start = Math.max(0, lines.size() - BUFFER.getMaxEntries());
        for (int i = start; i < lines.size(); i++) {
            DiagnosticLogBuffer.Entry parsed = DiagnosticLogBuffer.parseLine(lines.get(i));
            if (parsed != null) {
                BUFFER.addParsed(parsed);
            }
        }
        lastKnownFileSize = file.length();
        lastKnownFileMtime = file.lastModified();
    }

    private static void appendLineSync(File file, String line, boolean fsync) {
        if (file == null || line == null || line.isEmpty()) return;
        synchronized (FILE_LOCK) {
            try {
                File parent = file.getParentFile();
                if (parent != null && !parent.exists()) {
                    //noinspection ResultOfMethodCallIgnored
                    parent.mkdirs();
                }
                if (file.exists() && file.length() > MAX_FILE_BYTES) {
                    trimFileAtomicLocked(file);
                }
                try (FileOutputStream fos = new FileOutputStream(file, true)) {
                    fos.write(line.getBytes(StandardCharsets.UTF_8));
                    fos.flush();
                    if (fsync) {
                        try {
                            fos.getFD().sync();
                        } catch (IOException ignored) {
                        }
                    }
                }
                lastKnownFileSize = file.length();
                lastKnownFileMtime = file.lastModified();
            } catch (IOException e) {
                recordWriteError("append:" + e.getClass().getSimpleName() + ":" + e.getMessage());
            }
        }
    }

    private static void trimFileAtomicLocked(File file) {
        List<String> lines = new ArrayList<>();
        try (BufferedReader br = new BufferedReader(
                new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8))) {
            String l;
            while ((l = br.readLine()) != null) {
                if (!l.trim().isEmpty()) lines.add(l);
            }
        } catch (IOException e) {
            recordWriteError("trim-read:" + e.getClass().getSimpleName() + ":" + e.getMessage());
            return;
        }
        int start = Math.max(0, lines.size() - TRIM_KEEP_LINES);
        StringBuilder sb = new StringBuilder();
        for (int i = start; i < lines.size(); i++) {
            sb.append(lines.get(i)).append('\n');
        }
        writeFileAtomic(file, sb.toString().getBytes(StandardCharsets.UTF_8));
    }

    private static void writeFileAtomic(File target, byte[] bytes) {
        File parent = target.getParentFile();
        if (parent != null && !parent.exists()) {
            //noinspection ResultOfMethodCallIgnored
            parent.mkdirs();
        }
        File tmp = new File(parent, target.getName() + ".tmp");
        try {
            try (FileOutputStream fos = new FileOutputStream(tmp, false)) {
                fos.write(bytes);
                fos.flush();
                try {
                    fos.getFD().sync();
                } catch (IOException ignored) {
                }
            }
            if (target.exists() && !tmp.renameTo(target)) {
                // Fallback direct write if rename over existing file fails on OEM FS
                try (FileOutputStream fos = new FileOutputStream(target, false)) {
                    fos.write(bytes);
                    fos.flush();
                    try {
                        fos.getFD().sync();
                    } catch (IOException ignored) {
                    }
                }
                //noinspection ResultOfMethodCallIgnored
                tmp.delete();
            } else if (!target.exists()) {
                if (!tmp.renameTo(target)) {
                    try (FileOutputStream fos = new FileOutputStream(target, false)) {
                        fos.write(bytes);
                        fos.flush();
                    }
                    //noinspection ResultOfMethodCallIgnored
                    tmp.delete();
                }
            }
        } catch (IOException e) {
            recordWriteError("write:" + e.getClass().getSimpleName() + ":" + e.getMessage());
        }
    }

    private static void recordWriteError(String msg) {
        writeErrorCount++;
        lastWriteError = msg;
    }
}
