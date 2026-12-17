package com.musicgnom.app

import androidx.compose.animation.*
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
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
    if (span < threshold || dx * x + dy * y <= 0f) return false
    val change = hypot(x, y) - span
    val required = maxOf(threshold, span * .17f)
    return if (grid) change >= required else change <= -required
}

// Capture only multi-touch, before the pager, vinyl and speed rail handle movement.
internal fun Modifier.cardPinch(grid: Boolean, changeMode: (Boolean) -> Unit) =
    pointerInput(grid) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            var initialX = 0f
            var initialY = 0f
            var tracking = false
            var done = false
            val threshold = 26.dp.toPx()
            do {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val fingers = event.changes
                if (fingers.size >= 2 || tracking) {
                    fingers.forEach { it.consume() }
                    if (fingers.size != 2 || fingers.any { !it.pressed }) done = true
                    if (!done) {
                        val span = fingers[0].position - fingers[1].position
                        if (!tracking) {
                            initialX = span.x
                            initialY = span.y
                        } else if (gridPinch(initialX, initialY, span.x, span.y, threshold, grid)) {
                            done = true
                            changeMode(!grid)
                        }
                    }
                    tracking = true
                }
            } while (event.changes.any { it.pressed })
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

// The lazy grid and the pager can use different orders. Keep the song ID as
// the only shared key and let Compose animate between the two measured bounds.
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
internal fun CardTransition(
    grid: Boolean,
    content: @Composable (Boolean, @Composable (String) -> Modifier) -> Unit,
) {
    SharedTransitionLayout(Modifier.fillMaxSize().clipToBounds()) {
        val shared = this
        AnimatedContent(
            targetState = grid,
            modifier = Modifier.fillMaxSize(),
            transitionSpec = {
                (fadeIn(tween(190, delayMillis = 70)) togetherWith fadeOut(tween(180)))
                    .using(null)
            },
            label = "cardGrid",
        ) { compact ->
            val visibility = this
            content(compact) { id ->
                with(shared) {
                    Modifier.sharedBounds(
                        sharedContentState = rememberSharedContentState(key = id),
                        animatedVisibilityScope = visibility,
                        enter = fadeIn(tween(210, delayMillis = 85)),
                        exit = fadeOut(tween(215, delayMillis = 65)),
                        boundsTransform = { _, _ -> tween(360, easing = FastOutSlowInEasing) },
                        resizeMode = SharedTransitionScope.ResizeMode.ScaleToBounds(ContentScale.Crop, Alignment.Center),
                    )
                }
            }
        }
    }
}

@Composable
internal fun TrackGrid(m: PlayerModel, cardBounds: @Composable (String) -> Modifier, close: () -> Unit) {
    val p = LocalPalette.current
    val activeMix = m.selected
    val feed = m.feed
    val rows = remember(feed, activeMix) { gridOrder(feed, activeMix) }
    val current = m.song?.id
    // Only position the grid on entry. Selecting another song must not move
    // the tapped cell before its exit transition has captured its coordinates.
    val start = remember { gridStartRow(rows, current) }
    val state = rememberLazyGridState(initialFirstVisibleItemIndex = start)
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
        LazyVerticalGrid(columns = GridCells.Fixed(2), state = state, modifier = Modifier.weight(1f),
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
