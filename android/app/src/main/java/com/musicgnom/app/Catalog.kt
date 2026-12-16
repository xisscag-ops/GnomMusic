package com.musicgnom.app

import android.graphics.BitmapFactory
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.net.Uri
import android.util.LruCache
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.*
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

internal class CloudControls(private val m: PlayerModel) {
    private val api = m.host.cloud
    var user by mutableStateOf("")
    var enabled by mutableStateOf(true)
    var status by mutableStateOf("")
    var busy by mutableStateOf(false)
    var confirm by mutableStateOf("")
    private var etag = ""
    var server by mutableStateOf("")

    suspend fun account() {
        val info = call(action = api::account)
        user = info.text("user")
        server = info.text("server")
        if (user.isNotBlank()) refresh()
    }

    suspend fun refresh() {
        val info = call(action = api::autoSave)
        enabled = info.optBoolean("enabled")
        status = when {
            info.optBoolean("syncing") -> "Сохраняем музыку…"
            info.optInt("queued") > 0 -> "В очереди · " + info.optInt("queued") + " " + info.text("problem")
            enabled -> "Автосохранение включено"
            else -> "Автосохранение выключено"
        }
    }

    fun run(action: String) = m.job {
        if (action == "cancel") { call(action = api::cancel); return@job }
        if (busy) return@job
        busy = true
        m.progress = "Подключаемся…"
        try {
            when (action) {
                "connect" -> { call(json("server" to server), api::connect); account() }
                "signup" -> call(action = api::signup)
                "logout" -> { call(action = api::logout); user = ""; server = ""; status = "" }
                "auto" -> { call(json("enabled" to !enabled), api::autoSave); refresh() }
                "backup", "restore" -> {
                    val info = call(action = api::inspect)
                    if (action == "restore" && !info.optBoolean("exists")) error("Копии ещё нет")
                    etag = info.text("etag")
                    status = "Треков в облаке · " + info.optInt("count")
                    confirm = action
                }
                "yes" -> {
                    val choice = confirm
                    confirm = ""
                    val current = m.lib
                    if (choice == "restore") {
                        val result = call(json("etag" to etag), api::restore)
                        if (current !== m.lib) error("Медиатека изменилась. Повторите восстановление.")
                        m.restore(result.getString("json"))
                    } else if (choice == "backup") {
                        val raw = withContext(Dispatchers.IO) { current.copy(options = m.options.toString()).export() }
                        val result = call(json("etag" to etag, "json" to raw), api::backup)
                        status = "Сохранено треков · " + result.optInt("count")
                    }
                }
            }
        } finally {
            busy = false
            m.progress = ""
        }
    }
}

internal data class Remote(
    val id: String,
    val title: String,
    val format: String,
    val source: String,
    val previewUrl: String = "",
    val downloadUrl: String = "",
    val coverUrl: String = "",
    val durationSec: Int = 0,
    val downloadable: Boolean = true,
    val score: Int = 0,
)

internal enum class SearchFilter(val label: String) {
    ALL("Все"),
    DOWNLOADABLE("Скачать"),
    REMIX("Ремиксы"),
    PREVIEW("Превью"),
}

internal fun cleanCoverTitle(title: String) = CoverPlaceholder.stripDomains(title.replace('_', ' ')).replace(coverNoise, " ").trim()
private val coverNoise = Regex("""(?i)\.(?:mp3|flac|m4a|ogg|wav|aac)\b|\b(?:128|192|256|320)\s*kbps\b|\b(?:official\s+(?:music\s+)?(?:video|audio)|lyrics video)\b""")

internal fun coverScore(words: Set<String>, candidate: Set<String>): Double {
    val common = candidate.intersect(words).size
    if (common == 0 || (common == 1 && words.size > 1)) return 0.0
    if (common < words.size * 0.8 && (common < words.size * 0.65 || common < 3 || common < candidate.size * 0.8)) return 0.0
    return 2.0 * common / (words.size + candidate.size)
}

internal class Catalog(private val model: PlayerModel) {
    private val http = OkHttpClient.Builder().callTimeout(15, TimeUnit.SECONDS).build()
    private val userAgent = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
    private val thumbCache = LruCache<String, ImageBitmap>(40)

    var songs by mutableStateOf(emptyList<Remote>())
    var query by mutableStateOf("")
    var filter by mutableStateOf(SearchFilter.ALL)
    var busy by mutableStateOf(false)
    var downloadingId by mutableStateOf("")
    var info by mutableStateOf("")
    var previewId by mutableStateOf("")
    var previewLoading by mutableStateOf(false)
    var history by mutableStateOf(loadHistory())

    private var task: Job? = null
    private var previewJob: Job? = null
    private var previewPlayer: MediaPlayer? = null

    private fun loadHistory(): List<String> = runCatching {
        val raw = model.prefs.getString("online_search_history", "[]") ?: "[]"
        JSONArray(raw).strings().filter { it.isNotBlank() }.take(6)
    }.getOrDefault(emptyList())

    private fun saveHistory(term: String) {
        val clean = term.trim()
        if (clean.length < 2) return
        val next = (listOf(clean) + history.filterNot { it.equals(clean, ignoreCase = true) }).take(6)
        history = next
        model.prefs.edit().putString("online_search_history", JSONArray(next).toString()).apply()
    }

    fun removeHistory(term: String) {
        val next = history.filterNot { it == term }
        history = next
        model.prefs.edit().putString("online_search_history", JSONArray(next).toString()).apply()
    }

    suspend fun loadThumb(url: String): ImageBitmap? {
        if (url.isBlank()) return null
        thumbCache.get(url)?.let { return it }
        return withContext(Dispatchers.IO) {
            runCatching {
                val req = Request.Builder().url(url).header("User-Agent", userAgent).build()
                http.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use null
                    val bytes = resp.body?.bytes() ?: return@use null
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()?.also {
                        thumbCache.put(url, it)
                    }
                }
            }.getOrNull()
        }
    }

    private suspend fun get(url: String): String = withContext(Dispatchers.IO) {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", userAgent)
            .header("Accept", "application/json, text/html;q=0.9, */*;q=0.8")
            .header("Accept-Language", "ru-RU,ru;q=0.9,en-US;q=0.8,en;q=0.7")
            .build()
        http.newCall(req).execute().use {
            if (!it.isSuccessful) error("HTTP ${it.code}")
            it.body!!.string()
        }
    }

    internal data class CoverLookup(val url: String, val networkOk: Boolean)

    suspend fun findImage(title: String): CoverLookup {
        val term = Engine.normalize(cleanCoverTitle(title))
        if (term.length < 2) return CoverLookup("", true)
        val q = Uri.encode(term)
        val words = term.split(" ").toSet()
        var complete = true
        for (region in listOf("deezer", "RU", "US")) {
            val deezer = region == "deezer"
            val url = if (deezer) "https://api.deezer.com/search?q=$q&limit=8"
            else "https://itunes.apple.com/search?term=$q&country=$region&entity=song&limit=8"
            val results = try {
                JSONObject(get(url)).getJSONArray(if (deezer) "data" else "results").rows()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                complete = false
                continue
            }
            val best = results.mapNotNull {
                val name = if (deezer) it.optJSONObject("artist")?.text("name").orEmpty() + " " + it.text("title")
                else it.text("artistName") + " " + it.text("trackName")
                val score = coverScore(words, Engine.normalize(name).split(" ").toSet())
                val art = if (deezer) it.optJSONObject("album")?.text("cover_big").orEmpty()
                else it.text("artworkUrl100").replace("100x100", "600x600")
                if (score > 0 && art.isNotBlank()) score to art else null
            }.maxByOrNull { it.first }
            if (best != null) return CoverLookup(best.second, true)
        }
        return CoverLookup("", complete)
    }

    suspend fun image(title: String): String = findImage(title).url

    /** Generates Russian-to-Latin variants matching how Russian listeners actually spell tracks online. */
    private fun translitVariants(text: String): List<String> {
        val lower = text.lowercase().trim()
        val hasCyrillic = lower.any { it in 'а'..'я' || it == 'ё' }
        if (!hasCyrillic) return listOf(lower)

        fun mapBase(s: String, iyEnd: String, kh: String): String {
            var tmp = s.replace("ый", iyEnd).replace("ий", iyEnd).replace("ой", "oy").replace("ай", "ay").replace("ей", "ey")
            val table = mapOf(
                'а' to "a", 'б' to "b", 'в' to "v", 'г' to "g", 'д' to "d", 'е' to "e", 'ё' to "e",
                'ж' to "zh", 'з' to "z", 'и' to "i", 'й' to "y", 'к' to "k", 'л' to "l", 'м' to "m",
                'н' to "n", 'о' to "o", 'п' to "p", 'р' to "r", 'с' to "s", 'т' to "t", 'у' to "u",
                'ф' to "f", 'х' to kh, 'ц' to "ts", 'ч' to "ch", 'ш' to "sh", 'щ' to "shch",
                'ъ' to "", 'ы' to "y", 'ь' to "", 'э' to "e", 'ю' to "yu", 'я' to "ya",
            )
            return buildString {
                for (ch in tmp) append(table[ch] ?: ch)
            }
        }
        return listOf(
            lower,
            mapBase(lower, "iy", "h"),
            mapBase(lower, "y", "h"),
            mapBase(lower, "yy", "kh"),
        ).map { it.replace(Regex("\\s+"), " ").trim() }.filter { it.isNotBlank() }.distinct()
    }

    private fun phoneticWord(word: String): String {
        val sb = StringBuilder(word.length * 2)
        for (ch in word.lowercase()) {
            when (ch) {
                'а' -> sb.append('a')
                'б' -> sb.append('b')
                'в', 'w' -> sb.append('v')
                'г' -> sb.append('g')
                'д' -> sb.append('d')
                'е', 'ё', 'э' -> sb.append('e')
                'ж' -> sb.append("zh")
                'з' -> sb.append('z')
                'и', 'й', 'ы', 'y' -> sb.append('i')
                'к', 'c', 'q' -> sb.append('k')
                'л' -> sb.append('l')
                'м' -> sb.append('m')
                'н' -> sb.append('n')
                'о' -> sb.append('o')
                'п' -> sb.append('p')
                'р' -> sb.append('r')
                'с' -> sb.append('s')
                'т' -> sb.append('t')
                'у' -> sb.append('u')
                'ф' -> sb.append('f')
                'х' -> sb.append('h')
                'ц' -> sb.append("ts")
                'ч' -> sb.append("ch")
                'ш', 'щ' -> sb.append("sh")
                'ъ', 'ь' -> Unit
                'ю' -> sb.append("yu")
                'я' -> sb.append("ya")
                else -> if (ch.isLetterOrDigit()) sb.append(ch)
            }
        }
        val out = StringBuilder(sb.length)
        var prev = '\u0000'
        for (i in 0 until sb.length) {
            val ch = sb[i]
            if (!ch.isLetter() || ch != prev) {
                out.append(ch)
                prev = ch
            }
        }
        return out.toString()
    }

    private fun editDistLe(a: String, b: String, maxD: Int): Boolean {
        val n = a.length
        val m = b.length
        if (kotlin.math.abs(n - m) > maxD) return false
        if (maxD == 0) return a == b
        if (n == 0 || m == 0) return maxOf(n, m) <= maxD
        var prev2 = IntArray(m + 1)
        var prev1 = IntArray(m + 1) { it }
        var curr = IntArray(m + 1)
        for (i in 1..n) {
            curr[0] = i
            var rowMin = i
            for (j in 1..m) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                var v = minOf(prev1[j] + 1, curr[j - 1] + 1, prev1[j - 1] + cost)
                if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) {
                    v = minOf(v, prev2[j - 2] + 1)
                }
                curr[j] = v
                if (v < rowMin) rowMin = v
            }
            if (rowMin > maxD) return false
            val tmp = prev2; prev2 = prev1; prev1 = curr; curr = tmp
        }
        return prev1[m] <= maxD
    }

    private fun tokenize(text: String): Set<String> =
        Engine.normalize(text).split(' ').filter { it.length >= 2 && it !in setOf("feat", "ft", "prod", "official", "audio", "the") }.toSet()

    private fun relevanceScore(rawQuery: String, variants: List<String>, track: Remote, wantRemix: Boolean): Int {
        val normTitle = Engine.normalize(track.title)
        if (normTitle.isBlank()) return -1
        if (track.durationSec > 1200) return -1

        val titleVariants = translitVariants(normTitle).map { Engine.normalize(it) }.distinct()
        val normVariants = variants.map { Engine.normalize(it) }.filter { it.isNotBlank() }.distinct()
        val titlePhonWords = tokenize(normTitle).map { phoneticWord(it) }.filter { it.isNotEmpty() }
        val titlePhonJoined = titlePhonWords.joinToString(" ")

        var bestMatch = 0
        for (qv in normVariants) {
            val qWords = tokenize(qv)
            if (qWords.isEmpty()) continue
            val qPhonWords = qWords.map { phoneticWord(it) }.filter { it.isNotEmpty() }
            val qPhonJoined = qPhonWords.joinToString(" ")

            if (qPhonJoined.isNotEmpty() && titlePhonJoined.contains(qPhonJoined)) {
                bestMatch = maxOf(bestMatch, if (titlePhonJoined == qPhonJoined) 135 else 102)
            }

            for (tv in titleVariants) {
                var s = 0
                if (tv == qv) s = 140
                else if (tv.contains(qv)) s = 108
                else {
                    val tWords = tokenize(tv)
                    val hits = qWords.count { qw ->
                        val qpw = phoneticWord(qw)
                        val maxD = if (qpw.length >= 7) 2 else if (qpw.length >= 4) 1 else 0
                        tWords.any { tw ->
                            tw == qw || (qw.length >= 4 && tw.startsWith(qw)) || run {
                                val tpw = phoneticWord(tw)
                                tpw == qpw || (qpw.length >= 3 && tpw.contains(qpw)) ||
                                    (maxD > 0 && editDistLe(qpw, tpw, maxD))
                            }
                        }
                    }
                    val ratio = hits.toFloat() / qWords.size
                    if (hits == qWords.size) s = 88
                    else if (ratio >= 0.5f) s = (ratio * 72f).toInt()
                    else if (qWords.size == 1 && titlePhonWords.any { it.contains(qPhonJoined) }) s = 60
                }
                if (s > bestMatch) bestMatch = s
            }
        }

        if (bestMatch < 42) return -1

        var score = bestMatch
        val lowerTitle = track.title.lowercase()
        val isRemix = listOf("remix", "ремикс", "slowed", "sped up", "speed up", "phonk", "фонк", "edit", "mashup", "cover", "кавер", "bass", "nightcore", "bootleg")
            .any { it in lowerTitle }
        if (wantRemix && isRemix) score += 28
        if (track.downloadable) score += 18
        if (track.source == "audius") score += 6
        if (track.coverUrl.isNotBlank()) score += 4
        return score
    }

    private suspend fun findAudius(term: String): List<Remote> {
        val raw = get("https://api.audius.co/v1/tracks/search?limit=35&is_downloadable=true&app_name=GnomMusic&query=" + Uri.encode(term))
        if (!raw.trim().startsWith("{")) return emptyList()
        return JSONObject(raw).list("data").rows().mapNotNull { item ->
            val format = item.text("orig_filename").substringAfterLast('.').lowercase()
            val artist = item.optJSONObject("user")?.text("name").orEmpty()
            val title = item.text("title")
            val id = item.text("id")
            val cover = item.optJSONObject("artwork")?.text("150x150").orEmpty()
            val dur = item.optInt("duration", 0)
            if (!item.optBoolean("is_downloadable") || item.optBoolean("is_download_gated") || item.optBoolean("is_unlisted")
                || !item.isNull("download_conditions") || item.optJSONObject("download")?.text("url").isNullOrEmpty()
                || format !in listOf("mp3", "wav", "flac", "m4a", "aac", "ogg")) null
            else Remote(
                id = id,
                title = if (title.startsWith("$artist - ", true)) title else "$artist - $title",
                format = format,
                source = "audius",
                previewUrl = "https://api.audius.co/v1/tracks/$id/stream",
                coverUrl = cover,
                durationSec = dur,
                downloadable = true,
            )
        }
    }

    private suspend fun findOpenverse(term: String): List<Remote> {
        val raw = get("https://api.openverse.org/v1/audio/?q=" + Uri.encode(term) + "&source=jamendo&page_size=25")
        if (!raw.trim().startsWith("{")) return emptyList()
        return JSONObject(raw).list("results").rows().mapNotNull { item ->
            val id = "ov_" + item.text("id").take(24)
            val title = item.text("title")
            val creator = item.text("creator")
            val url = item.text("url")
            val thumb = item.text("thumbnail")
            val dur = (item.optLong("duration", 0L) / 1000L).toInt()
            if (title.isBlank() || !url.startsWith("https://")) null
            else Remote(
                id = id,
                title = if (creator.isBlank() || title.startsWith("$creator - ", true)) title else "$creator - $title",
                format = "mp3",
                source = "jamendo",
                previewUrl = url,
                downloadUrl = url,
                coverUrl = thumb,
                durationSec = dur,
                downloadable = true,
            )
        }
    }

    private suspend fun queryArchivePhraseAndWords(variants: List<String>, rows: Int = 25): List<Remote> {
        val reserved = setOf("and", "or", "not", "to")
        val cleaned = variants.map { it.replace(Regex("[^\\p{L}\\p{N}\\s]+"), " ").trim() }.filter { it.length >= 2 }.distinct()
        if (cleaned.isEmpty()) return emptyList()

        val phraseClauses = cleaned.map { "\"$it\"" }
        val wordClauses = cleaned.take(2).mapNotNull { v ->
            val ws = v.split(Regex("\\s+")).filter { it.length >= 2 && it.lowercase() !in reserved }.take(5)
            if (ws.isEmpty()) null else "(" + ws.joinToString(" AND ") { w -> "(title:($w) OR creator:($w))" } + ")"
        }
        val queryBody = (phraseClauses + wordClauses).distinct().joinToString(" OR ")
        val q = "mediatype:audio AND NOT collection:(librivoxaudio OR podcasts OR radio) AND ($queryBody)"
        val url = "https://archive.org/advancedsearch.php?q=" + Uri.encode(q) + "&fl[]=identifier,title,creator&sort[]=downloads+desc&rows=$rows&output=json"
        val raw = get(url)
        if (!raw.trim().startsWith("{")) return emptyList()
        val docs = JSONObject(raw).optJSONObject("response")?.list("docs")?.rows().orEmpty()
        return docs.mapNotNull { doc ->
            val id = doc.text("identifier")
            val title = doc.text("title")
            val creator = when (val c = doc.opt("creator")) {
                is JSONArray -> c.optString(0)
                is String -> c
                else -> ""
            }
            if (id.isBlank() || title.isBlank()) null
            else Remote(
                id = id,
                title = if (creator.isBlank() || title.startsWith("$creator - ", true)) title else "$creator - $title",
                format = "mp3",
                source = "archive",
                coverUrl = "https://archive.org/services/img/$id",
                downloadable = true,
            )
        }
    }

    private suspend fun findCcMixter(term: String): List<Remote> {
        if (term.length < 2) return emptyList()
        val raw = get("https://ccmixter.org/api/query?f=json&limit=20&search=" + Uri.encode(term))
        if (!raw.trim().startsWith("[")) return emptyList()
        return JSONArray(raw).rows().mapNotNull { item ->
            val id = "ccm_" + item.text("upload_id")
            val name = item.text("upload_name")
            val artist = item.text("user_real_name").ifBlank { item.text("user_name") }
            val files = item.list("files").rows()
            val mp3 = files.firstOrNull {
                val u = it.text("download_url")
                u.startsWith("https://ccmixter.org/content/") && u.lowercase().endsWith(".mp3")
            } ?: files.firstOrNull {
                val u = it.text("download_url")
                u.startsWith("https://ccmixter.org/content/") && (u.lowercase().endsWith(".flac") || u.lowercase().endsWith(".ogg"))
            }
            val url = mp3?.text("download_url").orEmpty()
            val ext = url.substringAfterLast('.', "mp3").lowercase()
            if (name.isBlank() || url.isBlank()) null
            else Remote(
                id = id,
                title = if (artist.isBlank()) name else "$artist - $name",
                format = ext,
                source = "ccmixter",
                previewUrl = url,
                downloadUrl = url,
                downloadable = true,
            )
        }
    }

    private suspend fun findDeezer(term: String): List<Remote> {
        val raw = get("https://api.deezer.com/search?q=" + Uri.encode(term) + "&limit=25")
        if (!raw.trim().startsWith("{")) return emptyList()
        return JSONObject(raw).list("data").rows().mapNotNull { item ->
            val preview = item.text("preview")
            val artist = item.optJSONObject("artist")?.text("name").orEmpty()
            val title = item.text("title")
            val cover = item.optJSONObject("album")?.text("cover_medium").orEmpty()
            val dur = item.optInt("duration", 0)
            val id = "dz_" + item.text("id")
            if (preview.isBlank() || title.isBlank()) null
            else Remote(
                id = id,
                title = if (artist.isBlank()) title else "$artist - $title",
                format = "30с",
                source = "deezer",
                previewUrl = preview,
                coverUrl = cover,
                durationSec = dur,
                downloadable = false,
            )
        }
    }

    private suspend fun findItunesRu(term: String): List<Remote> {
        val raw = get("https://itunes.apple.com/search?term=" + Uri.encode(term) + "&country=RU&entity=song&limit=15")
        if (!raw.trim().startsWith("{")) return emptyList()
        return JSONObject(raw).list("results").rows().mapNotNull { item ->
            val preview = item.text("previewUrl")
            val artist = item.text("artistName")
            val title = item.text("trackName")
            val cover = item.text("artworkUrl100")
            val dur = (item.optLong("trackTimeMillis", 0L) / 1000L).toInt()
            val id = "it_" + item.text("trackId")
            if (preview.isBlank() || title.isBlank()) null
            else Remote(
                id = id,
                title = if (artist.isBlank()) title else "$artist - $title",
                format = "30с",
                source = "itunes",
                previewUrl = preview,
                coverUrl = cover,
                durationSec = dur,
                downloadable = false,
            )
        }
    }

    fun isAlreadyInLibrary(track: Remote): Boolean {
        val safeId = track.id.replace(Regex("[^A-Za-z0-9._-]"), "_").take(64)
        val norm = Engine.normalize(track.title)
        return model.lib.songs.any { it.path.contains("-$safeId.") || Engine.normalize(it.title) == norm }
    }

    fun stopPreview() {
        previewJob?.cancel()
        previewJob = null
        previewLoading = false
        previewId = ""
        runCatching {
            previewPlayer?.stop()
            previewPlayer?.release()
        }
        previewPlayer = null
    }

    fun togglePreview(track: Remote) {
        if (previewId == track.id) {
            stopPreview()
            return
        }
        stopPreview()
        previewId = track.id
        previewLoading = true
        if (model.playing) model.command(MediaPlaybackService.ACTION_PAUSE_NATIVE)
        previewJob = model.job {
            try {
                val url = when {
                    track.previewUrl.isNotBlank() -> track.previewUrl
                    track.source == "archive" -> resolveArchiveUrl(track.id)
                    else -> "https://api.audius.co/v1/tracks/${track.id}/stream"
                }
                val mp = withContext(Dispatchers.IO) {
                    MediaPlayer().apply {
                        setAudioAttributes(
                            AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_MEDIA)
                                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                                .build()
                        )
                        setDataSource(model.host, Uri.parse(url), mapOf("User-Agent" to userAgent))
                        prepare()
                    }
                }
                if (previewId != track.id) {
                    mp.release()
                    return@job
                }
                mp.setOnCompletionListener {
                    model.scope.launch { stopPreview() }
                }
                previewPlayer = mp
                previewLoading = false
                mp.start()
            } catch (e: Exception) {
                stopPreview()
                model.toast("Не удалось воспроизвести превью")
            }
        }
    }

    fun search(overrideQuery: String? = null, remixBoost: Boolean = false) {
        val rawInput = (overrideQuery ?: query).trim()
        if (rawInput.isEmpty()) return
        if (overrideQuery != null) query = rawInput
        saveHistory(rawInput)

        val effectiveQuery = if (remixBoost && !rawInput.lowercase().contains("remix") && !rawInput.lowercase().contains("ремикс")) {
            "$rawInput remix"
        } else {
            rawInput
        }

        if (busy) {
            task?.cancel()
            busy = false
        }
        busy = true
        info = "Ищу по каталогам…"
        task = model.job {
            try {
                stopPreview()
                val variants = translitVariants(effectiveQuery)
                val latinPrimary = variants.getOrElse(1) { variants.first() }
                val wantRemix = remixBoost || filter == SearchFilter.REMIX ||
                    listOf("remix", "ремикс", "slowed", "phonk", "фонк", "edit", "cover").any { it in effectiveQuery.lowercase() }

                val allFound = coroutineScope {
                    val deezerDef = async { runCatching { findDeezer(effectiveQuery) }.getOrDefault(emptyList()) }
                    val itunesDef = async { runCatching { findItunesRu(effectiveQuery) }.getOrDefault(emptyList()) }
                    val audiusDef = async { runCatching { findAudius(effectiveQuery) }.getOrDefault(emptyList()) }
                    val openverseDef = async { runCatching { findOpenverse(latinPrimary) }.getOrDefault(emptyList()) }
                    val openverseRuDef = async {
                        if (latinPrimary != effectiveQuery.lowercase()) runCatching { findOpenverse(effectiveQuery) }.getOrDefault(emptyList())
                        else emptyList()
                    }
                    val ccmDef = async { runCatching { findCcMixter(latinPrimary) }.getOrDefault(emptyList()) }
                    val archiveDef = async { runCatching { queryArchivePhraseAndWords(variants, 30) }.getOrDefault(emptyList()) }

                    val deezer = deezerDef.await()
                    val itunes = itunesDef.await()
                    val audius = audiusDef.await()
                    val openverse = openverseDef.await() + openverseRuDef.await()
                    val ccm = ccmDef.await()
                    val archive = archiveDef.await()

                    // Query expansion: if Deezer/iTunes corrected a typo or discovered the exact artist/title, also query open catalogs with it!
                    val expanded = mutableListOf<Remote>()
                    val correctedTerms = (deezer.take(2) + itunes.take(1))
                        .map { it.title }
                        .filter { !it.equals(effectiveQuery, ignoreCase = true) }
                        .distinct()
                        .take(2)
                    if (correctedTerms.isNotEmpty() && audius.size + openverse.size + archive.size < 8) {
                        for (expTerm in correctedTerms) {
                            val expVariants = translitVariants(expTerm)
                            val expTitleOnly = expTerm.substringAfter(" - ", expTerm)
                            val allExpVariants = (expVariants + translitVariants(expTitleOnly)).distinct()
                            val expArchive = runCatching { queryArchivePhraseAndWords(allExpVariants, 15) }.getOrDefault(emptyList())
                            val expOv = runCatching { findOpenverse(expVariants.getOrElse(1) { expVariants.first() }) }.getOrDefault(emptyList())
                            expanded.addAll(expArchive)
                            expanded.addAll(expOv)
                        }
                    }

                    (audius + openverse + archive + expanded + ccm + deezer + itunes)
                }

                // Score, filter out irrelevant noise, and deduplicate
                val scored = allFound
                    .distinctBy { it.id }
                    .mapNotNull { item ->
                        val s = relevanceScore(effectiveQuery, variants, item, wantRemix)
                        if (s < 0) null else item.copy(score = s)
                    }
                    .sortedWith(compareByDescending<Remote> { it.score }.thenByDescending { it.downloadable })

                // Deduplicate identical titles per downloadability tier
                val seen = HashSet<String>()
                val deduped = scored.filter { item ->
                    val k = Engine.normalize(item.title) + "|" + item.downloadable
                    seen.add(k)
                }

                songs = deduped
                val dlCount = deduped.count { it.downloadable }
                val prevCount = deduped.count { !it.downloadable }
                info = when {
                    deduped.isEmpty() -> "По запросу «$rawInput» ничего не найдено"
                    dlCount > 0 && prevCount > 0 -> "Найдено: ${deduped.size} · к скачиванию: $dlCount · превью: $prevCount"
                    dlCount > 0 -> "К скачиванию: $dlCount"
                    else -> "Превью: $prevCount (полные версии отсутствуют в открытых каталогах)"
                }
            } finally {
                busy = false
                model.progress = ""
            }
        }
    }

    fun filteredSongs(): List<Remote> = when (filter) {
        SearchFilter.ALL -> songs
        SearchFilter.DOWNLOADABLE -> songs.filter { it.downloadable }
        SearchFilter.REMIX -> songs.filter {
            val l = it.title.lowercase()
            listOf("remix", "ремикс", "slowed", "sped", "speed", "phonk", "фонк", "edit", "mashup", "cover", "кавер", "bass", "nightcore", "bootleg")
                .any { k -> k in l } || it.source == "ccmixter"
        }.ifEmpty { songs }
        SearchFilter.PREVIEW -> songs.filter { !it.downloadable }
    }

    fun cancel() {
        stopPreview()
        task?.cancel()
        downloadingId = ""
        model.job { call(action = model.host.downloads::cancel) }
    }

    private suspend fun resolveArchiveUrl(id: String): String {
        val raw = get("https://archive.org/metadata/" + Uri.encode(id) + "/files")
        if (!raw.trim().startsWith("{")) error("Не удалось получить список файлов")
        val files = JSONObject(raw).list("result").rows()
        val preferred = listOf(".mp3", ".m4a", ".ogg", ".flac", ".wav")
        val match = preferred.firstNotNullOfOrNull { ext ->
            files.firstOrNull {
                val name = it.text("name").lowercase()
                name.endsWith(ext) && !name.contains("_64kb.")
            } ?: files.firstOrNull { it.text("name").lowercase().endsWith(ext) }
        } ?: error("В записи нет доступного аудиофайла")
        val name = match.text("name")
        val encodedPath = name.split('/').joinToString("/") { Uri.encode(it) }
        return "https://archive.org/download/${Uri.encode(id)}/$encodedPath"
    }

    fun save(track: Remote) {
        if (!track.downloadable) {
            model.toast("Для этого трека доступно только 30с превью")
            return
        }
        if (downloadingId.isNotBlank()) return
        downloadingId = track.id
        model.job {
            try {
                stopPreview()
                val safeId = track.id.replace(Regex("[^A-Za-z0-9._-]"), "_").take(64)
                val existing = model.lib.songs.firstOrNull { it.path.contains("-$safeId.") }
                if (existing != null) {
                    model.toast("Уже в медиатеке · ${existing.title}")
                    return@job
                }
                val args = json("id" to track.id)
                when {
                    track.downloadUrl.isNotBlank() -> args.put("url", track.downloadUrl)
                    track.source == "archive" -> args.put("url", resolveArchiveUrl(track.id))
                }
                val row = call(args, model.host.downloads::download).put("title", track.title)
                val fresh = model.importTracks(json("tracks" to JSONArray().put(row)))
                val saved = fresh.firstOrNull() ?: model.lib.songs.firstOrNull { it.path == row.text("path") }
                if (saved != null) {
                    info = "Скачано в «downloads» · ${saved.title}"
                    model.toast("Скачано: ${saved.title}")
                }
            } finally {
                downloadingId = ""
                model.progress = ""
            }
        }
    }
}
