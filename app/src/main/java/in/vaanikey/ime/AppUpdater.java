package in.vaanikey.ime;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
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
 * progress reporting, verifies its SHA-256 digest and signing certificate,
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

    public enum InstallCheckStatus {
        OK,
        INVALID_APK,
        PACKAGE_MISMATCH,
        NOT_NEWER_VERSION,
        SIGNATURE_MISMATCH
    }

    public static final class InstallCheckResult {
        public final InstallCheckStatus status;
        public final String message;
        public final String installedCertShort;
        public final String apkCertShort;
        public final long installedVersionCode;
        public final long apkVersionCode;

        public InstallCheckResult(
                InstallCheckStatus status,
                String message,
                String installedCertShort,
                String apkCertShort,
                long installedVersionCode,
                long apkVersionCode) {
            this.status = status;
            this.message = message;
            this.installedCertShort = installedCertShort;
            this.apkCertShort = apkCertShort;
            this.installedVersionCode = installedVersionCode;
            this.apkVersionCode = apkVersionCode;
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

    public static long getCurrentVersionCode(Context context) {
        try {
            PackageInfo pi = context.getPackageManager()
                    .getPackageInfo(context.getPackageName(), 0);
            return extractVersionCode(pi);
        } catch (PackageManager.NameNotFoundException e) {
            return 0L;
        }
    }

    @SuppressWarnings("deprecation")
    private static long extractVersionCode(PackageInfo pi) {
        if (pi == null) return 0L;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            return pi.getLongVersionCode();
        }
        return pi.versionCode;
    }

    @SuppressWarnings("deprecation")
    private static int getSigningFlags() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            return PackageManager.GET_SIGNING_CERTIFICATES;
        }
        return PackageManager.GET_SIGNATURES;
    }

    @SuppressWarnings("deprecation")
    private static String extractCertSha256(PackageInfo pi) {
        if (pi == null) return "";
        try {
            Signature sig = null;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && pi.signingInfo != null) {
                Signature[] sigs = pi.signingInfo.hasMultipleSigners()
                        ? pi.signingInfo.getApkContentsSigners()
                        : pi.signingInfo.getSigningCertificateHistory();
                if (sigs != null && sigs.length > 0) sig = sigs[0];
            } else if (pi.signatures != null && pi.signatures.length > 0) {
                sig = pi.signatures[0];
            }
            if (sig == null) return "";
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(sig.toByteArray());
            StringBuilder hex = new StringBuilder(digest.length * 2);
            for (byte b : digest) {
                hex.append(String.format(Locale.ROOT, "%02x", b));
            }
            return hex.toString();
        } catch (Exception e) {
            return "";
        }
    }

    private static String shortCert(String hex) {
        if (hex == null || hex.isEmpty()) return "<unknown>";
        return hex.length() > 12 ? hex.substring(0, 12) : hex;
    }

    /**
     * Checks package name, versionCode, and signing certificate of a downloaded APK
     * BEFORE opening Android's package installer, preventing cryptic "App not installed" failures.
     */
    public static InstallCheckResult verifyApkBeforeInstall(Context context, File apkFile) {
        PackageManager pm = context.getPackageManager();
        String pkgName = context.getPackageName();
        long installedCode = getCurrentVersionCode(context);

        PackageInfo installedInfo;
        String installedCert = "";
        try {
            installedInfo = pm.getPackageInfo(pkgName, getSigningFlags());
            installedCert = extractCertSha256(installedInfo);
        } catch (PackageManager.NameNotFoundException ignored) {
        }

        PackageInfo archiveInfo = pm.getPackageArchiveInfo(apkFile.getAbsolutePath(), getSigningFlags());
        if (archiveInfo == null) {
            VaaniLogger.error("UPDATE_VERIFY", "getPackageArchiveInfo returned null for " + apkFile.getName());
            return new InstallCheckResult(
                    InstallCheckStatus.INVALID_APK,
                    "Downloaded APK could not be read. Please try downloading again.",
                    shortCert(installedCert), "<none>", installedCode, 0L);
        }

        long apkCode = extractVersionCode(archiveInfo);
        String apkPkg = archiveInfo.packageName != null ? archiveInfo.packageName : "";
        String apkCert = extractCertSha256(archiveInfo);

        VaaniLogger.ime("UPDATE_VERIFY", "pkg=" + apkPkg
                + " code=" + installedCode + "->" + apkCode
                + " certMatch=" + (!installedCert.isEmpty() && installedCert.equalsIgnoreCase(apkCert))
                + " instCert=" + shortCert(installedCert)
                + " apkCert=" + shortCert(apkCert));

        if (!pkgName.equals(apkPkg)) {
            return new InstallCheckResult(
                    InstallCheckStatus.PACKAGE_MISMATCH,
                    "Downloaded APK package (" + apkPkg + ") does not match VaaniKey (" + pkgName + ").",
                    shortCert(installedCert), shortCert(apkCert), installedCode, apkCode);
        }

        if (apkCode <= installedCode) {
            return new InstallCheckResult(
                    InstallCheckStatus.NOT_NEWER_VERSION,
                    "Downloaded APK (versionCode " + apkCode + ") is not newer than installed build (versionCode " + installedCode + ").",
                    shortCert(installedCert), shortCert(apkCert), installedCode, apkCode);
        }

        if (!installedCert.isEmpty() && !apkCert.isEmpty() && !installedCert.equalsIgnoreCase(apkCert)) {
            return new InstallCheckResult(
                    InstallCheckStatus.SIGNATURE_MISMATCH,
                    "Installed app और downloaded update के signing keys अलग हैं (old: "
                            + shortCert(installedCert) + ", new: " + shortCert(apkCert)
                            + ")। इसलिए Android update को \"App not installed\" कहकर रोक देगा।\n\n"
                            + "सिर्फ़ एक बार पुराना VaaniKey uninstall करके नया APK install करें — उसके बाद सभी future in-app updates बिना uninstall किए अपने आप install होंगे।",
                    shortCert(installedCert), shortCert(apkCert), installedCode, apkCode);
        }

        return new InstallCheckResult(
                InstallCheckStatus.OK, "OK",
                shortCert(installedCert), shortCert(apkCert), installedCode, apkCode);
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
                    VaaniLogger.error("UPDATE_CHECK", "HTTP " + code);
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
                    VaaniLogger.ime("UPDATE_CHECK", "up-to-date cur=" + currentVersion + " remote=" + tagName);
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
                    VaaniLogger.error("UPDATE_CHECK", "Release " + tagName + " has no APK asset");
                    post(() -> callback.onError("Update " + tagName + " found, but no APK asset is attached yet."));
                    return;
                }

                VaaniLogger.ime("UPDATE_CHECK", "available cur=" + currentVersion + " remote=" + tagName + " size=" + apkSize);
                UpdateInfo info = new UpdateInfo(
                        tagName, remoteVersion, title, notes, htmlUrl, apkName, apkUrl, apkSize, sha256);
                post(() -> callback.onUpdateAvailable(info));
            } catch (Exception e) {
                VaaniLogger.error("UPDATE_CHECK", "ex=" + e.getMessage());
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
                    VaaniLogger.error("UPDATE_DL", "HTTP " + code);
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
                        VaaniLogger.error("UPDATE_DL", "SHA-256 mismatch expected=" + info.expectedSha256 + " actual=" + actual);
                        //noinspection ResultOfMethodCallIgnored
                        outFile.delete();
                        post(() -> callback.onError("Security check failed: downloaded APK checksum mismatch."));
                        return;
                    }
                }

                VaaniLogger.ime("UPDATE_DL", "done file=" + outFile.getName() + " bytes=" + outFile.length());
                final File readyFile = outFile;
                post(() -> callback.onCompleted(readyFile));
            } catch (Exception e) {
                VaaniLogger.error("UPDATE_DL", "ex=" + e.getMessage());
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

    public static void openAppInfoSettings(Activity activity) {
        Intent intent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:" + activity.getPackageName()));
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        activity.startActivity(intent);
    }

    public static void launchInstaller(Activity activity, File apkFile) {
        Uri contentUri = UpdateApkProvider.getUriForApk(apkFile);
        Intent intent = new Intent(Intent.ACTION_VIEW);
        intent.setDataAndType(contentUri, "application/vnd.android.package-archive");
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            VaaniLogger.ime("UPDATE_INSTALL", "launching installer for " + apkFile.getName());
            activity.startActivity(intent);
        } catch (RuntimeException e) {
            VaaniLogger.error("UPDATE_INSTALL", "launch failed: " + e.getMessage());
            throw e;
        }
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
