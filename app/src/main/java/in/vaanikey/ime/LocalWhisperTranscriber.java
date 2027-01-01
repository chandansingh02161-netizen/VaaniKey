package in.vaanikey.ime;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.os.Handler;
import android.os.Looper;

import com.k2fsa.sherpa.onnx.FeatureConfig;
import com.k2fsa.sherpa.onnx.OfflineModelConfig;
import com.k2fsa.sherpa.onnx.OfflineRecognizer;
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig;
import com.k2fsa.sherpa.onnx.OfflineRecognizerResult;
import com.k2fsa.sherpa.onnx.OfflineStream;
import com.k2fsa.sherpa.onnx.OfflineWhisperModelConfig;

import java.io.ByteArrayOutputStream;
import java.io.File;

/**
 * 100% Free, Offline, Open-Source On-Device Voice Engine powered by Sherpa-ONNX + Whisper.
 * Zero API keys, zero cloud quotas, zero rate limits. Supports English, Hindi, Gujarati, Marathi,
 * and 95+ other languages directly on the phone's CPU.
 */
public final class LocalWhisperTranscriber {

    public interface Listener {
        void onStateChanged(boolean recording, boolean transcribing, String status);
        void onRmsChanged(float normalizedLevel);
        void onTranscriptionResult(String text);
        void onError(String message, boolean fallbackToSystem);
        void onPermissionMissing();
    }

    private static final int SAMPLE_RATE = 16000;
    private static final int MAX_RECORDING_BYTES = SAMPLE_RATE * 2 * 60; // 60 seconds cap
    private static final int MIN_RECORDING_BYTES = SAMPLE_RATE * 2 / 4;  // ~250ms minimum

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

    // Cached OfflineRecognizer so subsequent utterances decode quickly without reloading ONNX weights
    private OfflineRecognizer cachedRecognizer;
    private String cachedModelKey = "";

    public LocalWhisperTranscriber(Context context, Listener listener) {
        this.context = context;
        this.listener = listener;
    }

    public boolean isRecording() {
        return recording;
    }

    public boolean isBusy() {
        return recording || transcribing;
    }

    public boolean start(String modelId, String whisperLanguageCode) {
        if (recording || transcribing) {
            return false;
        }
        if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            listener.onPermissionMissing();
            return false;
        }
        String activeId = OfflineModelManager.resolveActiveModelId(context, modelId);
        if (activeId == null) {
            listener.onError("Offline Whisper model not downloaded.", true);
            return false;
        }

        int minBuf = AudioRecord.getMinBufferSize(
                SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
        int bufSize = Math.max(minBuf * 2, 6400);

        AudioRecord rec = null;
        try {
            rec = new AudioRecord(
                    MediaRecorder.AudioSource.VOICE_RECOGNITION,
                    SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    bufSize);
            if (rec.getState() != AudioRecord.STATE_INITIALIZED) {
                rec.release();
                rec = new AudioRecord(
                        MediaRecorder.AudioSource.MIC,
                        SAMPLE_RATE,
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
        } catch (SecurityException se) {
            if (rec != null) rec.release();
            listener.onPermissionMissing();
            return false;
        } catch (RuntimeException re) {
            if (rec != null) rec.release();
            listener.onError("Microphone busy — try again.", true);
            return false;
        }

        audioRecord = rec;
        pcmBuffer = new ByteArrayOutputStream(32768);
        cancelled = false;
        recording = true;
        recordStartMs = System.currentTimeMillis();
        listener.onStateChanged(true, false, "Offline AI Listening…");

        final AudioRecord activeRec = rec;
        recordThread = new Thread(() -> {
            byte[] chunk = new byte[3200];
            while (recording && !cancelled) {
                int read = activeRec.read(chunk, 0, chunk.length);
                if (read > 0) {
                    synchronized (pcmBuffer) {
                        if (pcmBuffer.size() + read <= MAX_RECORDING_BYTES) {
                            pcmBuffer.write(chunk, 0, read);
                        }
                    }
                    final float rms = WavAudioHelper.computeNormalizedRms(chunk, read);
                    mainHandler.post(() -> {
                        if (recording) listener.onRmsChanged(rms);
                    });
                }
            }
        }, "vaanikey-whisper-rec");
        recordThread.start();

        VaaniLogger.voice("WHISPER_REC_START", "model=" + activeId + " lang=" + whisperLanguageCode);
        return true;
    }

    public void stopAndTranscribe(String modelId, String whisperLanguageCode) {
        if (!recording) return;
        recording = false;
        long durMs = Math.max(0L, System.currentTimeMillis() - recordStartMs);

        if (audioRecord != null) {
            try { audioRecord.stop(); } catch (RuntimeException ignored) {}
            try { audioRecord.release(); } catch (RuntimeException ignored) {}
            audioRecord = null;
        }
        if (recordThread != null) {
            try { recordThread.join(300L); } catch (InterruptedException ignored) {}
            recordThread = null;
        }

        byte[] pcmBytes;
        synchronized (pcmBuffer) {
            pcmBytes = pcmBuffer != null ? pcmBuffer.toByteArray() : new byte[0];
        }
        mainHandler.post(() -> listener.onRmsChanged(0f));

        if (cancelled || pcmBytes.length < MIN_RECORDING_BYTES) {
            VaaniLogger.voice("WHISPER_TOO_SHORT", "bytes=" + pcmBytes.length + " durMs=" + durMs);
            mainHandler.post(() -> listener.onStateChanged(false, false, "Tap mic to speak"));
            return;
        }

        transcribing = true;
        mainHandler.post(() -> listener.onStateChanged(false, true, "Offline Whisper transcribing…"));

        final String resolvedId = OfflineModelManager.resolveActiveModelId(context, modelId);
        final String lang = whisperLanguageCode != null ? whisperLanguageCode : "";
        new Thread(() -> runInference(resolvedId, lang, pcmBytes, durMs), "vaanikey-whisper-infer").start();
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

    public void release() {
        cancel();
        synchronized (this) {
            if (cachedRecognizer != null) {
                try { cachedRecognizer.release(); } catch (RuntimeException ignored) {}
                cachedRecognizer = null;
                cachedModelKey = "";
            }
        }
    }

    private void runInference(String modelId, String langCode, byte[] pcmBytes, long durMs) {
        try {
            if (modelId == null) {
                postError("Offline Whisper model not found.", true);
                return;
            }
            OfflineRecognizer recognizer = getOrCreateRecognizer(modelId, langCode);
            float[] samples = pcm16ToFloat(pcmBytes, pcmBytes.length);
            OfflineStream stream = recognizer.createStream();
            String text = "";
            try {
                stream.acceptWaveform(samples, SAMPLE_RATE);
                recognizer.decode(stream);
                OfflineRecognizerResult res = recognizer.getResult(stream);
                if (res != null && res.getText() != null) {
                    text = res.getText().trim();
                }
            } finally {
                stream.release();
            }

            final String finalText = text;
            VaaniLogger.voice("WHISPER_OK", "model=" + modelId + " durMs=" + durMs + " outLen=" + finalText.length());
            mainHandler.post(() -> {
                transcribing = false;
                listener.onStateChanged(false, false, "Tap mic to speak");
                if (!cancelled && !finalText.isEmpty()) {
                    listener.onTranscriptionResult(finalText);
                }
            });
        } catch (Throwable t) {
            VaaniLogger.error("WHISPER_ERR", t.getClass().getSimpleName() + ": " + t.getMessage());
            postError("Offline Whisper failed — using built-in voice.", true);
        }
    }

    private synchronized OfflineRecognizer getOrCreateRecognizer(String modelId, String langCode) {
        String key = modelId + "|" + langCode;
        if (cachedRecognizer != null && key.equals(cachedModelKey)) {
            return cachedRecognizer;
        }
        if (cachedRecognizer != null) {
            try { cachedRecognizer.release(); } catch (RuntimeException ignored) {}
            cachedRecognizer = null;
            cachedModelKey = "";
        }

        OfflineModelManager.ModelSpec spec = OfflineModelManager.findSpec(modelId);
        File dir = OfflineModelManager.getModelDir(context, spec.id);

        OfflineWhisperModelConfig whisperCfg = new OfflineWhisperModelConfig();
        whisperCfg.setEncoder(new File(dir, spec.encoderFile).getAbsolutePath());
        whisperCfg.setDecoder(new File(dir, spec.decoderFile).getAbsolutePath());
        whisperCfg.setLanguage(langCode != null ? langCode : "");
        whisperCfg.setTask("transcribe");

        OfflineModelConfig modelCfg = new OfflineModelConfig();
        modelCfg.setWhisper(whisperCfg);
        modelCfg.setTokens(new File(dir, spec.tokensFile).getAbsolutePath());
        int threads = Math.max(2, Math.min(4, Runtime.getRuntime().availableProcessors()));
        modelCfg.setNumThreads(threads);
        modelCfg.setDebug(false);

        FeatureConfig featCfg = new FeatureConfig();
        featCfg.setSampleRate(SAMPLE_RATE);
        featCfg.setFeatureDim(80);

        OfflineRecognizerConfig recCfg = new OfflineRecognizerConfig();
        recCfg.setFeatConfig(featCfg);
        recCfg.setModelConfig(modelCfg);
        recCfg.setDecodingMethod("greedy_search");

        cachedRecognizer = new OfflineRecognizer(null, recCfg);
        cachedModelKey = key;
        return cachedRecognizer;
    }

    private void postError(String msg, boolean fallback) {
        mainHandler.post(() -> {
            transcribing = false;
            listener.onStateChanged(false, false, msg);
            listener.onError(msg, fallback);
        });
    }

    /**
     * Converts little-endian 16-bit signed PCM audio into normalized [-1.0, 1.0] float samples.
     */
    public static float[] pcm16ToFloat(byte[] pcmBytes, int length) {
        if (pcmBytes == null || length <= 1) return new float[0];
        int usable = Math.min(length, pcmBytes.length) & ~1;
        int count = usable / 2;
        float[] out = new float[count];
        for (int i = 0; i < count; i++) {
            int lo = pcmBytes[i * 2] & 0xFF;
            int hi = pcmBytes[i * 2 + 1];
            short sample = (short) ((hi << 8) | lo);
            out[i] = sample / 32768.0f;
        }
        return out;
    }
}
