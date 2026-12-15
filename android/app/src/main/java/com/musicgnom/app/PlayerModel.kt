package com.musicgnom.app

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.widget.Toast
import androidx.compose.runtime.*
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.Executors
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.roundToInt
import com.musicgnom.app.MediaPlaybackService as Service

internal suspend fun call(args: JSONObject = JSONObject(), action: (NativeCall) -> Unit): JSONObject =
    suspendCancellableCoroutine { continuation ->
        action(NativeCall(args) { result, error ->
            if (continuation.isActive) {
                if (error == null) continuation.resume(result)
                else continuation.resumeWithException(IllegalStateException(error))
            }
        })
    }

private val writes = Executors.newSingleThreadExecutor()
@Stable
internal class PlayerModel(val host: MainActivity) {
    val scope = host.lifecycleScope
    val audio = host.getSystemService(AudioManager::class.java)
    val db = LibraryDb.get(host)
    private val lock = Mutex()
    var lib by mutableStateOf(Library(emptyList(),emptyList(),"{}",""))
    var options by mutableStateOf(JSONObject())
    var feed by mutableStateOf(listOf<Song>())
    var index by mutableIntStateOf(0)
    val song get() = feed.getOrNull(index)
    var playing by mutableStateOf(false)
    var position by mutableLongStateOf(0)
    var duration by mutableLongStateOf(0)
    var ready by mutableStateOf(false)
    var sheet by mutableStateOf("")
    var mixId by mutableStateOf("")
    var adding by mutableStateOf(false)
    var progress by mutableStateOf("")
    var volume by mutableIntStateOf(audio.getStreamVolume(AudioManager.STREAM_MUSIC))
    val maxVolume = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
    var update by mutableStateOf(JSONObject())
    var updateText by mutableStateOf("")
    var updateBusy by mutableStateOf(false)
    var updateVisible by mutableStateOf(false)
    val prefs = host.getSharedPreferences(LibraryStoragePlugin.PREFS_NAME,Context.MODE_PRIVATE)
    val bands get() = EqualizerBands.read(options.optJSONArray("eqBands"))
    var liveSpeed by mutableFloatStateOf(1f)
    val speed get() = liveSpeed
    private var lastSpeedPushMs = 0L
    val currentMix get() = lib.mixes.find { it.id == mixId }
    val selected get() = lib.mixes.find { it.id == lib.selected }
    val cloud = CloudControls(this)
    val supabase = SupabaseSync(this)
    val catalog = Catalog(this)
    private var queue: List<Service.QueueItem> = emptyList()
    private var queueSent = false
    private var lastToast: Toast? = null

    fun toast(text: String) {
        lastToast?.cancel()
        lastToast = Toast.makeText(host,text,Toast.LENGTH_SHORT).also { it.show() }
    }
    fun job(block: suspend () -> Unit) = scope.launch {
        try { block() } catch (e: CancellationException) { throw e }
        catch (e: Exception) { toast(e.message ?: "Не удалось выполнить операцию") }
    }

    fun load() = job {
        val saved = withContext(Dispatchers.IO) { db.load().also { Engine.index(it.songs) } }
        lib = saved
        options = JSONObject(saved.options)
        liveSpeed = options.optDouble("playbackRate", 1.0).toFloat().coerceIn(0.5f, 1.5f)
        val active = Service.activeTrackId.ifBlank { prefs.getString("widget_track_id","").orEmpty() }
        val order = if (Service.isUsingNativePlayer) JSONArray(Service.activeQueueIdsJson).strings() else emptyList()
        rebuild(active,order)
        receive("state")
        Service.volumeKeyControlsEnabled = options.optBoolean("volumeKeyControls",true)
        ready = true
        syncWidgetTheme()
        if (options.optBoolean("autoImportMp3")) watch(true)
        checkUpdate(false)
        cloud.account()
        supabase.onStartup()
    }

    fun rebuild(keep: String? = song?.id, order: List<String> = emptyList()) {
        val all = lib.songs
        val rows = selected?.let { mix ->
            val byKey = all.associateBy { it.key }
            mix.keys.mapNotNull { byKey[it] }
        }?.ifEmpty { all } ?: all
        val start = rows.indexOfFirst { it.id == keep }.coerceAtLeast(0)
        feed = when {
            order.size == rows.size && order.isNotEmpty() -> {
                val map = rows.associateBy { it.id }
                order.mapNotNull { map[it] }.takeIf { it.size == rows.size } ?: rows
            }
            options.optBoolean("shuffle") -> Engine.shuffle(rows.size,start).map { rows[it] }
            else -> rows
        }
        queue = feed.map { it.item() }
        queueSent = false
        index = feed.indexOfFirst { it.id == keep }.coerceAtLeast(0)
        duration = ((song?.seconds ?: 0.0)*1000).toLong()
        if (Service.isUsingNativePlayer && song?.id == Service.activeTrackId) command(Service.ACTION_SYNC_QUEUE)
    }

    fun save(added: List<String> = emptyList(), triggerCloudSync: Boolean = true) {
        if (!ready) return
        val value = lib.copy(options=options.toString())
        val context = host.applicationContext
        val theme = options.optString("theme","green")
        writes.execute {
            try {
                if (db.load().songs !== value.songs) Engine.index(value.songs)
                db.save(value)
                if (prefs.getString(LibraryStoragePlugin.KEY_ACTIVE_THEME,null) != theme) {
                    prefs.edit().putString(LibraryStoragePlugin.KEY_ACTIVE_THEME,theme).apply()
                    MusicWidgetProvider.updateAllWidgets(context)
                }
                if (added.isNotEmpty()) AutoCloudJob.enqueue(context, JSONArray(added))
            } catch (e: Exception) { scope.launch { toast("Не удалось сохранить медиатеку") } }
        }
        if (triggerCloudSync) supabase.scheduleAutoPush()
    }

    fun setLiveSpeed(rate: Float, persist: Boolean = false) {
        val clamped = ((rate.coerceIn(0.5f, 1.5f) * 1000f).roundToInt() / 1000f)
        liveSpeed = clamped
        val now = android.os.SystemClock.elapsedRealtime()
        if (persist) {
            lastSpeedPushMs = now
            set("playbackRate", clamped)
        } else if (now - lastSpeedPushMs >= 45L) {
            lastSpeedPushMs = now
            if (Service.isUsingNativePlayer) command(Service.ACTION_SET_SPEED)
        }
    }

    private fun syncWidgetTheme() {
        val theme = options.text("theme").ifBlank { "green" }
        val appearance = options.text("appearance").ifBlank { "glass" }
        prefs.edit()
            .putString(LibraryStoragePlugin.KEY_ACTIVE_THEME, theme)
            .putString(MusicWidgetProvider.KEY_ACTIVE_APPEARANCE, appearance)
            .apply()
        MusicWidgetProvider.updateAllWidgets(host.applicationContext)
    }

    fun set(key: String, value: Any) {
        options = JSONObject(options.toString()).put(key,value)
        if (key == "playbackRate") liveSpeed = (value as? Number)?.toFloat()?.coerceIn(0.5f, 1.5f) ?: liveSpeed
        if (key == "volumeKeyControls") Service.volumeKeyControlsEnabled = value == true
        when(key) {
            "theme", "appearance" -> syncWidgetTheme()
            "shuffle" -> rebuild()
            "repeat", "volumeKeyControls" -> if (Service.isUsingNativePlayer) command(Service.ACTION_SYNC_QUEUE)
            "autoImportMp3" -> watch(value == true)
            "eqBands" -> if (Service.isUsingNativePlayer) command(Service.ACTION_SET_EQ)
            "playbackRate" -> if (Service.isUsingNativePlayer) command(Service.ACTION_SET_SPEED)
        }
        save()
    }

    fun toggleShuffle() {
        val next = !options.optBoolean("shuffle")
        options = JSONObject(options.toString()).put("shuffle", next)
        val cur = song
        val n = feed.size
        if (cur != null && n > 2) {
            val prev = feed[Math.floorMod(index - 1, n)]
            val all = lib.songs
            val base = selected?.let { mix ->
                val byKey = all.associateBy { it.key }
                mix.keys.mapNotNull { byKey[it] }
            }?.ifEmpty { all } ?: all

            if (base.size == n) {
                val afterCur = if (next) {
                    val rest = base.filter { it.id != cur.id && it.id != prev.id }
                    if (rest.size > 1) Engine.shuffle(rest.size, 0).map { rest[it] } else rest
                } else {
                    val curPos = base.indexOfFirst { it.id == cur.id }.coerceAtLeast(0)
                    (1 until base.size)
                        .map { base[(curPos + it) % base.size] }
                        .filter { it.id != cur.id && it.id != prev.id }
                }
                val result = arrayOfNulls<Song>(n)
                result[Math.floorMod(index - 1, n)] = prev
                result[index] = cur
                var slot = Math.floorMod(index + 1, n)
                for (item in afterCur) {
                    while (result[slot] != null) slot = Math.floorMod(slot + 1, n)
                    result[slot] = item
                    slot = Math.floorMod(slot + 1, n)
                }
                val rotated = result.filterNotNull()
                if (rotated.size == n) {
                    feed = rotated
                    queue = feed.map { it.item() }
                    queueSent = false
                    if (Service.isUsingNativePlayer && cur.id == Service.activeTrackId) {
                        command(Service.ACTION_SYNC_QUEUE)
                    }
                    save()
                    return
                }
            }
        }
        rebuild()
        save()
    }

    fun command(action: String, at: Long = 0) {
        val track = song ?: return
        host.ensurePlaybackListener()
        val intent = Intent(host,Service::class.java).setAction(action)
            .putExtra("positionMs", at).putExtra("playbackRate",speed).putExtra("bands",bands)
            .putExtra("eqBands", bands).putExtra("activeIndex",index)
            .putExtra("repeat",options.optBoolean("repeat")).putExtra("shuffle",options.optBoolean("shuffle"))
            .putExtra("volumeKeyControls",options.optBoolean("volumeKeyControls",true))
            .putExtra("trackId",track.id).putExtra("selectedId",track.id).putExtra("path",track.path)
            .putExtra("contentUri",track.uri).putExtra("title",track.title).putExtra("durationMs",(track.seconds*1000).toLong())
        if ((!queueSent || !Service.isUsingNativePlayer) && (action == Service.ACTION_SYNC_QUEUE || action == Service.ACTION_PLAY_NATIVE)) {
            Service.uiQueue = queue
            intent.putExtra("nativeQueue",true)
            queueSent = true
        }
        if (action == Service.ACTION_PLAY_NATIVE) host.startForegroundService(intent) else host.startService(intent)
    }

    fun play(at: Int, auto: Boolean = true) {
        if (feed.isEmpty()) return
        index = Math.floorMod(at,feed.size)
        position = 0
        duration = (song!!.seconds*1000).toLong()
        adding = false
        if (auto || playing) command(Service.ACTION_PLAY_NATIVE)
        else prefs.edit().putString("widget_track_id",song!!.id).apply()
    }
    fun toggle() {
        if (song == null) { sheet = "add"; return }
        if (Service.activeTrackId == song?.id && Service.isUsingNativePlayer)
            command(Service.ACTION_PLAY_PAUSE) else command(Service.ACTION_PLAY_NATIVE,position)
    }

    fun receive(event: String) {
        if (android.os.Looper.myLooper() != android.os.Looper.getMainLooper()) {
            host.runOnUiThread { receive(event) }
            return
        }
        if (event == "nativeError") toast("Не удалось воспроизвести трек")
        if (event == "togglePlayPause") { toggle(); return }
        if (event == "next" || event == "prev") { play(index + if(event=="next") 1 else -1); return }
        if (event != "progress") {
            volume = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
            playing = Service.isPlayingNow
        } else if (playing != Service.isPlayingNow) {
            playing = Service.isPlayingNow
        }
        if (Service.isUsingNativePlayer && Service.activeTrackId.isNotEmpty()
            && Service.activeTrackId != song?.id && (playing || event == "track")) {
            if (options.optBoolean("shuffle")) rebuild(Service.activeTrackId,JSONArray(Service.activeQueueIdsJson).strings())
            val target = feed.indexOfFirst { it.id == Service.activeTrackId }
            if (target >= 0) index = target
        }
        if (Service.activeTrackId == song?.id) {
            position = Service.activePositionMs
            if (Service.activeDurationMs > 0) duration = Service.activeDurationMs
        }
    }

    fun watch(enabled: Boolean) = job {
        if (enabled) {
            scan()
            call(action=host.scanner::startWatching)
        } else call(action=host.scanner::stopWatching)
    }
    suspend fun scan() {
        val result = call(action=host.scanner::requestPermissionsAndScan)
        if (!result.optBoolean("granted")) toast("Разрешите доступ к аудио")
        else importTracks(result,true)
    }

    suspend fun importTracks(data: JSONObject, scanning: Boolean = false): List<Song> = lock.withLock {
        val rows = data.list("tracks").rows()
        if (rows.isEmpty()) return@withLock emptyList()
        val before = lib
        val added = withContext(Dispatchers.Default) {
            val existing = before.songs.flatMap { listOf(it.key,it.path) } + if (scanning) before.removed else emptyList()
            Engine.unique(existing, rows.map { it.text("path") }).map { offset ->
                val row = rows[offset]
                val path = row.getString("path")
                val artist = row.text("artist").takeUnless { it=="<unknown>" }.orEmpty()
                val name = row.text("title").ifBlank { row.text("displayName").substringBeforeLast('.').ifBlank { path.substringAfterLast('/') } }
                Song(UUID.randomUUID().toString(),path,if (artist.isBlank()) name else "$artist - $name",path,
                    row.text("contentUri"),row.optLong("durationMs")/1000.0)
            }
        }
        if (added.isNotEmpty()) {
            val cloudRows = supabase.savedCloudTracks()
            val keyRemap = HashMap<String, String>()
            val relinked = if (cloudRows.isEmpty()) added else {
                val byKey = cloudRows.associateBy { it.text("importKey") }
                val byFile = cloudRows.filter { it.text("fileName").isNotBlank() }.associateBy { it.text("fileName").lowercase() }
                val byNorm = cloudRows.filter { it.text("title").isNotBlank() }.associateBy { Engine.normalize(it.text("title")) }
                added.map { song ->
                    val fname = song.path.substringAfterLast('/').substringAfterLast('\\').lowercase()
                    val hit = byKey[song.key] ?: byFile[fname] ?: byNorm[Engine.normalize(song.title)]
                    if (hit != null) {
                        val cloudKey = hit.text("importKey")
                        if (cloudKey.isNotBlank() && cloudKey != song.key) keyRemap[cloudKey] = song.key
                        val savedTitle = hit.text("title")
                        if (savedTitle.isNotBlank()) song.copy(title = savedTitle) else song
                    } else song
                }
            }
            val keys = relinked.map { it.key }
            val updatedMixes = lib.mixes.map { mix ->
                val remapped = if (keyRemap.isEmpty()) mix.keys else mix.keys.map { keyRemap[it] ?: it }.distinct()
                if (mix.id == DOWNLOADS) mix.copy(keys = (keys + remapped).distinct()) else mix.copy(keys = remapped)
            }
            lib = lib.copy(songs = relinked + lib.songs, removed = lib.removed - keys.toSet(), mixes = updatedMixes)
            rebuild()
            save(relinked.map { it.id })
            if (!scanning) toast("Добавлено треков · " + relinked.size)
        }
        added
    }

    fun applyCloudMetadata(payload: JSONObject, cloudTracks: JSONArray): Int {
        val cloudRows = cloudTracks.rows()
        val byKey = cloudRows.associateBy { it.text("importKey") }
        val byFile = cloudRows.filter { it.text("fileName").isNotBlank() }.associateBy { it.text("fileName").lowercase() }
        val byNorm = cloudRows.filter { it.text("title").isNotBlank() }.associateBy { Engine.normalize(it.text("title")) }

        val keyRemap = HashMap<String, String>()
        var linked = 0
        val updatedSongs = lib.songs.map { song ->
            val fname = song.path.substringAfterLast('/').substringAfterLast('\\').lowercase()
            val hit = byKey[song.key] ?: byFile[fname] ?: byNorm[Engine.normalize(song.title)]
            if (hit != null) {
                linked++
                val cloudKey = hit.text("importKey")
                if (cloudKey.isNotBlank() && cloudKey != song.key) keyRemap[cloudKey] = song.key
                val savedTitle = hit.text("title")
                if (savedTitle.isNotBlank()) song.copy(title = savedTitle) else song
            } else song
        }

        val mixes = payload.list("playlists").rows().map { row ->
            val rawKeys = row.list("trackKeys").strings()
            val mappedKeys = rawKeys.map { keyRemap[it] ?: it }.distinct()
            Mix(row.getString("id"), row.text("name"), mappedKeys, row.text("customArt"))
        }.toMutableList()
        if (mixes.none { it.id == LIKES }) mixes.add(0, Mix(LIKES, "likes", emptyList()))
        if (mixes.none { it.id == DOWNLOADS }) mixes.add(1, Mix(DOWNLOADS, "downloads", emptyList()))

        val nextOptions = payload.optJSONObject("settings") ?: options
        options = JSONObject(nextOptions.toString())
        liveSpeed = options.optDouble("playbackRate", 1.0).toFloat().coerceIn(0.5f, 1.5f)
        Service.volumeKeyControlsEnabled = options.optBoolean("volumeKeyControls", true)

        val selectedId = payload.text("selectedPlaylistId").takeIf { id -> mixes.any { it.id == id } }.orEmpty()
        lib = lib.copy(songs = updatedSongs, mixes = mixes, selected = selectedId)
        rebuild()
        if (Service.isUsingNativePlayer) {
            command(Service.ACTION_SET_EQ)
            command(Service.ACTION_SET_SPEED)
        }
        save(triggerCloudSync = false)
        syncWidgetTheme()
        return linked
    }

    fun editMix(mix: Mix, remove: Boolean = false) {
        val items = if (remove) lib.mixes.filterNot { it.id==mix.id }
            else if (lib.mixes.any { it.id==mix.id }) lib.mixes.map { if(it.id==mix.id) mix else it }
            else lib.mixes + mix
        lib = lib.copy(mixes=items,selected=if(remove && lib.selected==mix.id) "" else lib.selected)
        val old = song?.id
        if (mix.id == lib.selected || remove) {
            rebuild()
            if (old != song?.id && playing) play(index)
        }
        save()
    }
    fun include(mix: Mix, track: Song, onlyAdd: Boolean = false) {
        if (track.key in mix.keys && onlyAdd) return
        editMix(mix.copy(keys=if (track.key in mix.keys) mix.keys-track.key else mix.keys+track.key))
        adding = false
    }
    fun moveMix(id: String, delta: Int) {
        val list = lib.mixes.toMutableList()
        val from = list.indexOfFirst { it.id == id }
        val to = from + delta
        if (from < 0 || to !in list.indices) return
        val item = list.removeAt(from)
        list.add(to, item)
        lib = lib.copy(mixes = list)
        save()
    }
    fun removeKeysFromMix(mix: Mix, keys: Set<String>) {
        if (keys.isEmpty()) return
        editMix(mix.copy(keys = mix.keys.filterNot { it in keys }))
    }
    fun select(mix: String, track: Song? = null) {
        lib = lib.copy(selected=mix)
        rebuild(track?.id)
        sheet = ""
        save()
        play(index)
    }
    fun remove(track: Song) {
        if (playing) command(Service.ACTION_PAUSE_NATIVE)
        val resume = playing
        lib = lib.copy(songs=lib.songs-track, removed=lib.removed+track.key,
            mixes=lib.mixes.map { it.copy(keys=it.keys-track.key) })
        rebuild()
        if (feed.isNotEmpty()) play(index,resume)
        save()
    }
    fun rename(track: Song, title: String) {
        if (title.isBlank()) return
        val filesDir = host.filesDir
        writes.execute { CoverArtPlugin.trackFile(filesDir, track.id, track.title) }
        lib = lib.copy(songs=lib.songs.map { if(it.id==track.id) it.copy(title=title.trim()) else it })
        rebuild()
        save()
    }

    suspend fun restore(raw: String) {
        val restored = withContext(Dispatchers.IO) { Library.decode(JSONObject(raw)) }
        if (playing) command(Service.ACTION_PAUSE_NATIVE)
        lib = restored
        options = JSONObject(restored.options)
        liveSpeed = options.optDouble("playbackRate", 1.0).toFloat().coerceIn(0.5f, 1.5f)
        rebuild()
        save()
        toast("Восстановлено треков · " + restored.songs.size)
    }

    fun checkUpdate(force: Boolean) = job {
        if (force) updateText = "Проверяю обновления…"
        try {
            update = call(json("force" to force), host.updates::check)
            val version = update.text("version")
            updateVisible = version.isNotBlank() && (force || prefs.getLong("later$version", 0) <= System.currentTimeMillis())
            updateText = if (version.isEmpty()) "Установлена последняя версия" else "Доступна версия $version"
            if (force) toast(updateText)
        } catch (_: Exception) {
            if (force) {
                updateText = "Проверка недоступна"
                toast("Проверка обновлений недоступна")
            }
        }
    }

    fun install() = job {
        if (updateBusy) { call(action=host.updates::cancel); return@job }
        if (update.optBoolean("ready")) {
            if (call(action=host.updates::install).optBoolean("permission")) toast("Разрешите установку и нажмите ещё раз")
        } else {
            updateBusy = true
            try {
                call(action=host.updates::download)
                update = JSONObject(update.toString()).put("ready",true)
                updateText = "APK проверен"
            } finally { updateBusy = false }
        }
    }
}
