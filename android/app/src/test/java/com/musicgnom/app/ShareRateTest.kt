package com.musicgnom.app

import org.junit.Assert.*
import org.junit.Test
import java.io.DataInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.*

class ShareRateTest {
    private fun resample(hz: Int, speed: Double, sampleRate: Int): ShortArray {
        val frames = sampleRate / 10
        val pcm = ByteBuffer.allocate(2 * frames).order(ByteOrder.LITTLE_ENDIAN)
        repeat(frames) { i -> pcm.putShort((12000 * sin(2 * PI * hz * i / sampleRate)).roundToInt().toShort()) }
        val step = speed * sampleRate / 48000
        val reader = AudioShareExporter.PcmResampler(DataInputStream(pcm.array().inputStream()), frames.toLong(), 1, step)
        val block = ByteArray(1024)
        val result = ByteBuffer.allocate(2 * (frames / step).roundToInt()).order(ByteOrder.LITTLE_ENDIAN)
        while (true) {
            val n = reader.read(block, block.size)
            if (n < 0) break
            result.put(block, 0, n)
        }
        assertEquals(result.capacity(), result.position())
        result.flip()
        return ShortArray(result.remaining() / 2) { result.short }
    }

    @Test fun durationAndPitchFollowPlaybackSpeed() {
        for (rate in listOf(.5, 1.0, 1.25, 1.444, 1.5)) {
            val out = resample(1000, rate, 48000)
            val rising = (1 until out.size).count { out[it - 1] <= 0 && out[it] > 0 }
            assertEquals(1000 * rate, rising * 48000.0 / out.size, 16.0)
        }
    }

    @Test fun highResolutionConversionAttenuatesFrequenciesAboveOutputNyquist() {
        for (hz in listOf(96000, 192000)) {
            val high = resample(38000, 1.0, hz).drop(100)
            assertTrue(high.maxOf { abs(it.toInt()) } < 1200)
            assertTrue(resample(1000, 1.0, hz).max() > 11000)
        }
    }
}
