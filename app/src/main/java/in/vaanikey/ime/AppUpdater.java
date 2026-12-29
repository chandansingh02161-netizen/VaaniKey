package in.vaanikey.ime;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Locale;

/**
 * Checks GitHub Releases for newer VaaniKey builds, downloads the APK with
 * progress reporting, verifies its SHA-256 digest when published by GitHub,
 * and launches Android's system package installer safely.
 */
public final class AppUpdater {

    public static final String REPO_OWNER = "chandansingh02161-netizen";
    public static final String REPO_NAME = "VaaniKey";
    public static final String LATEST_RELEASE_API =
            "https://api.github.com/repos/" + REPO_OWNER + "/" + REPO_NAME + "/releases/latest";
    public static final String RELEASES_PAGE_URL =
            "https://github.com/" + REPO_OWNER + "/" + REPO_NAME + "/releases";

    public static final class UpdateInfo {
        public final String tagName;
        public final String versionName;
        public final String title;
        public final String notes;
        public final String releaseUrl;
        public final String apkName;
        public final String apkDownloadUrl;
        public final long apkSizeBytes;
        public final String expectedSha256; // lowercase hex, may be empty

        public UpdateInfo(
                String tagName,
                String versionName,
                String title,
                String notes,
                String releaseUrl,
                String apkName,
                String apkDownloadUrl,
                long apkSizeBytes,
                String expectedSha256) {
            this.tagName = tagName;
            this.versionName = versionName;
            this.title = title;
            this.notes = notes;
            this.releaseUrl = releaseUrl;
            this.apkName = apkName;
            this.apkDownloadUrl = apkDownloadUrl;
            this.apkSizeBytes = apkSizeBytes;
            this.expectedSha256 = expectedSha256;
        }
    }

    public interface CheckCallback {
        void onUpdateAvailable(UpdateInfo info);
        void onUpToDate(String currentVersion);
        void onError(String message);
    }

    public interface DownloadCallback {
        void onProgress(int percent, long downloadedBytes, long totalBytes);
        void onCompleted(File apkFile);
        void onError(String message);
    }

    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private AppUpdater() {
    }

    public static String getCurrentVersionName(Context context) {
        try {
            PackageInfo pi = context.getPackageManager()
                    .getPackageInfo(context.getPackageName(), 0);
            return (pi.versionName != null && !pi.versionName.isEmpty()) ? pi.versionName : "1.0.0";
        } catch (PackageManager.NameNotFoundException e) {
            return "1.0.0";
        }
    }

    public static void checkForUpdate(Context context, CheckCallback callback) {
        final String currentVersion = getCurrentVersionName(context);
        new Thread(() -> {
            HttpURLConnection conn = null;
            try {
                URL url = new URL(LATEST_RELEASE_API);
                conn = (HttpURLConnection) url.openConnection();
                conn.setRequestMethod("GET");
                conn.setConnectTimeout(10000);
                conn.setReadTimeout(12000);
                conn.setRequestProperty("Accept", "application/vnd.github+json");
                conn.setRequestProperty("User-Agent", "VaaniKey-Android/" + currentVersion);

                int code = conn.getResponseCode();
                if (code < 200 || code >= 300) {
                    post(() -> callback.onError("Could not check updates (HTTP " + code + ")."));
                    return;
                }

                StringBuilder sb = new StringBuilder();
                try (BufferedReader reader = new BufferedReader(
                        new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = reader.readLine()) != null) {
                        sb.append(line).append('\n');
                    }
                }

                JSONObject json = new JSONObject(sb.toString());
                String tagName = json.optString("tag_name", "");
                String remoteVersion = VersionUtils.normalizeTag(tagName);
                String title = json.optString("name", tagName);
                String notes = json.optString("body", "");
                String htmlUrl = json.optString("html_url", RELEASES_PAGE_URL);

                if (tagName.isEmpty() || !VersionUtils.isNewerVersion(remoteVersion, currentVersion)) {
                    post(() -> callback.onUpToDate(currentVersion));
                    return;
                }

                String apkName = null;
                String apkUrl = null;
                long apkSize = 0L;
                String sha256 = "";

                JSONArray assets = json.optJSONArray("assets");
                if (assets != null) {
                    for (int i = 0; i < assets.length(); i++) {
                        JSONObject asset = assets.optJSONObject(i);
                        if (asset == null) continue;
                        String name = asset.optString("name", "");
                        if (name.toLowerCase(Locale.ROOT).endsWith(".apk")) {
                            apkName = name;
                            apkUrl = asset.optString("browser_download_url", "");
                            apkSize = asset.optLong("size", 0L);
                            String digest = asset.optString("digest", "");
                            if (digest.startsWith("sha256:")) {
                                sha256 = digest.substring(7).trim().toLowerCase(Locale.ROOT);
                            }
                            break;
                        }
                    }
                }

                if (apkUrl == null || apkUrl.isEmpty()) {
                    post(() -> callback.onError("Update " + tagName + " found, but no APK asset is attached yet."));
                    return;
                }

                UpdateInfo info = new UpdateInfo(
                        tagName, remoteVersion, title, notes, htmlUrl, apkName, apkUrl, apkSize, sha256);
                post(() -> callback.onUpdateAvailable(info));
            } catch (Exception e) {
                post(() -> callback.onError("Update check failed: " + e.getMessage()));
            } finally {
                if (conn != null) conn.disconnect();
            }
        }, "vaanikey-update-check").start();
    }

    public static void downloadApk(Context context, UpdateInfo info, DownloadCallback callback) {
        final Context appCtx = context.getApplicationContext();
        new Thread(() -> {
            HttpURLConnection conn = null;
            File outFile = null;
            try {
                File updatesDir = UpdateApkProvider.getUpdatesDir(appCtx);
                // Clean older downloaded APKs
                File[] oldFiles = updatesDir.listFiles();
                if (oldFiles != null) {
                    for (File f : oldFiles) {
                        if (f.isFile() && f.getName().endsWith(".apk")) {
                            //noinspection ResultOfMethodCallIgnored
                            f.delete();
                        }
                    }
                }

                String safeName = sanitizeApkName(info.apkName, info.versionName);
                outFile = new File(updatesDir, safeName);

                URL url = new URL(info.apkDownloadUrl);
                conn = (HttpURLConnection) url.openConnection();
                conn.setInstanceFollowRedirects(true);
                conn.setConnectTimeout(15000);
                conn.setReadTimeout(30000);
                conn.setRequestProperty("User-Agent", "VaaniKey-Android");

                int code = conn.getResponseCode();
                if (code < 200 || code >= 300) {
                    post(() -> callback.onError("Download failed (HTTP " + code + ")."));
                    return;
                }

                long total = conn.getContentLengthLong();
                if (total <= 0) total = info.apkSizeBytes;

                long downloaded = 0L;
                int lastPercent = -1;
                byte[] buffer = new byte[8192];

                try (InputStream in = new BufferedInputStream(conn.getInputStream());
                     FileOutputStream out = new FileOutputStream(outFile)) {
                    int n;
                    while ((n = in.read(buffer)) != -1) {
                        out.write(buffer, 0, n);
                        downloaded += n;
                        int pct = total > 0 ? (int) Math.min(100L, (downloaded * 100L) / total) : -1;
                        if (pct != lastPercent && (pct < 0 || pct == 100 || pct - lastPercent >= 5)) {
                            lastPercent = pct;
                            final long d = downloaded;
                            final long t = total;
                            final int p = pct;
                            post(() -> callback.onProgress(p, d, t));
                        }
                    }
                    out.flush();
                }

                // Verify SHA-256 checksum if provided by GitHub Release metadata
                if (info.expectedSha256 != null && !info.expectedSha256.isEmpty()) {
                    String actual = computeSha256(outFile);
                    if (!info.expectedSha256.equalsIgnoreCase(actual)) {
                        //noinspection ResultOfMethodCallIgnored
                        outFile.delete();
                        post(() -> callback.onError("Security check failed: downloaded APK checksum mismatch."));
                        return;
                    }
                }

                final File readyFile = outFile;
                post(() -> callback.onCompleted(readyFile));
            } catch (Exception e) {
                if (outFile != null && outFile.exists()) {
                    //noinspection ResultOfMethodCallIgnored
                    outFile.delete();
                }
                post(() -> callback.onError("Download failed: " + e.getMessage()));
            } finally {
                if (conn != null) conn.disconnect();
            }
        }, "vaanikey-apk-download").start();
    }

    public static boolean canInstallPackages(Context context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            return context.getPackageManager().canRequestPackageInstalls();
        }
        return true;
    }

    public static void openUnknownSourcesSettings(Activity activity) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent intent = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:" + activity.getPackageName()));
            activity.startActivity(intent);
        }
    }

    public static void launchInstaller(Activity activity, File apkFile) {
        Uri contentUri = UpdateApkProvider.getUriForApk(apkFile);
        Intent intent = new Intent(Intent.ACTION_VIEW);
        intent.setDataAndType(contentUri, "application/vnd.android.package-archive");
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_GRANT_READ_URI_PERMISSION);
        activity.startActivity(intent);
    }

    private static String sanitizeApkName(String name, String fallbackVersion) {
        String raw = (name != null && !name.isEmpty()) ? name : ("VaaniKey-v" + fallbackVersion + ".apk");
        String cleaned = raw.replaceAll("[^A-Za-z0-9._-]", "_");
        if (!cleaned.endsWith(".apk")) {
            cleaned = cleaned + ".apk";
        }
        return cleaned;
    }

    private static String computeSha256(File file) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        byte[] buf = new byte[8192];
        try (InputStream in = new FileInputStream(file)) {
            int n;
            while ((n = in.read(buf)) != -1) {
                md.update(buf, 0, n);
            }
        }
        byte[] digest = md.digest();
        StringBuilder hex = new StringBuilder(digest.length * 2);
        for (byte b : digest) {
            hex.append(String.format(Locale.ROOT, "%02x", b));
        }
        return hex.toString();
    }

    private static void post(Runnable r) {
        MAIN.post(r);
    }
}
