package com.musicgnom.app

import androidx.compose.animation.core.*
import androidx.compose.ui.geometry.Rect
import org.junit.Assert.*
import org.junit.Test

class TrackGridTest {
    @Test fun resizingKeepsTheTopRow() {
        assertEquals(24, densityStart(26, 4))
        assertEquals(28, densityStart(28, 2))
        assertEquals(24, densityStart(24, 8))
        assertEquals(0, densityStart(0, 4))
        assertEquals(32, densityStart(47, 16))
    }

    @Test fun spreadingOnACoverInFourColumnsCannotSelectATrack() {
        val spread = zoomPath(grid = true, expanded = false, spread = true, columns = 4)
        assertEquals(ZoomPath.DENSITY, spread)
        assertNull(spread!!.trackOnRelease("another-song"))
        val open = zoomPath(grid = true, expanded = false, spread = true, columns = 2)
        assertEquals("another-song", open!!.trackOnRelease("another-song"))
    }

    @Test fun releasedZoomDeceleratesFromTheCurrentFrame() {
        for (start in listOf(0f, .1f, .55f, .95f)) {
            val animation = TargetBasedAnimation(settleZoom(start), Float.VectorConverter, start, 1f)
            val end = animation.durationNanos
            assertEquals(start, animation.getValueFromNanos(0L), .0001f)
            assertEquals(1f, animation.getValueFromNanos(end), .0001f)
            val middle = animation.getValueFromNanos(end / 2)
            assertTrue(middle > (1f + start) / 2f)
            assertTrue(animation.getValueFromNanos(end * 9 / 10) < 1f)
            assertTrue(end <= ZOOM_MS * 1_000_000L)
        }
    }

    @Test fun interruptedOpeningRetracesPositionSizeAndOpacityWithoutSnapping() {
        val cell = Rect(160f, 230f, 300f, 390f)
        val normal = Rect(0f, 60f, 300f, 380f)
        val bounds = TargetBasedAnimation(cardMotion(), Rect.VectorConverter, cell, normal)
        val fade = TargetBasedAnimation(surfaceFade(false), Float.VectorConverter, 1f, 0f)
        fun time(f: Float) = (f * ZOOM_MS * 1_000_000L).toLong()
        for (frame in listOf(.05f, .32f, .6f, .98f)) {
            val reverse = GridScrub(true, frame, false)
            assertEquals(frame, reverse.position(0f), 0f)
            var last = bounds.getValueFromNanos(time(frame))
            var opacity = fade.getValueFromNanos(time(frame))
            for (i in 1..20) {
                val point = time(reverse.position(i / 20f))
                val rect = bounds.getValueFromNanos(point)
                assertTrue(rect.width < last.width)
                assertTrue((rect.center - cell.center).getDistance() <= (last.center - cell.center).getDistance())
                assertTrue(fade.getValueFromNanos(point) >= opacity)
                last = rect
                opacity = fade.getValueFromNanos(point)
            }
            assertEquals(cell, last)
        }
    }

    @Test fun rapidRegrabsPreserveTheCurrentFrameInBothDirections() {
        for (fromGrid in listOf(true, false)) {
            var frame = .55f
            repeat(10) { step ->
                val reverse = step % 2 == 0
                val scrub = GridScrub(fromGrid, frame, if (reverse) !fromGrid else fromGrid)
                assertEquals(frame, scrub.position(0f), 0f)
                val next = scrub.position(.25f)
                assertTrue(if (reverse) next < frame else next > frame)
                frame = next
            }
            assertEquals(1f, GridScrub(fromGrid, 0f, fromGrid).position(1f), 0f)
        }
    }

    @Test fun gridBrightnessMatchesActualCardSizeInBothDirections() {
        val normal = Rect(0f, 60f, 300f, 380f)
        for (x in listOf(0f, 160f)) for (opening in listOf(true, false)) {
            val cell = Rect(x, 24f, x + 140f, 184f)
            val from = if (opening) cell else normal
            val to = if (opening) normal else cell
            val bounds = TargetBasedAnimation(cardMotion(), Rect.VectorConverter, from, to)
            val alpha = TargetBasedAnimation(surfaceFade(!opening), Float.VectorConverter,
                if (opening) 1f else 0f, if (opening) 0f else 1f)
            for (step in 0..20) {
                val part = step / 20f
                val time = (part * ZOOM_MS + .5f).toLong() * 1_000_000L
                val rect = bounds.getValueFromNanos(time)
                val remaining = if (opening) 1f - part else part
                val center = normal.center + (cell.center - normal.center) * remaining
                assertEquals(center.x, rect.center.x, .01f)
                assertEquals(center.y, rect.center.y, .01f)
                val opacity = alpha.getValueFromNanos(time)
                assertEquals(if (opening) 1f - part else part, opacity, .001f)
                assertEquals((normal.width - rect.width) / (normal.width - cell.width), opacity, .001f)
            }
        }
    }

    @Test fun compactCellMovesAndShrinksTogetherThroughoutPinch() {
        val card = Rect(0f, 60f, 300f, 380f)
        val tile = Rect(234f, 10f, 300f, 80f)
        val animation = TargetBasedAnimation(cardMotion(), Rect.VectorConverter, card, tile)
        var previous = card
        for (ms in 1..ZOOM_MS) {
            val frame = animation.getValueFromNanos(ms * 1_000_000L)
            assertTrue(frame.width < previous.width && frame.height < previous.height)
            assertTrue((frame.center - tile.center).getDistance() <
                (previous.center - tile.center).getDistance())
            previous = frame
        }
        assertEquals(tile, previous)
    }

    @Test fun spreadMovesAndScalesEvenOnTheFirstFrame() {
        val cell = Rect(160f, 230f, 300f, 390f)
        val normal = Rect(0f, 60f, 300f, 380f)
        val animation = TargetBasedAnimation(cardMotion(), Rect.VectorConverter, cell, normal)
        var previous = cell
        for (ms in 1..ZOOM_MS) {
            val frame = animation.getValueFromNanos(ms * 1_000_000L)
            assertTrue(frame.width > previous.width && frame.height > previous.height)
            assertTrue((frame.center - normal.center).getDistance() <
                (previous.center - normal.center).getDistance())
            previous = frame
        }
        assertEquals(normal, previous)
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
        assertEquals(ZoomPath.DENSITY, zoomPath(true, false, false))
        for (columns in listOf(2, 4, 8)) {
            assertEquals(columns * 2, resizedColumns(columns, false))
            assertEquals(columns, resizedColumns(columns * 2, true))
            assertEquals(ZoomPath.DENSITY, zoomPath(true, false, false, columns))
            assertEquals(ZoomPath.DENSITY, zoomPath(true, false, true, columns * 2))
        }
        assertNull(zoomPath(true, false, false, 16))
        assertEquals(16, resizedColumns(16, false))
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
        val rows = songs.reversed()
        assertEquals(0, gridStartRow(rows, "8"))
        assertEquals(4, gridStartRow(rows, "3"))
        assertEquals(4, gridStartRow(rows, "4"))
        assertEquals(8, gridStartRow(rows, "0"))
        assertEquals(0, gridStartRow(rows, "missing"))
        assertEquals(0, gridStartRow(emptyList(), null))
    }

    @Test fun downloadsKeepTheirDatesWhilePlayingInQueueOrder() {
        val songs = listOf(1L, 3L, 2L).map { Song("$it", "k$it", "track", "", "", 10.0, it) }
        val download = Mix(DOWNLOADS, "downloads", listOf("k1", "k2", "k3", "missing"))
        val manual = download.copy(id = "manual")
        val lib = Library(songs, listOf(download, manual), "{}", DOWNLOADS).newestDownloads()
        assertEquals(listOf("k3", "k2", "k1", "missing"), lib.mixes.first().keys)
        assertEquals(manual, lib.mixes.last())
        assertSame(lib, lib.newestDownloads())
        val base = lib.tracksFor(lib.mixes.first())
        assertEquals(listOf("3", "2", "1"), base.map { it.id })
        assertEquals(songs, base.inQueueOrder(songs.map { it.id }))
        assertEquals(listOf("1", "2", "3"), lib.tracksFor(manual).map { it.id })
        assertEquals(lib, Library.decode(org.json.JSONObject(lib.export())).let { it.copy(mixes = it.mixes.filter { m -> m.id != LIKES }) })
    }
}
