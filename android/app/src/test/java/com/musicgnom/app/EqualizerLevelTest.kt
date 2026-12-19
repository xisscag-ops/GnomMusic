package com.musicgnom.app

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.*
import org.junit.Assert.*
import org.junit.Test

class EqualizerLevelTest {
    private val bass = intArrayOf(9, 9, 5, -1, -2, 2, 2)
    private val rock = intArrayOf(6, 6, 3, -3, 5, 7, 7)
    private val vocal = intArrayOf(-4, -4, 1, 7, 5, 1, 1)
    private val flat = IntArray(7)
    private fun buffer(bytes: Int) = ByteBuffer.allocateDirect(bytes).order(ByteOrder.nativeOrder())

    private fun response(bands: IntArray, hz: Int, rate: Int = 48000): Double {
        val n = rate / 4
        val pcm = buffer(n * 4)
        for (i in 0 until n) pcm.putFloat((.5 * sin(2 * PI * hz * i / rate)).toFloat())
        pcm.flip()
        PcmEqualizer().process(pcm, rate, 1, true, bands)
        val power = (n / 2 until n).sumOf { pcm.getFloat(it * 4).toDouble().pow(2) } / (n - n / 2)
        return 10 * log10(power / .125)
    }

    @Test fun boostsRemainAudibleWithoutAmplifyingTrebleOrFullScalePeaks() {
        for (preset in listOf(bass, rock, vocal, IntArray(7) { 12 })) {
            for (hz in listOf(32, 64, 232, 912, 3600, 8000, 14000, 18000)) {
                val db = response(preset, hz)
                assertTrue("$hz Hz: $db dB", db.isFinite() && db <= .05)
            }
        }
        assertTrue(response(bass, 64) > response(bass, 912) + 2)
        assertTrue(response(bass, 912) > -5)
        assertTrue(response(rock, 14000) < -1)
        assertTrue(response(rock, 18000) < -1)
        assertTrue(response(vocal, 912) > response(vocal, 64))
        assertTrue(response(intArrayOf(0,0,0,0,0,-12,0), 14000) < -11)
    }

    @Test fun flatIsBitExactAndStereoChannelsStayIsolated() {
        val pcm = buffer(4800 * 4)
        repeat(4800) { pcm.putShort((it * 199).toShort()).putShort(0) }
        pcm.flip()
        val copy = buffer(pcm.remaining()).put(pcm.duplicate()).flip()
        val eq = PcmEqualizer()
        eq.process(pcm, 48000, 2, false, flat)
        assertEquals(copy, pcm)
        eq.process(pcm, 48000, 2, false, bass)
        for (i in 0 until 4800) assertEquals(0, pcm.getShort(i * 4 + 2).toInt())
        eq.reset()
        val silence = buffer(8192)
        eq.process(silence, 44100, 2, false, rock)
        assertEquals(buffer(8192), silence)
    }

    @Test fun presetChangesDoNotMuteOrBreakAContinuousTone() {
        val eq = PcmEqualizer()
        val pcm = buffer(256 * 4)
        var last = 0f
        var sample = 0
        for (bands in listOf(flat, bass, rock, vocal, flat)) repeat(42) {
            pcm.clear()
            repeat(256) { pcm.putFloat((.6 * sin(2 * PI * 440 * sample++ / 48000)).toFloat()) }
            pcm.flip()
            eq.process(pcm, 48000, 1, true, bands)
            var energy = 0.0
            repeat(256) {
                val y = pcm.float
                assertTrue(abs(y - last) < .06f)
                energy += y * y
                last = y
            }
            assertTrue("unexpected dropout", sqrt(energy / 256) > .20)
        }
    }

    @Test fun loudMixedSignalsStayBoundedAtCommonSampleRates() {
        for (rate in listOf(16000, 44100, 48000, 96000)) {
            val pcm = buffer(4 * rate)
            for (i in 0 until rate) {
                val t = 2 * PI * i / rate
                pcm.putFloat((.5 * sin(t * 61) + .3 * sin(t * 910) + .2 * sin(t * 7100)).toFloat())
            }
            pcm.flip()
            PcmEqualizer().process(pcm, rate, 1, true, rock)
            while (pcm.hasRemaining()) assertTrue(abs(pcm.float) < 1f)
        }
    }
}
