package com.musicgnom.app

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import androidx.compose.runtime.*
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject
import java.util.ArrayDeque

// Grants and tree URIs belong to this device. Do not copy them into cloud player settings.
internal data class Mp3Scope(val foldersOnly: Boolean = false, val trees: List<String> = emptyList()) {
    fun withFolder(tree: String) = Mp3Scope(true, (trees + tree).distinct())
    fun withoutFolder(tree: String) = copy(trees = trees - tree)
    fun encode() = json("foldersOnly" to foldersOnly, "trees" to JSONArray(trees)).toString()

    companion object {
        fun decode(raw: String?): Mp3Scope {
            if (raw == null) return Mp3Scope()
            return try {
                val data = JSONObject(raw)
                Mp3Scope(data.optBoolean("foldersOnly", true),
                    data.list("trees").strings().filter { it.startsWith("content://") }.distinct())
            } catch (_: Exception) {
                Mp3Scope(foldersOnly = true)
            }
        }
    }
}

private const val EXTERNAL_DOCUMENTS = "com.android.externalstorage.documents"

// Match existing MediaStore import keys on shared storage. Playback always uses the granted URI.
internal fun documentPath(id: String, primary: String): String? {
    val volume = id.substringBefore(':')
    val relative = id.substringAfter(':', "")
    if (relative.split('/').any { it.isBlank() || it == "." || it == ".." } || '\n' in relative) return null
    val root = when {
        volume.equals("primary", true) -> primary
        volume.matches(Regex("[a-zA-Z0-9-]+")) -> "/storage/$volume"
        else -> return null
    }
    return "$root/$relative"
}

internal fun folderLabel(tree: String): String {
    val uri = Uri.parse(tree)
    val id = runCatching { DocumentsContract.getTreeDocumentId(uri) }.getOrNull() ?: return tree
    return if (uri.authority == EXTERNAL_DOCUMENTS) {
        val storage = if (id.startsWith("primary:")) "Телефон" else id.substringBefore(':')
        storage + " / " + id.substringAfter(':', "").ifBlank { "Корень" }
    } else id
}

internal data class FolderEntry(val id: String, val name: String, val directory: Boolean, val modifiedMs: Long = 0)
internal data class Mp3Document(val tree: String, val entry: FolderEntry, val path: String)
internal data class FolderScan(val files: List<Mp3Document>, val failedTrees: Set<String>)

// Traverse document IDs rather than assuming a filesystem hierarchy. Multiple trees can overlap.
internal suspend fun walkMp3Trees(
    roots: Map<String, String>,
    known: Set<String>,
    pathOf: (String, String) -> String,
    children: (String, String) -> List<FolderEntry>,
): FolderScan {
    val files = mutableListOf<Mp3Document>()
    val failed = mutableSetOf<String>()
    val seen = known.toMutableSet()
    for ((tree, root) in roots) {
        val pending = ArrayDeque<String>()
        val visited = hashSetOf<String>()
        pending.add(root)
        while (pending.isNotEmpty()) {
            currentCoroutineContext().ensureActive()
            val parent = pending.removeFirst()
            if (!visited.add(parent)) continue
            val entries = try {
                children(tree, parent)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                failed += tree
                continue
            }
            for (file in entries) {
                if (file.directory) {
                    if (!file.name.startsWith('.')) pending.add(file.id)
                } else if (file.name.endsWith(".mp3", ignoreCase = true)) {
                    val path = pathOf(tree, file.id)
                    if (seen.add(path)) files.add(Mp3Document(tree, file, path))
                }
            }
        }
    }
    return FolderScan(files, failed)
}

private val folderColumns = arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME,
    Document.COLUMN_MIME_TYPE, Document.COLUMN_LAST_MODIFIED, Document.COLUMN_SIZE)

private fun ContentResolver.entries(tree: String, parent: String): List<FolderEntry> {
    val uri = DocumentsContract.buildChildDocumentsUriUsingTree(Uri.parse(tree), parent)
    val cursor = query(uri, folderColumns, null, null, null) ?: error("Папка недоступна")
    return cursor.use {
        val id = it.getColumnIndexOrThrow(Document.COLUMN_DOCUMENT_ID)
        val name = it.getColumnIndexOrThrow(Document.COLUMN_DISPLAY_NAME)
        val type = it.getColumnIndexOrThrow(Document.COLUMN_MIME_TYPE)
        val modified = it.getColumnIndex(Document.COLUMN_LAST_MODIFIED)
        val size = it.getColumnIndex(Document.COLUMN_SIZE)
        buildList {
            while (it.moveToNext()) {
                val dir = it.getString(type) == Document.MIME_TYPE_DIR
                val display = it.getString(name) ?: continue
                if (!dir && (!display.endsWith(".mp3", true) || size >= 0 && !it.isNull(size) && it.getLong(size) == 0L)) continue
                add(FolderEntry(it.getString(id) ?: continue, display, dir, if (modified >= 0) it.getLong(modified) else 0))
            }
        }
    }
}

private fun Mp3Document.toTrack(context: Context): JSONObject? {
    val uri = DocumentsContract.buildDocumentUriUsingTree(Uri.parse(tree), entry.id)
    val reader = MediaMetadataRetriever()
    try {
        reader.setDataSource(context, uri)
        return json("path" to path, "contentUri" to uri.toString(), "displayName" to entry.name,
            "dateAdded" to entry.modifiedMs / 1000L,
            "title" to reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE),
            "artist" to reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST),
            "durationMs" to reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull())
    } catch (_: Exception) {
        return null
    } finally {
        runCatching { reader.release() }
    }
}

internal suspend fun scanMp3Folders(context: Context, trees: List<String>, known: Set<String>): JSONObject {
    val roots = linkedMapOf<String, String>()
    val unavailable = mutableSetOf<String>()
    for (tree in trees) {
        try {
            roots[tree] = DocumentsContract.getTreeDocumentId(Uri.parse(tree))
        } catch (_: Exception) {
            unavailable += tree
        }
    }
    val primary = Environment.getExternalStorageDirectory().absolutePath
    val scan = walkMp3Trees(roots, known, { tree, id ->
        val authority = Uri.parse(tree).authority.orEmpty()
        val path = if (authority == EXTERNAL_DOCUMENTS) documentPath(id, primary) else null
        path ?: DocumentsContract.buildDocumentUri(authority, id).toString()
    }, context.contentResolver::entries)
    val tracks = JSONArray()
    var unreadable = 0
    for (file in scan.files) {
        currentCoroutineContext().ensureActive()
        val row = file.toTrack(context)
        if (row != null) tracks.put(row) else unreadable++
    }
    return json("tracks" to tracks, "granted" to true, "failedTrees" to JSONArray(unavailable + scan.failedTrees),
        "unreadable" to unreadable)
}

internal class Mp3Search(private val model: PlayerModel) {
    private val key = "device_mp3_folders"
    var selection by mutableStateOf(Mp3Scope.decode(model.prefs.getString(key, null)))
        private set
    var failures by mutableStateOf(emptySet<String>())
        private set
    var busy by mutableStateOf(false)
        private set
    var result by mutableStateOf("")
        private set
    var returnTo = ""
    private var task: Job? = null
    private val auto get() = model.options.optBoolean("autoImportMp3")
    private val resolver get() = model.host.contentResolver

    fun scopeLabel() = when {
        !selection.foldersOnly -> "Поиск на всём телефоне"
        selection.trees.isEmpty() -> "Выберите папки для поиска"
        failures.isNotEmpty() -> "Проверьте доступ к папкам · ${failures.size}"
        else -> "Выбрано папок · ${selection.trees.size}"
    }

    fun open() {
        returnTo = model.sheet
        model.sheet = "folders"
    }

    fun addFolder(uri: Uri) {
        try {
            resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (_: SecurityException) {
            model.toast("Не удалось сохранить доступ. Выберите папку на телефоне.")
            return
        }
        update(selection.withFolder(uri.toString()))
    }

    fun removeFolder(tree: String) {
        update(selection.withoutFolder(tree))
        // Removing a scan location must not make tracks already in the library unplayable.
        if (model.lib.songs.none { it.uri.startsWith("$tree/") }) {
            runCatching { resolver.releasePersistableUriPermission(Uri.parse(tree), Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        }
    }

    fun foldersOnly(value: Boolean) = update(selection.copy(foldersOnly = value))

    private fun update(value: Mp3Scope) {
        task?.cancel()
        busy = false
        result = ""
        selection = value
        failures = emptySet()
        model.prefs.edit().putString(key, value.encode()).apply()
        if (auto) watch(true)
    }

    fun watch(enabled: Boolean) {
        val scanner = model.host.scanner
        model.job {
            if (enabled) {
                val folders = if (selection.foldersOnly) selection.trees else emptyList()
                call(json("folders" to JSONArray(folders)), scanner::startWatching)
                scan(automatic = true)
            } else {
                call(action = scanner::stopWatching)
            }
        }
    }

    fun scan(automatic: Boolean = false, fast: Boolean = false) {
        if (automatic && (!auto || task?.isActive == true)) return
        if (!automatic && task?.isActive == true) {
            model.toast("Поиск MP3 уже идёт")
            return
        }
        val selected = selection
        if (selected.foldersOnly && selected.trees.isEmpty()) {
            if (!automatic) model.toast("Сначала выберите папку")
            return
        }
        task = model.job {
            busy = true
            if (!automatic) result = ""
            try {
                val data = when {
                    selected.foldersOnly -> {
                        val library = model.lib
                        withContext(Dispatchers.IO) {
                            val known = library.songs.mapTo(hashSetOf()) { it.path }
                            scanMp3Folders(model.host, selected.trees, known + library.removed)
                        }
                    }
                    fast -> call(action = model.host.scanner::scanMp3)
                    else -> call(action = model.host.scanner::requestPermissionsAndScan)
                }
                currentCoroutineContext().ensureActive()
                if (selected != selection || automatic && !auto) return@job
                if (!data.optBoolean("granted")) {
                    if (!fast) model.toast("Разрешите доступ к аудио или выберите папки для MP3")
                    return@job
                }
                failures = data.list("failedTrees").strings().toSet()
                val count = model.importTracks(data, scanning = true, automatic = automatic).size
                if (!automatic) {
                    val extra = when {
                        failures.isNotEmpty() -> " · Недоступно папок: ${failures.size}. Выберите их заново."
                        data.optInt("unreadable") > 0 -> " · Не удалось прочитать: ${data.optInt("unreadable")}"
                        else -> ""
                    }
                    result = (if (count > 0) "Добавлено MP3 · $count" else "Новых MP3 нет") + extra
                    model.toast(result)
                }
            } finally {
                if (currentCoroutineContext().isActive || task == currentCoroutineContext()[Job]) busy = false
            }
        }
    }
}
