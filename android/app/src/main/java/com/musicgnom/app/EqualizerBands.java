package com.musicgnom.app;

import org.json.JSONArray;

final class EqualizerBands {
    static final int COUNT = 7;
    private static final float[] CENTERS = {30, 60, 230, 910, 3600, 14000, 18000};

    static int[] read(JSONArray saved) {
        int[] gains = new int[COUNT];
        if (saved == null) return gains;
        // The old outer bands extended to the ends of the spectrum.
        boolean legacy = saved.length() == 5;
        for (int i = 0; i < COUNT; i++) {
            int index = legacy ? Math.max(0, Math.min(4, i - 1)) : i;
            gains[i] = Math.max(-12, Math.min(12, saved.optInt(index)));
        }
        return gains;
    }

    // Remove gain common to every band. Reserve only a small fraction of a local boost
    // across the spectrum: DynamicsProcessing limits actual peaks after equalization.
    static float headroom(float[] gains, boolean hasLimiter) {
        float peak = 0f;
        float common = Float.POSITIVE_INFINITY;
        for (float db : gains) {
            peak = Math.max(peak, db);
            common = Math.min(common, db);
        }
        common = Math.max(0f, Math.min(peak, common));
        return common + (peak - common) / (hasLimiter ? 6f : 3f);
    }

    // Legacy Equalizer takes millibels, not a fraction of its vendor-specific range.
    static short legacyLevel(float db, short min, short max) {
        int level = Math.round(db * 100f);
        return (short) Math.max(min, Math.min(Math.min(max, 300), level));
    }

    static float interpolate(float hz, float[] gains) {
        if (hz <= CENTERS[0]) return gains[0];
        for (int i = 1; i < COUNT; i++) {
            if (hz <= CENTERS[i]) {
                double t = Math.log(hz / CENTERS[i - 1]) / Math.log(CENTERS[i] / CENTERS[i - 1]);
                return (float) (gains[i - 1] + t * (gains[i] - gains[i - 1]));
            }
        }
        return gains[COUNT - 1];
    }
}
