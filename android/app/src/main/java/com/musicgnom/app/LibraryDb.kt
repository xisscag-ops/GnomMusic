package com.musicgnom.app

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import androidx.compose.runtime.Immutable
import org.json.JSONArray
import org.json.JSONObject

internal fun JSONObject.list(key: String) = optJSONArray(key) ?: JSONArray()
internal fun JSONArray.rows() = (0 until length()).mapNotNull { optJSONObject(it) }
internal fun JSONArray.strings() = List(length()) { optString(it) }
internal fun JSONObject.text(key: String) = if (isNull(key)) "" else optString(key)
internal fun json(vararg entries: Pair<String, Any?>) = JSONObject().apply {
    entries.forEach { (key, value) -> put(key, value) }
}

internal object Engine {
    init { System.loadLibrary("gnom_engine") }
    private external fun run(op: Int, value: String, other: String, count: Int, first: Int, seed: Long): IntArray
    external fun normalize(title: String): String
    fun index(rows: List<Song>) { run(0, rows.joinToString("\n") { it.title.replace('\n', ' ') }, "", 0,0,0) }
    fun search(query: String) = run(1,query,"",0,0,0)
    fun match(titles: List<String>) = run(2,titles.joinToString("\n"),"",0,0,0)
    fun unique(keys: List<String>, incoming: List<String>) = run(3,keys.joinToString("\n"),incoming.joinToString("\n"),0,0,0)
    fun shuffle(size: Int, first: Int) = run(4,"","",size,first,System.nanoTime())
}

@Immutable
internal data class Song(val id: String, val key: String, val title: String, val path: String, val uri: String, val seconds: Double, val addedMs: Long = 0L) {
    fun encode() = json("id" to id, "importKey" to key, "title" to title, "nativePath" to path, "contentUri" to uri,
        "duration" to seconds, "addedMs" to addedMs, "isBlobStored" to false)
    fun item() = MediaPlaybackService.QueueItem().also {
        it.id = id; it.path = path; it.contentUri = uri; it.title = title; it.durationMs = (seconds * 1000).toLong()
    }
}
@Immutable
internal data class Mix(val id: String, val name: String, val keys: List<String>, val art: String = "", val online: String = "") {
    fun encode() = json("id" to id, "name" to name, "trackKeys" to JSONArray(keys),
        "customArt" to art.ifBlank { null }, "onlineTracks" to online.takeIf { it.isNotBlank() }?.let { JSONArray(it) })
}
internal fun Mix.firstAvailable(songs: List<Song>): Song? {
    val byKey = songs.associateBy { it.key }
    return keys.firstNotNullOfOrNull { byKey[it] }
}

internal fun sharedAudioRows(source: JSONObject): JSONObject {
    val tracks = source.list("tracks").rows().mapNotNull { song ->
        val path = song.text("nativePath")
        if (path.isBlank()) return@mapNotNull null
        json("path" to path, "title" to song.text("title"),
            "durationMs" to (song.optDouble("duration", 0.0) * 1000).toLong())
    }
    return json("tracks" to JSONArray(tracks))
}

internal const val FREQUENT = "p_frequent"

internal fun frequentMix(songs: List<Song>, counts: Map<String, Int>): Mix {
    val keys = songs.filter { (counts[it.id] ?: 0) > 0 }
        .sortedByDescending { counts[it.id] }
        .map { it.key }
    return Mix(FREQUENT, "Часто слушаю", keys)
}

internal const val LIKES = "p_likes"
internal const val DOWNLOADS = "p_downloads"

internal data class Library(val songs: List<Song>, val mixes: List<Mix>, val options: String,
    val selected: String, val removed: List<String> = emptyList()) {
    fun metadata() = json("version" to 1, "updatedAt" to System.currentTimeMillis(),
        "settings" to JSONObject(options), "selectedPlaylistId" to selected,
        "deletedMp3Keys" to JSONArray(removed), "playlists" to JSONArray(mixes.map { it.encode() }))
    fun export() = metadata().put("tracks", JSONArray(songs.map { it.encode() })).toString()
    companion object {
        fun decode(root: JSONObject): Library {
            val names = root.optJSONObject("renamedTitles")
            val songs = root.list("tracks").rows().map { row ->
                val key = row.text("importKey").ifBlank { row.getString("id") }
                Song(row.getString("id"), key, names?.optString(key, row.text("title")) ?: row.text("title"),
                    row.text("nativePath"),row.text("contentUri"),row.optDouble("duration",0.0),row.optLong("addedMs", 0L))
            }.distinctBy { it.id }
            val mixes = root.list("playlists").rows().map {
                Mix(it.getString("id"),it.text("name"),it.list("trackKeys").strings(),it.text("customArt"),it.text("onlineTracks"))
            }.toMutableList()
            if (mixes.none { it.id == LIKES }) mixes.add(0, Mix(LIKES,"likes",emptyList()))
            if (mixes.none { it.id == DOWNLOADS }) mixes.add(1, Mix(DOWNLOADS,"downloads",emptyList()))
            return Library(songs, mixes, root.optJSONObject("settings")?.toString() ?: "{}", root.text("selectedPlaylistId"),
                root.list("deletedMp3Keys").strings())
        }
    }
}

/** Only import the 1.x file once. Commit metadata and changed audio rows together. */
internal class LibraryDb private constructor(private val app: Context) : SQLiteOpenHelper(app,"music.db",null,1) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE track (id TEXT PRIMARY KEY, position INTEGER NOT NULL, data TEXT NOT NULL)")
        db.execSQL("CREATE INDEX track_position ON track(position)")
        db.execSQL("CREATE TABLE library (id INTEGER PRIMARY KEY, data TEXT NOT NULL)")
    }
    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    private var last: Library? = null
    @Synchronized fun load(): Library {
        last?.let { return it }
        val raw = readableDatabase.rawQuery("SELECT data FROM library WHERE id=1",null).use {
            if (it.moveToFirst()) it.getString(0) else null
        }
        if (raw == null) {
            val old = LibraryStoragePlugin.legacy(app).ifBlank { "{}" }
            return Library.decode(JSONObject(old)).also { save(it) }
        }
        val rows = JSONArray()
        readableDatabase.rawQuery("SELECT data FROM track ORDER BY position",null).use {
            while (it.moveToNext()) rows.put(JSONObject(it.getString(0)))
        }
        return Library.decode(JSONObject(raw).put("tracks",rows)).also { last = it }
    }

    @Synchronized fun save(next: Library) {
        val db = writableDatabase
        val prev = last
        db.beginTransaction()
        try {
            if (prev?.songs !== next.songs) {
                val base = android.database.DatabaseUtils.longForQuery(db, "SELECT COALESCE(MIN(position),0) FROM track", null) - next.songs.size
                val known = prev?.songs.orEmpty().associateBy { it.id }
                val live = next.songs.mapTo(HashSet()) { it.id }
                for (id in known.keys) if (id !in live) db.delete("track","id=?",arrayOf(id))
                // Ordinary imports prepend a batch. Restore can also reorder existing IDs.
                val prefix = next.songs.takeWhile { it.id !in known }.size
                val reset = prev == null || next.songs.drop(prefix).map { it.id } != known.keys.filter { it in live }
                db.compileStatement("INSERT OR REPLACE INTO track(id,position,data) VALUES(?,?,?)").use { stmt ->
                    next.songs.forEachIndexed { index, song ->
                        val old = known[song.id]
                        if (!reset && old == song) return@forEachIndexed
                        if (reset || old == null) {
                            stmt.bindString(1,song.id)
                            stmt.bindLong(2, if (reset) index.toLong() else base + index)
                            stmt.bindString(3,song.encode().toString())
                            stmt.executeInsert()
                        } else db.execSQL("UPDATE track SET data=? WHERE id=?",arrayOf(song.encode().toString(),song.id))
                    }
                }
            }
            db.execSQL("INSERT OR REPLACE INTO library VALUES(1,?)", arrayOf(next.metadata().toString()))
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
        last = next
    }

    companion object {
        @Volatile private var instance: LibraryDb? = null
        fun get(ctx: Context) = instance ?: synchronized(this) {
            instance ?: LibraryDb(ctx.applicationContext).also { instance = it }
        }
        @JvmStatic fun saved(ctx: Context): String? = get(ctx).load().export()
    }
}
