package com.musicgnom.app

import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.math.sqrt

class EqualizerLevelTest {
    @Test fun presetsKeepTheOriginalHeadroom() {
        assertEquals(10f, EqualizerBands.headroom(floatArrayOf(9f, 9f, 5f, -1f, -2f, 2f, 2f)), .001f)
        assertEquals(8f, EqualizerBands.headroom(floatArrayOf(6f, 6f, 3f, -3f, 5f, 7f, 7f)), .001f)
        assertEquals(8f, EqualizerBands.headroom(floatArrayOf(-4f, -4f, 1f, 7f, 5f, 1f, 1f)), .001f)
    }

    @Test fun flatAndCutsDoNotReduceTheOverallLevel() {
        assertEquals(0f, EqualizerBands.headroom(FloatArray(7)), 0f)
        assertEquals(0f, EqualizerBands.headroom(FloatArray(7) { -6f }), 0f)
    }

    @Test fun transitionUsesUnroundedPeakAndOriginalThreshold() {
        val gains = FloatArray(7)
        for (i in gains.indices) {
            gains[i] = .05f
            assertEquals(0f, EqualizerBands.headroom(gains), 0f)
            gains[i] = 4.375f
            assertEquals(5.375f, EqualizerBands.headroom(gains), .001f)
            gains[i] = 0f
        }
    }

    @Test fun legacyHardwareInterpolatesInLogFrequencyAndKeepsOuterBands() {
        val gains = intArrayOf(-2, 4, 0, 0, 0, 7, 10)
        assertEquals(-2f, EqualizerBands.interpolate(20f, gains), .001f)
        assertEquals(1f, EqualizerBands.interpolate(sqrt(30f * 60f), gains), .001f)
        assertEquals(10f, EqualizerBands.interpolate(20000f, gains), .001f)
    }
}
