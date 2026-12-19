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

    static float center(int band) {
        return CENTERS[band];
    }
}
