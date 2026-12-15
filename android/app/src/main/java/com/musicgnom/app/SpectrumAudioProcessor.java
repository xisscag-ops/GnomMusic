package com.musicgnom.app;

import androidx.media3.common.C;
import androidx.media3.common.audio.AudioProcessor;
import androidx.media3.common.audio.BaseAudioProcessor;
import java.nio.ByteBuffer;

/**
 * Zero-permission, pass-through Media3 AudioProcessor that computes a 26-band real-time
 * frequency spectrum directly from ExoPlayer's PCM stream. Skips all DSP work when no UI
 * is observing (background / screen off / modal open).
 */
@androidx.media3.common.util.UnstableApi
public final class SpectrumAudioProcessor extends BaseAudioProcessor {
    public static final int BANDS = 26;
    private static final int WINDOW = 512;
    private static final float[] ZERO_LEVELS = new float[BANDS];

    // Log-spaced center frequencies from 45 Hz to 14 kHz (must be declared before any instance creation)
    private static final double[] FREQS = {
        45, 65, 85, 110, 145, 190, 245, 315, 400,
        510, 650, 820, 1050, 1340, 1700, 2150, 2700,
        3400, 4250, 5300, 6600, 8000, 9400, 10600, 11800, 14000
    };

    private static final float[] HANN = new float[WINDOW];
    static {
        for (int i = 0; i < WINDOW; i++) {
            HANN[i] = (float) (0.5 * (1.0 - Math.cos(2.0 * Math.PI * i / (WINDOW - 1))));
        }
    }

    public static volatile boolean observing = false;
    public static volatile float[] levels = ZERO_LEVELS;
    private static volatile int clearVersion = 0;

    private final float[] mono = new float[WINDOW];
    private final float[] coeffs = new float[BANDS];
    private final float[] smoothed = new float[BANDS];
    private final float[] bufA = new float[BANDS];
    private final float[] bufB = new float[BANDS];
    private boolean flip = false;
    private int monoPos = 0;
    private int sampleRate = 44100;
    private int channels = 2;
    private int encoding = C.ENCODING_PCM_16BIT;
    private int seenClearVersion = clearVersion;

    public SpectrumAudioProcessor() {
        updateCoeffs(44100);
    }

    public static void clear() {
        clearVersion++;
        levels = ZERO_LEVELS;
    }

    private void resetLocal() {
        monoPos = 0;
        for (int i = 0; i < BANDS; i++) {
            smoothed[i] = 0f;
            bufA[i] = 0f;
            bufB[i] = 0f;
        }
        seenClearVersion = clearVersion;
    }

    private void updateCoeffs(int sr) {
        sampleRate = Math.max(8000, sr);
        for (int b = 0; b < BANDS; b++) {
            double freq = Math.min(FREQS[b], sampleRate * 0.45);
            double omega = 2.0 * Math.PI * freq / sampleRate;
            coeffs[b] = (float) (2.0 * Math.cos(omega));
        }
    }

    @Override
    protected AudioFormat onConfigure(AudioFormat inputAudioFormat) throws UnhandledAudioFormatException {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT
            && inputAudioFormat.encoding != C.ENCODING_PCM_FLOAT) {
            return AudioFormat.NOT_SET;
        }
        encoding = inputAudioFormat.encoding;
        channels = Math.max(1, inputAudioFormat.channelCount);
        updateCoeffs(inputAudioFormat.sampleRate);
        monoPos = 0;
        return inputAudioFormat;
    }

    @Override
    public void queueInput(ByteBuffer inputBuffer) {
        int remaining = inputBuffer.remaining();
        if (remaining == 0) return;

        if (seenClearVersion != clearVersion) {
            resetLocal();
        }

        if (observing) {
            int pos = inputBuffer.position();
            int limit = inputBuffer.limit();
            if (encoding == C.ENCODING_PCM_FLOAT) {
                int frameBytes = channels * 4;
                int idx = pos;
                while (idx + frameBytes <= limit) {
                    float sum = 0f;
                    for (int c = 0; c < channels; c++) {
                        sum += inputBuffer.getFloat(idx + c * 4);
                    }
                    mono[monoPos++] = sum / (float) channels;
                    if (monoPos >= WINDOW) {
                        computeSpectrum();
                        monoPos = 0;
                    }
                    idx += frameBytes;
                }
            } else {
                int frameBytes = channels * 2;
                int idx = pos;
                while (idx + frameBytes <= limit) {
                    int sum = 0;
                    for (int c = 0; c < channels; c++) {
                        short sample = inputBuffer.getShort(idx + c * 2);
                        sum += sample;
                    }
                    mono[monoPos++] = (sum / (float) channels) * (1f / 32768f);
                    if (monoPos >= WINDOW) {
                        computeSpectrum();
                        monoPos = 0;
                    }
                    idx += frameBytes;
                }
            }
        } else {
            monoPos = 0;
        }

        ByteBuffer out = replaceOutputBuffer(remaining);
        out.put(inputBuffer);
        out.flip();
    }

    private void computeSpectrum() {
        float[] target = flip ? bufB : bufA;
        flip = !flip;

        // Every band uses the same window. The next block overwrites all samples.
        for (int i = 0; i < WINDOW; i++) mono[i] *= HANN[i];
        for (int b = 0; b < BANDS; b++) {
            float coeff = coeffs[b];
            float s0 = 0f, s1 = 0f, s2 = 0f;
            for (int i = 0; i < WINDOW; i++) {
                s0 = mono[i] + coeff * s1 - s2;
                s2 = s1;
                s1 = s0;
            }
            float power = s1 * s1 + s2 * s2 - coeff * s1 * s2;
            float mag = (float) Math.sqrt(Math.max(0f, power)) / (WINDOW * 0.25f);
            // Perceptual weighting: boost mids/highs slightly so the whole bar looks lively
            float tilt = 0.72f + (b / (float) (BANDS - 1)) * 1.45f;
            float norm = (float) (Math.log1p(mag * tilt * 14.0) / Math.log1p(14.0));
            if (norm > 1f) norm = 1f;
            if (norm < 0.02f) norm = 0f;

            float prev = smoothed[b];
            float next = norm > prev ? (prev + (norm - prev) * 0.68f) : (prev + (norm - prev) * 0.22f);
            smoothed[b] = next;
            target[b] = next;
        }
        levels = target;
    }

    @Override
    protected void onFlush() {
        resetLocal();
        levels = ZERO_LEVELS;
    }

    @Override
    protected void onReset() {
        resetLocal();
        levels = ZERO_LEVELS;
    }
}
