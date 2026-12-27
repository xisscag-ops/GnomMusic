package com.musicgnom.app

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PickedAudioTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun sameFileReusesOldAndNewImportsWithoutMergingDifferentVersions() {
        val old = folder.newFile("1700123000000_demo.mp3").apply { writeText("first") }
        fun pick(bytes: String) = storePickedAudio(folder.root, "demo.mp3", bytes.byteInputStream(), listOf(old))
        assertEquals(old, pick("first"))
        val updated = pick("other")
        assertNotEquals(old, updated)
        assertEquals(updated, pick("other"))
        assertEquals("first", old.readText())
        assertEquals("other", updated.readText())
        assertEquals(2, folder.root.listFiles()!!.size)
    }

    @Test fun pickTargetsChosenPlaylistAndAcceptsTracksAlreadyInLibrary() {
        val songs = listOf("a","b","c").map { Song(it,"k$it",it,"/$it","",1.0) }
        val liked = Mix(LIKES, "likes", listOf("ka"))
        val destination = Mix("list", "Плейлист", listOf("kb"))
        val lib = Library(songs, listOf(liked, destination), "{}", LIKES)
        val paths = listOf("/c", "/b", "/missing", "/c", "/a")
        val result = lib.addPickedTracks(destination.id, paths)
        assertEquals(listOf("kb", "kc", "ka"), result.mixes.last().keys)
        assertSame(liked, result.mixes.first())
        assertEquals(LIKES, result.selected)
        assertSame(result, result.addPickedTracks(destination.id, paths))
        assertSame(lib, lib.addPickedTracks(FREQUENT, paths))
    }
}
