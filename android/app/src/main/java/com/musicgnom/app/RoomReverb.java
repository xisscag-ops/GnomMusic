package com.musicgnom.app;

import java.nio.ByteBuffer;

/** A damped four-delay feedback network. Only the audio thread owns the delay lines. */
final class RoomReverb {
    static final String PREF = "room_reverb";
    static volatile int level;
    private int rate;
    private float mix;
    private Line a, b, c, d;

    private static final class Line {
        final float[] samples;
        int pos;
        float low;

        Line(int rate, float seconds) {
            samples = new float[Math.max(1, Math.round(rate * seconds))];
        }

        float read() {
            low += .58f * (samples[pos] - low);
            return low;
        }

        void write(float value) {
            samples[pos] = Math.abs(value) < 1e-12f ? 0f : value;
            if (++pos == samples.length) pos = 0;
        }
    }

    void reset() {
        a = b = c = d = null;
        mix = 0f;
        rate = 0;
    }

    private static float read(ByteBuffer buf, int offset, boolean floats) {
        return floats ? buf.getFloat(offset) : buf.getShort(offset) / 32768f;
    }

    private static void write(ByteBuffer buf, int offset, boolean floats, float sample) {
        float limited = Math.max(-1f, Math.min(1f, sample));
        if (floats) buf.putFloat(offset, limited);
        else buf.putShort(offset, (short) Math.min(32767, Math.round(limited * 32768f)));
    }

    void process(ByteBuffer buf, int hz, int channels, boolean floats, int percent) {
        float target = Math.max(0, Math.min(100, percent)) * .01f;
        if (target == 0 && mix == 0) return;
        if (channels < 1 || channels > 2 || hz <= 0) return;
        if (rate != hz) {
            reset();
            rate = hz;
            a = new Line(rate, .0297f);
            b = new Line(rate, .0371f);
            c = new Line(rate, .0411f);
            d = new Line(rate, .0437f);
        }
        int bytes = floats ? 4 : 2;
        int stride = channels * bytes;
        float step = 1f / (.085f * rate);
        for (int i = buf.position(); i <= buf.limit() - stride; i += stride) {
            mix += Math.max(-step, Math.min(step, target - mix));
            if (mix <= 0 && target == 0) {
                reset();
                return;
            }
            float l = read(buf, i, floats);
            float r = channels == 1 ? l : read(buf, i + bytes, floats);
            float x = a.read(), y = b.read(), z = c.read(), w = d.read();
            // Normalized Hadamard feedback with gain below unity at every setting.
            float f = .27f + .135f * mix;
            a.write(l + f * (x + y + z + w));
            b.write(r + f * (x - y + z - w));
            c.write(l + f * (x + y - z - w));
            d.write(r + f * (x - y - z + w));
            float dry = 1f - .32f * mix;
            float wet = .145f * mix;
            if (channels == 1) {
                write(buf, i, floats, l * dry + wet * .5f * (x + y + z + w));
            } else {
                write(buf, i, floats, l * dry + wet * (x + z));
                write(buf, i + bytes, floats, r * dry + wet * (y + w));
            }
        }
    }
}
