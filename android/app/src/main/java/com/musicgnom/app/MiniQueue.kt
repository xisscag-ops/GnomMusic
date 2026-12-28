package com.musicgnom.app

import java.util.BitSet
import kotlin.math.sqrt

internal fun miniSide(count: Int, heap: Long): Int {
    val budget = (heap / 8).coerceIn(4L shl 20, 32L shl 20)
    return sqrt(budget / 4.0 / count.coerceAtLeast(1)).toInt().coerceIn(8, 56)
}

internal class MiniQueue(size: Int) {
    private val pending = BitSet(size).apply { set(0, size) }
    fun take(first: Int, last: Int, limit: Int = 12): List<Int> = buildList {
        var index = pending.nextSetBit(first.coerceAtLeast(0))
        while (index in 0..last && size < limit) {
            add(index)
            pending.clear(index)
            index = pending.nextSetBit(index + 1)
        }
        index = pending.nextSetBit(0)
        while (index >= 0 && size < limit) {
            add(index)
            pending.clear(index)
            index = pending.nextSetBit(index + 1)
        }
    }
}
