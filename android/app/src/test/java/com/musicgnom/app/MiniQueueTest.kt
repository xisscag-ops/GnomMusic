package com.musicgnom.app

import org.junit.Assert.*
import org.junit.Test

class MiniQueueTest {
    @Test fun rapidScrollDoesNotLoseSkippedRows() {
        val queue = MiniQueue(650)
        val loaded = mutableListOf<Int>()
        loaded += queue.take(0, 300)
        loaded += queue.take(610, 649)
        assertEquals(610, loaded[12])
        repeat(60) { loaded += queue.take(310, 602) }
        assertEquals((0 until 650).toList(), loaded.sorted())
        assertTrue(queue.take(0, 649).isEmpty())
    }

    @Test fun beforeLayoutAndLargeLibraries() {
        assertTrue(MiniQueue(0).take(0, -1).isEmpty())
        assertEquals(listOf(0, 1), MiniQueue(2).take(0, -1))
        assertEquals(56, miniSide(650, 128L shl 20))
        assertTrue(miniSide(20000, 128L shl 20).let { it * it * 4 * 20000 <= 16 shl 20 })
    }
}
