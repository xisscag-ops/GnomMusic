package com.musicgnom.app

import org.junit.Assert.*
import org.junit.Test

class TrackGridTest {
    @Test fun followsSpanInBothDirectionsAndClamps() {
        for (i in 0..10) {
            val part = i / 10f
            assertEquals(part, pinchFraction(200f, 200f - 100f * part, 26f, false), .001f)
            assertEquals(part, pinchFraction(100f, 100f + 100f * part, 26f, true), .001f)
        }
        assertEquals(0f, pinchFraction(100f, 90f, 26f, true), 0f)
        assertEquals(1f, pinchFraction(100f, 300f, 26f, true), 0f)
        assertEquals(0f, pinchFraction(0f, 300f, 26f, true), 0f)
    }

    @Test fun diagonalPinchAndSpread() {
        for (dir in listOf(1f, -1f)) {
            assertTrue(gridPinch(130f, 130f * dir, 75f, 75f * dir, 26f, false))
            assertTrue(gridPinch(75f, 75f * dir, 130f, 130f * dir, 26f, true))
            assertFalse(gridPinch(130f, 130f * dir, 128f, 128f * dir, 26f, false))
            assertFalse(gridPinch(130f, 130f * dir, 75f, 75f * dir, 26f, true))
        }
    }

    @Test fun transitionOpensOnThePlayingRowInGridOrder() {
        val songs = (0..8).map { Song("$it", "k$it", "track", "", "", 10.0) }
        val rows = gridOrder(songs, Mix(DOWNLOADS, "downloads", songs.reversed().map { it.key }))
        assertEquals(0, gridStartRow(rows, "8"))
        assertEquals(4, gridStartRow(rows, "3"))
        assertEquals(4, gridStartRow(rows, "4"))
        assertEquals(8, gridStartRow(rows, "0"))
        assertEquals(0, gridStartRow(rows, "missing"))
        assertEquals(0, gridStartRow(emptyList(), null))
    }

    @Test fun gridIsChronologicalEvenWithShuffledQueue() {
        val songs = listOf(1L, 3L, 2L).map { Song("$it", "k$it", "track", "", "", 10.0, it) }
        val download = Mix(DOWNLOADS, "downloads", listOf("k1", "k2", "k3", "missing"))
        val manual = download.copy(id = "manual")
        val lib = Library(songs, listOf(download, manual), "{}", DOWNLOADS).newestDownloads()
        assertEquals(listOf("k3", "k2", "k1", "missing"), lib.mixes.first().keys)
        assertEquals(manual, lib.mixes.last())
        assertSame(lib, lib.newestDownloads())
        assertEquals(listOf("3", "2", "1"), gridOrder(songs, lib.mixes.first()).map { it.id })
        assertSame(songs, gridOrder(songs, manual))
        assertEquals(lib, Library.decode(org.json.JSONObject(lib.export())).let { it.copy(mixes = it.mixes.filter { m -> m.id != LIKES }) })
    }
}
