package com.musicgnom.app

import org.junit.Assert.*
import org.junit.Test

class EqualizerLevelTest {
    @Test fun bassKeepsMostOfTheMidrangeAndPreservesBandDifferences() {
        val bass = floatArrayOf(9f, 9f, 5f, -1f, -2f, 2f, 2f)
        val trim = EqualizerBands.headroom(bass, true)
        assertEquals(1.5f, trim, .001f)
        assertEquals(11f, (bass[0] - trim) - (bass[4] - trim), .001f)
        assertEquals(3f, EqualizerBands.headroom(bass, false), .001f)
    }

    @Test fun flatCutsAndSmallRampsAvoidSuddenLevelDrops() {
        for (limiter in listOf(true, false)) {
            for (db in listOf(-12f, 0f, 6f, 12f)) {
                assertEquals(db.coerceAtLeast(0f), EqualizerBands.headroom(FloatArray(7) { db }, limiter), .001f)
            }
            val ramp = floatArrayOf(.06f, 0f, 0f, 0f, 0f, 0f, 0f)
            assertTrue(EqualizerBands.headroom(ramp, limiter) <= .021f)
            assertEquals(.06f, EqualizerBands.interpolate(30f, ramp), .001f)
        }
    }

    @Test fun legacyBoostIsBoundedAndUsesActualMillibels() {
        assertEquals(300, EqualizerBands.legacyLevel(9f, -1500, 1500).toInt())
        assertEquals(125, EqualizerBands.legacyLevel(1.25f, -1500, 1500).toInt())
        assertEquals(100, EqualizerBands.legacyLevel(4f, -600, 100).toInt())
        assertEquals(-600, EqualizerBands.legacyLevel(-10f, -600, 100).toInt())
    }
}
