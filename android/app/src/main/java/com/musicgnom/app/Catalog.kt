package com.musicgnom.app

import android.media.AudioAttributes
import android.media.MediaPlayer
import android.net.Uri
import androidx.compose.runtime.*
import kotlinx.coroutines.*
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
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
        val info = call(action=api::account)
        user = info.text("user")
        server = info.text("server")
        if (user.isNotBlank()) refresh()
    }
    suspend fun refresh() {
        val info = call(action=api::autoSave)
        enabled = info.optBoolean("enabled")
        status = when {
            info.optBoolean("syncing") -> "Сохраняем музыку…"
            info.optInt("queued") > 0 -> "В очереди · " + info.optInt("queued") + " " + info.text("problem")
            enabled -> "Автосохранение включено"
            else -> "Автосохранение выключено"
        }
    }
    fun run(action: String) = m.job {
        if (action == "cancel") { call(action=api::cancel); return@job }
        if (busy) return@job
        busy = true
        m.progress = "Подключаемся…"
        try {
            when (action) {
                "connect" -> { call(json("server" to server),api::connect); account() }
                "signup" -> call(action=api::signup)
                "logout" -> { call(action=api::logout); user=""; server=""; status="" }
                "auto" -> { call(json("enabled" to !enabled),api::autoSave); refresh() }
                "backup","restore" -> {
                    val info = call(action=api::inspect)
                    if(action=="restore" && !info.optBoolean("exists")) error("Копии ещё нет")
                    etag = info.text("etag")
                    status = "Треков в облаке · " + info.optInt("count")
                    confirm = action
                }
                "yes" -> {
                    val choice = confirm
                    confirm = ""
                    val current = m.lib
                    if (choice=="restore") {
                        val result = call(json("etag" to etag),api::restore)
                        if (current !== m.lib) error("Медиатека изменилась. Повторите восстановление.")
                        m.restore(result.getString("json"))
                    } else if (choice=="backup") {
                        val raw = withContext(Dispatchers.IO) { current.copy(options=m.options.toString()).export() }
                        val result = call(json("etag" to etag,"json" to raw),api::backup)
                        status = "Сохранено треков · " + result.optInt("count")
                    }
                }
            }
        } finally { busy = false; m.progress = "" }
    }
}

internal data class Remote(
    val id: String,
    val title: String,
    val format: String,
    val source: String = "audius",
    val previewUrl: String = "",
    val downloadable: Boolean = true,
)
internal class Catalog(private val model: PlayerModel) {
    private val http = OkHttpClient.Builder().callTimeout(18, TimeUnit.SECONDS).build()
    private val userAgent = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
    var songs by mutableStateOf(emptyList<Remote>())
    var query by mutableStateOf("")
    var link by mutableStateOf("")
    var busy by mutableStateOf(false)
    var info by mutableStateOf("")
    var target by mutableStateOf("")
    var pendingTitle by mutableStateOf("")
    var previewId by mutableStateOf("")
    var previewLoading by mutableStateOf(false)
    private var task: Job? = null
    private var previewJob: Job? = null
    private var previewPlayer: MediaPlayer? = null

    private suspend fun get(url: String): String = withContext(Dispatchers.IO) {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", userAgent)
            .header("Accept", "application/json, text/html;q=0.9, */*;q=0.8")
            .header("Accept-Language", "ru-RU,ru;q=0.9,en-US;q=0.8,en;q=0.7")
        if (url.contains("api.music.yandex.net")) {
            req.header("Referer", "https://music.yandex.ru/")
        }
        http.newCall(req.build()).execute().use {
            if (!it.isSuccessful) {
                val msg = when (it.code) {
                    401, 403 -> "Сервис ограничил доступ (HTTP ${it.code}). Проверьте публичность ссылки или вставьте список текстом."
                    429 -> "Слишком много запросов. Повторите позже."
                    451 -> "Сервис недоступен в этом регионе."
                    else -> "Сервис недоступен · HTTP ${it.code}"
                }
                error(msg)
            }
            it.body!!.string()
        }
    }

    suspend fun image(title: String): String {
        val term = Engine.normalize(title)
        if (term.length < 3) return ""
        val q = Uri.encode(term)
        val words = term.split(" ").toSet()
        for (deezer in listOf(true,false)) {
            val url = if (deezer) "https://api.deezer.com/search?q=$q&limit=8"
                else "https://itunes.apple.com/search?term=$q&entity=song&limit=8"
            val results = runCatching { JSONObject(get(url)).list(if(deezer) "data" else "results").rows() }.getOrNull() ?: continue
            val match = results.firstOrNull {
                val name = if (deezer) it.optJSONObject("artist")?.text("name").orEmpty()+" "+it.text("title")
                    else it.text("artistName")+" "+it.text("trackName")
                Engine.normalize(name).split(" ").toSet().intersect(words).size >= words.size*.8
            } ?: continue
            val art = if(deezer) match.optJSONObject("album")?.text("cover_big").orEmpty()
                else match.text("artworkUrl100").replace("100x100","600x600")
            if (art.isNotEmpty()) return art
        }
        return ""
    }

    private fun translitRu(text: String): String {
        val map = mapOf(
            'а' to "a", 'б' to "b", 'в' to "v", 'г' to "g", 'д' to "d", 'е' to "e", 'ё' to "e",
            'ж' to "zh", 'з' to "z", 'и' to "i", 'й' to "y", 'к' to "k", 'л' to "l", 'м' to "m",
            'н' to "n", 'о' to "o", 'п' to "p", 'р' to "r", 'с' to "s", 'т' to "t", 'у' to "u",
            'ф' to "f", 'х' to "h", 'ц' to "ts", 'ч' to "ch", 'ш' to "sh", 'щ' to "shch",
            'ъ' to "", 'ы' to "y", 'ь' to "", 'э' to "e", 'ю' to "yu", 'я' to "ya",
        )
        return buildString {
            for (ch in text.lowercase()) append(map[ch] ?: ch)
        }
    }

    private suspend fun findAudius(term: String): List<Remote> {
        val raw = get("https://api.audius.co/v1/tracks/search?limit=40&is_downloadable=true&app_name=GnomMusic&query=" + Uri.encode(term.replace(" - ", " ")))
        return JSONObject(raw).list("data").rows().mapNotNull { item ->
            val format = item.text("orig_filename").substringAfterLast('.').lowercase()
            val artist = item.optJSONObject("user")?.text("name").orEmpty()
            val title = item.text("title")
            val id = item.text("id")
            if (!item.optBoolean("is_downloadable") || item.optBoolean("is_download_gated") || item.optBoolean("is_unlisted")
                || !item.isNull("download_conditions") || item.optJSONObject("download")?.text("url").isNullOrEmpty()
                || format !in listOf("mp3", "wav", "flac", "m4a", "aac", "ogg")) null
            else Remote(id, if (title.startsWith("$artist - ", true)) title else "$artist - $title", format, "audius", "https://api.audius.co/v1/tracks/$id/stream", true)
        }
    }

    private suspend fun queryArchive(term: String, rows: Int = 25): List<Remote> {
        val reserved = setOf("and", "or", "not", "to")
        val clean = term.replace(Regex("[^\\p{L}\\p{N}\\s]+"), " ").trim()
        val words = clean.split(Regex("\\s+")).filter { it.length >= 2 && it.lowercase() !in reserved }.take(6)
        if (words.isEmpty()) return emptyList()
        val clause = words.joinToString(" AND ") { w -> "(title:($w) OR creator:($w) OR subject:($w))" }
        val q = "mediatype:audio AND ($clause)"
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
            else {
                val label = if (creator.isBlank() || title.startsWith("$creator - ", true)) title else "$creator - $title"
                Remote(id, label, "mp3", "archive", "", true)
            }
        }
    }

    private suspend fun findArchive(term: String): List<Remote> {
        val primary = runCatching { queryArchive(term, 25) }.getOrDefault(emptyList())
        val latin = translitRu(term)
        val extra = if (latin != term.lowercase() && primary.size < 12) {
            runCatching { queryArchive(latin, 25) }.getOrDefault(emptyList())
        } else emptyList()
        return (primary + extra).distinctBy { it.id }
    }

    private suspend fun findDeezerPreviews(term: String): List<Remote> {
        val raw = get("https://api.deezer.com/search?q=" + Uri.encode(term.replace(" - ", " ")) + "&limit=20")
        return JSONObject(raw).list("data").rows().mapNotNull { item ->
            val preview = item.text("preview")
            val artist = item.optJSONObject("artist")?.text("name").orEmpty()
            val title = item.text("title")
            val id = "dz_" + item.text("id")
            if (preview.isBlank() || title.isBlank()) null
            else Remote(id, if (artist.isBlank()) title else "$artist - $title", "превью 30с", "deezer", preview, false)
        }
    }

    private suspend fun findCcMixter(term: String): List<Remote> {
        val q = term.replace(" - ", " ").trim()
        val latin = translitRu(q)
        val searchTerm = if (latin.isNotBlank()) latin else q
        if (searchTerm.length < 2) return emptyList()
        val raw = get("https://ccmixter.org/api/query?f=json&limit=20&search=" + Uri.encode(searchTerm))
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
            else Remote(id, if (artist.isBlank()) name else "$artist - $name", ext, "ccmixter", url, true)
        }
    }

    private suspend fun findDownloadable(term: String): Pair<List<Remote>, String> = coroutineScope {
        val audiusDeferred = async { runCatching { findAudius(term) }.getOrNull().orEmpty() }
        val archiveDeferred = async { runCatching { findArchive(term) }.getOrDefault(emptyList()) }
        val ccmDeferred = async { runCatching { findCcMixter(term) }.getOrDefault(emptyList()) }

        val audius = audiusDeferred.await()
        val archive = archiveDeferred.await()
        val ccm = ccmDeferred.await()

        val combined = (audius + ccm + archive).distinctBy { it.id }
        val sources = buildList {
            if (audius.isNotEmpty()) add("Audius")
            if (ccm.isNotEmpty()) add("ccMixter")
            if (archive.isNotEmpty()) add("Archive.org")
        }.ifEmpty { listOf("Открытые каталоги") }.joinToString(" + ")
        combined to sources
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
                model.toast(e.message ?: "Не удалось воспроизвести превью")
            }
        }
    }

    fun run(block: suspend () -> Unit) {
        if (busy) return
        busy = true
        info = ""
        task = model.job {
            try { block() } finally { busy = false; model.progress = "" }
        }
    }
    fun search() {
        val term = query.trim()
        if (term.isEmpty()) return
        if (busy) {
            task?.cancel()
            busy = false
        }
        run {
            stopPreview()
            val (full, source) = findDownloadable(term)
            val previews = if (full.size < 12) runCatching { findDeezerPreviews(term) }.getOrDefault(emptyList()) else emptyList()
            songs = full + previews
            info = if (songs.isEmpty()) {
                "Ничего не найдено по запросу «$term»"
            } else if (previews.isNotEmpty()) {
                "$source · к скачиванию: ${full.size} · превью Deezer: ${previews.size}"
            } else {
                "$source · открыто для скачивания · ${full.size}"
            }
        }
    }
    fun cancel() {
        stopPreview()
        task?.cancel()
        model.job { call(action = model.host.downloads::cancel) }
    }
    private suspend fun resolveArchiveUrl(id: String): String {
        val raw = get("https://archive.org/metadata/" + Uri.encode(id) + "/files")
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
    private suspend fun download(track: Remote): Song {
        stopPreview()
        val prefix = if (track.source == "audius") "/audius-" else "/archive-"
        val safeId = track.id.replace(Regex("[^A-Za-z0-9._-]"), "_").take(64)
        model.lib.songs.firstOrNull { it.path.contains("$prefix$safeId.") }?.let { return it }
        val args = json("id" to track.id)
        if (track.source == "archive") {
            args.put("url", resolveArchiveUrl(track.id))
        } else if (track.source == "ccmixter") {
            args.put("url", track.previewUrl)
        }
        val row = call(args, model.host.downloads::download).put("title", track.title)
        val fresh = model.importTracks(json("tracks" to JSONArray().put(row)))
        return fresh.firstOrNull() ?: model.lib.songs.firstOrNull { it.path == row.text("path") }
            ?: error("Трек не добавился в медиатеку")
    }

    private fun attach(song: Song, requested: String) {
        val list = model.lib.mixes.find { it.id == target } ?: return
        val entries = JSONArray(list.online)
        entries.rows().find { it.text("title") == requested }?.put("trackId", song.id)
        val keys = model.lib.songs.associate { it.id to it.key }
        val ordered = entries.rows().mapNotNull { keys[it.text("trackId")] }
        model.editMix(list.copy(keys = (ordered + list.keys + song.key).distinct(), online = entries.toString()))
    }
    fun save(track: Remote) = run {
        if (!track.downloadable) {
            info = "Для этого трека доступно только превью"
            return@run
        }
        val song = download(track)
        if (target.isNotBlank()) {
            attach(song, pendingTitle)
            model.sheet = "mix"
        }
        info = "В медиатеке · " + song.title
    }
    fun batch(mix: Mix) = run {
        target = mix.id
        val missing = JSONArray(mix.online).rows().filter { it.text("trackId").isBlank() }
        var matched = 0
        missing.forEachIndexed { index, row ->
            val title = row.text("title")
            info = "Поиск ${index + 1} из ${missing.size} · найдено $matched"
            val (results, _) = findDownloadable(title)
            val normTarget = Engine.normalize(title)
            val translitTarget = Engine.normalize(translitRu(title))
            val targetWords = normTarget.split(' ').filter { it.length >= 2 }.toSet()
            val translitWords = translitTarget.split(' ').filter { it.length >= 2 }.toSet()
            val best = results.firstOrNull { cand ->
                val n = Engine.normalize(cand.title)
                if (n == normTarget || n == translitTarget) true
                else {
                    val cw = n.split(' ').filter { it.length >= 2 }.toSet()
                    (targetWords.isNotEmpty() && cw.intersect(targetWords).size >= (targetWords.size * 0.75).toInt().coerceAtLeast(1)) ||
                        (translitWords.isNotEmpty() && cw.intersect(translitWords).size >= (translitWords.size * 0.75).toInt().coerceAtLeast(1))
                }
            }
            if (best != null) {
                runCatching {
                    attach(download(best), title)
                    matched++
                }
            }
            delay(400)
        }
        info = "Поиск завершён · скачано $matched из ${missing.size}"
    }
    private fun localMatch(title: String, candidate: Song?): Boolean {
        if (candidate == null) return false
        val a = Engine.normalize(title)
        val b = Engine.normalize(candidate.title)
        if (a == b) return true
        val ta = Engine.normalize(translitRu(title))
        val tb = Engine.normalize(translitRu(candidate.title))
        if (ta == tb) return true
        val wa = ta.split(' ').filter { it.length >= 2 && it !in listOf("feat", "ft", "prod") }.toSet()
        val wb = tb.split(' ').filter { it.length >= 2 && it !in listOf("feat", "ft", "prod") }.toSet()
        if (wa.isEmpty() || wb.isEmpty()) return false
        val common = wa.intersect(wb).size
        return common >= (minOf(wa.size, wb.size) * 0.75).toInt().coerceAtLeast(2)
    }

    fun rematchLocal(mix: Mix) {
        if (mix.online.isBlank()) return
        val entries = runCatching { JSONArray(mix.online) }.getOrNull() ?: return
        val rows = entries.rows()
        var linked = 0
        for (row in rows) {
            if (row.text("trackId").isNotBlank()) continue
            val title = row.text("title")
            val hit = model.lib.songs.firstOrNull { localMatch(title, it) }
            if (hit != null) {
                row.put("trackId", hit.id)
                linked++
            }
        }
        if (linked > 0) {
            val keysById = model.lib.songs.associate { it.id to it.key }
            val ordered = rows.mapNotNull { keysById[it.text("trackId")] }
            model.editMix(mix.copy(keys = (ordered + mix.keys).distinct(), online = entries.toString()))
            model.toast("Связано треков с телефона · $linked")
        } else {
            model.toast("Новых совпадений на телефоне не найдено")
        }
    }

    fun importList() = run {
        val (name, titles) = withContext(Dispatchers.IO) { parse(link.trim()) }
        val list = titles.filter { it.isNotBlank() }.distinctBy { Engine.normalize(it) }
        require(list.size in 1..2000) { "Нужно от 1 до 2000 песен" }
        val matches = Engine.match(list)
        val rows = JSONArray()
        val keys = list.mapIndexedNotNull { i, title ->
            val fromEngine = model.lib.songs.getOrNull(matches[i])?.takeIf { localMatch(title, it) }
            val song = fromEngine ?: model.lib.songs.firstOrNull { localMatch(title, it) }
            rows.put(json("title" to title, "trackId" to song?.id))
            song?.key
        }
        val mix = Mix(UUID.randomUUID().toString(), name.ifBlank { "Мой импорт" }, keys, online = rows.toString())
        model.editMix(mix)
        model.mixId = mix.id
        model.sheet = "mix"
    }

    private suspend fun parse(text: String): Pair<String, List<String>> {
        val uri = Uri.parse(text)
        val host = uri.host.orEmpty()
        val path = uri.pathSegments.filter { it.isNotBlank() }
        if (!text.startsWith("http")) {
            val lines = text.lines().map { it.trim() }
            val tagged = lines.filter { it.startsWith("#EXTINF:") }.map { it.substringAfter(',') }
            return "" to tagged.ifEmpty {
                lines.filterNot { it.startsWith("#") || it.contains("://") }
                    .map { it.substringAfterLast('/').substringAfterLast('\\').replace(Regex("(?i)\\.(mp3|wav|flac|ogg|m4a)$"), "") }
            }
        }
        val id = path.lastOrNull()?.takeIf { it.matches(Regex("[a-zA-Z0-9._-]+")) } ?: error("Проверьте ссылку")
        if (host.startsWith("music.yandex.") && "playlists" in path) {
            val pIdx = path.indexOf("playlists")
            val route = if (pIdx >= 2 && path[pIdx - 2] == "users") {
                "users/" + Uri.encode(path[pIdx - 1]) + "/playlists/" + id
            } else {
                "playlist/" + id
            }
            val rawYm = get("https://api.music.yandex.net/$route")
            val result = JSONObject(rawYm).optJSONObject("result")
                ?: error("Плейлист Яндекс Музыки недоступен или закрыт настройками приватности")
            val playlist = result.optJSONObject("playlist") ?: result
            val tracks = playlist.list("tracks").rows().map { it.optJSONObject("track") ?: it }
            fun idOf(obj: JSONObject) = obj.text("id").substringBefore(':')
            val missingIds = tracks.filter { it.text("title").isEmpty() }.map(::idOf).filter { it.matches(Regex("\\d{1,20}")) }.distinct()
            val extra = missingIds.chunked(100).flatMap { batch ->
                runCatching {
                    JSONObject(get("https://api.music.yandex.net/tracks?track-ids=" + batch.joinToString(","))).list("result").rows()
                }.getOrDefault(emptyList())
            }.associateBy(::idOf)
            return playlist.text("title") to tracks.mapNotNull { row ->
                val track = if (row.text("title").isNotEmpty()) row else (extra[idOf(row)] ?: row)
                val artists = track.list("artists").rows().joinToString(", ") { artist -> artist.text("name") }
                track.text("title").takeIf(String::isNotEmpty)?.let { title ->
                    listOf(artists, title).filter(String::isNotBlank).joinToString(" - ")
                }
            }
        }
        if (host in listOf("www.deezer.com","deezer.com")) {
            val url = "https://api.deezer.com/playlist/$id"
            val p = JSONObject(get(url))
            val items = p.getJSONObject("tracks").list("data").rows().toMutableList()
            while (items.size < minOf(2000,p.optInt("nb_tracks"))) {
                val next = JSONObject(get(url+"/tracks?limit=100&index="+items.size)).list("data").rows()
                if (next.isEmpty()) break
                items.addAll(next)
            }
            return p.text("title") to items.map { it.getJSONObject("artist").text("name")+" - "+it.text("title") }
        }
        if (host=="open.spotify.com") {
            val html = get("https://open.spotify.com/embed/playlist/$id")
            val raw = html.substringAfter("id=\"__NEXT_DATA__\"").substringAfter('>').substringBefore("</script>")
            val p = listOf("props","pageProps","state","data","entity").fold(JSONObject(raw)) { obj,key -> obj.getJSONObject(key) }
            return p.text("title") to p.list("trackList").rows().map { it.text("subtitle")+" - "+it.text("title") }
        }
        error("Вставьте ссылку на публичный плейлист или список названий")
    }
}
