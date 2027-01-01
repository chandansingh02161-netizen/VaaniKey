package in.vaanikey.ime;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.os.Handler;
import android.os.Looper;
import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * Optional Pro Multilingual Voice Engine (BYOK Gemini 2.5 Flash audio transcription).
 * Transcribes raw 16kHz mono WAV audio with true per-word code-switching across
 * English, Hindi, Gujarati, Marathi, and all other enabled languages in a single pass.
 *
 * Security: The API key is sent strictly via the x-goog-api-key HTTP header
 * and is NEVER logged or written to diagnostics.
 */
public final class GeminiVoiceTranscriber {

    public interface Listener {
        void onStateChanged(boolean recording, boolean transcribing, String status);
        void onRmsChanged(float normalizedLevel);
        void onTranscriptionResult(String text);
        void onError(String message, boolean fallbackToSystem);
        void onPermissionMissing();
    }

    private static final String GEMINI_ENDPOINT =
            "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent";
    private static final int MAX_RECORDING_BYTES = 16000 * 2 * 60; // 60 seconds cap (~1.9 MB)
    private static final int MIN_RECORDING_BYTES = 16000 * 2 / 4;  // ~250ms minimum

    private final Context context;
    private final Listener listener;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private volatile boolean recording = false;
    private volatile boolean transcribing = false;
    private volatile boolean cancelled = false;
    private AudioRecord audioRecord;
    private Thread recordThread;
    private ByteArrayOutputStream pcmBuffer;
    private long recordStartMs = 0L;

    public GeminiVoiceTranscriber(Context context, Listener listener) {
        this.context = context;
        this.listener = listener;
    }

    public boolean isRecording() {
        return recording;
    }

    public boolean isBusy() {
        return recording || transcribing;
    }

    public boolean start(
            final String apiKey,
            final List<String> enabledLangIds,
            final ScriptSeparatorEngine.ScriptMode mode,
            final boolean usePurnaViram) {
        if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED) {
            listener.onPermissionMissing();
            return false;
        }
        if (apiKey == null || apiKey.trim().isEmpty()) {
            listener.onError("Gemini API key is empty.", true);
            return false;
        }
        if (recording || transcribing) {
            return false;
        }

        int minBuf = AudioRecord.getMinBufferSize(
                WavAudioHelper.SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT);
        int bufSize = Math.max(minBuf, 6400);

        AudioRecord rec = null;
        try {
            rec = new AudioRecord(
                    MediaRecorder.AudioSource.VOICE_RECOGNITION,
                    WavAudioHelper.SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    bufSize);
            if (rec.getState() != AudioRecord.STATE_INITIALIZED) {
                rec.release();
                rec = new AudioRecord(
                        MediaRecorder.AudioSource.MIC,
                        WavAudioHelper.SAMPLE_RATE,
                        AudioFormat.CHANNEL_IN_MONO,
                        AudioFormat.ENCODING_PCM_16BIT,
                        bufSize);
            }
            if (rec.getState() != AudioRecord.STATE_INITIALIZED) {
                rec.release();
                listener.onError("Could not initialize microphone.", true);
                return false;
            }
            rec.startRecording();
        } catch (SecurityException | IllegalArgumentException e) {
            if (rec != null) {
                try { rec.release(); } catch (RuntimeException ignored) {}
            }
            listener.onError("Microphone permission error.", true);
            return false;
        }

        this.audioRecord = rec;
        this.pcmBuffer = new ByteArrayOutputStream(32000);
        this.cancelled = false;
        this.recording = true;
        this.recordStartMs = System.currentTimeMillis();

        VaaniLogger.voice("GEMINI_REC_START", "langs=" + enabledLangIds + " mode=" + mode.name());
        listener.onStateChanged(true, false, "Listening (AI Multilingual)…");

        final AudioRecord activeRec = rec;
        this.recordThread = new Thread(() -> {
            byte[] buf = new byte[3200];
            while (recording && !cancelled) {
                int read = activeRec.read(buf, 0, buf.length);
                if (read > 0) {
                    synchronized (pcmBuffer) {
                        if (pcmBuffer.size() + read <= MAX_RECORDING_BYTES) {
                            pcmBuffer.write(buf, 0, read);
                        } else {
                            recording = false;
                            break;
                        }
                    }
                    float rms = WavAudioHelper.computeNormalizedRms(buf, read);
                    mainHandler.post(() -> listener.onRmsChanged(rms));
                } else if (read < 0) {
                    break;
                }
            }
        }, "vaanikey-gemini-rec");
        this.recordThread.start();
        return true;
    }

    public void stopAndTranscribe(
            final String apiKey,
            final List<String> enabledLangIds,
            final ScriptSeparatorEngine.ScriptMode mode,
            final boolean usePurnaViram) {
        if (!recording) return;
        recording = false;
        final long durMs = Math.max(0L, System.currentTimeMillis() - recordStartMs);

        if (audioRecord != null) {
            try { audioRecord.stop(); } catch (RuntimeException ignored) {}
            try { audioRecord.release(); } catch (RuntimeException ignored) {}
            audioRecord = null;
        }
        if (recordThread != null) {
            try { recordThread.join(400); } catch (InterruptedException ignored) {}
            recordThread = null;
        }

        final byte[] pcmBytes;
        synchronized (pcmBuffer) {
            pcmBytes = pcmBuffer != null ? pcmBuffer.toByteArray() : new byte[0];
        }
        if (cancelled || pcmBytes.length < MIN_RECORDING_BYTES) {
            VaaniLogger.voice("GEMINI_REC_SHORT", "durMs=" + durMs + " bytes=" + pcmBytes.length);
            listener.onStateChanged(false, false, "Tap mic to speak");
            return;
        }

        transcribing = true;
        listener.onRmsChanged(0f);
        listener.onStateChanged(false, true, "Transcribing…");

        new Thread(() -> runTranscription(apiKey, pcmBytes, durMs, enabledLangIds, mode, usePurnaViram),
                "vaanikey-gemini-api").start();
    }

    public void cancel() {
        cancelled = true;
        recording = false;
        transcribing = false;
        if (audioRecord != null) {
            try { audioRecord.stop(); } catch (RuntimeException ignored) {}
            try { audioRecord.release(); } catch (RuntimeException ignored) {}
            audioRecord = null;
        }
        mainHandler.post(() -> {
            listener.onRmsChanged(0f);
            listener.onStateChanged(false, false, "Tap mic to speak");
        });
    }

    private void runTranscription(
            String apiKey,
            byte[] pcmBytes,
            long durMs,
            List<String> enabledLangIds,
            ScriptSeparatorEngine.ScriptMode mode,
            boolean usePurnaViram) {
        HttpURLConnection conn = null;
        try {
            byte[] wavBytes = WavAudioHelper.buildWavBytes(pcmBytes, pcmBytes.length);
            String audioB64 = Base64.encodeToString(wavBytes, Base64.NO_WRAP);
            String prompt = buildPrompt(enabledLangIds, mode, usePurnaViram);

            JSONObject inlineData = new JSONObject();
            inlineData.put("mime_type", "audio/wav");
            inlineData.put("data", audioB64);

            JSONObject audioPart = new JSONObject();
            audioPart.put("inline_data", inlineData);

            JSONObject textPart = new JSONObject();
            textPart.put("text", prompt);

            JSONArray parts = new JSONArray();
            parts.put(textPart);
            parts.put(audioPart);

            JSONObject content = new JSONObject();
            content.put("parts", parts);

            JSONObject genCfg = new JSONObject();
            genCfg.put("temperature", 0.0);

            JSONObject body = new JSONObject();
            body.put("contents", new JSONArray().put(content));
            body.put("generationConfig", genCfg);

            URL url = new URL(GEMINI_ENDPOINT);
            conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("POST");
            conn.setConnectTimeout(10000);
            conn.setReadTimeout(25000);
            conn.setDoOutput(true);
            conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
            conn.setRequestProperty("x-goog-api-key", apiKey.trim());

            byte[] payload = body.toString().getBytes(StandardCharsets.UTF_8);
            try (OutputStream os = conn.getOutputStream()) {
                os.write(payload);
            }

            int code = conn.getResponseCode();
            InputStream is = (code >= 200 && code < 300) ? conn.getInputStream() : conn.getErrorStream();
            String respText = readAll(is);

            if (code < 200 || code >= 300) {
                VaaniLogger.error("GEMINI_API_ERR", "http=" + code + " durMs=" + durMs + " wavBytes=" + wavBytes.length);
                postError("AI voice HTTP " + code + " — switching to built-in voice.", true);
                return;
            }

            JSONObject json = new JSONObject(respText);
            JSONArray candidates = json.optJSONArray("candidates");
            String result = "";
            if (candidates != null && candidates.length() > 0) {
                JSONObject c0 = candidates.optJSONObject(0);
                JSONObject cContent = c0 != null ? c0.optJSONObject("content") : null;
                JSONArray cParts = cContent != null ? cContent.optJSONArray("parts") : null;
                if (cParts != null && cParts.length() > 0) {
                    result = cParts.optJSONObject(0).optString("text", "").trim();
                }
            }

            final String finalTranscript = stripWrappingQuotes(result);
            VaaniLogger.voice("GEMINI_OK", "durMs=" + durMs + " wavBytes=" + wavBytes.length
                    + " outLen=" + finalTranscript.length());

            mainHandler.post(() -> {
                transcribing = false;
                listener.onStateChanged(false, false, "Tap mic to speak");
                if (!cancelled && !finalTranscript.isEmpty()) {
                    listener.onTranscriptionResult(finalTranscript);
                }
            });
        } catch (Exception e) {
            // Never log API keys; log only exception class & safe message
            VaaniLogger.error("GEMINI_EX", e.getClass().getSimpleName() + ": " + e.getMessage());
            postError("AI voice unavailable (" + e.getClass().getSimpleName() + ").", true);
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
    }

    private void postError(String msg, boolean fallback) {
        mainHandler.post(() -> {
            transcribing = false;
            listener.onStateChanged(false, false, msg);
            listener.onError(msg, fallback);
        });
    }

    static String buildPrompt(
            List<String> enabledLangIds,
            ScriptSeparatorEngine.ScriptMode mode,
            boolean usePurnaViram) {
        return buildPrompt(enabledLangIds, mode, usePurnaViram, true);
    }

    static String buildPrompt(
            List<String> enabledLangIds,
            ScriptSeparatorEngine.ScriptMode mode,
            boolean usePurnaViram,
            boolean ramblerMode) {
        StringBuilder langs = new StringBuilder();
        if (enabledLangIds != null) {
            for (String id : enabledLangIds) {
                LanguageProfile lp = LanguageProfile.getById(id);
                if (langs.length() > 0) langs.append(", ");
                langs.append(lp.englishName).append(" (").append(lp.scriptName).append(" script)");
            }
        }
        String modeRule;
        if (mode == ScriptSeparatorEngine.ScriptMode.PURE_ENGLISH) {
            modeRule = "Write the entire transcription in English (Latin script) only.";
        } else if (mode == ScriptSeparatorEngine.ScriptMode.PURE_NATIVE) {
            modeRule = "Write the transcription strictly in the primary spoken language's native script.";
        } else {
            modeRule = "STRICT MULTI-SCRIPT CONTENT SEPARATION: Preserve exact per-word code-switching "
                    + "across any mix of languages in the same sentence (e.g., Hindi-English, Gujarati-English, "
                    + "Marathi-English, Hindi-Marathi, Gujarati-Hindi, Gujarati-Marathi). "
                    + "Write English words ONLY in Latin/Roman script (never transliterate English into Devanagari or Gujarati). "
                    + "Write Hindi and Marathi words ONLY in Devanagari script. "
                    + "Write Gujarati words ONLY in Gujarati script. "
                    + "Write other enabled languages in their own native scripts.";
        }
        String styleRule = ramblerMode
                ? "Rambler dictation mode: convert natural spoken speech into clean, well-punctuated written text. "
                    + "Remove spoken filler hesitations (like 'um', 'uh', 'erm', 'उम्म', 'आह') and accidental word stutters/repeats, "
                    + "while keeping every intended word and meaning intact. Do NOT skip real words."
                : "Standard dictation mode: transcribe word-for-word verbatim.";
        String punctRule = usePurnaViram
                ? "Use natural punctuation (including '।' for Hindi/Marathi sentence endings when appropriate)."
                : "Use standard punctuation ('.', ',', '?').";
        return "Transcribe the attached speech audio accurately. "
                + "Enabled languages: [" + langs + "]. "
                + styleRule + " "
                + modeRule + " "
                + punctRule + " "
                + "Do NOT translate, summarize, or add commentary. Output ONLY the exact transcribed text.";
    }

    private static String stripWrappingQuotes(String s) {
        if (s == null) return "";
        String t = s.trim();
        if (t.length() >= 2 && ((t.startsWith("\"") && t.endsWith("\""))
                || (t.startsWith("'") && t.endsWith("'")))) {
            return t.substring(1, t.length() - 1).trim();
        }
        return t;
    }

    private static String readAll(InputStream is) throws Exception {
        if (is == null) return "";
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int n;
        while ((n = is.read(buf)) != -1) {
            baos.write(buf, 0, n);
        }
        return baos.toString(StandardCharsets.UTF_8.name());
    }
}
