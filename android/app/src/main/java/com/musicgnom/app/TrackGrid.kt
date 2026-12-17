package com.musicgnom.app

import androidx.compose.animation.*
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.keyframes
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.lerp
import androidx.compose.animation.core.SeekableTransitionState
import androidx.compose.animation.core.rememberTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.hypot

internal fun gridPinch(dx: Float, dy: Float, x: Float, y: Float, threshold: Float, grid: Boolean): Boolean {
    val span = hypot(dx, dy)
    if (span < (if (grid) threshold / 2f else threshold) || dx * x + dy * y <= 0f) return false
    val change = hypot(x, y) - span
    val required = maxOf(threshold, span * .17f)
    return if (grid) change >= required else change <= -required
}

// Full travel corresponds to halving the original span or doubling it on return.
internal fun pinchFraction(start: Float, span: Float, threshold: Float, grid: Boolean): Float {
    if (start < (if (grid) threshold / 2f else threshold)) return 0f
    val distance = if (grid) span - start else start - span
    val travel = maxOf(2f * threshold, if (grid) start else start * .5f)
    return (distance / travel).coerceIn(0f, 1f)
}

internal enum class ZoomPath { GRID, FULL }

internal fun zoomPath(grid: Boolean, expanded: Boolean, spread: Boolean): ZoomPath? = when {
    grid -> if (spread) ZoomPath.GRID else null
    expanded -> if (spread) null else ZoomPath.FULL
    spread -> ZoomPath.FULL
    else -> ZoomPath.GRID
}

internal fun insideCell(x: Float, y: Float, left: Int, top: Int, width: Int, height: Int) =
    x >= left && x < left + width && y >= top && y < top + height

internal class GridTarget {
    var root: LayoutCoordinates? = null
    var cells: LayoutCoordinates? = null
    var list: LazyGridState? = null
    var preview by mutableStateOf<String?>(null)

    fun hit(center: Offset): String? {
        val source = root?.takeIf { it.isAttached } ?: return null
        val grid = cells?.takeIf { it.isAttached } ?: return null
        val point = grid.localPositionOf(source, center)
        if (!insideCell(point.x, point.y, 0, 0, grid.size.width, grid.size.height)) return null
        return list?.layoutInfo?.visibleItemsInfo?.firstOrNull {
            insideCell(point.x, point.y, it.offset.x, it.offset.y, it.size.width, it.size.height)
        }?.key as? String
    }
}

// Lock the destination before either surface moves. Only commit playback on release.
private fun Modifier.cardPinch(grid: Boolean, expanded: Boolean, target: GridTarget,
    drag: MutableFloatState, fullDrag: MutableFloatState, commit: (ZoomPath, String?) -> Unit) =
    pointerInput(grid, expanded, target) {
        try {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                var initial = Offset.Zero
                var tracking = false
                var done = false
                var accept = false
                var path: ZoomPath? = null
                var songId: String? = null
                val threshold = 26.dp.toPx()
                do {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val fingers = event.changes
                    if (fingers.size >= 2 || tracking) {
                        fingers.forEach { it.consume() }
                        if (!done && (fingers.size != 2 || fingers.any { !it.pressed })) {
                            done = true
                            if (accept && fingers.size <= 2) path?.let { commit(it, songId) }
                            drag.floatValue = -1f
                            fullDrag.floatValue = -1f
                        }
                        if (!done) {
                            val span = fingers[0].position - fingers[1].position
                            if (!tracking) {
                                initial = span
                                if (grid) {
                                    songId = target.hit((fingers[0].position + fingers[1].position) / 2f)
                                    if (songId == null) done = true
                                }
                            }
                            val delta = span.getDistance() - initial.getDistance()
                            if (!done && path == null && kotlin.math.abs(delta) >= 3.dp.toPx()) {
                                path = zoomPath(grid, expanded, delta > 0f)
                                if (path == ZoomPath.GRID) target.preview = songId
                            }
                            path?.let { route ->
                                val spread = if (route == ZoomPath.GRID) grid else !expanded
                                val value = pinchFraction(initial.getDistance(), span.getDistance(), threshold, spread)
                                if (route == ZoomPath.GRID) drag.floatValue = value
                                else fullDrag.floatValue = if (expanded) 1f - value else value
                                accept = gridPinch(initial.x, initial.y, span.x, span.y, threshold, spread)
                            }
                        }
                        tracking = true
                    }
                } while (event.changes.any { it.pressed })
            }
        } finally {
            drag.floatValue = -1f
            fullDrag.floatValue = -1f
        }
    }

internal fun gridOrder(feed: List<Song>, downloads: Mix?): List<Song> {
    if (downloads?.id != DOWNLOADS) return feed
    val rank = downloads.keys.withIndex().associate { it.value to it.index }
    return feed.sortedBy { rank[it.key] ?: Int.MAX_VALUE }
}

internal fun gridStartRow(rows: List<Song>, current: String?): Int {
    val index = rows.indexOfFirst { it.id == current }.coerceAtLeast(0)
    return index - index % 2
}

// The miniature travels to/from the deck anchor at constant size. Only the
// middle (scaling) part is scrubbed by the fingers, with the same clock for alpha.
internal const val TRAVEL_MS = 140
internal const val SCALE_MS = 320
private const val ZOOM_MS = TRAVEL_MS + SCALE_MS

internal fun centeredCard(start: Rect, end: Rect, center: Offset, fraction: Float): Rect {
    val scaled = lerp(start, end, fraction)
    return scaled.translate(center - scaled.center)
}

internal fun cardMotion(start: Rect, end: Rect) = keyframes<Rect> {
    durationMillis = ZOOM_MS
    if (end.width > start.width) {
        start at 0 using FastOutSlowInEasing
        centeredCard(start, end, end.center, 0f) at TRAVEL_MS using LinearEasing
    } else {
        start at 0 using LinearEasing
        centeredCard(start, end, start.center, 1f) at SCALE_MS using FastOutSlowInEasing
    }
    end at ZOOM_MS
}

internal fun surfaceFade(toGrid: Boolean, entering: Boolean) = keyframes<Float> {
    durationMillis = ZOOM_MS
    val from = if (entering) 0f else 1f
    val to = 1f - from
    from at 0 using LinearEasing
    if (toGrid) to at SCALE_MS else from at TRAVEL_MS using LinearEasing
    to at ZOOM_MS
}

internal fun zoomTime(grid: Boolean, fraction: Float): Float =
    ((if (grid) TRAVEL_MS else 0) + fraction * SCALE_MS) / ZOOM_MS

// The lazy grid and the pager can use different orders. Keep the song ID as
// the only shared key and let Compose animate between the two measured bounds.
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
internal fun CardTransition(
    grid: Boolean,
    expanded: Boolean,
    fullDrag: MutableFloatState,
    commit: (ZoomPath, String?) -> Unit,
    content: @Composable (Boolean, GridTarget, @Composable (String) -> Modifier) -> Unit,
) {
    val target = remember { GridTarget() }
    val drag = remember { mutableFloatStateOf(-1f) }
    val touching by remember { derivedStateOf { drag.floatValue >= 0f } }
    val state = remember { SeekableTransitionState(grid) }
    val transition = rememberTransition(state, label = "cardGrid")
    // Read the committed mode and finger release in the same composition.
    // Motion samples only seek the transition, without restarting this effect.
    LaunchedEffect(state, grid, touching) {
        if (touching) {
            if (state.currentState != grid) state.snapTo(grid)
            if (grid) {
                // Finish lifting independently of finger speed. A paused or
                // reversed spread must never leave the card halfway across.
                state.seekTo(0f, false)
                val start = withFrameNanos { it }
                do {
                    val elapsed = withFrameNanos { it - start } / 1_000_000f
                    val lift = (elapsed / TRAVEL_MS).coerceAtMost(1f)
                    if (drag.floatValue < 0f) return@LaunchedEffect
                    state.seekTo(lift * zoomTime(true, drag.floatValue), false)
                } while (lift < 1f)
            }
            snapshotFlow { drag.floatValue }.collect { fraction ->
                if (fraction >= 0f) state.seekTo(zoomTime(grid, fraction), !grid)
            }
        } else {
            state.animateTo(grid)
        }
    }
    SharedTransitionLayout(Modifier.fillMaxSize().clipToBounds()
        .onGloballyPositioned { target.root = it }
        .cardPinch(grid, expanded, target, drag, fullDrag, commit)) {
        val shared = this
        transition.AnimatedContent(
            modifier = Modifier.fillMaxSize(),
            transitionSpec = {
                (fadeIn(surfaceFade(targetState, true)) togetherWith
                    fadeOut(surfaceFade(targetState, false)))
                    .using(null)
            },
        ) { compact ->
            val visibility = this
            content(compact, target) { id ->
                with(shared) {
                    Modifier.sharedBounds(
                        sharedContentState = rememberSharedContentState(key = id),
                        animatedVisibilityScope = visibility,
                        enter = fadeIn(tween(210, delayMillis = 85)),
                        exit = fadeOut(tween(215, delayMillis = 65)),
                        boundsTransform = { start, end -> cardMotion(start, end) },
                        resizeMode = SharedTransitionScope.ResizeMode.ScaleToBounds(ContentScale.Crop, Alignment.Center),
                    )
                }
            }
        }
    }
}

@Composable
internal fun TrackGrid(m: PlayerModel, target: GridTarget, cardBounds: @Composable (String) -> Modifier, close: () -> Unit) {
    val p = LocalPalette.current
    val activeMix = m.selected
    val feed = m.feed
    val rows = remember(feed, activeMix) { gridOrder(feed, activeMix) }
    val current = m.song?.id
    // Only position the grid on entry. Selecting another song must not move
    // the tapped cell before its exit transition has captured its coordinates.
    val start = remember { gridStartRow(rows, current) }
    val state = rememberLazyGridState(initialFirstVisibleItemIndex = start)
    DisposableEffect(state, target) {
        target.list = state
        onDispose { target.list = null; target.cells = null }
    }
    LaunchedEffect(state) {
        snapshotFlow { state.isScrollInProgress }.collect {
            m.userScrolling = it
            m.touchInteraction()
        }
    }
    DisposableEffect(Unit) { onDispose { m.userScrolling = false } }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Row(Modifier.fillMaxWidth().glassPanel(p, 18.dp).padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text("Треки · ${rows.size}", color = p.textLight, fontSize = 14.sp,
                fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f), maxLines = 1)
            Text("К плееру", color = p.accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clip(CircleShape).clickable(onClick = close).padding(10.dp))
        }
        LazyVerticalGrid(columns = GridCells.Fixed(2), state = state, modifier = Modifier.weight(1f)
            .onGloballyPositioned { target.cells = it },
            verticalArrangement = Arrangement.spacedBy(8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(rows, key = { it.id }) { song ->
                val selected = song.id == current
                val art by gridCover(m, song)
                val shape = RoundedCornerShape(16.dp)
                Box(Modifier.fillMaxWidth().aspectRatio(.94f).then(cardBounds(song.id)).clip(shape).background(p.well)
                    .border(if (selected) 2.dp else 1.dp, if (selected) p.accent else p.borderSoft, shape)
                    .semantics { this.selected = selected }
                    .clickable {
                        val index = m.feed.indexOfFirst { it.id == song.id }
                        if (index >= 0) {
                            if (index != m.index) m.play(index) else if (!m.playing) m.toggle()
                            close()
                        }
                    }) {
                    if (art != null) {
                        Image(art!!, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                    } else {
                        VinylDiscBadge(Modifier.align(Alignment.TopCenter).padding(top = 5.dp).fillMaxWidth(.65f).aspectRatio(1f))
                    }
                    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(
                        0f to Color.Transparent, .42f to Color.Transparent, 1f to Color(0xF0090C12))))
                    if (selected) Text(if (m.playing) "▶" else "Ⅱ", color = p.pillDark,
                        modifier = Modifier.padding(7.dp).background(p.accent, CircleShape).padding(horizontal = 7.dp, vertical = 3.dp),
                        fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    Text(song.title, modifier = Modifier.align(Alignment.BottomStart).padding(9.dp),
                        color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 13.sp,
                        lineHeight = 16.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}
