package com.musicgnom.app

import android.graphics.Bitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

internal data class BakedCover(
    val path: String = "",
    val searched: Boolean = false,
    val retry: Boolean = false,
    val created: Boolean = false,
)

// Both the player and the library worker can request the same song. Join the work before
// touching the retriever, the network or the on-disk miss marker. Enter on the UI thread.
internal class CoverLoader(private val model: PlayerModel) {
    private val baked = SharedLoads<Pair<Song, Boolean>, BakedCover>(model.scope)
    private val transient = SharedLoads<Pair<Song, Boolean>, Bitmap?>(model.scope)
    private val requests = Semaphore(2)
    private val plugin get() = model.host.covers
    private val filesDir get() = model.host.filesDir
    private fun onlineEnabled() = model.options.optBoolean("onlineCovers") && !model.options.optBoolean("noCovers")

    suspend fun query(song: Song) = withContext(Dispatchers.IO) {
        coverQuery(song.title, song.seconds, plugin.readTrackTags(song.path, song.uri))
    }

    suspend fun bake(song: Song, online: Boolean, background: Boolean = false): BakedCover =
        baked.get(song to online) {
            val id = song.id
            val local = withContext(Dispatchers.IO) {
                val file = CoverArtPlugin.existingCoverFile(filesDir, id, song.title, true)
                when {
                    file != null -> BakedCover(file.absolutePath)
                    CoverArtPlugin.isKnownMiss(filesDir, id, online) -> BakedCover()
                    else -> plugin.bakeFromLocal(id, song.title, song.path, song.uri)
                        .takeIf { it.isNotBlank() }?.let { BakedCover(it, created = true) }
                }
            }
            if (local != null) return@get local
            if (online && !background) delay(260)
            val result = if (online && onlineEnabled()) requests.withPermit {
                val input = query(song)
                if (!onlineEnabled()) return@withPermit BakedCover()
                val found = model.catalog.coverOptions(input)
                val path = found.options.firstUsable { url ->
                    if (!onlineEnabled()) return@firstUsable null
                    withContext(Dispatchers.IO) {
                        plugin.bakeFromUrl(id, url, false).takeIf { it.isNotBlank() }
                    }
                }
                // A failed download or a partial response must not block a later online attempt.
                val retry = path == null && (!found.complete || found.options.isNotEmpty())
                BakedCover(path.orEmpty(), searched = true, retry = retry, created = path != null)
            } else BakedCover()
            if (result.path.isBlank()) withContext(Dispatchers.IO) {
                CoverArtPlugin.markMiss(filesDir, id, result.searched && !result.retry)
            }
            result
        }

    suspend fun ephemeral(song: Song, online: Boolean): Bitmap? =
        transient.get(song to online) {
            val local = withContext(Dispatchers.IO) {
                plugin.loadEphemeralBitmap(song.path, song.uri, null, 720)
            }
            if (local != null || !online) return@get local
            delay(320)
            requests.withPermit {
                val input = query(song)
                if (!onlineEnabled()) return@withPermit null
                model.catalog.coverOptions(input).options.firstUsable { url ->
                    if (onlineEnabled()) download(url) else null
                }
            }
        }

    suspend fun download(url: String): Bitmap? = withContext(Dispatchers.IO) {
        plugin.loadEphemeralBitmap(null, null, url, 720)
    }
}
