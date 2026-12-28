package com.musicgnom.app

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

@Composable
internal fun lyricsFor(m: PlayerModel, song: Song): List<LyricLine> =
    key(song.id, song.title, song.path, m.lyricsRevision, m.options.optBoolean("onlineLyrics"), m.sheet.isEmpty()) {
        produceState(emptyList<LyricLine>()) {
            val local = withContext(Dispatchers.IO) { localLyrics(m.host.filesDir, song) }
            value = local.ifEmpty { m.lyricsSearch.cached(song).orEmpty() }
            if (value.isEmpty() && m.options.optBoolean("onlineLyrics") && m.options.optBoolean("karaoke") &&
                m.sheet.isEmpty()) {
                delay(500)
                snapshotFlow { m.lyricsSearch.busy }.first { it == null }
                if (m.song?.id == song.id && m.sheet.isEmpty()) m.lyricsSearch.request(m, song, manual = false)
            }
        }.value
    }

@Composable
internal fun Karaoke(m: PlayerModel, id: String, rows: List<LyricLine>, expanded: Boolean, modifier: Modifier) {
    val p = LocalPalette.current
    var index by remember(id, rows) { mutableIntStateOf(rows.lineAt(m.position)) }
    val playing = m.playing
    val speed = m.liveSpeed
    LaunchedEffect(id, rows, playing, speed, m.sheet) {
        if (m.sheet.isNotEmpty()) return@LaunchedEffect
        m.host.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            // Progress events handle seeks. Between events wake only at the next lyric,
            // then check actual media time again in case of buffering or a speed ramp.
            snapshotFlow { m.position }.collectLatest { tick ->
                while (true) {
                    val now = if (playing) MediaPlaybackService.lyricPosition(id, tick) else tick
                    index = rows.lineAt(now)
                    val next = rows.getOrNull(index + 1) ?: break
                    if (!playing) break
                    delay(((next.startMs - now) / speed).toLong().coerceAtLeast(40L))
                }
            }
        }
    }

    Box(modifier.background(Brush.verticalGradient(listOf(p.ink, p.well, p.ink)))) {
        Box(Modifier.align(Alignment.TopCenter).padding(top = 5.dp).height(44.dp)
            .clip(CircleShape).clickable(role = Role.Button) { m.set("karaoke", false) }
            .padding(horizontal = 14.dp), contentAlignment = Alignment.Center) {
            Text("К обложке", color = p.accent, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        }
        BoxWithConstraints(Modifier.fillMaxSize().padding(top = 50.dp, bottom = 8.dp, start = 16.dp, end = 54.dp),
            contentAlignment = Alignment.Center) {
            val neighbors = maxHeight >= 145.dp
            val large = expanded && maxHeight >= 235.dp
            AnimatedContent(index, transitionSpec = {
                val direction = if (targetState >= initialState) 1 else -1
                (fadeIn(tween(190, 30)) + slideInVertically(tween(220)) { direction * it / 6 }) togetherWith
                    (fadeOut(tween(110)) + slideOutVertically(tween(160)) { -direction * it / 8 })
            }, label = "lyricLine") { line ->
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(if (large) 18.dp else 9.dp),
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    if (neighbors) Text(rows.getOrNull(line - 1)?.text.orEmpty(), color = p.textMuted,
                        fontSize = if (large) 17.sp else 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(rows.getOrNull(line)?.text?.ifBlank { "♪" } ?: "♪", color = p.accent,
                        textAlign = TextAlign.Center, fontSize = if (large) 26.sp else 20.sp,
                        lineHeight = if (large) 32.sp else 25.sp, fontWeight = FontWeight.Bold,
                        maxLines = if (large) 4 else 3, overflow = TextOverflow.Ellipsis)
                    if (neighbors) Text(rows.getOrNull(line + 1)?.text.orEmpty(), color = p.textLight.copy(alpha = .7f),
                        fontSize = if (large) 17.sp else 14.sp, maxLines = if (large) 2 else 1,
                        textAlign = TextAlign.Center, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}
