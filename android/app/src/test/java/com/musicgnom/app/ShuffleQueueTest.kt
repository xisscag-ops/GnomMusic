package com.musicgnom.app

import org.junit.Assert.*
import org.junit.Test

class ShuffleQueueTest {
    private fun songs(vararg ids: String) = ids.map { Song(it, "key-$it", it, "", "", 60.0) }
    private fun identity(n: Int) = IntArray(n) { it }

    @Test fun shuffleKeepsCurrentAndAvoidsOriginalSuccessorEvenWithIdentityPermutation() {
        for (size in listOf(1, 2, 3, 4, 10)) {
            val base = List(size) { Song("$it", "key-$it", "$it", "", "", 60.0) }
            for (index in base.indices) {
                val previous = base[Math.floorMod(index - 1, size)]
                val queue = freshQueue(base, index, previous, ::identity)
                assertEquals(base[index], queue.first())
                if (size > 3) assertEquals(previous, queue.last())
                if (size > 2) assertNotEquals(base[(index + 1) % size], queue[1])
                assertEquals(base.size, queue.size)
                assertEquals(base.toSet(), queue.toSet())
                assertEquals(base, queue.inQueueOrder(base.map { it.id }))
            }
        }
    }

    @Test(timeout = 2000) fun replacedPreviousTrackCannotOverfillQueue() {
        val old = songs("a", "b", "c", "removed")
        val fresh = songs("new", "c", "a", "b")
        val queue = freshQueue(fresh, 2, old.last(), ::identity)
        assertSame(fresh[2], queue[0])
        assertEquals(fresh.size, queue.size)
        assertEquals(fresh.toSet(), queue.toSet())
    }

    @Test fun staleOrDuplicateServiceIdsCannotReplaceShuffledQueue() {
        val tracks = songs("a", "b", "c")
        for (ids in listOf(listOf("new", "b", "c"), listOf("a", "b", "a"), listOf("a"), emptyList())) {
            assertNull(tracks.inQueueOrder(ids))
        }
        assertEquals(songs("b", "c", "a"), tracks.inQueueOrder(listOf("b", "c", "a")))
    }

    @Test fun widgetAndPlayerUseTheSamePlaylistAfterProcessDeath() {
        val songs = songs("a", "b", "c", "d")
        val mix = Mix("list", "Demo", listOf("key-c", "missing", "key-b", "key-c"))
        val library = Library(songs, listOf(mix), "{}", mix.id)
        assertEquals(listOf(songs[2], songs[1]), library.savedTracks(emptyMap<String, Int>()))
        val frequent = library.copy(selected = FREQUENT)
        assertEquals(listOf(songs[3], songs[0]), frequent.savedTracks(mapOf("d" to 12, "a" to 1)))
        assertEquals(songs, library.copy(selected = "").savedTracks(emptyMap<String, Int>()))
    }

    @Test fun newRoundHonorsTheCoverAlreadyShownAndTheBackButton() {
        val tracks = songs("a", "d", "b", "e", "c")
        repeat(30) {
            val next = nextRound(tracks)
            assertEquals(tracks.last(), next.first())
            assertEquals(tracks.first(), next[1])
            assertEquals(tracks.size, next.size)
            assertEquals(tracks.toSet(), next.toSet())
        }
    }
}
