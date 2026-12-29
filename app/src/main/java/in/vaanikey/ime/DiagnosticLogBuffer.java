package in.vaanikey.ime;

import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Date;
import java.util.Deque;
import java.util.List;
import java.util.Locale;

/**
 * Pure Java, thread-safe, bounded ring buffer for VaaniKey diagnostic logs.
 * Keeps entries strictly bounded so memory and disk usage never grow unbounded.
 */
public final class DiagnosticLogBuffer {

    public enum Category {
        ALL,
        VOICE,
        TEXT,
        ERROR,
        IME,
        POPUP
    }

    public static final class Entry {
        public final long timestampMs;
        public final String timeText;
        public final Category category;
        public final String tag;
        public final String message;

        public Entry(long timestampMs, String timeText, Category category, String tag, String message) {
            this.timestampMs = timestampMs;
            this.timeText = timeText;
            this.category = category != null ? category : Category.IME;
            this.tag = tag != null ? tag : "LOG";
            this.message = message != null ? message : "";
        }

        public String formatLine() {
            return "[" + timeText + "] [" + category.name() + "/" + tag + "] " + message;
        }
    }

    public static final int DEFAULT_MAX_ENTRIES = 600;
    private static final int MAX_SINGLE_MESSAGE_CHARS = 1200;

    private final int maxEntries;
    private final Deque<Entry> entries = new ArrayDeque<>();
    private final SimpleDateFormat timeFmt = new SimpleDateFormat("HH:mm:ss.SSS", Locale.ROOT);

    public DiagnosticLogBuffer() {
        this(DEFAULT_MAX_ENTRIES);
    }

    public DiagnosticLogBuffer(int maxEntries) {
        this.maxEntries = Math.max(50, maxEntries);
    }

    public synchronized Entry add(Category category, String tag, String message) {
        long now = System.currentTimeMillis();
        String timeStr = timeFmt.format(new Date(now));
        return addAt(now, timeStr, category, tag, message);
    }

    public synchronized Entry addAt(long timestampMs, String timeText, Category category, String tag, String message) {
        String safeMsg = sanitizeMessage(message);
        Entry entry = new Entry(timestampMs, timeText, category, tag, safeMsg);
        while (entries.size() >= maxEntries) {
            entries.removeFirst();
        }
        entries.addLast(entry);
        return entry;
    }

    public synchronized void clear() {
        entries.clear();
    }

    public synchronized int size() {
        return entries.size();
    }

    public synchronized int countByCategory(Category category) {
        if (category == Category.ALL) return entries.size();
        int count = 0;
        for (Entry e : entries) {
            if (e.category == category) count++;
        }
        return count;
    }

    public synchronized List<Entry> getEntries(Category filter, boolean newestFirst) {
        List<Entry> out = new ArrayList<>(entries.size());
        for (Entry e : entries) {
            if (filter == null || filter == Category.ALL || e.category == filter) {
                out.add(e);
            }
        }
        if (newestFirst) {
            List<Entry> rev = new ArrayList<>(out.size());
            for (int i = out.size() - 1; i >= 0; i--) {
                rev.add(out.get(i));
            }
            return rev;
        }
        return out;
    }

    public synchronized String formatReport(String header, Category filter) {
        StringBuilder sb = new StringBuilder();
        if (header != null && !header.isEmpty()) {
            sb.append(header).append('\n');
            sb.append("----------------------------------------\n");
        }
        List<Entry> list = getEntries(filter, false);
        if (list.isEmpty()) {
            sb.append("(No log entries for filter: ")
                    .append(filter != null ? filter.name() : "ALL")
                    .append(")\n");
        } else {
            for (Entry e : list) {
                sb.append(e.formatLine()).append('\n');
            }
        }
        return sb.toString();
    }

    /**
     * Formats dictated/editor text safely for diagnostic logs:
     * - Never logs content from password fields.
     * - When text logging is disabled, emits length only.
     * - Escapes newlines/tabs so every log line stays unambiguous and readable.
     */
    public static String describeText(String text, boolean includeText, boolean isPasswordField) {
        if (isPasswordField) {
            return "[REDACTED:password]";
        }
        if (text == null) {
            return "null";
        }
        if (!includeText) {
            return "<len=" + text.length() + ">";
        }
        String escaped = text
                .replace("\\", "\\\\")
                .replace("\n", "\\n")
                .replace("\r", "\\r")
                .replace("\t", "\\t");
        if (escaped.length() > 300) {
            escaped = escaped.substring(0, 300) + "…(len=" + text.length() + ")";
        }
        return "\"" + escaped + "\" (len=" + text.length() + ")";
    }

    public static String describeCandidates(List<String> matches, float[] scores, boolean includeText, boolean isPasswordField) {
        if (matches == null) {
            return "null";
        }
        if (matches.isEmpty()) {
            return "[]";
        }
        StringBuilder sb = new StringBuilder("[");
        int limit = Math.min(matches.size(), 5);
        for (int i = 0; i < limit; i++) {
            if (i > 0) sb.append(", ");
            sb.append('#').append(i).append('=');
            sb.append(describeText(matches.get(i), includeText, isPasswordField));
            if (scores != null && i < scores.length) {
                sb.append(String.format(Locale.ROOT, " conf=%.2f", scores[i]));
            }
        }
        if (matches.size() > limit) {
            sb.append(", ...+").append(matches.size() - limit);
        }
        sb.append(']');
        return sb.toString();
    }

    /**
     * Parses a persisted log line produced by {@link Entry#formatLine()}.
     * Returns null if the line does not match the structured format.
     */
    public static Entry parseLine(String line) {
        if (line == null || !line.startsWith("[")) return null;
        int tEnd = line.indexOf("] [");
        if (tEnd <= 1) return null;
        String timeStr = line.substring(1, tEnd);
        int metaEnd = line.indexOf("] ", tEnd + 3);
        if (metaEnd <= tEnd + 3) return null;
        String meta = line.substring(tEnd + 3, metaEnd);
        int slash = meta.indexOf('/');
        String catStr = slash > 0 ? meta.substring(0, slash) : meta;
        String tag = slash > 0 ? meta.substring(slash + 1) : "LOG";
        Category cat;
        try {
            cat = Category.valueOf(catStr);
        } catch (IllegalArgumentException e) {
            cat = Category.IME;
        }
        String msg = line.substring(metaEnd + 2);
        return new Entry(0L, timeStr, cat, tag, msg);
    }

    private static String sanitizeMessage(String message) {
        if (message == null) return "";
        String clean = message.replace('\n', ' ').replace('\r', ' ');
        if (clean.length() > MAX_SINGLE_MESSAGE_CHARS) {
            return clean.substring(0, MAX_SINGLE_MESSAGE_CHARS) + "…";
        }
        return clean;
    }
}
