package com.musicgnom.app;

import androidx.media3.common.C;
import androidx.media3.common.audio.AudioProcessor;
import androidx.media3.common.audio.BaseAudioProcessor;
import java.nio.ByteBuffer;
import java.util.function.Supplier;

/**
 * Media3 AudioProcessor with optional room reverb that computes a 28-band real-time
 * frequency spectrum directly from ExoPlayer's PCM stream. Skips spectrum analysis when no UI
 * is observing (background / screen off / modal open).
 */
@androidx.media3.common.util.UnstableApi
public final class SpectrumAudioProcessor extends BaseAudioProcessor {
    public static final int BANDS = 28;
    private static final int WINDOW = 512;
    private static final float[] ZERO_LEVELS = new float[BANDS];

    // Log-spaced center frequencies from 35 Hz to 16 kHz (must be declared before any instance creation)
    private static final double[] FREQS = {
        35, 45, 65, 85, 110, 145, 190, 245, 315, 400,
        510, 650, 820, 1050, 1340, 1700, 2150, 2700,
        3400, 4250, 5300, 6600, 8000, 9400, 10600, 11800, 14000, 16000
    };

    private static final float[] HANN = new float[WINDOW];
    private static final float[] TILT = new float[BANDS];
    private static final float INV_LOG1P_14 = (float) (1.0 / Math.log1p(14.0));
    private static final float INV_WINDOW_QUARTER = 1f / (WINDOW * 0.25f);
    private static final long MIN_COMPUTE_INTERVAL_NS = 18_000_000L; // ~55 Hz cap (eliminates redundant burst FFTs)
    static {
        for (int i = 0; i < WINDOW; i++) {
            HANN[i] = (float) (0.5 * (1.0 - Math.cos(2.0 * Math.PI * i / (WINDOW - 1))));
        }
        for (int b = 0; b < BANDS; b++) {
            TILT[b] = 0.72f + (b / (float) (BANDS - 1)) * 1.45f;
        }
    }

    public static volatile boolean observing = false;
    public static volatile float[] levels = ZERO_LEVELS;
    private static volatile int clearVersion = 0;

    private final PcmEqualizer equalizer = new PcmEqualizer();
    private final Supplier<int[]> bands;
    private final RoomReverb room = new RoomReverb();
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
    private long lastComputeNanos = 0L;

    public SpectrumAudioProcessor() {
        this(() -> PcmEqualizer.FLAT);
    }

    SpectrumAudioProcessor(Supplier<int[]> bands) {
        this.bands = bands;
        updateCoeffs(44100);
    }

    public static void clear() {
        clearVersion++;
        levels = ZERO_LEVELS;
    }

    private void resetLocal() {
        monoPos = 0;
        lastComputeNanos = 0L;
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
            long now = System.nanoTime();
            if (lastComputeNanos == 0L || (now - lastComputeNanos) >= MIN_COMPUTE_INTERVAL_NS) {
                int pos = inputBuffer.position();
                int limit = inputBuffer.limit();
                int bytesPerSample = (encoding == C.ENCODING_PCM_FLOAT) ? 4 : 2;
                int frameBytes = channels * bytesPerSample;
                int availFrames = frameBytes > 0 ? (limit - pos) / frameBytes : 0;

                // When ExoPlayer bursts a large PCM buffer (> WINDOW frames), jump straight to the
                // latest WINDOW frames so we compute at most one fresh spectrum per burst instead of
                // running redundant Goertzel loops whose intermediate results are overwritten immediately.
                int startIdx = pos;
                if (availFrames >= WINDOW) {
                    monoPos = 0;
                    startIdx = pos + (availFrames - WINDOW) * frameBytes;
                }

                float invChannels = 1f / (float) channels;
                if (encoding == C.ENCODING_PCM_FLOAT) {
                    int idx = startIdx;
                    while (idx + frameBytes <= limit) {
                        float sum = 0f;
                        for (int c = 0; c < channels; c++) {
                            sum += inputBuffer.getFloat(idx + c * 4);
                        }
                        mono[monoPos++] = sum * invChannels;
                        if (monoPos >= WINDOW) {
                            computeSpectrum();
                            monoPos = 0;
                            lastComputeNanos = now;
                            break;
                        }
                        idx += frameBytes;
                    }
                } else {
                    float scale = invChannels * (1f / 32768f);
                    int idx = startIdx;
                    while (idx + frameBytes <= limit) {
                        int sum = 0;
                        for (int c = 0; c < channels; c++) {
                            sum += inputBuffer.getShort(idx + c * 2);
                        }
                        mono[monoPos++] = sum * scale;
                        if (monoPos >= WINDOW) {
                            computeSpectrum();
                            monoPos = 0;
                            lastComputeNanos = now;
                            break;
                        }
                        idx += frameBytes;
                    }
                }
            } else {
                monoPos = 0;
            }
        } else {
            monoPos = 0;
            lastComputeNanos = 0L;
        }

        ByteBuffer out = replaceOutputBuffer(remaining);
        out.put(inputBuffer);
        out.flip();
        boolean floats = encoding == C.ENCODING_PCM_FLOAT;
        room.process(out, sampleRate, channels, floats, RoomReverb.level);
        equalizer.process(out, sampleRate, channels, floats, bands.get());
    }

    private void computeSpectrum() {
        float[] target = flip ? bufB : bufA;
        flip = !flip;
        float[] samples = this.mono;
        float[] hann = HANN;
        float[] cArr = this.coeffs;
        float[] sm = this.smoothed;
        float[] tiltArr = TILT;

        // Every band uses the same window. The next block overwrites all samples.
        for (int i = 0; i < WINDOW; i++) samples[i] *= hann[i];
        for (int b = 0; b < BANDS; b++) {
            float coeff = cArr[b];
            float s0 = 0f, s1 = 0f, s2 = 0f;
            for (int i = 0; i < WINDOW; i++) {
                s0 = samples[i] + coeff * s1 - s2;
                s2 = s1;
                s1 = s0;
            }
            float power = s1 * s1 + s2 * s2 - coeff * s1 * s2;
            float mag = (float) Math.sqrt(Math.max(0f, power)) * INV_WINDOW_QUARTER;
            float norm = (float) (Math.log1p(mag * tiltArr[b] * 14.0) * INV_LOG1P_14);
            if (norm > 1f) norm = 1f;
            if (norm < 0.02f) norm = 0f;

            float prev = sm[b];
            float next = norm > prev ? (prev + (norm - prev) * 0.68f) : (prev + (norm - prev) * 0.22f);
            sm[b] = next;
            target[b] = next;
        }
        levels = target;
    }

    @Override
    protected void onFlush() {
        resetLocal();
        room.reset();
        equalizer.reset();
        levels = ZERO_LEVELS;
    }

    @Override
    protected void onReset() {
        resetLocal();
        room.reset();
        equalizer.reset();
        levels = ZERO_LEVELS;
    }
}
