package com.musicgnom.app

import org.junit.Assert.*
import org.junit.Test

class FrequentTest {
    @Test fun listenCountUsesRussianPluralForms() {
        for (n in listOf(1, 21, 101)) assertEquals("$n прослушивание", listenCountLabel(n))
        for (n in listOf(2, 4, 23, 102)) assertEquals("$n прослушивания", listenCountLabel(n))
        for (n in listOf(0, 5, 11, 12, 13, 14, 20, 111, 114)) {
            assertEquals("$n прослушиваний", listenCountLabel(n))
        }
    }

    @Test fun timeIncludesFragmentsAndContinuesAfterThreshold() {
        val t = ListenTimer()
        t.update(true, 100)
        assertEquals(2_000L, t.unsavedMillis(2_100))
        t.update(false, 5_100)
        assertEquals(5_000L, t.takeElapsedMillis())
        assertEquals(0L, t.unsavedMillis(30_100))
        t.update(true, 40_100)
        assertEquals(0L, t.update(true, 65_100))
        assertEquals(25_000L, t.takeElapsedMillis())
        assertEquals(5_000L, t.unsavedMillis(70_100))
        assertEquals(-1L, t.update(false, 75_100))
        assertEquals(10_000L, t.takeElapsedMillis())
        assertEquals(0L, t.takeElapsedMillis())
        t.reset()
        assertEquals(0L, t.unsavedMillis(90_100))
    }

    @Test fun excludesUnplayedSongsAndKeepsLibraryOrderForTies() {
        val songs = listOf("a","b","c","d").map { Song(it,"key-$it",it,"","",60.0) }
        val mix = frequentMix(songs, mapOf("a" to 1, "b" to 5, "d" to 1, "deleted" to 9))
        assertEquals(listOf("key-b","key-a","key-d"), mix.keys)
        assertTrue(frequentMix(songs, emptyMap()).keys.isEmpty())
    }

    @Test fun pausesAndBufferingDoNotCount() {
        val t = ListenTimer()
        assertEquals(30_000L, t.update(true, 0))
        assertEquals(-1L, t.update(false, 3_000))
        assertEquals(27_000L, t.update(true, 45_000))
        assertEquals(1L, t.update(true, 71_999))
        assertEquals(0L, t.update(true, 72_000))
        assertEquals(-1L, t.update(false, 74_000))
        assertEquals(-1L, t.update(true, 80_000))
    }

    @Test fun shortTracksAndSkipsDoNotCarryOver() {
        val t = ListenTimer()
        t.update(true, 0)
        assertEquals(-1L, t.update(false, 29_999))
        t.reset()
        assertEquals(30_000L, t.update(true, 30_000))
        assertEquals(-1L, t.update(false, 36_000))
    }

    @Test fun countsWhenPlaybackStopsAtExactlyThirtySeconds() {
        val t = ListenTimer()
        t.update(true, 123)
        assertEquals(0L, t.update(false, 30_123))
        assertEquals(-1L, t.update(true, 30_124))
    }
}
