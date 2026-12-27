package com.musicgnom.app

import org.junit.Assert.*
import org.junit.Test

class WidgetLikesTest {
    private val current = Song("id:/ тест", "shared-key", "Song", "", "", 1.0)
    private val mix = Mix(LIKES, "likes", listOf("earlier"), "chosen.jpg")
    private val library = Library(listOf(current), listOf(mix), "{}", "")

    @Test fun widgetAndPlayerUseTheSameImportKeyAndPreserveCustomArt() {
        val added = library.toggleLikeFor(current.id)!!
        assertEquals(mix.copy(keys = listOf("earlier", current.key)), added)
        val saved = Library.decode(org.json.JSONObject(library.copy(mixes = listOf(added)).export()))
        assertEquals(mix, saved.toggleLikeFor(current.id))
    }

    @Test fun deletedTrackCannotChangeAnotherTracksLikes() {
        assertNull(library.toggleLikeFor("gone"))
        assertNull(library.toggleLikeFor(current.key))
        assertEquals(listOf("earlier"), library.likes!!.keys)
    }
}
