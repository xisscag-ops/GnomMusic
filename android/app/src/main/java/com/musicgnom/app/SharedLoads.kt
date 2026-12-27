package com.musicgnom.app

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async

// Access from the UI thread only. A tile leaving composition must not cancel
// the same decode still awaited by the arriving grid.
internal class SharedLoads<K, V>(private val scope: CoroutineScope) {
    private class Entry<V>(val task: Deferred<V>, var users: Int = 0)
    private val pending = mutableMapOf<K, Entry<V>>()

    suspend fun get(key: K, load: suspend () -> V): V {
        val entry = pending.getOrPut(key) {
            Entry(scope.async(start = CoroutineStart.LAZY) { load() })
        }
        entry.users++
        try {
            return entry.task.await()
        } finally {
            if (--entry.users == 0) {
                pending.remove(key)
                entry.task.cancel()
            }
        }
    }
}
