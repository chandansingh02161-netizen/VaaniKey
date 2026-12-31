package in.vaanikey.ime;

import java.util.ArrayList;
import java.util.List;

/**
 * Pure-Java clipboard history manager (zero Android dependencies, unit-tested on JVM).
 * Stores up to MAX_ENTRIES clips with pinned entries always kept ahead of unpinned entries.
 * Uses a safe length-prefixed encoding so newlines, tabs, pipes, and Unicode survive intact.
 */
public final class ClipboardHistoryHelper {

    public static final int MAX_ENTRIES = 20;
    public static final int MAX_CLIP_LENGTH = 2000;

    public static final class ClipEntry {
        public final String text;
        public final boolean pinned;
        public final long timestampMs;

        public ClipEntry(String text, boolean pinned, long timestampMs) {
            this.text = text;
            this.pinned = pinned;
            this.timestampMs = timestampMs;
        }
    }

    private ClipboardHistoryHelper() {
    }

    public static List<ClipEntry> addClip(List<ClipEntry> existing, String rawText, boolean isSensitive, long nowMs) {
        List<ClipEntry> out = existing != null ? new ArrayList<>(existing) : new ArrayList<>();
        if (isSensitive || rawText == null) {
            return trim(out);
        }
        String text = rawText.trim();
        if (text.isEmpty()) {
            return trim(out);
        }
        if (text.length() > MAX_CLIP_LENGTH) {
            text = text.substring(0, MAX_CLIP_LENGTH);
        }

        boolean wasPinned = false;
        for (int i = out.size() - 1; i >= 0; i--) {
            ClipEntry e = out.get(i);
            if (e.text.equals(text)) {
                wasPinned = wasPinned || e.pinned;
                out.remove(i);
            }
        }
        out.add(0, new ClipEntry(text, wasPinned, nowMs));
        return sortPinnedFirst(trim(out));
    }

    public static List<ClipEntry> togglePin(List<ClipEntry> existing, String targetText) {
        List<ClipEntry> out = new ArrayList<>();
        if (existing == null || targetText == null) return out;
        for (ClipEntry e : existing) {
            if (e.text.equals(targetText)) {
                out.add(new ClipEntry(e.text, !e.pinned, e.timestampMs));
            } else {
                out.add(e);
            }
        }
        return sortPinnedFirst(out);
    }

    public static List<ClipEntry> deleteClip(List<ClipEntry> existing, String targetText) {
        List<ClipEntry> out = new ArrayList<>();
        if (existing == null) return out;
        for (ClipEntry e : existing) {
            if (!e.text.equals(targetText)) {
                out.add(e);
            }
        }
        return out;
    }

    public static List<ClipEntry> clearUnpinned(List<ClipEntry> existing) {
        List<ClipEntry> out = new ArrayList<>();
        if (existing == null) return out;
        for (ClipEntry e : existing) {
            if (e.pinned) {
                out.add(e);
            }
        }
        return out;
    }

    private static List<ClipEntry> sortPinnedFirst(List<ClipEntry> list) {
        List<ClipEntry> pinned = new ArrayList<>();
        List<ClipEntry> regular = new ArrayList<>();
        for (ClipEntry e : list) {
            if (e.pinned) pinned.add(e);
            else regular.add(e);
        }
        List<ClipEntry> merged = new ArrayList<>(pinned.size() + regular.size());
        merged.addAll(pinned);
        merged.addAll(regular);
        return merged;
    }

    private static List<ClipEntry> trim(List<ClipEntry> list) {
        List<ClipEntry> sorted = sortPinnedFirst(list);
        if (sorted.size() <= MAX_ENTRIES) {
            return sorted;
        }
        // Drop oldest unpinned items first; only drop pinned if pinned alone exceed cap
        while (sorted.size() > MAX_ENTRIES) {
            int dropIdx = -1;
            for (int i = sorted.size() - 1; i >= 0; i--) {
                if (!sorted.get(i).pinned) {
                    dropIdx = i;
                    break;
                }
            }
            if (dropIdx < 0) dropIdx = sorted.size() - 1;
            sorted.remove(dropIdx);
        }
        return sorted;
    }

    /**
     * Format per record: "<1|0>,<timestampMs>,<textLen>:<text>\n"
     * Length-prefixed so arbitrary text (including newlines/colons/emojis) round-trips losslessly.
     */
    public static String serialize(List<ClipEntry> list) {
        if (list == null || list.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        for (ClipEntry e : list) {
            if (e == null || e.text == null) continue;
            sb.append(e.pinned ? '1' : '0')
                    .append(',')
                    .append(e.timestampMs)
                    .append(',')
                    .append(e.text.length())
                    .append(':')
                    .append(e.text)
                    .append('\n');
        }
        return sb.toString();
    }

    public static List<ClipEntry> deserialize(String raw) {
        List<ClipEntry> out = new ArrayList<>();
        if (raw == null || raw.isEmpty()) return out;
        int pos = 0;
        int total = raw.length();
        while (pos < total) {
            int colon = raw.indexOf(':', pos);
            if (colon < 0) break;
            String header = raw.substring(pos, colon);
            String[] parts = header.split(",");
            if (parts.length != 3) break;
            try {
                boolean pinned = "1".equals(parts[0]);
                long ts = Long.parseLong(parts[1]);
                int len = Integer.parseInt(parts[2]);
                int start = colon + 1;
                if (len < 0 || start + len > total) break;
                String text = raw.substring(start, start + len);
                out.add(new ClipEntry(text, pinned, ts));
                pos = start + len;
                if (pos < total && raw.charAt(pos) == '\n') {
                    pos++;
                }
            } catch (NumberFormatException e) {
                break;
            }
        }
        return sortPinnedFirst(out);
    }

    public static String previewLabel(String text, int maxChars) {
        if (text == null) return "";
        String singleLine = text.replace('\n', ' ').replace('\r', ' ').trim();
        while (singleLine.contains("  ")) {
            singleLine = singleLine.replace("  ", " ");
        }
        if (singleLine.length() <= maxChars) return singleLine;
        return singleLine.substring(0, Math.max(1, maxChars - 1)) + "…";
    }
}
