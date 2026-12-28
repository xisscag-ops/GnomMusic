package com.musicgnom.app

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.json.JSONObject
import java.util.Base64
import kotlin.math.abs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

private data class LyricCandidate(val track: CoverQuery, val id: String, val key: String = "")

private fun CoverQuery.closest(candidates: List<LyricCandidate>): LyricCandidate? {
    val matches = candidates.filter { (track, id) ->
        id.isNotBlank() && id.all { it.isDigit() } && track.trackName == trackName &&
            (artistName.isBlank() || track.artistName == artistName) &&
            (seconds <= 0 || track.seconds > 0 && abs(track.seconds - seconds) <= 5)
    }
    if (artistName.isBlank() && matches.map { it.track.artistName }.distinct().size != 1) return null
    return matches.minByOrNull { abs(it.track.seconds - seconds) }
}

private fun url(base: String, vararg params: Pair<String, String>): HttpUrl =
    base.toHttpUrl().newBuilder().apply {
        for ((key, value) in params) addQueryParameter(key, value)
    }.build()

private fun CoverQuery.readTimed(text: String, candidate: LyricCandidate): List<LyricLine> {
    if (text.isBlank() || text.length > MAX_LRC_BYTES) return emptyList()
    return parseLyrics(text, (seconds * 1000).toLong(), (candidate.track.seconds * 1000).toLong())
}

internal fun netEaseLyrics(query: CoverQuery, get: (HttpUrl) -> String): List<LyricLine> {
    val search = get(url("https://music.163.com/api/search/get",
        "s" to query.term, "type" to "1", "offset" to "0", "limit" to "12"))
    val songs = JSONObject(search).optJSONObject("result")?.optJSONArray("songs") ?: return emptyList()
    val found = query.closest(songs.rows().map { item ->
        val artists = item.optJSONArray("artists")?.rows().orEmpty().map { it.text("name") }
        val track = CoverQuery(artists.firstOrNull().orEmpty(), item.text("name"), "",
            item.optLong("duration", 0) / 1000.0)
        LyricCandidate(track, item.text("id"))
    }) ?: return emptyList()
    val response = JSONObject(get(url("https://music.163.com/api/song/lyric",
        "id" to found.id, "lv" to "-1", "tv" to "-1", "kv" to "-1")))
    val lines = query.readTimed(response.optJSONObject("lrc")?.text("lyric").orEmpty(), found)
    val translation = response.optJSONObject("tlyric")?.text("lyric").orEmpty()
    return lines.withRussian(query.readTimed(translation, found))
}

internal fun kugouLyrics(query: CoverQuery, get: (HttpUrl) -> String): List<LyricLine> {
    val search = get(url("https://lyrics.kugou.com/search", "ver" to "1", "man" to "yes",
        "client" to "pc", "keyword" to query.text, "duration" to (query.seconds * 1000).toLong().toString()))
    val songs = JSONObject(search).optJSONArray("candidates") ?: return emptyList()
    val found = query.closest(songs.rows().mapNotNull { item ->
        val key = item.text("accesskey")
        if (key.isBlank()) return@mapNotNull null
        val track = CoverQuery(item.text("singer"), item.text("song"), "",
            item.optLong("duration", 0) / 1000.0)
        LyricCandidate(track, item.text("id"), key)
    }) ?: return emptyList()
    val response = get(url("https://lyrics.kugou.com/download", "ver" to "1", "client" to "pc",
        "id" to found.id, "accesskey" to found.key, "fmt" to "lrc", "charset" to "utf8"))
    val encoded = JSONObject(response).text("content")
    if (encoded.isBlank() || encoded.length > MAX_LRC_BYTES * 2) return emptyList()
    val bytes = Base64.getDecoder().decode(encoded.filterNot { it.isWhitespace() })
    if (bytes.size > MAX_LRC_BYTES) return emptyList()
    return query.readTimed(bytes.toString(Charsets.UTF_8), found)
}

// Query another catalogue only if the previous one failed, had no timings, or
// returned a non-preferred script. Retain the original when no alternative exists.
internal suspend fun searchSyncedLyrics(query: CoverQuery, get: (HttpUrl) -> String): List<LyricLine> {
    var fallback = emptyList<LyricLine>()
    var completed = false
    val providers = listOf<() -> List<LyricLine>>(
        { matchLyrics(query, get(url("https://lrclib.net/api/search", "q" to query.term))) },
        { kugouLyrics(query, get) },
        { netEaseLyrics(query, get) },
    )
    for (provider in providers) {
        currentCoroutineContext().ensureActive()
        val rows = try {
            provider()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            continue
        }
        completed = true
        if (rows.isEmpty()) continue
        if (rows.script() != LyricScript.OTHER) return rows
        if (fallback.isEmpty()) fallback = rows
    }
    check(completed) { "Не удалось связаться с каталогами текстов" }
    return fallback
}
