package com.musicgnom.app

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridLayoutInfo
import androidx.compose.foundation.lazy.grid.LazyHorizontalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import kotlin.math.roundToInt
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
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
import kotlinx.coroutines.launch
import androidx.compose.ui.graphics.StrokeCap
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

internal fun albumOffset(index: Int, shift: Int, rows: Int, pitch: Float, rowPitch: Float): Offset {
    val destination = index + shift
    return Offset((destination / rows - index / rows) * pitch, (destination % rows - index % rows) * rowPitch)
}

private class AlbumDrag(val id: String, val from: Int, val start: Offset, val grab: Offset) {
    var finger by mutableStateOf(start)
    var target by mutableIntStateOf(from)

    fun move(point: Offset, layout: LazyGridLayoutInfo) {
        finger = point
        val center = point - grab
        target = layout.visibleItemsInfo.minByOrNull {
            val dx = it.offset.x + layout.beforeContentPadding + it.size.width / 2f - center.x
            val dy = it.offset.y + it.size.height / 2f - center.y
            dx * dx + dy * dy
        }?.index ?: target
    }
}

internal fun shelfDestination(open: Boolean, fraction: Float, velocityDp: Float): Boolean = when {
    velocityDp < -400f -> true
    velocityDp > 400f -> false
    open -> fraction > .68f
    else -> fraction >= .32f
}

@Composable
internal fun rememberShelfHeight(): ShelfHeight {
    val expanded = rememberSaveable { mutableStateOf(false) }
    val height = remember { ShelfHeight(expanded) }
    val dragging by remember { derivedStateOf { height.drag >= 0f } }
    LaunchedEffect(expanded.value, dragging) {
        if (dragging) {
            snapshotFlow { height.drag }.collect { if (it >= 0f) height.motion.snapTo(it) }
        } else {
            height.motion.animateTo(if (expanded.value) 1f else 0f, tween(230, easing = FastOutSlowInEasing))
        }
    }
    return height
}

internal class ShelfHeight(private val expanded: MutableState<Boolean>) {
    var open by expanded
    val motion = Animatable(if (open) 1f else 0f)
    var drag by mutableFloatStateOf(-1f)
}

@Composable
private fun albumHeight(classic: Boolean): Dp = with(LocalDensity.current) {
    (if (classic) 63.dp else 83.dp) + 18.sp.toDp()
}

private val rowGap = 8.dp

@Composable
internal fun ShelfHandle(height: ShelfHeight, classic: Boolean, modifier: Modifier) {
    val density = LocalDensity.current
    val distance = with(density) { (albumHeight(classic) + rowGap).toPx() }
    val label = if (height.open) "Свернуть плейлисты в один ряд" else "Развернуть плейлисты в два ряда"
    val dragState = rememberDraggableState { delta ->
        val start = if (height.drag < 0f) height.motion.value else height.drag
        height.drag = (start - delta / distance).coerceIn(0f, 1f)
    }
    Box(modifier.height(if (classic) 34.dp else 48.dp)
        .semantics { contentDescription = label }
        .draggable(dragState, Orientation.Vertical,
            onDragStarted = { height.drag = height.motion.value },
            onDragStopped = { velocity ->
                height.open = shelfDestination(height.open, height.drag, velocity / density.density)
                height.drag = -1f
            })
        .clickable(role = Role.Button, onClickLabel = label) { height.open = !height.open },
        contentAlignment = Alignment.Center) {
        Box(Modifier.padding(horizontal = 6.dp).widthIn(max = 76.dp).fillMaxWidth().height(4.dp)
            .background(Color.White, RoundedCornerShape(2.dp)))
    }
}

private enum class ShelfGesture { PASS, PULL, MOVE }

@Composable
internal fun ShelfAlbums(m: PlayerModel, classic: Boolean, height: ShelfHeight) {
    val adding = m.adding
    val mixes = if (adding) m.lib.mixes else m.shelfMixes
    val list = rememberLazyGridState()
    val rows by remember(height) { derivedStateOf { if (height.motion.value > 0f) 2 else 1 } }
    val tileHeight = albumHeight(classic)
    val rowPitch = with(LocalDensity.current) { (tileHeight + rowGap).toPx() }
    val bottom = if (classic) 0.dp else 4.dp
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
    val gestures = if (adding) Modifier else Modifier.pointerInput(list, classic, rows, mixes.map { it.id }) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val layout = list.layoutInfo
            val x = down.position.x - layout.beforeContentPadding
            val item = layout.visibleItemsInfo.firstOrNull {
                insideCell(x, down.position.y, it.offset.x, it.offset.y, it.size.width, it.size.height)
            }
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
                Offset(x - item.offset.x - item.size.width / 2f,
                    down.position.y - item.offset.y - item.size.height / 2f)) else null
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
        LazyHorizontalGrid(
            rows = GridCells.Fixed(rows),
            state = list,
            modifier = Modifier.fillMaxWidth().clipToBounds()
                .layout { measurable, constraints ->
                    // Measure full tiles and reveal the second row without squeezing the artwork.
                    val full = (tileHeight * rows + rowGap * (rows - 1) + bottom).roundToPx()
                    val grid = measurable.measure(constraints.copy(minHeight = full, maxHeight = full))
                    val visible = (tileHeight + bottom).roundToPx() + (rowPitch * height.motion.value).roundToInt()
                    layout(grid.width, visible.coerceIn(constraints.minHeight, constraints.maxHeight)) {
                        grid.placeRelative(0, 0)
                    }
                },
            verticalArrangement = Arrangement.spacedBy(rowGap),
            contentPadding = if (classic) PaddingValues(horizontal = 10.dp) else PaddingValues(bottom = bottom),
            horizontalArrangement = Arrangement.spacedBy(spacing),
        ) {
            itemsIndexed(mixes, key = { _, mix -> mix.id }) { index, mix ->
                val shift = if (drag == null) 0 else albumShift(index, drag.from, drag.target)
                val shiftBy = albumOffset(index, shift, rows, pitch, rowPitch)
                val duration = if (drag == null) 0 else 130
                val dx by animateFloatAsState(shiftBy.x, tween(duration), label = "shelfColumn")
                val dy by animateFloatAsState(shiftBy.y, tween(duration), label = "shelfRow")
                // A drag already previews the new positions. Don't replay it after the drop.
                val placement = if (drag == null) Modifier.animateItem(
                    fadeInSpec = null, placementSpec = tween(200), fadeOutSpec = null
                ) else Modifier
                Box(placement.graphicsLayer {
                    alpha = if (drag?.id == mix.id) 0f else 1f
                    translationX = dx
                    translationY = dy + if (pulling == mix.id) pull.coerceAtMost(threshold) * .55f else 0f
                }) {
                    ShelfTile(m, mix, classic, Modifier
                        .semantics {
                            if (!adding) {
                                customActions = buildList {
                                    add(CustomAccessibilityAction("Настройки плейлиста") { m.openMixSettings(mix.id); true })
                                    if (index > 0) add(CustomAccessibilityAction("Переместить на позицию назад") { m.moveMix(mix.id, -1); true })
                                    if (index < mixes.lastIndex) add(CustomAccessibilityAction("Переместить на позицию вперёд") { m.moveMix(mix.id, 1); true })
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
                translationX = drag.finger.x - drag.grab.x - size.width / 2f
                translationY = drag.finger.y - drag.grab.y - rowPitch / 2f + rowGap.toPx() / 2f - 10.dp.toPx()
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
private fun ListEdgeButton(first: Boolean, enabled: Boolean, jump: () -> Unit) {
    val p = LocalPalette.current
    IconButton(onClick = jump, enabled = enabled, modifier = Modifier.semantics {
        contentDescription = if (first) "К первому треку" else "К последнему треку"
    }) {
        Canvas(Modifier.size(22.dp).graphicsLayer { rotationZ = if (first) 0f else 180f }) {
            val ink = if (enabled) p.accent else p.textMuted.copy(.35f)
            val u = size.width / 22f
            fun line(x: Int, y: Int, x2: Int, y2: Int) =
                drawLine(ink, Offset(x*u, y*u), Offset(x2*u, y2*u), 2*u, StrokeCap.Round)
            line(4, 3, 18, 3)
            line(5, 13, 11, 7)
            line(11, 7, 17, 13)
            line(11, 7, 11, 19)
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
    val scope = rememberCoroutineScope()
    val canGoUp by remember(state) { derivedStateOf { state.canScrollBackward } }
    val canGoDown by remember(state) { derivedStateOf { state.canScrollForward } }
    Column(Modifier.fillMaxSize().glassFeedCard(p).padding(horizontal = 10.dp, vertical = 6.dp)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(mix.name, Modifier.weight(1f).padding(start = 6.dp), style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold, color = p.textLight, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(songs.size.toString(), color = p.accent, style = MaterialTheme.typography.labelLarge)
            if (canGoUp || canGoDown) {
                ListEdgeButton(first = true, enabled = canGoUp) { scope.launch { state.scrollToItem(0) } }
                ListEdgeButton(first = false, enabled = canGoDown) {
                    scope.launch { state.scrollToItem(songs.lastIndex.coerceAtLeast(0)) }
                }
            }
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
