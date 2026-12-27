package com.musicgnom.app

// Engine.shuffle pins one chosen track. When shuffling a tail
// with no pinned track, choose that slot randomly as well.
private fun permutation(size: Int) = Engine.shuffle(size, kotlin.random.Random.nextInt(size))

@JvmOverloads
internal fun <T : Any> freshQueue(
    base: List<T>, start: Int, previous: T? = null, random: (Int) -> IntArray = ::permutation,
): List<T> {
    if (base.size < 2) return base
    val active = base[start]
    val next = base[(start + 1) % base.size]
    // With only three songs, pinning the previous one would force the entire playlist.
    val pin = previous?.takeIf { base.size > 3 && it != active && it != next && it in base }
    val tail = base.filter { it != active && it != pin }
    val order = random(tail.size)
    if (order.size > 1 && tail[order[0]] == next) {
        val swap = kotlin.random.Random.nextInt(1, order.size)
        val first = order[0]
        order[0] = order[swap]
        order[swap] = first
    }
    return buildList(base.size) {
        add(active)
        for (i in order) add(tail[i])
        if (pin != null) add(pin)
    }
}

internal fun List<Song>.inQueueOrder(ids: List<String>): List<Song>? {
    if (size != ids.size || ids.isEmpty()) return null
    val remaining = associateByTo(HashMap()) { it.id }
    return ids.map { remaining.remove(it) ?: return null }
}

internal fun Library.tracksFor(mix: Mix?): List<Song> {
    if (mix == null) return songs
    val byKey = songs.associateBy { it.key }
    return mix.keys.mapNotNull { byKey[it] }.distinctBy { it.id }
}

// The widget can start the service before an activity exists. Use the same
// playlist resolution as the deck, including the computed listening history.
internal fun Library.savedTracks(listens: Map<String, *>): List<Song> {
    val mix = if (selected == FREQUENT) {
        frequentMix(songs, listens.mapValues { it.value as? Int ?: 0 })
    } else mixes.find { it.id == selected }
    return tracksFor(mix).ifEmpty { songs }
}

// The next cover is already visible while swiping across the end of the deck.
// Keep it and the track we can go back to when starting the next round.
internal fun <T> nextRound(queue: List<T>): List<T> {
    if (queue.size < 4) return queue
    return buildList(queue.size) {
        add(queue.last())
        add(queue.first())
        addAll(queue.subList(1, queue.lastIndex).shuffled())
    }
}
