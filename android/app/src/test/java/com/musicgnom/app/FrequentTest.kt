package com.musicgnom.app

import org.junit.Assert.*
import org.junit.Test

class FrequentTest {
    @Test fun excludesUnplayedSongsAndKeepsLibraryOrderForTies() {
        val songs = listOf("a","b","c","d").map { Song(it,"key-$it",it,"","",60.0) }
        val mix = frequentMix(songs, mapOf("a" to 1, "b" to 5, "d" to 1, "deleted" to 9))
        assertEquals(listOf("key-b","key-a","key-d"), mix.keys)
        assertTrue(frequentMix(songs, emptyMap()).keys.isEmpty())
    }

    @Test fun pausesAndBufferingDoNotCount() {
        val t = ListenTimer()
        assertEquals(10000L,t.update(true,0,50000))
        assertEquals(-1L,t.update(false,3000,50000))
        assertEquals(7000L,t.update(true,45000,50000))
        assertEquals(0L,t.update(true,52000,50000))
        assertEquals(-1L,t.update(false,54000,50000))
        assertEquals(-1L,t.update(true,60000,50000))
    }

    @Test fun skippingRestartsTimerAndShortSongsNeedHalf() {
        val t = ListenTimer()
        t.update(true,0,40000)
        t.update(false,9000,40000)
        t.reset()
        assertEquals(3000L,t.update(true,9000,6000))
        assertEquals(0L,t.update(false,12000,6000))
    }
}
