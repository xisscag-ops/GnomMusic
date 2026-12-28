package com.musicgnom.app

import androidx.compose.animation.*
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.Transition
import androidx.compose.animation.core.keyframes
import androidx.compose.ui.geometry.Rect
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
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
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

internal enum class ZoomPath {
    GRID, FULL, DENSITY;

    fun trackOnRelease(hit: String?): String? = if (this == GRID) hit else null
}

internal const val MAX_COLUMNS = 16
internal fun resizedColumns(columns: Int, spread: Boolean) =
    (if (spread) columns / 2 else columns * 2).coerceIn(2, MAX_COLUMNS)

internal fun zoomPath(grid: Boolean, expanded: Boolean, spread: Boolean, columns: Int = 2): ZoomPath? = when {
    grid && spread && columns == 2 -> ZoomPath.GRID
    grid -> if (columns == resizedColumns(columns, spread)) null else ZoomPath.DENSITY
    expanded -> if (spread) null else ZoomPath.FULL
    spread -> ZoomPath.FULL
    else -> ZoomPath.GRID
}

internal fun insideCell(x: Float, y: Float, left: Int, top: Int, width: Int, height: Int) =
    x >= left && x < left + width && y >= top && y < top + height

internal class GridTarget {
    val drag = mutableFloatStateOf(-1f)
    val densityDrag = mutableFloatStateOf(-1f)
    var pinchColumns by mutableIntStateOf(2)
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
internal fun Modifier.cardPinch(grid: Boolean, expanded: Boolean, columns: Int, target: GridTarget,
    fullDrag: MutableFloatState, commit: (ZoomPath, String?) -> Unit) =
    onGloballyPositioned { target.root = it }.pointerInput(grid, expanded, columns, target) {
        val drag = target.drag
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
                            if (accept && fingers.size <= 2) path?.let { route ->
                                commit(route, route.trackOnRelease(songId))
                            }
                            drag.floatValue = -1f
                            target.densityDrag.floatValue = -1f
                            fullDrag.floatValue = -1f
                        }
                        if (!done) {
                            val span = fingers[0].position - fingers[1].position
                            if (!tracking) {
                                initial = span
                                if (grid && columns == 2) {
                                    songId = target.hit((fingers[0].position + fingers[1].position) / 2f)
                                }
                            }
                            val delta = span.getDistance() - initial.getDistance()
                            if (!done && path == null && kotlin.math.abs(delta) >= 3.dp.toPx()) {
                                path = zoomPath(grid, expanded, delta > 0f, columns)
                                if (path == ZoomPath.DENSITY) target.pinchColumns = resizedColumns(columns, delta > 0f)
                            }
                            path?.let { route ->
                                val spread = when (route) {
                                    ZoomPath.GRID -> grid
                                    ZoomPath.FULL -> !expanded
                                    ZoomPath.DENSITY -> target.pinchColumns < columns
                                }
                                val progress = pinchFraction(initial.getDistance(), span.getDistance(), threshold, spread)
                                if (route == ZoomPath.GRID) {
                                    if (progress > 0f || drag.floatValue >= 0f) {
                                        target.preview = songId
                                        drag.floatValue = progress
                                    }
                                } else if (route == ZoomPath.DENSITY) {
                                    target.densityDrag.floatValue = progress
                                } else fullDrag.floatValue = if (expanded) 1f - progress else progress
                                accept = progress > 0f && gridPinch(initial.x, initial.y, span.x, span.y, threshold, spread)
                            }
                        }
                        tracking = true
                    }
                } while (event.changes.any { it.pressed })
            }
        } finally {
            drag.floatValue = -1f
            target.densityDrag.floatValue = -1f
            fullDrag.floatValue = -1f
        }
    }

internal fun gridStartRow(rows: List<Song>, current: String?): Int {
    val index = rows.indexOfFirst { it.id == current }.coerceAtLeast(0)
    return index - index % 2
}

internal const val ZOOM_MS = 320

// The underlying size and opacity stay linear for direct manipulation.
// Ease the clock only for button presses and the remaining travel after release.
internal fun settleZoom(fraction: Float) = tween<Float>(
    durationMillis = (ZOOM_MS * (1f - fraction)).toInt().coerceAtLeast(1),
    easing = if (fraction > 0f) LinearOutSlowInEasing else FastOutSlowInEasing,
)

internal fun cardMotion() = tween<Rect>(ZOOM_MS, easing = LinearEasing)

internal fun surfaceFade(entering: Boolean) = keyframes<Float> {
    durationMillis = ZOOM_MS
    val from = if (entering) 0f else 1f
    from at 0 using LinearEasing
    (1f - from) at ZOOM_MS
}

// Keep the original transition and its shared bounds alive on re-grab. The
// original timeline lets a reversed gesture retrace the same frames.
internal class GridScrub<T>(val fromGrid: T, private val anchor: Float, private val grid: T) {
    fun position(drag: Float): Float {
        val end = if (grid != fromGrid) 0f else 1f
        return anchor + (end - anchor) * drag.coerceIn(0f, 1f)
    }
}

// Rewind to the original surface before disposing the other one. A new
// gesture can interrupt this loop and read the actual displayed fraction.
private suspend fun <T> SeekableTransitionState<T>.rewindGrid() {
    val destination = currentState
    val target = targetState
    val start = fraction
    if (start > 0f) {
        val duration = (ZOOM_MS * start * 1_000_000L).coerceAtLeast(1f)
        val begin = withFrameNanos { it }
        do {
            val elapsed = withFrameNanos { it - begin }
            val t = (elapsed / duration).coerceIn(0f, 1f)
            seekTo(start * (1f - t) * (1f - t), target)
        } while (t < 1f)
    }
    snapTo(destination)
}

@Composable
private fun <T> zoomTransition(grid: T, drag: MutableFloatState, label: String, destination: T): Transition<T> {
    val touching by remember(drag) { derivedStateOf { drag.floatValue >= 0f } }
    val state = remember(drag) { SeekableTransitionState(grid) }
    val transition = rememberTransition(state, label = label)
    // Read the committed mode and finger release in the same composition.
    // Motion samples only seek the transition, without restarting this effect.
    LaunchedEffect(state, grid, touching, destination) {
        if (touching) {
            // A second pinch can go straight on to a third density.
            if (state.currentState != grid && state.currentState != destination) state.snapTo(grid)
            val scrub = GridScrub(state.currentState, state.fraction, grid)
            val to = if (scrub.fromGrid == grid) destination else grid
            snapshotFlow { drag.floatValue }.collect { fraction ->
                if (fraction >= 0f) state.seekTo(scrub.position(fraction), to)
            }
        } else if (state.currentState == grid && state.targetState != grid) {
            state.rewindGrid()
        } else {
            state.animateTo(grid, animationSpec = settleZoom(state.fraction))
        }
    }
    return transition
}

// The lazy grid and the pager can use different orders. Keep the song ID as
// the only shared key and let Compose animate between the two measured bounds.
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
internal fun CardTransition(
    grid: Boolean,
    target: GridTarget,
    returningFromGrid: MutableState<Boolean>,
    content: @Composable SharedTransitionScope.(Boolean, GridTarget, @Composable (String) -> Modifier) -> Unit,
) {
    val transition = zoomTransition(grid, target.drag, "cardGrid", !grid)
    SharedTransitionLayout(Modifier.fillMaxSize().clipToBounds()) {
        val shared = this
        val returning = !grid && (transition.currentState || transition.targetState ||
            transition.isRunning || shared.isTransitionActive)
        SideEffect { returningFromGrid.value = returning }
        transition.AnimatedContent(
            modifier = Modifier.fillMaxSize(),
            transitionSpec = {
                (fadeIn(surfaceFade(true)) togetherWith
                    fadeOut(surfaceFade(false)))
                    .using(null)
            },
        ) { compact ->
            val visibility = this
            content(shared, compact, target) { id ->
                with(shared) {
                    Modifier.sharedBounds(
                        sharedContentState = rememberSharedContentState(key = id),
                        animatedVisibilityScope = visibility,
                        enter = fadeIn(surfaceFade(true)),
                        exit = fadeOut(surfaceFade(false)),
                        boundsTransform = { _, _ -> cardMotion() },
                        resizeMode = SharedTransitionScope.ResizeMode.ScaleToBounds(ContentScale.Crop, Alignment.Center),
                    )
                }
            }
        }
    }
}

// Resizing the grid keeps the first visible row independent of the pinch midpoint.
internal fun densityStart(first: Int, columns: Int): Int = first - first % columns

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
internal fun SharedTransitionScope.TrackGrid(m: PlayerModel, columns: Int, resize: (Int) -> Unit, target: GridTarget, cardBounds: @Composable (String) -> Modifier, close: () -> Unit) {
    val p = LocalPalette.current
    val rows = m.feed
    val current = m.song?.id
    // Only position the grid on entry. Selecting another song must not move
    // the tapped cell before its exit transition has captured its coordinates.
    val start = remember { gridStartRow(rows, current) }
    val transition = zoomTransition(columns, target.densityDrag, "gridColumns", target.pinchColumns)
    val nextColumns = if (columns == MAX_COLUMNS) 2 else columns * 2
    val shared = this
    DisposableEffect(target) {
        onDispose {
            target.list = null
            target.cells = null
            m.userScrolling = false
        }
    }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Row(Modifier.fillMaxWidth().glassPanel(p, 18.dp).padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text(if (m.shuffled) "Очередь · ${rows.size}" else "Треки · ${rows.size}", color = p.textLight, fontSize = 14.sp,
                fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f), maxLines = 1)
            Text("$nextColumns в ряд", color = p.accent, fontSize = 14.sp,
                modifier = Modifier.clip(CircleShape).semantics {
                    contentDescription = "Обложек в ряд — $nextColumns"
                }.clickable(role = Role.Button) { resize(nextColumns) }.padding(10.dp))
            Text("К плееру", color = p.accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clip(CircleShape).clickable(onClick = close).padding(10.dp))
        }
        transition.AnimatedContent(
            modifier = Modifier.weight(1f).fillMaxWidth().clipToBounds()
                .onGloballyPositioned { target.cells = it },
            transitionSpec = {
                (fadeIn(surfaceFade(true)) togetherWith fadeOut(surfaceFade(false))).using(null)
            },
        ) { count ->
            val compact = count > 2
            val tiny = count >= 8
            val gap = when (count) { 16 -> 1.dp; 8 -> 3.dp; else -> 8.dp }
            val visibility = this
            val first = remember {
                densityStart(target.list?.firstVisibleItemIndex ?: start, count)
            }
            val state = rememberLazyGridState(initialFirstVisibleItemIndex = first)
            val active = count == transition.currentState
            if (active) {
                SideEffect { target.list = state }
                LaunchedEffect(state) {
                    snapshotFlow { state.isScrollInProgress }.collect {
                        m.userScrolling = it
                        m.touchInteraction()
                    }
                }
            }
            val changing = transition.currentState != transition.targetState || transition.isRunning
            val mini = if (count == MAX_COLUMNS && !m.options.optBoolean("noCovers")) miniGrid(m, rows, state) else null
            val letterPaint = remember {
                android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                    color = android.graphics.Color.WHITE
                    textAlign = android.graphics.Paint.Align.CENTER
                    isFakeBoldText = true
                }
            }
            fun openTrack(song: Song) {
                val index = m.feed.indexOfFirst { it.id == song.id }
                if (index >= 0) {
                    if (index != m.index) m.play(index) else if (!m.playing) m.toggle()
                    close()
                }
            }
            LazyVerticalGrid(
                columns = GridCells.Fixed(count), state = state,
                modifier = Modifier.fillMaxSize(), userScrollEnabled = !changing,
                verticalArrangement = Arrangement.spacedBy(gap),
                horizontalArrangement = Arrangement.spacedBy(gap),
            ) {
                items(rows, key = { it.id }) { song ->
                    val selected = song.id == current
                    if (count == MAX_COLUMNS) {
                        val tile = mini?.tile(song.id)
                        val letter = remember(song.title) { song.title.firstOrNull { it.isLetterOrDigit() }?.uppercase() ?: "♪" }
                        Canvas(Modifier.fillMaxWidth().aspectRatio(1f)
                            .semantics { this.selected = selected; contentDescription = song.title }
                            .clickable(interactionSource = null, indication = null,
                                enabled = !changing && count == columns,
                                onClickLabel = "Открыть и воспроизвести трек") { openTrack(song) }) {
                            val image = tile?.value
                            if (image != null) {
                                val side = minOf(image.width, image.height)
                                drawImage(image, IntOffset((image.width - side) / 2, (image.height - side) / 2),
                                    IntSize(side, side), dstSize = IntSize(size.width.toInt(), size.height.toInt()))
                            } else {
                                drawRect(p.well)
                                letterPaint.textSize = size.minDimension * .55f
                                drawContext.canvas.nativeCanvas.drawText(letter, center.x,
                                    center.y - (letterPaint.ascent() + letterPaint.descent()) / 2, letterPaint)
                            }
                            if (selected) {
                                val stroke = 2.dp.toPx()
                                drawRect(p.accent, Offset(stroke / 2, stroke / 2),
                                    androidx.compose.ui.geometry.Size(size.width - stroke, size.height - stroke),
                                    style = Stroke(stroke))
                            }
                        }
                        return@items
                    }
                    val art = gridCover(m, song, tiny).value
                    val radius = when (count) { 16 -> 2.dp; 8 -> 5.dp; 4 -> 9.dp; else -> 16.dp }
                    val shape = RoundedCornerShape(radius)
                    // One shared scope, separate keys for deck travel and changes of column count.
                    val bounds = if (tiny && !selected) Modifier else with(shared) {
                        Modifier.sharedBounds(
                            sharedContentState = rememberSharedContentState(key = "columns:" + song.id),
                            animatedVisibilityScope = visibility,
                            boundsTransform = { _, _ -> cardMotion() },
                            enter = fadeIn(surfaceFade(true)),
                            exit = fadeOut(surfaceFade(false)),
                            resizeMode = SharedTransitionScope.ResizeMode.ScaleToBounds(ContentScale.Crop, Alignment.Center),
                        )
                    }
                    Box(Modifier.fillMaxWidth().aspectRatio(if (tiny) 1f else .94f)
                        .then(if (active && (!tiny || selected)) cardBounds(song.id) else Modifier)
                        .then(bounds)
                        .then(if (p.glass && !tiny) Modifier.glassFeedCard(p, radius) else Modifier.clip(shape).background(p.well))
                        .then(if (tiny && !selected) Modifier else Modifier.border(if (selected) 2.dp else 1.dp, if (selected) p.accent else p.borderSoft, shape))
                        .semantics {
                            this.selected = selected
                            if (tiny) contentDescription = song.title
                        }
                        .clickable(
                            enabled = !changing && count == columns,
                            onClickLabel = "Открыть и воспроизвести трек",
                        ) {
                            openTrack(song)
                        }) {
                        if (art != null) {
                            Image(art, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                        } else if (tiny) {
                            Canvas(Modifier.fillMaxSize()) {
                                drawCircle(p.textMuted, size.minDimension * .32f)
                                drawCircle(p.well, size.minDimension * .11f)
                            }
                        } else {
                            VinylDiscBadge(Modifier.align(Alignment.TopCenter).padding(top = 5.dp).fillMaxWidth(.65f).aspectRatio(1f))
                        }
                        if (!tiny) Box(Modifier.fillMaxSize().background(Brush.verticalGradient(
                            0f to Color.Transparent, .42f to Color.Transparent, 1f to Color(0xF0090C12))))
                        if (selected && !compact) {
                            val label = if (m.playing) "Пауза" else "Воспроизвести"
                            Box(Modifier.size(48.dp).clip(CircleShape)
                                .semantics { contentDescription = label }
                                .clickable(enabled = !changing && columns == 2, role = Role.Button) { m.toggle() },
                                contentAlignment = Alignment.Center) {
                                Box(Modifier.size(32.dp).gemSurface(p, CircleShape), contentAlignment = Alignment.Center) {
                                    PlaybackGlyph(m.playing, p.pillDark, Modifier.size(19.dp))
                                }
                            }
                        }
                        if (!tiny) Text(song.title, modifier = Modifier.align(Alignment.BottomStart).padding(if (compact) 4.dp else 9.dp),
                            color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = if (compact) 10.sp else 13.sp,
                            lineHeight = if (compact) 12.sp else 16.sp, maxLines = if (compact) 1 else 2, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}
