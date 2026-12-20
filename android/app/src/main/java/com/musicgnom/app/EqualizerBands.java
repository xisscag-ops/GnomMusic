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

    // Same headroom as 2.0.52, including the threshold during preset transitions.
    static float headroom(float[] gains) {
        float peak = 0f;
        for (float db : gains) peak = Math.max(peak, db);
        return peak > 0.05f ? peak + 1f : 0f;
    }

    static float interpolate(float hz, int[] gains) {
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
