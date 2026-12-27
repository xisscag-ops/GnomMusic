package com.musicgnom.app

import org.junit.Assert.*
import org.junit.Test

class VolumeStateTest {
    @Test fun touchingJitterAndCrossAxisMovementDoNotWriteVolume() {
        val volume = VolumeState({ 100 }, { 42 }, { fail("unexpected write") })
        VolumeSwipe(volume, 8f, 100f).finish()
        val swipe = VolumeSwipe(volume, 8f, 100f)
        swipe.update(0f, 0f)
        swipe.update(-7f, 2f)
        swipe.update(8f, -1f)
        swipe.update(4f, 16f)
        swipe.update(50f, 17f)
        assertFalse(volume.dragging)
        swipe.finish()
        assertEquals(.42f, volume.fraction, .001f)
    }

    @Test fun dragOnlyAppliesTravelPastSlopAndReversesAtTheEdges() {
        var step = 42
        val volume = VolumeState({ 100 }, { step }, { step = it })
        val swipe = VolumeSwipe(volume, 8f, 100f)
        swipe.update(10f, 0f)
        assertEquals(44, step)
        swipe.update(1f, 0f)
        assertEquals(35, step)
        swipe.update(-80f, 0f)
        assertEquals(0, step)
        swipe.update(-75f, 0f)
        assertEquals(5, step)
        swipe.update(100f, 0f)
        assertEquals(100, step)
        swipe.finish()
        assertFalse(volume.dragging)
    }

    @Test fun routeChangeDuringSwipeRequiresANewGesture() {
        var step = 42
        val volume = VolumeState({ 100 }, { step }, { step = it })
        val swipe = VolumeSwipe(volume, 8f, 100f)
        swipe.update(-15f, 0f)
        assertEquals(35, step)
        step = 10
        volume.sync(routeChanged = true)
        swipe.update(-20f, 0f)
        swipe.finish()
        assertEquals(10, step)
        assertTrue(volume.adjust(.25f))
        assertEquals(25, step)
    }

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
        assertEquals(listOf(8), writes)
        assertEquals(.3f, volume.fraction, .001f)
        volume.drag(true)
        volume.move(.7f)
        assertEquals(listOf(8, 7), writes)
    }

    @Test fun sliderKeeps44PercentAcrossReleaseAndHardwareEchoes() {
        var step = 6
        var gain = 1f
        val volume = VolumeState({ 15 }, { step }, { step = it }, { gain = it })
        assertTrue(volume.adjust(.44f))
        repeat(3) { volume.sync() }
        assertEquals(7, step)
        assertEquals(.44f, volume.fraction, .0001f)
        assertEquals(.44f, gain * step / 15f, .0001f)
        assertTrue(volume.adjust(.45f))
        assertEquals(.45f, gain * step / 15f, .0001f)
        step = 8
        volume.sync()
        assertEquals(8 / 15f, volume.fraction, .0001f)
        assertEquals(1f, gain, 0f)
    }

    @Test fun routeChangeClearsFineAdjustmentEvenAtSameSystemStep() {
        var step = 0
        var gain = 1f
        val volume = VolumeState({ 15 }, { step }, { step = it }, { gain = it })
        for (i in 0..100) {
            volume.adjust(i / 100f)
            assertTrue(gain in 0f..1f)
            assertEquals(i / 100f, gain * step / 15f, .0001f)
        }
        volume.adjust(.44f)
        volume.sync(routeChanged = true)
        assertEquals(7 / 15f, volume.fraction, .0001f)
        assertEquals(1f, gain, 0f)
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
