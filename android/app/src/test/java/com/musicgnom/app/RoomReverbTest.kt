package com.musicgnom.app

import org.junit.Assert.*
import org.junit.Test
import java.nio.ByteBuffer

class RoomReverbTest {
    @Test fun bypassAndReset() {
        val room = RoomReverb()
        val pcm = ByteBuffer.allocate(48000 * 4)
        pcm.putShort(0, 32000)
        val original = pcm.array().clone()
        room.process(pcm, 48000, 2, false, 0)
        assertArrayEquals(original, pcm.array())
        room.process(pcm, 48000, 2, false, 90)
        assertEquals(0, pcm.position())
        assertTrue((4000..20000 step 2).any { pcm.getShort(it).toInt() != 0 })
        room.reset()
        pcm.array().fill(0)
        room.process(pcm, 48000, 2, false, 90)
        assertTrue(pcm.array().all { it == 0.toByte() })
    }

    @Test fun liveLevelChangeAndFadeOut() {
        val room = RoomReverb()
        val pcm = ByteBuffer.allocate(44100 * 4)
        for (i in 0 until 44100) pcm.putFloat(i * 4, .9f)
        room.process(pcm, 44100, 1, true, 100)
        assertEquals(.9f, pcm.getFloat(0), .001f)
        assertTrue((0 until 44100).all { pcm.getFloat(it * 4) in -1f..1f })
        pcm.array().fill(0)
        room.process(pcm, 44100, 1, true, 0)
        assertTrue((0 until 100).any { pcm.getFloat(it * 4) != 0f })
        assertTrue((4000 until 44100).all { pcm.getFloat(it * 4) == 0f })
    }
}
