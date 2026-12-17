package com.musicgnom.app

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import org.junit.Assert.*
import org.junit.Test

class TrackGridTest {
    @Test fun heldCardKeepsCenterAndInterpolatesSize() {
        val large = Rect(0f, 60f, 300f, 380f)
        val cell = Rect(160f, 24f, 300f, 184f)
        val center = Offset(150f, 190f)
        val half = centeredCard(large, cell, center, .5f)
        assertEquals(center, half.center)
        assertEquals(220f, half.width, .001f)
        assertEquals(half, centeredCard(cell, large, center, .5f))
        assertEquals(cell.size, centeredCard(large, cell, center, 1f).size)
    }

    @Test fun automaticDownloadDestinationHonorsToggleAndPreservesExistingSongs() {
        val downloads = Mix(DOWNLOADS, "downloads", listOf("old"))
        val manual = downloads.copy(id = "manual")
        val incoming = listOf("new", "old")
        assertSame(downloads, downloads.withImportedKeys(incoming, false))
        assertSame(manual, manual.withImportedKeys(incoming, true))
        assertEquals(incoming, downloads.withImportedKeys(incoming, true).keys)
    }

    @Test fun zoomMovesOneLevelAtATime() {
        assertEquals(ZoomPath.GRID, zoomPath(true, false, true))
        assertEquals(ZoomPath.FULL, zoomPath(false, false, true))
        assertEquals(ZoomPath.FULL, zoomPath(false, true, false))
        assertEquals(ZoomPath.GRID, zoomPath(false, false, false))
        assertNull(zoomPath(false, true, true))
        assertNull(zoomPath(true, false, false))
        assertTrue(gridPinch(18f, 0f, 65f, 0f, 26f, true))
    }

    @Test fun midpointHitsVisibleCellAfterScrollButNotGutter() {
        assertTrue(insideCell(155f, 24f, 108, -46, 100, 110))
        assertFalse(insideCell(155f, 24f, 0, -46, 100, 110))
        assertFalse(insideCell(100f, 24f, 0, -46, 100, 110))
        assertFalse(insideCell(104f, 24f, 108, -46, 100, 110))
        assertFalse(insideCell(155f, 64f, 108, -46, 100, 110))
    }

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
