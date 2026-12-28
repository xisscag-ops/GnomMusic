package com.musicgnom.app

import java.util.Base64
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class LyricsProvidersTest {
    private val query = CoverQuery("Demo", "Test", "", 180.0)
    private val kg = """{"candidates":[{"song":"Test","singer":"Demo","id":"23","accesskey":"abc","duration":180000}]}"""
    private val net = """{"result":{"songs":[{"name":"Test","artists":[{"name":"Demo"}],"id":12,"duration":180000}]}}"""

    @Test fun noExtraLookupOnGoodLrc() = runBlocking {
        var requests = 0
        val rows = searchSyncedLyrics(query) {
            requests++
            """[{"artistName":"Demo","trackName":"Test","duration":180,"syncedLyrics":"[00:02]Test"}]"""
        }
        assertEquals(1, requests)
        assertEquals("Test", rows.single().text)
    }

    @Test fun kugouAfterFailure() = runBlocking {
        val content = Base64.getEncoder().encodeToString("[00:01]Тест".toByteArray())
        val rows = searchSyncedLyrics(query) { url ->
            when (url.encodedPath) {
                "/search" -> kg
                "/download" -> {
                    assertEquals("23", url.queryParameter("id"))
                    assertEquals("lrc", url.queryParameter("fmt"))
                    """{"content":"$content"}"""
                }
                else -> throw java.io.IOException()
            }
        }
        assertEquals("Тест", rows.single().text)
    }

    @Test fun netEaseRejectsWrongRecordingAndPairsTranslation() = runBlocking {
        val rows = searchSyncedLyrics(query) { url ->
            when (url.encodedPath) {
                "/api/search" -> "[]"
                "/search" -> kg.replace("180000", "270000")
                "/api/search/get" -> net
                "/api/song/lyric" -> {
                    assertEquals("12", url.queryParameter("id"))
                    """{"lrc":{"lyric":"[00:01]Test"},"tlyric":{"lyric":"[00:01]Проверка"}}"""
                }
                else -> throw AssertionError("Unexpected path")
            }
        }
        assertEquals("Проверка", rows.single().translation)
        assertTrue(netEaseLyrics(query) { net.replace("Demo", "Someone") }.isEmpty())
    }

    @Test fun keepsOriginalOnFailedFallback() = runBlocking {
        val rows = searchSyncedLyrics(query) {
            if (it.host == "lrclib.net")
                """[{"artistName":"Demo","trackName":"Test","duration":180,"syncedLyrics":"[00:02]テスト"}]"""
            else "not JSON"
        }
        assertEquals("テスト", rows.single().text)
    }
}
