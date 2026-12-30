package in.vaanikey.ime;

import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.Deque;
import java.util.List;
import java.util.Locale;

/**
 * Pure Java, thread-safe, bounded ring buffer for VaaniKey diagnostic logs.
 *
 * Improvements over v1.3.0:
 * - Full date + millisecond timestamps (yyyy-MM-dd HH:mm:ss.SSS)
 * - Monotonic sequence numbers (#seq) so same-millisecond events stay in strict causal order
 * - Thread label on every entry
 * - CRASH category for uncaught exceptions
 * - Backward-compatible parser for legacy [HH:mm:ss.SSS] [CAT/TAG] lines
 * - Tracks evicted/dropped entry counts for transparent reporting
 */
public final class DiagnosticLogBuffer {

    public enum Category {
        ALL,
        CRASH,
        ERROR,
        VOICE,
        TEXT,
        POPUP,
        IME
    }

    public static final class Entry {
        public final long seq;
        public final long timestampMs;
        public final String timeText;
        public final Category category;
        public final String tag;
        public final String thread;
        public final String message;

        public Entry(long seq, long timestampMs, String timeText, Category category,
                     String tag, String thread, String message) {
            this.seq = seq;
            this.timestampMs = timestampMs;
            this.timeText = timeText != null ? timeText : "";
            this.category = category != null ? category : Category.IME;
            this.tag = (tag != null && !tag.isEmpty()) ? tag : "LOG";
            this.thread = (thread != null && !thread.isEmpty()) ? thread : "?";
            this.message = message != null ? message : "";
        }

        public Entry(long timestampMs, String timeText, Category category, String tag, String message) {
            this(0L, timestampMs, timeText, category, tag, "?", message);
        }

        public String formatLine() {
            return "[" + timeText + "] [#" + seq + "] [" + category.name() + "/" + tag + "] [" + thread + "] " + message;
        }
    }

    public static final int DEFAULT_MAX_ENTRIES = 1200;
    private static final int MAX_SINGLE_MESSAGE_CHARS = 4000;
    private static final String FULL_TIME_PATTERN = "yyyy-MM-dd HH:mm:ss.SSS";

    private final int maxEntries;
    private final Deque<Entry> entries = new ArrayDeque<>();
    private final SimpleDateFormat fullTimeFmt = new SimpleDateFormat(FULL_TIME_PATTERN, Locale.ROOT);
    private long nextSeq = 1L;
    private long droppedCount = 0L;

    public DiagnosticLogBuffer() {
        this(DEFAULT_MAX_ENTRIES);
    }

    public DiagnosticLogBuffer(int maxEntries) {
        this.maxEntries = Math.max(50, maxEntries);
        this.fullTimeFmt.setLenient(false);
    }

    public synchronized Entry add(Category category, String tag, String message) {
        String threadName = Thread.currentThread().getName();
        return add(category, tag, threadName, message);
    }

    public synchronized Entry add(Category category, String tag, String thread, String message) {
        long now = System.currentTimeMillis();
        String timeStr = fullTimeFmt.format(new Date(now));
        long seq = nextSeq++;
        return addInternal(new Entry(seq, now, timeStr, category, sanitizeToken(tag, "LOG"),
                sanitizeToken(thread, "?"), sanitizeMessage(message)));
    }

    public synchronized Entry addAt(long timestampMs, String timeText, Category category, String tag, String message) {
        long seq = nextSeq++;
        return addInternal(new Entry(seq, timestampMs, timeText, category, sanitizeToken(tag, "LOG"),
                "?", sanitizeMessage(message)));
    }

    public synchronized Entry addParsed(Entry parsed) {
        if (parsed == null) return null;
        long seq = parsed.seq > 0L ? parsed.seq : nextSeq++;
        if (seq >= nextSeq) {
            nextSeq = seq + 1L;
        }
        return addInternal(new Entry(seq, parsed.timestampMs, parsed.timeText,
                parsed.category, sanitizeToken(parsed.tag, "LOG"),
                sanitizeToken(parsed.thread, "?"), sanitizeMessage(parsed.message)));
    }

    private Entry addInternal(Entry entry) {
        while (entries.size() >= maxEntries) {
            entries.removeFirst();
            droppedCount++;
        }
        entries.addLast(entry);
        return entry;
    }

    public synchronized long getNextSeq() {
        return nextSeq;
    }

    public synchronized int getMaxEntries() {
        return maxEntries;
    }

    public synchronized long getDroppedCount() {
        return droppedCount;
    }

    public synchronized void clear() {
        entries.clear();
        droppedCount = 0L;
        nextSeq = 1L;
    }

    public synchronized int size() {
        return entries.size();
    }

    public synchronized int countByCategory(Category category) {
        if (category == null || category == Category.ALL) return entries.size();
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
        // Sort deterministically by monotonic sequence number (handles reloaded entries & clock jumps).
        Collections.sort(out, new Comparator<Entry>() {
            @Override
            public int compare(Entry a, Entry b) {
                int bySeq = Long.compare(a.seq, b.seq);
                if (bySeq != 0) return newestFirst ? -bySeq : bySeq;
                int byTime = Long.compare(a.timestampMs, b.timestampMs);
                return newestFirst ? -byTime : byTime;
            }
        });
        return out;
    }

    public synchronized String formatReport(String header, Category filter) {
        StringBuilder sb = new StringBuilder();
        if (header != null && !header.isEmpty()) {
            sb.append(header).append('\n');
            sb.append("----------------------------------------\n");
        }
        Category effective = filter != null ? filter : Category.ALL;
        List<Entry> list = getEntries(effective, false);
        sb.append("Events (filter=").append(effective.name())
                .append(", shown=").append(list.size())
                .append(", totalInBuffer=").append(entries.size())
                .append(", evicted=").append(droppedCount)
                .append(", order=oldest->newest)\n");
        sb.append("----------------------------------------\n");
        if (list.isEmpty()) {
            sb.append("(No log entries for filter: ").append(effective.name()).append(")\n");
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
     * - Escapes newlines/tabs/backslashes so every log line stays unambiguous and readable.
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
        String escaped = escapeForLog(text);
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

    public static String escapeForLog(String text) {
        if (text == null) return "";
        return text
                .replace("\\", "\\\\")
                .replace("\n", "\\n")
                .replace("\r", "\\r")
                .replace("\t", "\\t");
    }

    /**
     * Parses a persisted log line produced by {@link Entry#formatLine()}.
     * Also remains backward-compatible with legacy v1.3.0 lines:
     *   [HH:mm:ss.SSS] [CATEGORY/TAG] message
     * Returns null if the line does not match either structured format.
     */
    public static Entry parseLine(String line) {
        if (line == null || !line.startsWith("[")) return null;
        int tEnd = line.indexOf("] [");
        if (tEnd <= 1) return null;
        String timeStr = line.substring(1, tEnd);
        long parsedTs = parseTimestampMs(timeStr);

        int pos = tEnd + 3;
        long seq = 0L;
        String thread = "?";

        // New v1.3.3 format has optional [#seq] right after timestamp.
        if (line.startsWith("#", pos)) {
            int seqEnd = line.indexOf("] [", pos);
            if (seqEnd <= pos + 1) return null;
            try {
                seq = Long.parseLong(line.substring(pos + 1, seqEnd));
            } catch (NumberFormatException ignored) {
                return null;
            }
            pos = seqEnd + 3;
        }

        // Next bracket holds [CATEGORY/TAG]
        int metaEnd = line.indexOf("] ", pos);
        if (metaEnd <= pos) return null;
        String meta = line.substring(pos, metaEnd);
        int slash = meta.indexOf('/');
        String catStr = slash > 0 ? meta.substring(0, slash) : meta;
        String tag = slash > 0 ? meta.substring(slash + 1) : "LOG";
        Category cat;
        try {
            cat = Category.valueOf(catStr);
        } catch (IllegalArgumentException e) {
            cat = Category.IME;
        }

        int msgStart = metaEnd + 2;
        // New v1.3.3 format also carries [thread] right after [CATEGORY/TAG].
        if (seq > 0L && msgStart < line.length() && line.charAt(msgStart) == '[') {
            int thrEnd = line.indexOf("] ", msgStart + 1);
            if (thrEnd > msgStart + 1 && thrEnd - msgStart <= 64) {
                thread = line.substring(msgStart + 1, thrEnd);
                msgStart = thrEnd + 2;
            }
        }

        String msg = msgStart <= line.length() ? line.substring(msgStart) : "";
        return new Entry(seq, parsedTs, timeStr, cat, tag, thread, msg);
    }

    private static long parseTimestampMs(String timeStr) {
        if (timeStr == null || timeStr.length() < 19) return 0L;
        try {
            SimpleDateFormat fmt = new SimpleDateFormat(FULL_TIME_PATTERN, Locale.ROOT);
            fmt.setLenient(false);
            Date d = fmt.parse(timeStr);
            return d != null ? d.getTime() : 0L;
        } catch (ParseException ignored) {
            return 0L;
        }
    }

    private static String sanitizeToken(String value, String fallback) {
        if (value == null) return fallback;
        String clean = value.replace('[', '(')
                .replace(']', ')')
                .replace('/', '_')
                .replace('\n', ' ')
                .replace('\r', ' ')
                .trim();
        if (clean.isEmpty()) return fallback;
        return clean.length() > 40 ? clean.substring(0, 40) : clean;
    }

    private static String sanitizeMessage(String message) {
        if (message == null) return "";
        String clean = message
                .replace("\r\n", " | ")
                .replace('\n', ' ')
                .replace('\r', ' ');
        if (clean.length() > MAX_SINGLE_MESSAGE_CHARS) {
            return clean.substring(0, MAX_SINGLE_MESSAGE_CHARS) + "…(truncated)";
        }
        return clean;
    }
}
