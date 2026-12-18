package com.musicgnom.app

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import kotlinx.coroutines.isActive
import kotlin.math.abs

internal fun shelfOrder(mixes: List<Mix>, frequent: Mix, slot: Int): List<Mix> =
    mixes.toMutableList().apply { add(slot.coerceIn(0, size), frequent) }

internal fun reorderShelf(mixes: List<Mix>, id: String, to: Int): List<Mix> {
    val from = mixes.indexOfFirst { it.id == id }
    if (from == -1 || to !in mixes.indices || from == to) return mixes
    return mixes.toMutableList().apply { add(to, removeAt(from)) }
}

internal fun albumShift(index: Int, from: Int, to: Int): Int = when {
    index > from && index <= to -> -1
    index < from && index >= to -> 1
    else -> 0
}

private class AlbumDrag(val id: String, val from: Int, val start: Offset, val grabX: Float) {
    var finger by mutableStateOf(start)
    var target by mutableIntStateOf(from)

    fun move(point: Offset, layout: LazyListLayoutInfo) {
        finger = point
        target = layout.visibleItemsInfo.minByOrNull {
            abs(it.offset + layout.beforeContentPadding + it.size / 2f - point.x + grabX)
        }?.index ?: target
    }
}

private enum class ShelfGesture { PASS, PULL, MOVE }

@Composable
internal fun ShelfAlbums(m: PlayerModel, classic: Boolean) {
    val adding = m.adding
    val mixes = if (adding) m.lib.mixes else m.shelfMixes
    val list = rememberLazyListState()
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    var moving by remember { mutableStateOf<AlbumDrag?>(null) }
    var pulling by remember { mutableStateOf<String?>(null) }
    var pull by remember { mutableFloatStateOf(0f) }
    val threshold = with(density) { 30.dp.toPx() }
    val width = if (classic) 82.dp else 80.dp
    val spacing = if (classic) 9.dp else 12.dp
    val pitch = with(density) { (width + spacing).toPx() }

    // Keep the recognizer outside the lazy items. The original tile can scroll off-screen.
    val gestures = if (adding) Modifier else Modifier.pointerInput(list, classic, mixes.map { it.id }) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val layout = list.layoutInfo
            val x = down.position.x - layout.beforeContentPadding
            val item = layout.visibleItemsInfo.firstOrNull { x >= it.offset && x < it.offset + it.size }
                ?: return@awaitEachGesture
            val id = item.key as String
            val mode = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                var result = ShelfGesture.PASS
                while (true) {
                    val change = awaitPointerEvent(PointerEventPass.Initial).changes.singleOrNull() ?: break
                    if (change.isConsumed || !change.pressed) break
                    val delta = change.position - down.position
                    if (delta.getDistance() <= viewConfiguration.touchSlop) continue
                    if (delta.y > abs(delta.x)) result = ShelfGesture.PULL
                    break
                }
                result
            } ?: ShelfGesture.MOVE
            if (mode == ShelfGesture.PASS) return@awaitEachGesture
            val drag = if (mode == ShelfGesture.MOVE) AlbumDrag(id, item.index, down.position,
                x - item.offset - item.size / 2f) else null
            try {
                if (drag != null) {
                    moving = drag
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                } else pulling = id
                var event = if (drag == null) currentEvent else awaitPointerEvent(PointerEventPass.Initial)
                while (true) {
                    val change = event.changes.singleOrNull() ?: break
                    if (change.isConsumed || change.id != down.id) break
                    change.consume()
                    if (drag != null) drag.move(change.position, list.layoutInfo)
                    else {
                        val distance = (change.position.y - down.position.y).coerceAtLeast(0f)
                        if (pull < threshold && distance >= threshold) {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        }
                        pull = distance
                    }
                    if (!change.pressed) {
                        if (drag != null && drag.from != drag.target) {
                            list.requestScrollToItem(list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset)
                            m.placeMix(id, drag.target)
                        } else if (drag == null && pull >= threshold) m.openMixSettings(id)
                        break
                    }
                    event = awaitPointerEvent(PointerEventPass.Initial)
                }
            } finally {
                moving = null
                pulling = null
                pull = 0f
            }
        }
    }

    val drag = moving
    LaunchedEffect(drag) {
        if (drag == null) return@LaunchedEffect
        val edge = with(density) { 44.dp.toPx() }
        val speed = with(density) { 360.dp.toPx() }
        var last = withFrameNanos { it }
        while (isActive) {
            val now = withFrameNanos { it }
            val dt = (now - last).coerceAtMost(50_000_000L) / 1e9f
            last = now
            val x = drag.finger.x
            val end = list.layoutInfo.viewportSize.width
            val direction = when {
                x < edge -> (x - edge) / edge
                x > end - edge -> (x - end + edge) / edge
                else -> 0f
            }
            if (direction != 0f && abs(drag.finger.x - drag.start.x) > edge / 5f) {
                list.scrollBy(direction.coerceIn(-1f, 1f) * speed * dt)
                drag.move(drag.finger, list.layoutInfo)
            }
        }
    }

    Box(Modifier.fillMaxWidth().then(gestures)) {
        LazyRow(
            state = list,
            contentPadding = if (classic) PaddingValues(horizontal = 10.dp) else PaddingValues(bottom = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(spacing),
        ) {
            itemsIndexed(mixes, key = { _, mix -> mix.id }) { index, mix ->
                val shift = if (drag == null) 0 else albumShift(index, drag.from, drag.target)
                val offset by animateFloatAsState(shift * pitch, tween(if (drag == null) 0 else 130), label = "shelfSlot")
                Box(Modifier.graphicsLayer {
                    alpha = if (drag?.id == mix.id) 0f else 1f
                    translationX = offset
                    translationY = if (pulling == mix.id) pull.coerceAtMost(threshold) * .55f else 0f
                }) {
                    ShelfTile(m, mix, classic, Modifier
                        .semantics {
                            if (!adding) {
                                customActions = buildList {
                                    add(CustomAccessibilityAction("Настройки плейлиста") { m.openMixSettings(mix.id); true })
                                    if (index > 0) add(CustomAccessibilityAction("Переместить влево") { m.moveMix(mix.id, -1); true })
                                    if (index < mixes.lastIndex) add(CustomAccessibilityAction("Переместить вправо") { m.moveMix(mix.id, 1); true })
                                }
                            }
                        }
                        .clickable {
                            if (adding) m.song?.let { m.include(mix, it) }
                            else m.browsingId = mix.id
                        })
                    if (pulling == mix.id) {
                        Box(Modifier.matchParentSize().clip(RoundedCornerShape(12.dp))
                            .background(LocalPalette.current.ink.copy(.84f)), contentAlignment = Alignment.Center) {
                            val p = LocalPalette.current
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                IconGear15(if (pull >= threshold) p.accent else p.textSoft, p.ink)
                                Text(if (pull >= threshold) "Отпустите" else "Вниз ↓",
                                    style = MaterialTheme.typography.labelSmall, color = p.textSoft)
                            }
                        }
                    }
                }
            }
        }
        if (drag != null) {
            Box(Modifier.graphicsLayer {
                translationX = drag.finger.x - drag.grabX - size.width / 2f
                translationY = drag.finger.y - drag.start.y - 10.dp.toPx()
                scaleX = 1.08f
                scaleY = 1.08f
                shadowElevation = 10.dp.toPx()
                shape = RoundedCornerShape(14.dp)
            }.clearAndSetSemantics {}) {
                mixes.firstOrNull { it.id == drag.id }?.let { ShelfTile(m, it, classic, Modifier) }
            }
        }
    }
}

@Composable
internal fun PlaylistTracks(m: PlayerModel, mix: Mix) {
    val p = LocalPalette.current
    val library = m.lib.songs
    val byKey = remember(library) { library.associateBy { it.key } }
    val songs = remember(byKey, mix.keys) { mix.keys.mapNotNull { byKey[it] }.distinctBy { it.id } }
    val current = m.song?.id
    val state = rememberLazyListState(initialFirstVisibleItemIndex = remember {
        songs.indexOfFirst { it.id == current }.coerceAtLeast(0)
    })
    Column(Modifier.fillMaxSize().glassFeedCard(p).padding(horizontal = 10.dp, vertical = 6.dp)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(mix.name, Modifier.weight(1f).padding(start = 6.dp), style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold, color = p.textLight, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(songs.size.toString(), color = p.accent, style = MaterialTheme.typography.labelLarge)
            IconButton({ m.browsingId = "" }, Modifier.semantics { contentDescription = "Вернуться к плееру" }) {
                Text("✕", style = MaterialTheme.typography.titleMedium, color = p.textSoft)
            }
        }
        if (songs.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(if (mix.id == FREQUENT) "Здесь появятся треки, которые вы часто слушаете"
                    else "В плейлисте пока нет доступных треков", color = p.textMuted)
            }
        } else {
            LazyColumn(Modifier.weight(1f), state = state, contentPadding = PaddingValues(bottom = 6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)) {
                itemsIndexed(songs, key = { _, song -> song.id }) { index, song ->
                    val active = song.id == current
                    val art by gridCover(m, song)
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(RoundedCornerShape(12.dp))
                            .background(if (active) p.accent.copy(.18f) else p.well)
                            .semantics { selected = active }
                            .clickable { m.select(mix.id, song) }
                            .padding(horizontal = 9.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(Modifier.size(36.dp).clip(RoundedCornerShape(7.dp)).background(p.surface),
                            contentAlignment = Alignment.Center) {
                            if (art != null) Image(art!!, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                            else Text((index + 1).toString(), color = if (active) p.accent else p.textMuted,
                                style = MaterialTheme.typography.labelLarge)
                        }
                        Text(song.title, Modifier.weight(1f), color = if (active) p.accent else p.textLight,
                            style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium,
                            maxLines = 2, overflow = TextOverflow.Ellipsis)
                        if (song.seconds > 0) Text(formatDuration(song.seconds), color = p.textMuted,
                            style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
    }
}
