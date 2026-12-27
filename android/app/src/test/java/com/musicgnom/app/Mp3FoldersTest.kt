package com.musicgnom.app

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class Mp3FoldersTest {
    private val first = "content://storage/tree/Music"
    private val second = "content://storage/tree/Other"

    @Test fun addingASelectionPersistsAndRemovingTheLastFolderNeverBroadensAccess() {
        val scope = Mp3Scope.decode(null)
        assertFalse(scope.foldersOnly)
        val selected = scope.withFolder(first).withFolder(second).withFolder(first)
        assertTrue(selected.foldersOnly)
        assertEquals(listOf(first, second), selected.trees)
        assertEquals(selected, Mp3Scope.decode(selected.encode()))
        val empty = selected.withoutFolder(first).withoutFolder(second)
        assertTrue(Mp3Scope.decode(empty.encode()).foldersOnly)
        assertTrue(empty.trees.isEmpty())
        assertTrue(Mp3Scope.decode("malformed").foldersOnly)
        val all = selected.copy(foldersOnly = false)
        assertEquals(all, Mp3Scope.decode(all.encode()))
    }

    @Test fun usesTheSameIdentityAsPhoneScanOnInternalStorageAndSdCard() {
        val root = "/storage/emulated/0"
        assertEquals("$root/Music/01. Мой трек.mp3", documentPath("primary:Music/01. Мой трек.mp3", root))
        assertEquals("/storage/0000-11AA/B/B.mp3", documentPath("0000-11AA:B/B.mp3", root))
        assertNull(documentPath("primary:../outside.mp3", root))
        assertNull(documentPath("not-a-path", root))
    }

    @Test fun onlyTraversesSelectedFoldersAndSkipsExistingRemovedAndDuplicateTracks() = runBlocking {
        val directories = mapOf(
            "music" to listOf(FolderEntry("album", "Альбом", true), FolderEntry("old", "Old.mp3", false),
                FolderEntry("wav", "Song.wav", false), FolderEntry("notes", "Song.mp3.txt", false)),
            "album" to listOf(FolderEntry("one", "Первый.Mp3", false), FolderEntry("more", "Вложенные", true)),
            "more" to listOf(FolderEntry("back", "Back.mp3", false), FolderEntry("two", "Song.MP3", false),
                FolderEntry("album", "Альбом", true)),
            "elsewhere" to listOf(FolderEntry("outside", "Other.mp3", false)),
        )
        val visited = mutableListOf<String>()
        val scan = walkMp3Trees(mapOf(first to "music", second to "album"), setOf("old", "back"),
            { _, id -> id }) { _, id ->
            visited += id
            directories.getValue(id)
        }
        assertFalse("elsewhere" in visited)
        assertEquals(listOf("one", "two"), scan.files.map { it.path })
        assertTrue(scan.failedTrees.isEmpty())
    }

    @Test fun unavailableTreeDoesNotFallBackToPhoneOrBlockOtherFolders() = runBlocking {
        val scan = walkMp3Trees(mapOf(first to "hidden", second to "good"), emptySet(), { _, id -> id }) { tree, _ ->
            if (tree == first) throw SecurityException()
            listOf(FolderEntry("ok", "track.mp3", false))
        }
        assertEquals(setOf(first), scan.failedTrees)
        assertEquals("ok", scan.files.single().path)
        val empty = walkMp3Trees(emptyMap(), emptySet(), { _, id -> id }) { _, _ -> error("Unexpected query") }
        assertTrue(empty.files.isEmpty())
    }

    @Test(expected = CancellationException::class)
    fun changingScopeCancelsTheScan() {
        runBlocking {
            walkMp3Trees(mapOf(first to "music"), emptySet(), { _, id -> id }) { _, _ -> throw CancellationException() }
        }
    }
}
