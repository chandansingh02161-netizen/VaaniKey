package in.vaanikey.ime;

/**
 * Pure-Java semantic version comparison and formatting helpers for in-app updates.
 */
public final class VersionUtils {

    private VersionUtils() {
    }

    /**
     * Parses a version string like "v1.2.3" or "1.0.1-beta" into numeric segments.
     */
    public static int[] parseVersion(String version) {
        if (version == null) return new int[]{0, 0, 0};
        String clean = version.trim();
        if (clean.startsWith("v") || clean.startsWith("V")) {
            clean = clean.substring(1);
        }
        // Strip pre-release or build metadata (e.g. -beta, +123)
        int dash = clean.indexOf('-');
        if (dash >= 0) clean = clean.substring(0, dash);
        int plus = clean.indexOf('+');
        if (plus >= 0) clean = clean.substring(0, plus);

        String[] parts = clean.split("\\.");
        int len = Math.max(3, parts.length);
        int[] nums = new int[len];
        for (int i = 0; i < parts.length; i++) {
            try {
                nums[i] = Integer.parseInt(parts[i].replaceAll("[^0-9]", ""));
            } catch (NumberFormatException ignored) {
                nums[i] = 0;
            }
        }
        return nums;
    }

    /**
     * Returns true strictly if remoteVersion is newer than currentVersion.
     */
    public static boolean isNewerVersion(String remoteVersion, String currentVersion) {
        int[] r = parseVersion(remoteVersion);
        int[] c = parseVersion(currentVersion);
        int max = Math.max(r.length, c.length);
        for (int i = 0; i < max; i++) {
            int rv = i < r.length ? r[i] : 0;
            int cv = i < c.length ? c[i] : 0;
            if (rv != cv) {
                return rv > cv;
            }
        }
        return false;
    }

    /**
     * Normalizes tag display (removes leading 'v').
     */
    public static String normalizeTag(String tag) {
        if (tag == null) return "";
        String t = tag.trim();
        if (t.startsWith("v") || t.startsWith("V")) {
            return t.substring(1);
        }
        return t;
    }

    public static String formatBytes(long bytes) {
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1024 * 1024) return String.format(java.util.Locale.ROOT, "%.0f KB", bytes / 1024.0);
        return String.format(java.util.Locale.ROOT, "%.2f MB", bytes / (1024.0 * 1024.0));
    }
}
