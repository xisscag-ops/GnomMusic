package com.musicgnom.app

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class LibraryTest {
    @Test fun legacyRoundTripRetainsPlaylistAndOverrides() {
        val old = JSONObject("""{
            "version":1,
            "tracks":[{"id":"a","importKey":"key","title":"Old","nativePath":"/music/a.mp3","duration":8.5}],
            "playlists":[{"id":"p","name":"Дорога","trackKeys":["key","pending"],
              "customArt":"image","onlineTracks":[{"title":"Missing"}]}],
            "renamedTitles":{"key":"Новое имя"},
            "selectedPlaylistId":"p",
            "deletedMp3Keys":["gone"],
            "settings":{"playbackRate":1.1,"eqBands":[1,2,3,4,5]}
        }""")
        val lib = Library.decode(old)
        val restored = Library.decode(JSONObject(lib.export()))
        assertEquals(lib, restored)
        assertEquals("Новое имя", restored.songs.single().title)
        assertEquals(listOf("key","pending"), restored.mixes.single { it.id=="p" }.keys)
        assertEquals(3, restored.mixes.size)
        assertEquals("p", restored.selected)
        assertEquals(1.1, JSONObject(restored.options).getDouble("playbackRate"), 0.0001)
    }

    @Test fun emptyLibraryCreatesDefaultPlaylistsOnce() {
        val lib = Library.decode(JSONObject())
        assertEquals(listOf(LIKES, DOWNLOADS), Library.decode(JSONObject(lib.export())).mixes.map { it.id })
    }
}
