package com.musicgnom.app;

import java.nio.ByteBuffer;
import java.util.Arrays;

/** Audio-thread only. Each change crossfades two stable filters, never the player volume. */
final class PcmEqualizer {
    static final int[] FLAT = new int[EqualizerBands.COUNT];
    private static final double[] BOOST_KNEE = {4, 4, 4, 3.5, 2.4, 1.4, 1.2};
    private Bank current, next;
    private int rate, channels, fadeFrames, progress;

    void reset() {
        current = next = null;
        progress = 0;
    }

    void process(ByteBuffer pcm, int hz, int channelCount, boolean floats, int[] bands) {
        if (channelCount < 1 || hz <= 0) return;
        if (current == null || hz != rate || channels != channelCount) {
            rate = hz;
            channels = channelCount;
            fadeFrames = Math.max(1, hz * 140 / 1000);
            current = new Bank(rate, channels, bands);
            next = null;
        } else if (next == null && !Arrays.equals(current.bands, bands)) {
            next = new Bank(rate, channels, bands);
            progress = 0;
        }
        if (next == null && current.flat()) return;

        int bytes = floats ? 4 : 2;
        int stride = channels * bytes;
        for (int i = pcm.position(); i <= pcm.limit() - stride; i += stride) {
            double t = next == null ? 0 : (double) progress / fadeFrames;
            double mix = t * t * (3 - 2 * t);
            for (int ch = 0; ch < channels; ch++) {
                int offset = i + ch * bytes;
                double x = floats ? pcm.getFloat(offset) : pcm.getShort(offset) / 32768.0;
                double y = current.sample(x, ch);
                if (next != null) y += mix * (next.sample(x, ch) - y);
                if (floats) pcm.putFloat(offset, (float) y);
                else pcm.putShort(offset, (short) Math.round(y * 32768));
            }
            if (next != null && ++progress >= fadeFrames) {
                current = next;
                next = null;
                if (current.flat()) return;
            }
        }
    }

    private static final class Bank {
        final int[] bands;
        final Peak[] filters = new Peak[EqualizerBands.COUNT];
        final double gain;
        int count;

        Bank(int rate, int channels, int[] requested) {
            bands = requested.clone();
            for (int i = 0; i < bands.length; i++) {
                double hz = EqualizerBands.center(i);
                if (bands[i] == 0 || hz >= rate * .48) continue;
                // Keep cuts intact. Gradually soften boosts, especially in the treble.
                double db = Math.max(-12, Math.min(12, bands[i]));
                if (db > 0) db /= 1 + db / BOOST_KNEE[i];
                filters[count++] = new Peak(2 * Math.PI * hz / rate, db, channels);
            }
            // Measure the combined response, including overlapping bands. This gain is fixed
            // for the preset, so individual drum hits cannot turn down the rest of the track.
            double maximum = 1;
            if (count > 0) {
                for (int i = 0; i <= 160; i++) {
                    double omega = Math.PI * Math.pow(20.0 / rate, i / 160.0);
                    maximum = Math.max(maximum, power(omega));
                }
                for (int i = 0; i < count; i++) maximum = Math.max(maximum, power(filters[i].omega));
            }
            gain = 1 / Math.sqrt(maximum);
        }

        boolean flat() { return count == 0; }

        private double power(double omega) {
            double c = Math.cos(omega), s = Math.sin(omega), power = 1;
            for (int i = 0; i < count; i++) power *= filters[i].power(c, s);
            return power;
        }

        double sample(double x, int channel) {
            if (flat()) return x;
            double y = gain * x;
            for (int i = 0; i < count; i++) y = filters[i].sample(y, channel);
            // Smooth only transient overshoots, without envelope tracking or extra latency.
            double over = Math.abs(y) - .97;
            return over <= 0 ? y : Math.copySign(.97 + over / (1 + over / .029), y);
        }
    }

    // Peaking biquad in transposed direct form II. Double precision for the 30 Hz band.
    private static final class Peak {
        final double omega, b0, b1, b2, a2;
        final double[] z1, z2;

        Peak(double omega, double db, int channels) {
            this.omega = omega;
            double a = Math.pow(10, db / 40);
            double alpha = Math.sin(omega) / 2; // Q = 1
            double a0 = 1 + alpha / a;
            b0 = (1 + alpha * a) / a0;
            b1 = -2 * Math.cos(omega) / a0; // a1 == b1
            b2 = (1 - alpha * a) / a0;
            a2 = (1 - alpha / a) / a0;
            z1 = new double[channels];
            z2 = new double[channels];
        }

        double power(double c, double s) {
            double nr = (b0 + b2) * c + b1, ni = (b0 - b2) * s;
            double dr = (1 + a2) * c + b1, di = (1 - a2) * s;
            return (nr * nr + ni * ni) / (dr * dr + di * di);
        }

        double sample(double x, int ch) {
            double y = b0 * x + z1[ch];
            z1[ch] = b1 * (x - y) + z2[ch];
            z2[ch] = b2 * x - a2 * y;
            return y;
        }
    }
}
