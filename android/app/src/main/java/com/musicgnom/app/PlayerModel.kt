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
    val musicVolume = MusicVolume(host.getSystemService(AudioManager::class.java), host.getSystemService(android.media.MediaRouter::class.java))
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
    val guide = PlayerGuide()
    var sheet by mutableStateOf("")
    var mixId by mutableStateOf("")
    var browsingId by mutableStateOf("")
    val shelfMixes by derivedStateOf {
        shelfOrder(lib.mixes, frequent, options.optInt("frequentSlot", 0))
    }
    var adding by mutableStateOf(false)
    var progress by mutableStateOf("")
    var update by mutableStateOf(JSONObject())
    var updateText by mutableStateOf("")
    var updateBusy by mutableStateOf(false)
    var updateVisible by mutableStateOf(false)
    var newsVisible by mutableStateOf(false)
    fun markNewsShown() {
        if (prefs.getInt(NEWS_VERSION, 0) < BuildConfig.VERSION_CODE) {
            prefs.edit().putInt(NEWS_VERSION, BuildConfig.VERSION_CODE).apply()
        }
    }
    var bakeRunning by mutableStateOf(false)
    var bakeDone by mutableIntStateOf(0)
    var bakeMissing by mutableIntStateOf(0)
    var bakeTotal by mutableIntStateOf(0)
    var bakeCachedCount by mutableIntStateOf(0)
    var bakeCachedBytes by mutableLongStateOf(0L)
    private var bakeJob: Job? = null
    val prefs = host.getSharedPreferences(LibraryStoragePlugin.PREFS_NAME,Context.MODE_PRIVATE)
    private var cachedBandsKey: JSONArray? = null
    private var cachedBandsValue: IntArray = EqualizerBands.read(null)
    val bands: IntArray get() {
        val arr = options.optJSONArray("eqBands")
        if (arr !== cachedBandsKey) {
            cachedBandsKey = arr
            cachedBandsValue = EqualizerBands.read(arr)
        }
        return cachedBandsValue
    }
    var liveSpeed by mutableFloatStateOf(1f)
    val speed get() = liveSpeed
    private var lastSpeedPushMs = 0L
    @Volatile var userScrolling = false
    @Volatile var lastInteractionMs = 0L

    fun touchInteraction() {
        lastInteractionMs = android.os.SystemClock.uptimeMillis()
    }
    var listens by mutableStateOf<Map<String, Int>>(emptyMap())
        private set
    private var listensRefresh: Job? = null
    private fun readListens() = host.getSharedPreferences(Service.LISTENS, Context.MODE_PRIVATE)
        .all.mapValues { it.value as? Int ?: 0 }
    private var frequentArt by mutableStateOf(prefs.getString("frequentCover", "").orEmpty())
    val frequent by derivedStateOf { frequentMix(lib.songs, listens).copy(art = frequentArt) }
    val currentMix get() = if (mixId == FREQUENT) frequent else lib.mixes.find { it.id == mixId }
    val selected get() = if (lib.selected == FREQUENT) frequent else lib.mixes.find { it.id == lib.selected }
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
        val saved = withContext(Dispatchers.IO) {
            val old = db.load()
            old.withDownloadDates(host.contentResolver).also {
                if (old !== it) db.save(it)
                Engine.index(it.songs)
            }
        }
        listens = withContext(Dispatchers.IO) { readListens() }
        lib = saved
        options = JSONObject(saved.options)
        liveSpeed = options.optDouble("playbackRate", 1.0).toFloat().coerceIn(0.5f, 1.5f)
        val active = Service.activeTrackId.ifBlank { prefs.getString("widget_track_id","").orEmpty() }
        val order = if (Service.isUsingNativePlayer) JSONArray(Service.activeQueueIdsJson).strings() else emptyList()
        rebuild(active,order)
        receive("state")
        Service.volumeKeyControlsEnabled = options.optBoolean("volumeKeyControls",true)
        val bakeEnabled = options.optBoolean("bakeCovers", true)
        // Older versions wrote the cover preference on every successful launch.
        val firstLaunch = !prefs.contains("guide_started") && !prefs.contains(CoverArtPlugin.KEY_BAKE_COVERS)
        prefs.edit().putBoolean(CoverArtPlugin.KEY_BAKE_COVERS, bakeEnabled).apply()
        // The deck and playlist shelf load visible artwork asynchronously after the first frame.
        newsVisible = shouldShowNews(firstLaunch, prefs.getInt(NEWS_VERSION, 0), BuildConfig.VERSION_CODE)
        if (firstLaunch) {
            markNewsShown()
            guide.start(feed.isNotEmpty(), firstLaunch = true)
            prefs.edit().putBoolean("guide_started", true).apply()
        }
        ready = true
        refreshCoverCacheStats()
        if (bakeEnabled && !options.optBoolean("noCovers")) startBackgroundCoverBaking()
        syncWidgetTheme()
        if (options.optBoolean("autoImportMp3")) watch(true)
        cloud.account()
        supabase.onStartup()
    }

    fun refreshCoverCacheStats() {
        val dir = host.filesDir
        scope.launch {
            val songs = lib.songs
            val stats = withContext(Dispatchers.IO) { CoverArtPlugin.cacheStats(dir) }
            if (!bakeRunning && options.optBoolean("bakeCovers", true)) {
                val missing = withContext(Dispatchers.IO) {
                    songs.count { CoverArtPlugin.existingCoverFile(dir, it.id, it.title, true) == null }
                }
                if (!bakeRunning && lib.songs === songs) {
                    bakeTotal = songs.size
                    bakeMissing = missing
                }
            }
            bakeCachedCount = stats[0].toInt()
            bakeCachedBytes = stats[1]
        }
    }

    fun startBackgroundCoverBaking(forceRetryMissing: Boolean = false) {
        bakeJob?.cancel()
        if (!ready || options.optBoolean("noCovers") || !options.optBoolean("bakeCovers", true)) {
            bakeRunning = false
            return
        }
        val online = options.optBoolean("onlineCovers")
        val currentFeed = feed
        val curIdx = index
        val allSongs = lib.songs
        if (allSongs.isEmpty()) {
            bakeRunning = false
            refreshCoverCacheStats()
            return
        }
        val ordered = LinkedHashMap<String, Song>(allSongs.size)
        if (currentFeed.isNotEmpty()) {
            val n = currentFeed.size
            ordered[currentFeed[Math.floorMod(curIdx, n)].id] = currentFeed[Math.floorMod(curIdx, n)]
            for (step in 1 until n) {
                val forward = currentFeed[Math.floorMod(curIdx + step, n)]
                ordered.putIfAbsent(forward.id, forward)
                val back = currentFeed[Math.floorMod(curIdx - step, n)]
                ordered.putIfAbsent(back.id, back)
            }
        }
        for (s in allSongs) ordered.putIfAbsent(s.id, s)
        val queueList = ordered.values.toList()
        val filesDir = host.filesDir

        bakeJob = scope.launch {
            try {
                if (forceRetryMissing) {
                    withContext(Dispatchers.IO) { CoverArtPlugin.clearAllMisses(filesDir) }
                }
                val audit = hashSetOf<String>()
                val pending = withContext(Dispatchers.IO) {
                    var missing = 0
                    val work = queueList.filter { s ->
                        val file = CoverArtPlugin.existingCoverFile(filesDir, s.id, s.title, true)
                        when {
                            file == null -> {
                                missing++
                                !CoverArtPlugin.isKnownMiss(filesDir, s.id, online)
                            }
                            file.name.endsWith(".v2.jpg") || file.name.endsWith(".v3.jpg") -> audit.add(s.id)
                            else -> false
                        }
                    }
                    work to missing
                }.let { (work, missing) -> bakeMissing = missing; work }
                bakeTotal = queueList.size
                bakeDone = queueList.size - pending.size
                if (pending.isEmpty()) return@launch
                bakeRunning = true
                var processed = 0
                val retry = mutableListOf<Song>()
                for (pass in 0..1) {
                    if (pass == 1) {
                        if (retry.isEmpty()) break
                        delay(5000L)
                    }
                    for (s in if (pass == 0) pending else retry) {
                        if (!isActive || !options.optBoolean("bakeCovers", true) || options.optBoolean("noCovers")) break
                        while (isActive && (userScrolling || android.os.SystemClock.uptimeMillis() - lastInteractionMs < 900L)) {
                            delay(250L)
                        }
                        if (!isActive || !options.optBoolean("bakeCovers", true) || options.optBoolean("noCovers")) break
                        var usedNetwork = false
                        try {
                            if (audit.remove(s.id)) {
                                val rejected = withContext(Dispatchers.IO) { CoverArtPlugin.auditOldCover(filesDir, s.id) }
                                if (!rejected) {
                                    bakeDone++
                                    delay(50L)
                                    continue
                                }
                                bakeMissing++
                                coverChanged(s)
                            }
                            var bakedPath = withContext(Dispatchers.IO) {
                                CoverArtPlugin.existingCoverFile(filesDir, s.id, s.title, true)?.absolutePath
                                    ?: host.covers.bakeFromLocal(s.id, s.title, s.path, s.uri)
                            }
                            var onlineNetworkOk = false
                            if (bakedPath.isBlank() && online) {
                                usedNetwork = true
                                val lookup = catalog.findImage(s.title)
                                onlineNetworkOk = lookup.networkOk && lookup.url.isBlank()
                                if (lookup.url.isNotBlank()) {
                                    bakedPath = withContext(Dispatchers.IO) {
                                        host.covers.bakeFromUrl(s.id, lookup.url, false)
                                    }
                                }
                            }
                            if (bakedPath.isNotBlank()) {
                                bakeMissing--
                                val nearCurrent = feed.isNotEmpty() && (-2..2).any {
                                    feed[Math.floorMod(index + it, feed.size)].id == s.id
                                }
                                if (nearCurrent) {
                                    withContext(Dispatchers.IO) { putPredecodedCover(s.id, bakedPath) }
                                }
                                if (nearCurrent || sheet.isNotEmpty()) {
                                    notifyCoverUpdated(s.id)
                                }
                                if (song?.id == s.id) Service.refreshArtwork(s.id)
                            } else {
                                withContext(Dispatchers.IO) {
                                    CoverArtPlugin.markMiss(filesDir, s.id, online && onlineNetworkOk)
                                }
                            }
                            if (pass == 0 && online && bakedPath.isBlank() && !onlineNetworkOk) retry.add(s)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            android.util.Log.w("CoverBake", "Track processing failed", e)
                            if (pass == 0) retry.add(s)
                        }
                        if (pass == 0) bakeDone++
                        processed++
                        if (processed % 5 == 0) {
                            val stats = withContext(Dispatchers.IO) { CoverArtPlugin.cacheStats(filesDir) }
                            bakeCachedCount = stats[0].toInt()
                            bakeCachedBytes = stats[1]
                        }
                        delay(if (usedNetwork) 350L else 35L)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.w("CoverBake", "Queue failed", e)
            } finally {
                if (isActive) {
                    bakeRunning = false
                    refreshCoverCacheStats()
                }
            }
        }
    }

    fun clearBakedCoversCache() = job {
        bakeJob?.cancelAndJoin()
        bakeRunning = false
        val filesDir = host.filesDir
        val deleted = withContext(Dispatchers.IO) { CoverArtPlugin.clearBakedCache(filesDir) }
        clearArtMemoryCache()
        refreshCoverCacheStats()
        toast(if (deleted > 0) "Кэш обложек очищен ($deleted)" else "Кэш обложек очищен")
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
            if (Service.isUsingNativePlayer && !Service.setSpeedDirect(clamped)) {
                command(Service.ACTION_SET_SPEED)
            }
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
            "bakeCovers" -> {
                val enabled = value == true
                prefs.edit().putBoolean(CoverArtPlugin.KEY_BAKE_COVERS, enabled).apply()
                if (enabled) {
                    if (!options.optBoolean("noCovers")) {
                        scope.launch {
                            clearArtMemoryCache()
                            if (feed.isNotEmpty()) {
                                val nearby = (-1..1).map { feed[Math.floorMod(index + it, feed.size)] }.distinctBy { it.id }
                                withContext(Dispatchers.IO) { prewarmCovers(host.filesDir, nearby, true) }
                            }
                            startBackgroundCoverBaking()
                        }
                    }
                } else {
                    bakeJob?.cancel()
                    bakeRunning = false
                    clearArtMemoryCache()
                    refreshCoverCacheStats()
                }
            }
            "onlineCovers" -> {
                if (value == true && options.optBoolean("bakeCovers", true) && !options.optBoolean("noCovers")) {
                    startBackgroundCoverBaking()
                }
            }
            "noCovers" -> {
                if (value == true) {
                    bakeJob?.cancel()
                    bakeRunning = false
                } else if (options.optBoolean("bakeCovers", true)) {
                    startBackgroundCoverBaking()
                }
            }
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
        val eq = bands
        val intent = Intent(host,Service::class.java).setAction(action)
            .putExtra("positionMs", at).putExtra("playbackRate",speed).putExtra("bands",eq)
            .putExtra("eqBands", eq).putExtra("activeIndex",index)
            .putExtra("repeat",options.optBoolean("repeat")).putExtra("shuffle",options.optBoolean("shuffle"))
            .putExtra("volumeKeyControls",options.optBoolean("volumeKeyControls",true))
            .putExtra("trackId",track.id).putExtra("selectedId",track.id).putExtra("path",track.path)
            .putExtra("contentUri",track.uri).putExtra("title",track.title).putExtra("durationMs",(track.seconds*1000).toLong())
        if ((!queueSent || !Service.isUsingNativePlayer) && (action == Service.ACTION_SYNC_QUEUE || action == Service.ACTION_PLAY_NATIVE)) {
            Service.uiQueue = queue
            intent.putExtra("nativeQueue",true)
            queueSent = true
        }
        if (Service.dispatchInProcess(intent)) return
        if (action == Service.ACTION_PLAY_NATIVE) host.startForegroundService(intent) else host.startService(intent)
    }

    fun play(at: Int, auto: Boolean = true) {
        if (feed.isEmpty()) return
        touchInteraction()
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
        if (event == "listens") {
            listensRefresh?.cancel()
            listensRefresh = scope.launch {
                listens = withContext(Dispatchers.IO) { readListens() }
            }
            return
        }
        if (event == "nativeError") toast("Не удалось воспроизвести трек")
        if (event == "togglePlayPause") { toggle(); return }
        if (event == "next" || event == "prev") { play(index + if(event=="next") 1 else -1); return }
        if (event != "progress") {
            musicVolume.state.sync()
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
            scan(automatic = true)
            if (options.optBoolean("autoImportMp3")) call(action=host.scanner::startWatching)
        } else call(action=host.scanner::stopWatching)
    }
    suspend fun scan(automatic: Boolean = false) {
        val result = call(action=host.scanner::requestPermissionsAndScan)
        if (!result.optBoolean("granted")) toast("Разрешите доступ к аудио")
        else importTracks(result, scanning = true, automatic = automatic)
    }

    suspend fun importTracks(data: JSONObject, scanning: Boolean = false, automatic: Boolean = false): List<Song> = lock.withLock {
        if (automatic && !options.optBoolean("autoImportMp3")) return@withLock emptyList()
        val rows = data.list("tracks").rows()
        if (rows.isEmpty()) return@withLock emptyList()
        val before = lib
        val added = withContext(Dispatchers.Default) {
            val existing = before.songs.flatMap { listOf(it.key,it.path) } + if (scanning) before.removed else emptyList()
            val importedAt = System.currentTimeMillis()
            Engine.unique(existing, rows.map { it.text("path") }).map { offset ->
                val row = rows[offset]
                val path = row.getString("path")
                val artist = row.text("artist").takeUnless { it=="<unknown>" }.orEmpty()
                val name = row.text("title").ifBlank { row.text("displayName").substringBeforeLast('.').ifBlank { path.substringAfterLast('/') } }
                Song(UUID.randomUUID().toString(),path,if (artist.isBlank()) name else "$artist - $name",path,
                    row.text("contentUri"),row.optLong("durationMs")/1000.0,
                    row.optLong("dateAdded").takeIf { it > 0 }?.times(1000L) ?: importedAt)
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
            val newest = relinked.asReversed().sortedByDescending { it.addedMs }
            val keys = newest.map { it.key }
            if (automatic && !options.optBoolean("autoImportMp3")) return@withLock emptyList()
            val addToDownloads = !automatic || options.optBoolean("autoMp3ToDownloads", true)
            val updatedMixes = lib.mixes.map { mix ->
                val remapped = if (keyRemap.isEmpty()) mix.keys else mix.keys.map { keyRemap[it] ?: it }.distinct()
                mix.copy(keys = remapped).withImportedKeys(keys, addToDownloads)
            }
            lib = lib.copy(songs = newest + lib.songs, removed = lib.removed - keys.toSet(), mixes = updatedMixes).newestDownloads()
            rebuild()
            save(relinked.map { it.id })
            if (ready && options.optBoolean("bakeCovers", true) && !options.optBoolean("noCovers")) {
                startBackgroundCoverBaking()
            }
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
        prefs.edit().putBoolean(CoverArtPlugin.KEY_BAKE_COVERS, options.optBoolean("bakeCovers", true)).apply()

        val selectedId = payload.text("selectedPlaylistId").takeIf { id -> mixes.any { it.id == id } }.orEmpty()
        lib = lib.copy(songs = updatedSongs, mixes = mixes, selected = selectedId).newestDownloads()
        rebuild()
        if (Service.isUsingNativePlayer) {
            command(Service.ACTION_SET_EQ)
            command(Service.ACTION_SET_SPEED)
        }
        save(triggerCloudSync = false)
        syncWidgetTheme()
        return linked
    }

    fun changeMixArt(id: String, image: String) {
        if (id == FREQUENT) {
            frequentArt = image
            prefs.edit().putString("frequentCover", image).apply()
            return
        }
        if (lib.mixes.none { it.id == id }) return
        // Cover edits must not rebuild a shuffled queue or replace concurrent track edits.
        lib = lib.copy(mixes = lib.mixes.map { if (it.id == id) it.copy(art = image) else it })
        save()
    }

    fun editMix(mix: Mix, remove: Boolean = false) {
        if (remove && browsingId == mix.id) browsingId = ""
        val items = if (remove) lib.mixes.filterNot { it.id==mix.id }
            else if (lib.mixes.any { it.id==mix.id }) lib.mixes.map { if(it.id==mix.id) mix else it }
            else lib.mixes + mix
        lib = lib.copy(mixes=items,selected=if(remove && lib.selected==mix.id) "" else lib.selected)
        if (mix.id == DOWNLOADS) lib = lib.newestDownloads()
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
        val from = shelfMixes.indexOfFirst { it.id == id }
        if (from >= 0) placeMix(id, from + delta)
    }

    fun placeMix(id: String, slot: Int) {
        val before = shelfMixes
        val after = reorderShelf(before, id, slot)
        if (after === before) return
        // Frequent is computed from listening history and must never become a stored playlist.
        options = JSONObject(options.toString()).put("frequentSlot", after.indexOfFirst { it.id == FREQUENT })
        lib = lib.copy(mixes = after.filterNot { it.id == FREQUENT })
        save()
    }

    fun openMixSettings(id: String) {
        mixId = id
        sheet = if (id == FREQUENT) "mix" else "mixEdit"
    }

    fun removeKeysFromMix(mix: Mix, keys: Set<String>) {
        if (keys.isEmpty()) return
        editMix(mix.copy(keys = mix.keys.filterNot { it in keys }))
    }
    fun select(mix: String, track: Song? = null) {
        browsingId = ""
        if (mix == FREQUENT && options.optBoolean("shuffle")) {
            options = JSONObject(options.toString()).put("shuffle", false)
        }
        lib = lib.copy(selected=mix)
        rebuild(track?.id)
        sheet = ""
        save()
        play(index)
    }
    fun remove(track: Song) {
        if (playing) command(Service.ACTION_PAUSE_NATIVE)
        val resume = playing
        val filesDir = host.filesDir
        writes.execute { CoverArtPlugin.deleteTrackCovers(filesDir, track.id) }
        lib = lib.copy(songs=lib.songs-track, removed=lib.removed+track.key,
            mixes=lib.mixes.map { it.copy(keys=it.keys-track.key) })
        rebuild()
        if (feed.isNotEmpty()) play(index,resume)
        save()
        refreshCoverCacheStats()
    }
    fun rename(track: Song, title: String) {
        if (title.isBlank()) return
        val filesDir = host.filesDir
        writes.execute {
            CoverArtPlugin.trackFile(filesDir, track.id, track.title)
            CoverArtPlugin.clearMiss(filesDir, track.id)
        }
        lib = lib.copy(songs=lib.songs.map { if(it.id==track.id) it.copy(title=title.trim()) else it })
        rebuild()
        save()
    }

    suspend fun restore(raw: String) {
        val restored = withContext(Dispatchers.IO) { Library.decode(JSONObject(raw)).withDownloadDates(host.contentResolver) }
        if (playing) command(Service.ACTION_PAUSE_NATIVE)
        lib = restored
        options = JSONObject(restored.options)
        liveSpeed = options.optDouble("playbackRate", 1.0).toFloat().coerceIn(0.5f, 1.5f)
        rebuild()
        save()
        toast("Восстановлено треков · " + restored.songs.size)
    }

    private var checkingUpdate = false
    fun checkUpdate(force: Boolean) = job {
        if (checkingUpdate || updateBusy || (!force && update.optBoolean("ready"))) return@job
        checkingUpdate = true
        if (force) updateText = "Проверяю обновления…"
        try {
            update = call(json("force" to force), host.updates::check)
            val version = update.text("version")
            updateVisible = version.isNotBlank() && (force || prefs.getLong("later$version", 0) <= System.currentTimeMillis())
            val warning = update.text("warning")
            updateText = when {
                warning.isNotEmpty() && version.isEmpty() -> "$warning. В кэше нет обновлений"
                warning.isNotEmpty() -> "Версия $version по данным кэша. $warning"
                version.isEmpty() -> "Установлена последняя версия"
                else -> "Доступна версия $version"
            }
            if (force) toast(updateText)
        } catch (error: IllegalStateException) {
            if (force) {
                updateText = error.message ?: "Не удалось проверить обновления"
                toast(updateText)
            }
        } finally { checkingUpdate = false }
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
