package com.musicgnom.app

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

internal data class Remote(val id: String, val title: String, val format: String, val source: String = "audius")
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
    private var task: Job? = null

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

    private suspend fun findAudius(term: String): List<Remote> {
        val raw = get("https://api.audius.co/v1/tracks/search?limit=40&is_downloadable=true&app_name=GnomMusic&query=" + Uri.encode(term.replace(" - ", " ")))
        return JSONObject(raw).list("data").rows().mapNotNull { item ->
            val format = item.text("orig_filename").substringAfterLast('.').lowercase()
            val artist = item.optJSONObject("user")?.text("name").orEmpty()
            val title = item.text("title")
            if (!item.optBoolean("is_downloadable") || item.optBoolean("is_download_gated") || item.optBoolean("is_unlisted")
                || !item.isNull("download_conditions") || item.optJSONObject("download")?.text("url").isNullOrEmpty()
                || format !in listOf("mp3", "wav", "flac", "m4a", "aac", "ogg")) null
            else Remote(item.text("id"), if (title.startsWith("$artist - ", true)) title else "$artist - $title", format, "audius")
        }
    }

    private suspend fun findArchive(term: String): List<Remote> {
        val words = term.replace(" - ", " ").trim().split(Regex("\\s+")).filter { it.length >= 2 }.take(6)
        if (words.isEmpty()) return emptyList()
        val q = "mediatype:audio AND (" + words.joinToString(" AND ") { w ->
            val esc = w.replace("\"", "")
            "(title:(\"$esc\") OR creator:(\"$esc\"))"
        } + ")"
        val url = "https://archive.org/advancedsearch.php?q=" + Uri.encode(q) + "&fl[]=identifier,title,creator&rows=25&output=json"
        val docs = JSONObject(get(url)).optJSONObject("response")?.list("docs")?.rows().orEmpty()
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
                Remote(id, label, "mp3", "archive")
            }
        }
    }

    private suspend fun find(term: String): Pair<List<Remote>, String> {
        val audius = runCatching { findAudius(term) }.getOrNull()
        if (audius != null) return audius to "Audius"
        return findArchive(term) to "Archive.org"
    }

    fun run(block: suspend () -> Unit) {
        if (busy) return
        busy = true
        info = ""
        task = model.job {
            try { block() } finally { busy = false; model.progress = "" }
        }
    }
    fun search() = run {
        val (found, source) = find(query)
        songs = found
        info = "$source · открыто для скачивания · ${found.size}"
    }
    fun cancel() {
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
        val prefix = if (track.source == "archive") "/archive-" else "/audius-"
        val safeId = track.id.replace(Regex("[^A-Za-z0-9._-]"), "_").take(64)
        model.lib.songs.firstOrNull { it.path.contains("$prefix$safeId.") }?.let { return it }
        val args = json("id" to track.id)
        if (track.source == "archive") args.put("url", resolveArchiveUrl(track.id))
        val row = call(args, model.host.downloads::download).put("title", track.title)
        val fresh = model.importTracks(json("tracks" to JSONArray().put(row)))
        return fresh.firstOrNull() ?: model.lib.songs.first { it.path == row.text("path") }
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
        missing.forEachIndexed { index, row ->
            val title = row.text("title")
            info = "Поиск " + (index + 1) + " из " + missing.size
            val (results, _) = find(title)
            val exact = results.singleOrNull { Engine.normalize(it.title) == Engine.normalize(title) }
            if (exact != null) attach(download(exact), title)
            delay(600)
        }
        info = "Поиск завершён"
    }
    fun importList() = run {
        val (name,titles) = withContext(Dispatchers.IO) { parse(link.trim()) }
        val list = titles.filter { it.isNotBlank() }.distinctBy { Engine.normalize(it) }
        require(list.size in 1..2000) { "Нужно от 1 до 2000 песен" }
        val matches = Engine.match(list)
        val rows = JSONArray()
        val keys = list.mapIndexedNotNull { i, title ->
            val song = model.lib.songs.getOrNull(matches[i])?.takeIf { Engine.normalize(it.title)==Engine.normalize(title) }
            rows.put(json("title" to title,"trackId" to song?.id))
            song?.key
        }
        val mix = Mix(UUID.randomUUID().toString(), name.ifBlank { "Мой импорт" }, keys, online=rows.toString())
        model.editMix(mix)
        model.mixId = mix.id
        model.sheet = "mix"
    }

    private suspend fun parse(text: String): Pair<String,List<String>> {
        val uri = Uri.parse(text)
        val host = uri.host.orEmpty()
        val path = uri.pathSegments
        if (!text.startsWith("http")) {
            val lines = text.lines().map { it.trim() }
            val tagged = lines.filter { it.startsWith("#EXTINF:") }.map { it.substringAfter(',') }
            return "" to tagged.ifEmpty { lines.filterNot { it.startsWith("#") || it.contains("://") }
                .map { it.substringAfterLast('/').substringAfterLast('\\').replace(Regex("(?i)\\.(mp3|wav|flac|ogg|m4a)$"),"") } }
        }
        val id = path.lastOrNull()?.takeIf { it.matches(Regex("[a-zA-Z0-9._-]+")) } ?: error("Проверьте ссылку")
        if (host.startsWith("music.yandex.") && "playlists" in path) {
            val route = if (path.first()=="users" && path.size==4) "users/"+Uri.encode(path[1])+"/playlists/"+id else "playlist/"+id
            val result = JSONObject(get("https://api.music.yandex.net/$route")).getJSONObject("result")
            val playlist = result.optJSONObject("playlist") ?: result
            val tracks = playlist.list("tracks").rows().map { it.optJSONObject("track") ?: it }
            val extra = tracks.filter { it.text("title").isEmpty() }.map { it.text("id") }.chunked(100).flatMap {
                JSONObject(get("https://api.music.yandex.net/tracks?track-ids="+it.joinToString(","))).list("result").rows()
            }.associateBy { it.text("id") }
            return playlist.text("title") to tracks.mapNotNull {
                val track = extra[it.text("id")] ?: it
                val artists = track.list("artists").rows().joinToString(", ") { artist -> artist.text("name") }
                track.text("title").takeIf(String::isNotEmpty)?.let { title -> listOf(artists,title).filter(String::isNotBlank).joinToString(" - ") }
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
