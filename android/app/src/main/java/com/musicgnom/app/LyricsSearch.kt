package com.musicgnom.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import kotlinx.coroutines.*
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import java.util.concurrent.TimeUnit
import kotlin.math.abs

internal fun matchLyrics(query: CoverQuery, raw: String): List<LyricLine> {
    val matches = JSONArray(raw).rows().mapNotNull { item ->
        val text = item.text("syncedLyrics")
        if (text.isBlank() || text.length > MAX_LRC_BYTES) return@mapNotNull null
        val candidate = CoverQuery(item.text("artistName"), item.text("trackName"), "", item.optDouble("duration", 0.0))
        val difference = abs(candidate.seconds - query.seconds)
        if (query.seconds > 0 && difference > 5) return@mapNotNull null
        if (candidate.trackName != query.trackName && candidate.term != query.term) return@mapNotNull null
        if (query.artistName.isNotBlank() && query.artistName != candidate.artistName) return@mapNotNull null
        Triple(candidate.artistName, candidate.seconds, text)
    }.sortedBy { abs(it.second - query.seconds) }
    if (query.artistName.isBlank() && matches.map { it.first }.distinct().size > 1) return emptyList()
    var original = emptyList<LyricLine>()
    var latin = emptyList<LyricLine>()
    var russian = emptyList<LyricLine>()
    for (match in matches) {
        val lines = parseLyrics(match.third, (query.seconds * 1000).toLong(), (match.second * 1000).toLong())
        if (lines.isEmpty()) continue
        if (original.isEmpty()) original = lines
        when (lines.script()) {
            LyricScript.LATIN -> if (latin.isEmpty()) latin = lines
            LyricScript.RUSSIAN -> if (russian.isEmpty()) russian = lines
            LyricScript.OTHER -> Unit
        }
        if (latin.isNotEmpty() && russian.isNotEmpty()) break
    }
    return if (latin.isNotEmpty()) latin.withRussian(russian) else russian.ifEmpty { original }
}

internal class LyricsSearch {
    private val http by lazy { OkHttpClient.Builder().callTimeout(5, TimeUnit.SECONDS).build() }
    private val results = android.util.LruCache<String, List<LyricLine>>(12)
    var busy by androidx.compose.runtime.mutableStateOf<String?>(null)
        private set
    fun cached(song: Song) = results.get(song.id + "\n" + song.title)
    suspend fun find(m: PlayerModel, song: Song): List<LyricLine> {
        cached(song)?.let { return it }
        if (busy != null) return emptyList()
        busy = song.id
        return try {
            val rows = withContext(Dispatchers.IO) {
                val tags = m.host.covers.readTrackTags(song.path, song.uri)
                val query = coverQuery(song.title, song.seconds, tags)
                if (query.term.isBlank()) return@withContext emptyList()
                val context = currentCoroutineContext()
                searchSyncedLyrics(query) { url ->
                    context.ensureActive()
                    if (m.song?.id != song.id) throw CancellationException("Трек изменился")
                    val request = Request.Builder().url(url)
                        .header("User-Agent", "GnomMusic/${BuildConfig.VERSION_NAME} (https://github.com/xisscag-ops/GnomMusic)").build()
                    http.newCall(request).execute().use { response ->
                        check(response.isSuccessful)
                        val source = requireNotNull(response.body).source()
                        check(!source.request(2L * 1024 * 1024 + 1))
                        source.readUtf8()
                    }
                }
            }
            if (rows.isNotEmpty()) {
                results.put(song.id + "\n" + song.title, rows)
                m.lyricsRevision++
            }
            rows
        } finally { busy = null }
    }

    fun request(m: PlayerModel, song: Song, manual: Boolean) {
        if (busy != null) return
        m.job {
            val found = try { find(m, song) } catch (e: CancellationException) { throw e }
            catch (_: Exception) {
                if (manual) m.toast("Каталоги текстов недоступны. Попробуйте позже или выберите LRC")
                return@job
            }
            if (m.song?.id != song.id || !manual) return@job
            if (found.isEmpty()) m.toast("Текст с синхронизацией не найден. Можно выбрать файл LRC")
            else {
                m.set("onlineLyrics", true)
                m.set("karaoke", true)
                if (m.sheet == "track") m.sheet = ""
            }
        }
    }
}
