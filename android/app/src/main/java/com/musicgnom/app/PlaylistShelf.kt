package com.musicgnom.app

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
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
import androidx.compose.animation.core.LinearEasing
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

// Older installations only recorded track IDs. Use those totals for albums with
// no direct plays yet, once on upgrade, so edits never reorder the current shelf.
internal fun Library.priorAlbumPlays(listens: Map<String, Int>): Map<String, Long> {
    if (listens.isEmpty()) return emptyMap()
    val byKey = songs.associate { it.key to (listens[it.id] ?: 0) }
    return mixes.associate { album ->
        album.id to album.keys.distinct().sumOf { (byKey[it] ?: 0).toLong() }
    }
}

internal val pinnedAlbums = listOf(FREQUENT, DOWNLOADS, LIKES)

internal fun pinAlbums(albums: List<Mix>) =
    pinnedAlbums.mapNotNull { id -> albums.firstOrNull { it.id == id } } + albums.filterNot { it.id in pinnedAlbums }

internal fun albumsByPlays(manual: List<Mix>, plays: Map<String, Int>, prior: Map<String, Long>) =
    manual.sortedWith(compareByDescending<Mix> { plays[it.id] ?: 0 }
        .thenByDescending { if ((plays[it.id] ?: 0) == 0) prior[it.id] ?: 0L else 0L })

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
        }?.index?.coerceAtLeast(pinnedAlbums.size) ?: target
    }
}

internal fun shelfDestination(open: Boolean, fraction: Float, velocityDp: Float): Boolean = when {
    velocityDp < -400f -> true
    velocityDp > 400f -> false
    open -> fraction > .68f
    else -> fraction >= .32f
}

internal fun shelfPullRequestsFullscreen(open: Boolean, dragDp: Float, velocityDp: Float): Boolean =
    !open && (dragDp >= 32f || velocityDp >= 420f)

internal fun fullscreenHandleReturnsToShelf(dragDp: Float, velocityDp: Float): Boolean =
    dragDp >= 32f || velocityDp >= 420f

@Composable
internal fun rememberShelfHeight(): ShelfHeight {
    val expanded = rememberSaveable { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    return remember { ShelfHeight(expanded, scope) }
}

internal fun shelfProgress(start: Float, delta: Float, distance: Float) =
    (start - delta / distance.coerceAtLeast(1f)).coerceIn(0f, 1f)

internal class ShelfHeight(expanded: MutableState<Boolean>, private val scope: CoroutineScope) {
    var open by expanded
    var showBothRows by mutableStateOf(open)
    var fraction by mutableFloatStateOf(if (open) 1f else 0f)
    private var settling: Job? = null

    fun interrupt() { settling?.cancel() }

    fun settle(toOpen: Boolean, speed: Float = 0f) {
        interrupt()
        open = toOpen
        showBothRows = toOpen
        settling = scope.launch { animateTo(if (toOpen) 1f else 0f, speed) }
    }

    private suspend fun animateTo(goal: Float, speed: Float) {
        animate(
            initialValue = fraction, targetValue = goal,
            initialVelocity = speed.coerceIn(-5f, 5f),
            animationSpec = spring(dampingRatio = 1f, stiffness = 260f, visibilityThreshold = .001f),
        ) { value, _ -> fraction = value.coerceIn(0f, 1f) }
        fraction = goal
    }
}

@Composable
private fun albumHeight(classic: Boolean): Dp = with(LocalDensity.current) {
    (if (classic) 63.dp else 83.dp) + 18.sp.toDp()
}

private val rowGap = 8.dp

@Composable
internal fun ShelfHandle(
    height: ShelfHeight,
    classic: Boolean,
    modifier: Modifier,
    canEnterFullscreen: Boolean = true,
    onEnterFullscreen: () -> Unit = {},
) {
    val density = LocalDensity.current
    val distance = with(density) { (albumHeight(classic) + rowGap).toPx() }
    val label = if (height.open) "Свернуть плейлисты в один ряд" else "Развернуть плейлисты в два ряда"
    val dragDistance = remember { mutableFloatStateOf(0f) }
    // Read the fraction in layout. No coroutine or recomposition between touch and placement.
    val dragState = rememberDraggableState { delta ->
        dragDistance.floatValue += delta
        height.fraction = shelfProgress(height.fraction, delta, distance)
        // Unfold on the first upward drag. Commit the reverse movement only on release.
        if (height.fraction > 0f && !height.open) height.showBothRows = true
    }
    Box(modifier.height(48.dp)
        .semantics {
            contentDescription = label
            if (canEnterFullscreen) customActions = listOf(CustomAccessibilityAction("Развернуть плеер на весь экран") {
                onEnterFullscreen()
                true
            })
        }
        .draggable(dragState, Orientation.Vertical,
            onDragStarted = { height.interrupt(); dragDistance.floatValue = 0f },
            onDragStopped = { velocity ->
                val velocityDp = velocity / density.density
                if (canEnterFullscreen && shelfPullRequestsFullscreen(height.open,
                        dragDistance.floatValue / density.density, velocityDp)) {
                    height.settle(false)
                    onEnterFullscreen()
                } else {
                    height.settle(shelfDestination(height.open, height.fraction, velocityDp), -velocity / distance)
                }
            })
        .clickable(interactionSource = null, indication = null, role = Role.Button, onClickLabel = label) { height.settle(!height.open) },
        contentAlignment = Alignment.Center) {
        Box(Modifier.padding(horizontal = 6.dp).widthIn(max = 76.dp).fillMaxWidth().height(4.dp)
            .background(Color.White, RoundedCornerShape(2.dp)))
    }
}

@Composable
internal fun FullscreenShelfHandle(modifier: Modifier = Modifier, onShowPlaylists: () -> Unit) {
    val density = LocalDensity.current
    val dragDistance = remember { mutableFloatStateOf(0f) }
    val dragState = rememberDraggableState { dragDistance.floatValue += it }
    Box(
        modifier.size(width = 72.dp, height = 48.dp)
            .semantics {
                contentDescription = "Показать плейлисты"
                stateDescription = "Потяните вниз или нажмите"
            }
            .draggable(dragState, Orientation.Vertical,
                onDragStarted = { dragDistance.floatValue = 0f },
                onDragStopped = { velocity ->
                    if (fullscreenHandleReturnsToShelf(dragDistance.floatValue / density.density,
                            velocity / density.density)) onShowPlaylists()
                })
            .clickable(interactionSource = null, indication = null, role = Role.Button,
                onClickLabel = "Показать плейлисты", onClick = onShowPlaylists),
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.padding(horizontal = 6.dp).width(56.dp).height(4.dp)
            .background(Color.White, RoundedCornerShape(2.dp)))
    }
}

// The grid fills columns top to bottom. In one row, column k occupies slots 2k and 2k+1.
// Work relative to the first visible column, so a scrolled shelf never flies off screen.
internal data class ShelfMotion(val dx: Float, val dy: Float, val opacity: Float)

internal fun shelfMotion(index: Int, first: Int, unfolded: Float, pitch: Float, rowPitch: Float): ShelfMotion {
    fun ease(t: Float): Float {
        val x = t.coerceIn(0f, 1f)
        return x * x * (3f - 2f * x)
    }
    val column = index / 2 - first / 2
    val closing = 1f - unfolded
    val spread = ease(closing / .46f)
    if (index % 2 == 0) return ShelfMotion(column * pitch * spread, 0f, 1f)
    // Let the lower tiles dip behind the edge before they rise into the newly opened gaps.
    val exit = ease(closing / .35f)
    val rise = ease((closing - .46f) / .54f)
    val dx = (column + 1) * pitch * ease((closing - .35f) / .11f)
    return ShelfMotion(dx, rowPitch * (.16f * exit * (1f - rise) - rise), 1f - exit + rise)
}

private enum class ShelfGesture { PASS, PULL, MOVE }

@Composable
internal fun ShelfAlbums(m: PlayerModel, classic: Boolean, height: ShelfHeight) {
    val adding = m.adding
    // Keep every grid slot, including the read-only history, when switching modes.
    val mixes = m.shelfMixes
    val auto = m.autoAlbums
    val list = rememberLazyGridState()
    val order = mixes.map { it.id }
    // At the left edge, show the new leader instead of following the old leader's key.
    LaunchedEffect(order) {
        if (auto && list.firstVisibleItemIndex == 0 && list.firstVisibleItemScrollOffset == 0 && !list.isScrollInProgress) {
            list.requestScrollToItem(0)
        }
    }
    val unfolded = animateFloatAsState(if (height.showBothRows) 1f else 0f,
        animationSpec = tween(360, easing = LinearEasing), label = "shelfUnfold")
    val rows by remember(height, unfolded) {
        derivedStateOf { if (height.showBothRows || unfolded.value > 0f) 2 else 1 }
    }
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
    val gestures = if (adding) Modifier else Modifier.pointerInput(list, classic, rows, order, auto) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            if (unfolded.value > 0f && unfolded.value < 1f) return@awaitEachGesture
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
            } ?: if (auto || id in pinnedAlbums) ShelfGesture.PASS else ShelfGesture.MOVE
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
                    val visible = (tileHeight + bottom).roundToPx() + (rowPitch * height.fraction).roundToInt()
                    layout(grid.width, visible.coerceIn(constraints.minHeight, constraints.maxHeight)) {
                        grid.placeRelative(0, 0)
                    }
                },
            verticalArrangement = Arrangement.spacedBy(rowGap),
            contentPadding = if (classic) PaddingValues(horizontal = 10.dp) else PaddingValues(bottom = bottom),
            horizontalArrangement = Arrangement.spacedBy(spacing),
        ) {
            itemsIndexed(mixes, key = { _, mix -> mix.id }) { index, mix ->
                val readOnly = adding && mix.id == FREQUENT
                val shift = if (drag == null) 0 else albumShift(index, drag.from, drag.target)
                val shiftBy = albumOffset(index, shift, rows, pitch, rowPitch)
                val duration = if (drag == null) 0 else 130
                val dx by animateFloatAsState(shiftBy.x, tween(duration), label = "shelfColumn")
                val dy by animateFloatAsState(shiftBy.y, tween(duration), label = "shelfRow")
                // Layer offsets own the row change. Lazy placement animation would replay it on collapse.
                Box(Modifier.graphicsLayer {
                    val motion = if (rows == 2 && unfolded.value < 1f) {
                        shelfMotion(index, list.firstVisibleItemIndex, unfolded.value, pitch, rowPitch)
                    } else null
                    alpha = if (drag?.id == mix.id) 0f else (motion?.opacity ?: 1f) * if (readOnly) .45f else 1f
                    translationX = dx + (motion?.dx ?: 0f)
                    translationY = dy + (motion?.dy ?: 0f) +
                        if (pulling == mix.id) pull.coerceAtMost(threshold) * .55f else 0f
                }) {
                    ShelfTile(m, mix, classic, Modifier
                        .semantics {
                            if (!adding) {
                                customActions = buildList {
                                    add(CustomAccessibilityAction("Настройки плейлиста") { m.openMixSettings(mix.id); true })
                                    if (!auto && index > pinnedAlbums.size) add(CustomAccessibilityAction("Переместить на позицию назад") { m.moveMix(mix.id, -1); true })
                                    if (!auto && mix.id !in pinnedAlbums && index < mixes.lastIndex) add(CustomAccessibilityAction("Переместить на позицию вперёд") { m.moveMix(mix.id, 1); true })
                                }
                            }
                        }
                        .clickable(enabled = !readOnly) {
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

internal fun listenCountLabel(count: Int): String {
    val noun = when {
        count % 100 in 11..14 -> "прослушиваний"
        count % 10 == 1 -> "прослушивание"
        count % 10 in 2..4 -> "прослушивания"
        else -> "прослушиваний"
    }
    return "$count $noun"
}

@Composable
internal fun playlistRows(m: PlayerModel, mix: Mix?): List<Song> {
    val library = m.lib
    // Browsing another playlist must not reshuffle the queue that is playing.
    if (m.shuffled && library.selected == mix?.id.orEmpty() && (mix == null || mix.keys.isNotEmpty())) {
        return m.feed
    }
    return remember(library.songs, mix?.keys) { library.tracksFor(mix) }
}

@Composable
internal fun PlaylistTracks(m: PlayerModel, mix: Mix) {
    val p = LocalPalette.current
    val songs = playlistRows(m, mix)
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
                        Column(Modifier.weight(1f)) {
                            Text(song.title, color = if (active) p.accent else p.textLight,
                                style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium,
                                maxLines = 2, overflow = TextOverflow.Ellipsis)
                            if (mix.id == FREQUENT) {
                                m.listens[song.id]?.let { count ->
                                    Text(listenCountLabel(count), color = p.textMuted,
                                        style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        }
                        if (song.seconds > 0) Text(formatDuration(song.seconds), color = p.textMuted,
                            style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
    }
}
