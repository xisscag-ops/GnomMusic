package com.musicgnom.app

import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test

class SharedLoadsTest {
    @Test fun changingGridDensityKeepsTheSharedDecodeAlive() = runBlocking {
        val loads = SharedLoads<String, Int>(this)
        val result = CompletableDeferred<Int>()
        var decodes = 0
        fun tile() = async(start = CoroutineStart.UNDISPATCHED) {
            loads.get("track") { decodes++; result.await() }
        }
        val leaving = tile()
        val entering = tile()
        leaving.cancelAndJoin()
        result.complete(12)
        assertEquals(12, entering.await())
        assertEquals(1, decodes)
    }

    @Test fun scrollingAwayCancelsUnusedWorkAndReleasesKey() = runBlocking {
        val loads = SharedLoads<String, Int>(this)
        val started = CompletableDeferred<Unit>()
        val stopped = CompletableDeferred<Unit>()
        val tile = launch {
            loads.get("track") {
                started.complete(Unit)
                try { awaitCancellation() } finally { stopped.complete(Unit) }
            }
        }
        withTimeout(2000) {
            started.await()
            tile.cancelAndJoin()
            stopped.await()
            assertEquals(7, loads.get("track") { 7 })
        }
    }
}
