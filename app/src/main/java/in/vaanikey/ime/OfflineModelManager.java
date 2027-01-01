package in.vaanikey.ime;

import android.content.Context;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Manages open-source on-device Whisper ONNX models (Apache-2.0 / MIT, 100% free & unlimited).
 * Models are downloaded on-demand to app-private storage (filesDir/sherpa_models/<id>/)
 * so the base APK stays compact while providing zero-quota offline multilingual voice typing.
 */
public final class OfflineModelManager {

    public static final class ModelSpec {
        public final String id;
        public final String displayName;
        public final String description;
        public final int approxMb;
        public final String encoderUrl;
        public final String decoderUrl;
        public final String tokensUrl;
        public final String encoderFile;
        public final String decoderFile;
        public final String tokensFile;

        public ModelSpec(
                String id,
                String displayName,
                String description,
                int approxMb,
                String baseUrl,
                String prefix) {
            this.id = id;
            this.displayName = displayName;
            this.description = description;
            this.approxMb = approxMb;
            this.encoderFile = prefix + "-encoder.int8.onnx";
            this.decoderFile = prefix + "-decoder.int8.onnx";
            this.tokensFile = prefix + "-tokens.txt";
            this.encoderUrl = baseUrl + "/" + this.encoderFile;
            this.decoderUrl = baseUrl + "/" + this.decoderFile;
            this.tokensUrl = baseUrl + "/" + this.tokensFile;
        }
    }

    public interface ProgressListener {
        void onProgress(String stage, int percent);
        void onComplete(String modelId);
        void onError(String message);
    }

    private static final List<ModelSpec> CATALOG = Collections.unmodifiableList(Arrays.asList(
            new ModelSpec(
                    "whisper-tiny",
                    "Whisper Tiny Multilingual (~103 MB)",
                    "Fastest on all phones • 99 languages (EN, HI, GU, MR)",
                    103,
                    "https://huggingface.co/csukuangfj/sherpa-onnx-whisper-tiny/resolve/main",
                    "tiny"),
            new ModelSpec(
                    "whisper-base",
                    "Whisper Base Multilingual (~160 MB • Recommended)",
                    "Best balance of speed & accuracy • EN, HI, GU, MR & 95+ more",
                    160,
                    "https://huggingface.co/csukuangfj/sherpa-onnx-whisper-base/resolve/main",
                    "base"),
            new ModelSpec(
                    "whisper-small",
                    "Whisper Small Multilingual (~355 MB)",
                    "Highest offline accuracy • Recommended for 6GB+ RAM phones",
                    355,
                    "https://huggingface.co/csukuangfj/sherpa-onnx-whisper-small/resolve/main",
                    "small")
    ));

    private static volatile boolean cancelRequested = false;

    private OfflineModelManager() {
    }

    public static List<ModelSpec> getCatalog() {
        return CATALOG;
    }

    public static ModelSpec findSpec(String modelId) {
        if (modelId != null) {
            for (ModelSpec s : CATALOG) {
                if (s.id.equals(modelId)) return s;
            }
        }
        return CATALOG.get(1); // whisper-base default
    }

    public static File getModelDir(Context context, String modelId) {
        ModelSpec spec = findSpec(modelId);
        return new File(new File(context.getFilesDir(), "sherpa_models"), spec.id);
    }

    public static boolean isModelInstalled(Context context, String modelId) {
        ModelSpec spec = findSpec(modelId);
        File dir = getModelDir(context, spec.id);
        File enc = new File(dir, spec.encoderFile);
        File dec = new File(dir, spec.decoderFile);
        File tok = new File(dir, spec.tokensFile);
        return enc.isFile() && enc.length() > 1024
                && dec.isFile() && dec.length() > 1024
                && tok.isFile() && tok.length() > 100;
    }

    public static String resolveActiveModelId(Context context, String preferredId) {
        if (preferredId != null && isModelInstalled(context, preferredId)) {
            return preferredId;
        }
        for (ModelSpec s : CATALOG) {
            if (isModelInstalled(context, s.id)) {
                return s.id;
            }
        }
        return null;
    }

    public static boolean deleteModel(Context context, String modelId) {
        File dir = getModelDir(context, modelId);
        if (!dir.exists()) return true;
        File[] children = dir.listFiles();
        if (children != null) {
            for (File f : children) {
                //noinspection ResultOfMethodCallIgnored
                f.delete();
            }
        }
        return dir.delete();
    }

    public static void cancelDownload() {
        cancelRequested = true;
    }

    public static void downloadModelAsync(Context context, String modelId, ProgressListener listener) {
        cancelRequested = false;
        ModelSpec spec = findSpec(modelId);
        new Thread(() -> {
            File dir = getModelDir(context, spec.id);
            if (!dir.exists() && !dir.mkdirs()) {
                listener.onError("Could not create model directory.");
                return;
            }
            try {
                listener.onProgress("Downloading tokens (1/3)…", 2);
                downloadFileWithRedirects(spec.tokensUrl, new File(dir, spec.tokensFile), 0, 5, "Downloading tokens (1/3)…", listener);

                listener.onProgress("Downloading encoder (2/3)…", 5);
                downloadFileWithRedirects(spec.encoderUrl, new File(dir, spec.encoderFile), 5, 30, "Downloading encoder (2/3)…", listener);

                listener.onProgress("Downloading decoder (3/3)…", 30);
                downloadFileWithRedirects(spec.decoderUrl, new File(dir, spec.decoderFile), 30, 100, "Downloading decoder (3/3)…", listener);

                if (cancelRequested) {
                    deleteModel(context, spec.id);
                    listener.onError("Download cancelled.");
                    return;
                }
                if (!isModelInstalled(context, spec.id)) {
                    listener.onError("Downloaded files incomplete. Please retry.");
                    return;
                }
                VaaniLogger.voice("MODEL_DL_OK", "id=" + spec.id);
                listener.onComplete(spec.id);
            } catch (Exception e) {
                VaaniLogger.error("MODEL_DL_ERR", "id=" + spec.id + " err=" + e.getMessage());
                if (cancelRequested) {
                    deleteModel(context, spec.id);
                    listener.onError("Download cancelled.");
                } else {
                    listener.onError("Download failed: " + e.getMessage());
                }
            }
        }, "vaanikey-model-dl").start();
    }

    private static void downloadFileWithRedirects(
            String urlStr,
            File dest,
            int pctStart,
            int pctEnd,
            String stage,
            ProgressListener listener) throws Exception {
        if (cancelRequested) throw new InterruptedException("Cancelled");
        if (dest.isFile() && dest.length() > 1024) {
            listener.onProgress(stage, pctEnd);
            return;
        }
        String currentUrl = urlStr;
        HttpURLConnection conn = null;
        for (int hops = 0; hops < 6; hops++) {
            URL url = new URL(currentUrl);
            conn = (HttpURLConnection) url.openConnection();
            conn.setInstanceFollowRedirects(false);
            conn.setConnectTimeout(15000);
            conn.setReadTimeout(30000);
            conn.setRequestProperty("User-Agent", "VaaniKey-Android");
            int code = conn.getResponseCode();
            if (code == HttpURLConnection.HTTP_MOVED_TEMP
                    || code == HttpURLConnection.HTTP_MOVED_PERM
                    || code == HttpURLConnection.HTTP_SEE_OTHER
                    || code == 307 || code == 308) {
                String next = conn.getHeaderField("Location");
                conn.disconnect();
                if (next == null || next.isEmpty()) {
                    throw new IllegalStateException("Empty redirect location");
                }
                currentUrl = new URL(url, next).toString();
                continue;
            }
            if (code < 200 || code >= 300) {
                conn.disconnect();
                throw new IllegalStateException("HTTP " + code);
            }
            break;
        }
        if (conn == null) throw new IllegalStateException("Connection failed");

        File tmp = new File(dest.getParentFile(), dest.getName() + ".tmp");
        long total = conn.getContentLengthLong();
        long readSoFar = 0L;
        int lastPct = -1;
        try (InputStream is = conn.getInputStream();
             FileOutputStream fos = new FileOutputStream(tmp)) {
            byte[] buf = new byte[16384];
            int n;
            while ((n = is.read(buf)) != -1) {
                if (cancelRequested) {
                    throw new InterruptedException("Cancelled");
                }
                fos.write(buf, 0, n);
                readSoFar += n;
                if (total > 0) {
                    int pct = pctStart + (int) (((pctEnd - pctStart) * readSoFar) / total);
                    if (pct != lastPct) {
                        lastPct = pct;
                        listener.onProgress(stage, Math.min(pctEnd, Math.max(pctStart, pct)));
                    }
                }
            }
            fos.flush();
        } finally {
            conn.disconnect();
        }
        if (dest.exists()) {
            //noinspection ResultOfMethodCallIgnored
            dest.delete();
        }
        if (!tmp.renameTo(dest)) {
            throw new IllegalStateException("Could not save " + dest.getName());
        }
    }
}
