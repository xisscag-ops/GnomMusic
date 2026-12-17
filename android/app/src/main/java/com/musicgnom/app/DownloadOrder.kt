package com.musicgnom.app

import android.content.ContentResolver
import android.provider.MediaStore
import java.io.File

internal fun Mix.withImportedKeys(newKeys: List<String>, addToDownloads: Boolean): Mix =
    if (id == DOWNLOADS && addToDownloads) copy(keys = (newKeys + keys).distinct()) else this

// Keep manual playlist order and missing cloud keys. Only Downloads is chronological.
internal fun Library.newestDownloads(): Library {
    val dates = songs.associate { it.key to it.addedMs }
    val ordered = mixes.map { mix ->
        if (mix.id != DOWNLOADS) mix
        else mix.copy(keys = mix.keys.sortedByDescending { dates[it] ?: 0L })
    }
    return if (ordered == mixes) this else copy(mixes = ordered)
}

// Older databases did not retain DATE_ADDED. Resolve all old MediaStore IDs in one query.
internal fun Library.withDownloadDates(resolver: ContentResolver): Library {
    if (songs.none { it.addedMs == 0L }) return newestDownloads()
    val dates = HashMap<String, Long>()
    val collection = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
    if (songs.any { it.addedMs == 0L && it.uri.startsWith(collection.toString()) }) {
        try {
            resolver.query(collection, arrayOf(MediaStore.Audio.Media._ID, MediaStore.Audio.Media.DATE_ADDED),
                null, null, null)?.use { cursor ->
                while (cursor.moveToNext()) dates[cursor.getString(0)] = cursor.getLong(1) * 1000L
            }
        } catch (_: SecurityException) {
            // Access may be limited to individual files selected by the user.
        } catch (_: IllegalArgumentException) {
            // Some document providers do not expose DATE_ADDED.
        }
    }
    val dated = songs.map { song ->
        if (song.addedMs != 0L) song else {
            val date = if (song.uri.startsWith("$collection/")) dates[song.uri.substringAfterLast('/')] else null
            val stamp = date?.takeIf { it > 0 } ?: runCatching { File(song.path).lastModified() }.getOrDefault(0L)
            song.copy(addedMs = if (stamp > 0) stamp else -1L)
        }
    }
    return copy(songs = dated).newestDownloads()
}
