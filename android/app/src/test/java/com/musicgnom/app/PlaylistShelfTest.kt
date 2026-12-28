package com.musicgnom.app

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class PlaylistShelfTest {
    @Test fun rollTracksDistanceAndIgnoresSmallDrags() {
        assertFalse(rollDismiss(7f, 550f, 800f))
        assertFalse(rollDismiss(50f, 550f, 100f))
        assertTrue(rollDismiss(96f, 550f, 0f))
        assertTrue(rollDismiss(50f, 550f, 800f))
        assertTrue(rollDismiss(65f, 200f, 0f))
    }
    private val frequent = Mix(FREQUENT, "Часто слушаю", listOf("demo"))
    private val mixes = listOf(LIKES, DOWNLOADS, "night", "drive", "jazz").map {
        Mix(it, it, listOf("song-$it"))
    }

    @Test fun realAlbumStartsOutrankTrackEstimatesAndTiesKeepManualOrder() {
        val a = Mix("a", "A", listOf("common", "common", "missing"))
        val b = Mix("b", "B", listOf("common", "other"))
        val c = Mix("c", "C", listOf("other"))
        val songs = listOf(Song("1", "common", "One", "", "", 60.0), Song("2", "other", "Two", "", "", 90.0))
        val library = Library(songs, listOf(a, c, b), "{}", "")
        val prior = library.priorAlbumPlays(mapOf("1" to 10, "2" to 3))
        assertEquals(10L, prior["a"])
        assertEquals(listOf(b, a, c), albumsByPlays(library.mixes, emptyMap(), prior))
        val counts = mapOf("a" to 2, "c" to 3, "b" to 2)
        assertEquals(listOf(c, a, b), albumsByPlays(library.mixes, counts, prior))
        assertEquals(listOf(a, c, b), library.mixes)
    }

    @Test fun allDestinationsMatchPreviewAndSurviveLibraryReload() {
        for (position in 0..mixes.size) {
            val initial = shelfOrder(mixes, frequent, position)
            for (from in initial.indices) for (to in initial.indices) {
                val after = reorderShelf(initial, initial[from].id, to)
                assertEquals(initial[from], after[to])
                for (i in initial.indices) {
                    if (i != from) assertEquals(initial[i], after[i + albumShift(i, from, to)])
                }
                val options = JSONObject().put("frequentSlot", after.indexOf(frequent))
                val library = Library(emptyList(), after.filterNot { it.id == FREQUENT }, options.toString(), LIKES)
                val restored = Library.decode(JSONObject(library.export()))
                assertEquals(LIKES, restored.selected)
                assertEquals(after, shelfOrder(restored.mixes, frequent, JSONObject(restored.options).getInt("frequentSlot")))
            }
        }
    }

    @Test fun handleFollowsFingerAndReversesWithoutDeadDistance() {
        val first = shelfProgress(0f, -23f, 100f)
        assertEquals(.23f, first, .0001f)
        assertEquals(.12f, shelfProgress(first, 11f, 100f), .0001f)
        assertEquals(1f, shelfProgress(.5f, -200f, 100f), 0f)
        assertEquals(0f, shelfProgress(.5f, 200f, 100f), 0f)
    }

    @Test fun topRowSpreadsBeforeLowerTilesRiseEvenAfterScrolling() {
        for (first in listOf(0, 8, 24)) for (i in first until first + 8) {
            val start = shelfMotion(i, first, 1f, 90f, 110f)
            assertEquals(ShelfMotion(0f, 0f, 1f), start)
            val midway = shelfMotion(i, first, .54f, 90f, 110f)
            val end = shelfMotion(i, first, 0f, 90f, 110f)
            val offset = (i - first + 1) / 2 * 90f
            assertEquals(offset, midway.dx, .01f)
            assertEquals(offset, end.dx, .01f)
            if (i % 2 == 0) {
                assertEquals(0f, midway.dy, .001f)
                assertEquals(0f, end.dy, .001f)
            } else {
                assertEquals(0f, midway.opacity, .001f)
                assertTrue(midway.dy >= 0f)
                assertEquals(-110f, end.dy, .001f)
            }
            assertEquals(1f, end.opacity, .001f)
        }
    }

    @Test fun handleSettlesByDistanceAndDirection() {
        assertFalse(shelfDestination(false, .15f, -50f))
        assertTrue(shelfDestination(false, .4f, 0f))
        assertTrue(shelfDestination(true, .85f, 50f))
        assertFalse(shelfDestination(true, .6f, 0f))
        assertTrue(shelfDestination(false, .1f, -550f))
        assertFalse(shelfDestination(true, .9f, 550f))
    }

    @Test fun builtInsStayFirstEvenAfterSortingOrManualReordering() {
        val ordered = pinAlbums(mixes.reversed() + frequent)
        assertEquals(listOf(FREQUENT, DOWNLOADS, LIKES, "jazz", "drive", "night"), ordered.map { it.id })
        assertEquals(ordered, pinAlbums(ordered))
    }

    @Test fun aDownwardPullOnEitherHandleSwitchesFullscreen() {
        assertTrue(shelfPullRequestsFullscreen(open = false, dragDp = 32f, velocityDp = 0f))
        assertTrue(shelfPullRequestsFullscreen(open = false, dragDp = 0f, velocityDp = 420f))
        assertFalse(shelfPullRequestsFullscreen(open = true, dragDp = 80f, velocityDp = 600f))
        assertFalse(shelfPullRequestsFullscreen(open = false, dragDp = -32f, velocityDp = -500f))

        assertTrue(fullscreenHandleReturnsToShelf(dragDp = 32f, velocityDp = 0f))
        assertTrue(fullscreenHandleReturnsToShelf(dragDp = 0f, velocityDp = 420f))
        assertFalse(fullscreenHandleReturnsToShelf(dragDp = -32f, velocityDp = -500f))
    }

    @Test fun draggingAcrossRowsAndColumnsPreviewsEveryDestination() {
        for (rows in 1..2) for (from in mixes.indices) for (to in mixes.indices) {
            val result = reorderShelf(mixes, mixes[from].id, to)
            for (i in mixes.indices) {
                if (i == from) continue
                val end = result.indexOf(mixes[i])
                val offset = albumOffset(i, albumShift(i, from, to), rows, 92f, 109f)
                assertEquals((end / rows) * 92f, (i / rows) * 92f + offset.x, .001f)
                assertEquals((end % rows) * 109f, (i % rows) * 109f + offset.y, .001f)
            }
        }
    }

    @Test fun invalidDropDoesNotChangeLibrary() {
        val initial = shelfOrder(mixes, frequent, 50)
        assertEquals(frequent, initial.last())
        assertSame(initial, reorderShelf(initial, "night", -1))
        assertSame(initial, reorderShelf(initial, LIKES, initial.size))
        assertSame(initial, reorderShelf(initial, "missing", 2))
        assertSame(initial, reorderShelf(initial, LIKES, 0))
    }
}
