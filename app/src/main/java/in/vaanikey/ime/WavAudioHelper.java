package in.vaanikey.ime;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * Pure-Java 16kHz 16-bit mono PCM -> RIFF WAV encoder and RMS energy helper.
 */
public final class WavAudioHelper {

    public static final int SAMPLE_RATE = 16000;
    public static final int CHANNELS = 1;
    public static final int BITS_PER_SAMPLE = 16;

    private WavAudioHelper() {
    }

    public static byte[] buildWavBytes(byte[] pcmData, int pcmLength) {
        int safeLen = Math.max(0, Math.min(pcmLength, pcmData != null ? pcmData.length : 0));
        byte[] wav = new byte[44 + safeLen];
        ByteBuffer hdr = ByteBuffer.wrap(wav, 0, 44).order(ByteOrder.LITTLE_ENDIAN);

        int byteRate = SAMPLE_RATE * CHANNELS * (BITS_PER_SAMPLE / 8);
        short blockAlign = (short) (CHANNELS * (BITS_PER_SAMPLE / 8));

        // RIFF chunk
        hdr.put((byte) 'R').put((byte) 'I').put((byte) 'F').put((byte) 'F');
        hdr.putInt(36 + safeLen);
        hdr.put((byte) 'W').put((byte) 'A').put((byte) 'V').put((byte) 'E');
        // fmt subchunk
        hdr.put((byte) 'f').put((byte) 'm').put((byte) 't').put((byte) ' ');
        hdr.putInt(16); // PCM subchunk size
        hdr.putShort((short) 1); // PCM format
        hdr.putShort((short) CHANNELS);
        hdr.putInt(SAMPLE_RATE);
        hdr.putInt(byteRate);
        hdr.putShort(blockAlign);
        hdr.putShort((short) BITS_PER_SAMPLE);
        // data subchunk
        hdr.put((byte) 'd').put((byte) 'a').put((byte) 't').put((byte) 'a');
        hdr.putInt(safeLen);

        if (safeLen > 0 && pcmData != null) {
            System.arraycopy(pcmData, 0, wav, 44, safeLen);
        }
        return wav;
    }

    public static float computeNormalizedRms(byte[] pcmChunk, int length) {
        if (pcmChunk == null || length < 2) return 0f;
        int samples = length / 2;
        double sumSq = 0.0;
        for (int i = 0; i + 1 < length; i += 2) {
            int lo = pcmChunk[i] & 0xFF;
            int hi = pcmChunk[i + 1];
            short sample = (short) ((hi << 8) | lo);
            sumSq += (double) sample * (double) sample;
        }
        double rms = Math.sqrt(sumSq / Math.max(1, samples));
        // Normalize speech RMS (~0..8000) into 0..1
        return (float) Math.max(0.0, Math.min(1.0, rms / 5500.0));
    }
}
