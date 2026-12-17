package com.musicgnom.app

import org.junit.Assert.*
import org.junit.Test

class VolumeStateTest {
    @Test fun delayedSpeakerRestoreNeverWritesHeadphoneVolume() {
        var step = 6
        var max = 10
        val volume = VolumeState({ max }, { step }, { fail("unexpected write") })
        assertEquals(.6f, volume.fraction, .001f)
        volume.sync(routeChanged = true)
        max = 20
        step = 6
        volume.sync()
        assertEquals(.3f, volume.fraction, .001f)
        max = 10
        volume.sync(routeChanged = true)
        assertEquals(.6f, volume.fraction, .001f)
    }

    @Test fun routeSwitchCancelsOldDrag() {
        var step = 6
        val writes = mutableListOf<Int>()
        val volume = VolumeState({ 10 }, { step }, { writes.add(it) })
        volume.drag(true)
        volume.move(.71f)
        volume.move(.72f)
        step = 3
        volume.sync(routeChanged = true)
        volume.move(.8f)
        volume.drag(false)
        assertEquals(listOf(7), writes)
        assertEquals(.3f, volume.fraction, .001f)
        volume.drag(true)
        volume.move(.7f)
        assertEquals(listOf(7, 7), writes)
    }

    @Test fun actualSystemLevelWinsOnReleaseAndResume() {
        var step = 4
        val volume = VolumeState({ 10 }, { step }, { step = it.coerceAtMost(7) })
        volume.drag(true)
        volume.move(.9f)
        volume.sync()
        assertEquals(.9f, volume.fraction, .001f)
        volume.drag(false)
        assertEquals(.7f, volume.fraction, .001f)
        step = 0
        volume.sync()
        assertEquals(0f, volume.fraction, .001f)
    }
}
