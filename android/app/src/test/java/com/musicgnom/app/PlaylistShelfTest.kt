package com.musicgnom.app

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class PlaylistShelfTest {
    private val frequent = Mix(FREQUENT, "Часто слушаю", listOf("demo"))
    private val mixes = listOf(LIKES, DOWNLOADS, "night", "drive", "jazz").map {
        Mix(it, it, listOf("song-$it"))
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

    @Test fun invalidDropDoesNotChangeLibrary() {
        val initial = shelfOrder(mixes, frequent, 50)
        assertEquals(frequent, initial.last())
        assertSame(initial, reorderShelf(initial, "night", -1))
        assertSame(initial, reorderShelf(initial, LIKES, initial.size))
        assertSame(initial, reorderShelf(initial, "missing", 2))
        assertSame(initial, reorderShelf(initial, LIKES, 0))
    }
}
