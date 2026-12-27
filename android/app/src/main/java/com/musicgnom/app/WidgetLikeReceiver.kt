package com.musicgnom.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshotFlow
import java.lang.ref.WeakReference
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

internal val Library.likes get() = mixes.firstOrNull { it.id == LIKES }

internal fun Library.toggleLikeFor(trackId: String): Mix? {
    val mix = likes ?: return null
    val key = songs.firstOrNull { it.id == trackId }?.key ?: return null
    return mix.copy(keys = if (key in mix.keys) mix.keys - key else mix.keys + key)
}

/** A private, track-specific action. It also works when playback outlives the activity. */
class WidgetLikeReceiver : BroadcastReceiver() {
    companion object {
        private val model = mutableStateOf<WeakReference<PlayerModel>?>(null)
        internal fun attach(player: PlayerModel) { model.value = WeakReference(player) }
        internal fun detach(player: PlayerModel) {
            if (model.value?.get() === player) model.value = null
        }

        // Called only on a widget worker. Avoid searching the library on every progress tick.
        private var lastLibrary: WeakReference<Library>? = null
        private var lastTrack = ""
        private var lastLiked: Boolean? = null

        @JvmStatic @Synchronized fun liked(context: Context, trackId: String): Boolean? {
            val library = LibraryDb.get(context).load()
            if (lastLibrary?.get() !== library || lastTrack != trackId) {
                val key = library.songs.firstOrNull { it.id == trackId }?.key
                lastLiked = key?.let { it in library.likes?.keys.orEmpty() }
                lastTrack = trackId
                lastLibrary = WeakReference(library)
            }
            return lastLiked
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.data?.takeIf { it.scheme == "gnom-like" }?.schemeSpecificPart ?: return
        val app = context.applicationContext
        if (id.isBlank() || !UserTerms.accepted(app)) return
        val pending = goAsync()
        CoroutineScope(Dispatchers.Main.immediate).launch {
            try {
                // A cold tap and a simultaneous launch must not overwrite one another.
                val player = withTimeout(5000L) {
                    snapshotFlow { model.value?.get()?.let { it to it.ready } }
                        .first { it == null || it.second }?.first
                }
                if (player != null) {
                    player.lib.toggleLikeFor(id)?.let { player.editMix(it) }
                }
                // Follow the live model's queued save or do the cold edit on the same executor.
                withContext(libraryDispatcher) {
                    if (player == null) {
                        val db = LibraryDb.get(app)
                        val library = db.load()
                        library.toggleLikeFor(id)?.let { updated ->
                            db.save(library.copy(mixes = library.mixes.map { if (it.id == LIKES) updated else it }))
                        }
                    }
                    MusicWidgetProvider.refreshNow(app)
                }
            } catch (error: Exception) {
                Log.w("MusicWidget", "Could not update favorites", error)
            } finally {
                pending.finish()
            }
        }
    }
}
