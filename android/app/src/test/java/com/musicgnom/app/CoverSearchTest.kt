package com.musicgnom.app

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class CoverSearchTest {
    private val dz = "https://cdn-images.dzcdn.net/"
    private val it = "https://is1-ssl.mzstatic.com/"
    private val song = coverQuery("Луна - Море", 178.0, arrayOf("Луна", "Море", "Берег"))

    private fun deezer(vararg tracks: JSONObject) = JSONObject().put("data", JSONArray(tracks.toList())).toString()
    private fun track(artist: String, title: String, art: String, album: String = "Альбом", duration: Int = 180) =
        JSONObject().put("artist", JSONObject().put("name", artist)).put("title", title).put("duration", duration)
            .put("album", JSONObject().put("title", album).put("cover_big", art))
    private fun apple(artist: String, title: String, album: String, millis: Int = 178000) =
        JSONObject().put("results", JSONArray().put(JSONObject().put("artistName", artist).put("trackName", title)
            .put("collectionName", album).put("artworkUrl100", it + "album/100x100bb.jpg")
            .put("trackTimeMillis", millis))).toString()

    @Test fun cleansFilenameAndCreditsWithoutLosingCyrillicOrTrackNumbersInNames() {
        val query = coverQuery("01. Лёд_-_Мой_май_(Slowed + Reverb)_[320 kbps]_(lightaudio.ru).mp3", 0.0)
        assertEquals("лед мой май", query.term)
        assertEquals("beyonce 2002", coverQuery("Beyoncé feat. Ella - 2002 (Official Video).m4a", 0.0).term)
        assertEquals("кино звезда", coverQuery("Кино — Звезда (feat. X)", 0.0).term)
    }

    @Test fun tagsRecoverOpaqueNamesAndAnExplicitRenameTakesPriority() {
        val tags = arrayOf("Исполнитель", "Звёзды", "Альбом")
        assertEquals("исполнитель звезды", coverQuery("0012", 0.0, tags).term)
        assertEquals("новое имя", coverQuery("Новое - Имя", 0.0, tags).term)
        assertEquals("песня", coverQuery("Песня.mp3", 0.0, arrayOf("<unknown>", "", "")).term)
        assertEquals("снег лето", coverQuery("Снег - Снег - Лето", 0.0).term)
    }

    @Test fun comparesProvidersAndRanksTheMatchingAlbumFirst() = runBlocking {
        val urls = mutableListOf<String>()
        val result = searchCovers(song, false) { url ->
            urls += url
            if (url.contains("deezer")) deezer(
                track("Луна", "Море", dz + "compilation", "Сборник", 150),
                track("Другой", "Море", dz + "wrong", "Берег"),
                track("Луна", "Море (Karaoke)", dz + "karaoke", "Берег"),
                track("Луна", "Море (Live)", dz + "live", "Берег"),
            ) else apple("Луна", "Море", "Берег")
        }
        assertEquals(listOf(it + "album/600x600bb.jpg", dz + "compilation"), result.options.map { it.urls.first() })
        assertEquals(2, urls.size)
        assertFalse(urls.any { java.net.URLDecoder.decode(it, "UTF-8").lowercase().contains("берег") })
        assertTrue(result.complete)
    }

    @Test fun refusesAmbiguousTitleUnlessDurationOrAlbumAgrees() = runBlocking {
        suspend fun lookup(seconds: Double, manual: Boolean = false) =
            searchCovers(coverQuery("Море", seconds), manual) { url ->
                if (url.contains("deezer")) deezer(track("Луна", "Море", dz + "match"))
                else """{"results":[]}"""
            }.options.size
        assertEquals(0, lookup(0.0))
        assertEquals(0, lookup(250.0))
        assertEquals(1, lookup(182.0))
        assertEquals(1, lookup(0.0, true))
    }

    @Test fun unknownArtistOrWrongSongNeverWinsByWordOverlap() = runBlocking {
        val title = "Звёзды над моим городом"
        val found = searchCovers(coverQuery("Луна - $title", 180.0), false) { url ->
            if (url.contains("deezer")) deezer(track("Солнце", title, dz + "wrong"),
                track("Луна", "Над моим городом", dz + "partial"))
            else """{"results":[]}"""
        }
        assertTrue(found.options.isEmpty())
    }

    @Test fun similarDurationsForDifferentArtistsRequireManualChoice() = runBlocking {
        val query = coverQuery("Море", 178.0)
        val options = searchCovers(query, false) { url ->
            if ("deezer" in url) deezer(track("Луна", "Море", dz + "one"))
            else apple("Солнце", "Море", "Мой альбом")
        }
        assertTrue(options.options.isEmpty())
    }

    @Test fun filtersUntrustedUrlsAndRetriesAnotherCoverWhenFirstIsRejected() = runBlocking {
        val results = searchCovers(song, true) { url ->
            if (url.contains("deezer")) deezer(
                track("Луна", "Море", dz + "blocked"),
                track("Луна", "Море", dz + "blocked"),
                track("Луна", "Море", "http://cdn.dzcdn.net/a"),
                track("Луна", "Море", "https://fake-mzstatic.com/a"),
                track("Луна", "Море", "https://x.mzstatic.com:8080/a"),
            ) else apple("Луна", "Море", "Альбом")
        }
        assertEquals(2, results.options.size)
        val tried = mutableListOf<String>()
        val url = results.options.firstUsable {
            tried += it
            it.takeIf { candidate -> candidate.contains("600x600") }
        }
        assertEquals(listOf(dz + "blocked", it + "album/600x600bb.jpg"), tried)
        assertEquals(it + "album/600x600bb.jpg", url)
    }

    @Test fun providerFailureDoesNotPoisonMissCacheAndUsIsFallback() = runBlocking {
        val found = searchCovers(song, false) { url ->
            when {
                "deezer" in url -> throw java.io.IOException()
                "country=RU" in url -> """{"error":"unavailable"}"""
                else -> apple("Луна", "Море", "Берег")
            }
        }
        assertFalse(found.complete)
        assertEquals("Берег", found.options.single().album)
        val unavailable = searchCovers(song, false) { "{}" }
        assertFalse(unavailable.complete)
        assertTrue(unavailable.options.isEmpty())
    }

    @Test(expected = CancellationException::class)
    fun cancellationStopsLookup() {
        runBlocking { searchCovers(song, false) { throw CancellationException() } }
    }
}
