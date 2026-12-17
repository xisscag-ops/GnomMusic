package com.musicgnom.app

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class SharingTest {
    private val a = Song("one", "a", "One", "/private/one.mp3", "content://private/1", 42.125)
    private val b = a.copy(id = "two", key = "b", title = "Two")

    @Test fun sharingOnlyIncludesPackedTracksAndNoLocalPaths() {
        val source = JSONArray().put(a.encode().put("bundleEntry", "tracks/one.mp3")).put(b.encode())
        val manifest = LibraryStoragePlugin.sharedManifest(source)
        assertTrue(manifest.getBoolean("tracksOnly"))
        assertEquals(setOf("version", "tracksOnly", "tracks"), manifest.keys().asSequence().toSet())
        val row = manifest.list("tracks").rows().single()
        assertEquals(setOf("id", "title", "duration", "bundleEntry"), row.keys().asSequence().toSet())
        assertEquals("One", row.text("title"))
        assertFalse(manifest.toString().contains("private"))
    }

    @Test fun audioImportIgnoresPlaylistAndSettingsEvenInOldBackup() {
        val full = JSONObject(Library(listOf(a), listOf(Mix("m","Secret",listOf(a.key))),
            """{"theme":"green"}""", "m").export())
        assertEquals("m", Library.decode(full).selected)
        val audio = sharedAudioRows(full)
        assertEquals(setOf("tracks"), audio.keys().asSequence().toSet())
        assertFalse(audio.toString().contains("Secret"))
        val track = audio.list("tracks").rows().single()
        assertEquals(42125L, track.getLong("durationMs"))
        assertEquals(a.path, track.text("path"))
    }

    @Test fun shortcutRespectsPlaylistOrderAndSkipsMissingTracks() {
        val mix = Mix("m", "Mix", listOf("gone", "b", "a"))
        assertEquals(b, mix.firstAvailable(listOf(a, b)))
        assertNull(mix.firstAvailable(emptyList()))
        assertNull(mix.copy(keys = emptyList()).firstAvailable(listOf(a)))
    }
}
