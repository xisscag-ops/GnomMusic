package com.musicgnom.app

import android.content.Context
import android.content.Intent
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
internal val libraryDispatcher = writes.asCoroutineDispatcher()
@Stable
internal class PlayerModel(val host: MainActivity) {
    val scope = host.lifecycleScope
    val musicVolume = MusicVolume.get(host)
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
    val autoAlbums get() = options.optBoolean("albumsByPlays", true)
    private var albumPlays by mutableStateOf<Map<String, Int>>(emptyMap())
    private var priorPlays by mutableStateOf<Map<String, Long>>(emptyMap())
    val shelfMixes by derivedStateOf {
        val manual = shelfOrder(lib.mixes, frequent, options.optInt("frequentSlot", 0))
        pinAlbums(if (autoAlbums) albumsByPlays(manual, albumPlays, priorPlays) else manual)
    }
    var adding by mutableStateOf(false)
    var progress by mutableStateOf("")
    var sharingRate by mutableStateOf<Float?>(null)
    var lyricsRevision by mutableIntStateOf(0)
    val lyricsSearch = LyricsSearch()
    val vocalStart = VocalStart()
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
    val mp3 = Mp3Search(this)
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
    private fun readListens(name: String = Service.LISTENS) = host.getSharedPreferences(name, Context.MODE_PRIVATE)
        .all.mapValues { it.value as? Int ?: 0 }
    private fun initialAlbumPlays(library: Library, tracks: Map<String, Int>): Map<String, Long> {
        val saved = prefs.getString("albumHistoryAtUpgrade", null)
        if (saved != null) {
            val totals = JSONObject(saved)
            return totals.keys().asSequence().associateWith { totals.optLong(it) }
        }
        return library.priorAlbumPlays(tracks).also {
            prefs.edit().putString("albumHistoryAtUpgrade", JSONObject(it).toString()).apply()
        }
    }
    private var frequentArt by mutableStateOf(prefs.getString("frequentCover", "").orEmpty())
    val frequent by derivedStateOf { frequentMix(lib.songs, listens).copy(art = frequentArt) }
    val currentMix get() = if (mixId == FREQUENT) frequent else lib.mixes.find { it.id == mixId }
    val selected get() = if (lib.selected == FREQUENT) frequent else lib.mixes.find { it.id == lib.selected }
    val cloud = CloudControls(this)
    val supabase = SupabaseSync(this)
    val catalog = Catalog(this)
    val covers = CoverLoader(this)
    private var queue: List<Service.QueueItem> = emptyList()
    private var queueSent = false
    private var observedOrder = ""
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
        val saved = withContext(libraryDispatcher) {
            val old = db.load()
            old.withDownloadDates(host.contentResolver).also {
                if (old !== it) db.save(it)
                Engine.index(it.songs)
            }
        }
        val history = withContext(Dispatchers.IO) {
            val tracks = readListens()
            Triple(tracks, readListens(Service.ALBUM_LISTENS), initialAlbumPlays(saved, tracks))
        }
        listens = history.first
        albumPlays = history.second
        priorPlays = history.third
        lib = saved
        options = JSONObject(saved.options)
        liveSpeed = options.optDouble("playbackRate", 1.0).toFloat().coerceIn(0.5f, 1.5f)
        val active = Service.activeTrackId.ifBlank { prefs.getString("widget_track_id","").orEmpty() }
        val order = if (Service.isUsingNativePlayer && Service.getActiveShuffle()) {
            JSONArray(Service.activeQueueIdsJson).strings()
        } else emptyList()
        rebuild(active, order)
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
            if (!BuildConfig.TAIGA) guide.start(feed.isNotEmpty(), firstLaunch = true)
            prefs.edit().putBoolean("guide_started", true).apply()
        }
        ready = true
        refreshCoverCacheStats()
        if (bakeEnabled && !options.optBoolean("noCovers")) startBackgroundCoverBaking()
        syncWidgetTheme()
        if (options.optBoolean("autoImportMp3")) mp3.watch(true)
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
        bakeRunning = false
        if (!ready || options.optBoolean("noCovers") || !options.optBoolean("bakeCovers", true)) {
            return
        }
        val online = options.optBoolean("onlineCovers")
        val currentFeed = feed
        val curIdx = index
        val allSongs = lib.songs
        if (allSongs.isEmpty()) {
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
                            file.name.endsWith(".v2.jpg") || file.name.endsWith(".v3.jpg") ||
                                file.name.endsWith(".v4.jpg") -> audit.add(s.id)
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
                            val result = covers.bake(s, online, background = true)
                            usedNetwork = result.searched
                            if (result.path.isNotBlank()) {
                                bakeMissing--
                                val nearCurrent = feed.isNotEmpty() && (-2..2).any {
                                    feed[Math.floorMod(index + it, feed.size)].id == s.id
                                }
                                if (nearCurrent) {
                                    withContext(Dispatchers.IO) {
                                        val file = CoverArtPlugin.existingCoverFile(filesDir, s.id, s.title, true)
                                        if (file != null) putPredecodedCover(s.id, file.absolutePath)
                                    }
                                }
                                notifyCoverUpdated(s.id)
                                if (song?.id == s.id) Service.refreshArtwork(s.id)
                            } else if (pass == 0 && result.retry) retry.add(s)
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

    val shuffled get() = options.optBoolean("shuffle")

    private fun replaceQueue(rows: List<Song>, keep: String?) {
        feed = rows
        queue = feed.map { it.item() }
        queueSent = false
        index = feed.indexOfFirst { it.id == keep }.coerceAtLeast(0)
        duration = ((song?.seconds ?: 0.0)*1000).toLong()
    }

    private fun rebuild(
        keep: String? = song?.id,
        order: List<String> = if (shuffled) feed.map { it.id } else emptyList(),
        previous: Song? = null,
    ) {
        val base = lib.tracksFor(selected).ifEmpty { lib.songs }
        val rows = if (!shuffled || base.size < 2) base else base.inQueueOrder(order) ?: run {
            val start = base.indexOfFirst { it.id == keep }.takeIf { it >= 0 } ?: base.indices.random()
            freshQueue(base, start, previous)
        }
        replaceQueue(rows, keep)
        if (Service.isUsingNativePlayer && song?.id == Service.activeTrackId) command(Service.ACTION_SYNC_QUEUE)
    }

    fun save(added: List<String> = emptyList(), triggerCloudSync: Boolean = true) {
        if (!ready) return
        val value = lib.copy(options=options.toString())
        val context = host.applicationContext
        writes.execute {
            try {
                val old = db.load()
                if (old.songs !== value.songs) Engine.index(value.songs)
                db.save(value)
                if (old.likes?.keys != value.likes?.keys) MusicWidgetProvider.refreshProgress(context)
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
        WidgetTheme.sync(prefs, options)
        MusicWidgetProvider.updateAllWidgets(host.applicationContext)
    }

    fun set(key: String, value: Any) {
        options = JSONObject(options.toString()).put(key,value)
        if (key == "playbackRate") liveSpeed = (value as? Number)?.toFloat()?.coerceIn(0.5f, 1.5f) ?: liveSpeed
        if (key == "volumeKeyControls") Service.volumeKeyControlsEnabled = value == true
        when(key) {
            "theme", "studioTheme", "appearance", "studioAppearance", "playerLayout", "coverColors", "coverBackground" -> syncWidgetTheme()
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
            "onlineCovers" -> startBackgroundCoverBaking()
            "noCovers" -> {
                if (value == true) {
                    bakeJob?.cancel()
                    bakeRunning = false
                } else if (options.optBoolean("bakeCovers", true)) {
                    startBackgroundCoverBaking()
                }
            }
            "shuffle" -> {
                val previous = if (shuffled && feed.isNotEmpty()) feed[Math.floorMod(index - 1, feed.size)] else null
                rebuild(order = emptyList(), previous = previous)
            }
            "repeat", "volumeKeyControls" -> if (Service.isUsingNativePlayer) command(Service.ACTION_SYNC_QUEUE)
            "autoImportMp3" -> mp3.watch(value == true)
            "eqBands" -> if (Service.isUsingNativePlayer) command(Service.ACTION_SET_EQ)
            "playbackRate" -> if (Service.isUsingNativePlayer) command(Service.ACTION_SET_SPEED)
        }
        save()
    }

    fun toggleShuffle() = set("shuffle", !shuffled)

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
            .putExtra("albumId", lib.selected)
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
        val target = Math.floorMod(at, feed.size)
        if (shuffled && index == feed.lastIndex && at == feed.size && feed.size >= 4) {
            replaceQueue(nextRound(feed), feed.first().id)
        } else index = target
        position = 0
        duration = (song!!.seconds*1000).toLong()
        adding = false
        if (auto || playing) command(Service.ACTION_PLAY_NATIVE)
        else {
            prefs.edit().putString("widget_track_id", song!!.id)
                .putString(LibraryStoragePlugin.KEY_LAST_TITLE, song!!.title).apply()
            MusicWidgetProvider.refreshProgress(host)
        }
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
                val (tracks, albums) = withContext(Dispatchers.IO) { readListens() to readListens(Service.ALBUM_LISTENS) }
                listens = tracks
                // Never move a target under the user's finger while picking a playlist.
                if (!adding) albumPlays = albums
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
        if (Service.isUsingNativePlayer && Service.activeTrackId.isNotEmpty()) {
            // A whole round may pass in the background, even returning to the same song.
            val serviceOrder = Service.activeQueueIdsJson
            if (shuffled && Service.getActiveShuffle() && (event == "track" || event == "resume") &&
                observedOrder !== serviceOrder) {
                observedOrder = serviceOrder
                val incoming = feed.inQueueOrder(JSONArray(serviceOrder).strings())
                if (incoming != null && incoming != feed) replaceQueue(incoming, song?.id)
            }
            if (Service.activeTrackId != song?.id && (playing || event == "track" ||
                    (event == "resume" && prefs.getString("widget_track_id", "") == Service.activeTrackId))) {
                val target = feed.indexOfFirst { it.id == Service.activeTrackId }
                if (target >= 0) index = target
            }
        }
        if (Service.activeTrackId == song?.id) {
            position = Service.activePositionMs
            if (Service.activeDurationMs > 0) duration = Service.activeDurationMs
        }
    }

    fun pickForPlaylist(id: String) = job {
        val result = call(action = host.files::pickAudioFiles)
        if (result.optBoolean("cancelled")) return@job
        if (result.list("tracks").length() == 0) {
            toast("Не удалось прочитать выбранные файлы")
            return@job
        }
        importTracks(result, playlistId = id)
    }

    suspend fun importTracks(
        data: JSONObject, scanning: Boolean = false, automatic: Boolean = false, playlistId: String? = null,
    ): List<Song> = lock.withLock {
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
        val destination = lib.mixes.find { it.id == playlistId && it.id != FREQUENT }
        val previousCount = destination?.keys?.size ?: 0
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
            lib = lib.copy(songs = newest + lib.songs, removed = lib.removed - keys.toSet(), mixes = updatedMixes)
        }
        val beforePick = lib
        if (destination != null) {
            lib = lib.addPickedTracks(destination.id, rows.map { it.text("path") })
        }
        if (added.isNotEmpty() || lib !== beforePick) {
            lib = lib.newestDownloads()
            rebuild()
            save(added.map { it.id })
            if (added.isNotEmpty() && ready && options.optBoolean("bakeCovers", true) && !options.optBoolean("noCovers")) {
                startBackgroundCoverBaking()
            }
        }
        if (destination != null) {
            val count = lib.mixes.first { it.id == destination.id }.keys.size - previousCount
            toast(if (count > 0) "Добавлено в «${destination.name}» · $count" else "Эти треки уже в плейлисте")
        } else if (playlistId != null) {
            toast("Плейлист удалён. Треки доступны в медиатеке")
        } else if (!scanning && added.isNotEmpty()) {
            toast("Добавлено треков · " + added.size)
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
        rebuild(order = emptyList())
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
        if (mix.id == FREQUENT || (track.key in mix.keys && onlyAdd)) return
        editMix(mix.copy(keys=if (track.key in mix.keys) mix.keys-track.key else mix.keys+track.key))
        adding = false
    }
    fun moveMix(id: String, delta: Int) {
        val from = shelfMixes.indexOfFirst { it.id == id }
        if (from >= 0) placeMix(id, from + delta)
    }

    fun placeMix(id: String, slot: Int) {
        if (autoAlbums || id in pinnedAlbums || slot < pinnedAlbums.size) return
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
        sheet = "mix"
    }

    fun removeKeysFromMix(mix: Mix, keys: Set<String>) {
        if (keys.isEmpty()) return
        editMix(mix.copy(keys = mix.keys.filterNot { it in keys }))
    }
    // Changing the queue is navigation. Only an explicit track selection should start playback.
    fun showAllTracks() {
        browsingId = ""
        adding = false
        sheet = ""
        if (lib.selected.isEmpty()) return
        lib = lib.copy(selected = "")
        rebuild() // Keeps the current song by ID and sends ACTION_SYNC_QUEUE without seeking.
        save()
    }

    fun select(mix: String, track: Song? = null) {
        browsingId = ""
        val existing = if (mix == lib.selected && track != null) feed.indexOfFirst { it.id == track.id } else -1
        if (existing >= 0) {
            sheet = ""
            play(existing)
            return
        }
        lib = lib.copy(selected=mix)
        rebuild(track?.id, order = emptyList())
        sheet = ""
        save()
        play(index)
    }
    fun remove(track: Song) {
        if (playing) command(Service.ACTION_PAUSE_NATIVE)
        val resume = playing
        val filesDir = host.filesDir
        writes.execute {
            CoverArtPlugin.deleteTrackCovers(filesDir, track.id)
            lyricsFile(filesDir, track.id).delete()
            translationFile(filesDir, track.id).delete()
        }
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
        scope.launch {
            withContext(Dispatchers.IO) {
                CoverArtPlugin.trackFile(filesDir, track.id, track.title)
                CoverArtPlugin.clearMiss(filesDir, track.id)
            }
            notifyCoverUpdated(track.id)
            startBackgroundCoverBaking()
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
        syncWidgetTheme()
        liveSpeed = options.optDouble("playbackRate", 1.0).toFloat().coerceIn(0.5f, 1.5f)
        rebuild(order = emptyList())
        save()
        toast("Восстановлено треков · " + restored.songs.size)
    }

    private var checkingUpdate = false
    fun checkUpdate(force: Boolean) = job {
        if (BuildConfig.TAIGA) {
            if (force) updateText = "Тестовая версия Тайги обновляется отдельно"
            return@job
        }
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
