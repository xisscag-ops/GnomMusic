package com.musicgnom.app

import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextDecoration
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
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.material3.LocalTextStyle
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
    key(song.id, song.title, song.path) {
        // A dialog must never reset a loaded lyric to the cover placeholder.
        produceState(emptyList<LyricLine>(), m.lyricsRevision, m.options.optBoolean("onlineLyrics")) {
            val cached = m.lyricsSearch.cached(song).orEmpty()
            value = withContext(Dispatchers.IO) { localLyrics(m.host.filesDir, song, cached) }
            if (value.isEmpty() && m.options.optBoolean("onlineLyrics") && m.options.optBoolean("karaoke")) {
                delay(500)
                snapshotFlow { m.lyricsSearch.busy == null && m.sheet.isEmpty() }.first { it }
                if (m.song?.id == song.id && m.sheet.isEmpty()) m.lyricsSearch.request(m, song, manual = false)
            }
        }.value
    }

@Composable
internal fun Karaoke(m: PlayerModel, id: String, rows: List<LyricLine>, expanded: Boolean, modifier: Modifier) {
    val p = LocalPalette.current
    val pref = "lyrics_delay_$id"
    var shift by remember(id) { mutableIntStateOf(m.prefs.getInt(pref, 0)) }
    var adjusting by remember(id) { mutableStateOf(false) }
    var index by remember(id, rows) { mutableIntStateOf(rows.lineAt(m.position - shift)) }
    var word by remember(id, rows) { mutableIntStateOf(-1) }
    val playing = m.playing
    val speed = m.liveSpeed
    LaunchedEffect(id, rows, playing, speed, shift, m.sheet) {
        if (m.sheet.isNotEmpty()) return@LaunchedEffect
        m.host.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            snapshotFlow { m.position }.collectLatest { tick ->
                while (true) {
                    val now = (if (playing) MediaPlaybackService.lyricPosition(id, tick) else tick) - shift
                    index = rows.lineAt(now)
                    val line = rows.getOrNull(index)
                    word = line?.wordAt(now) ?: -1
                    if (!playing) break
                    val nextLine = rows.getOrNull(index + 1)?.startMs ?: Long.MAX_VALUE
                    val nextWord = if (line != null && now < line.endMs)
                        line.words.getOrNull(word + 1)?.startMs ?: line.endMs else Long.MAX_VALUE
                    val next = minOf(nextLine, nextWord)
                    if (next == Long.MAX_VALUE) break
                    delay(((next - now) / speed).toLong().coerceIn(12L, 500L))
                }
            }
        }
    }

    Box(modifier.background(Brush.verticalGradient(listOf(p.ink, p.well, p.ink)))) {
        Row(Modifier.align(Alignment.TopCenter).padding(horizontal = 51.dp, vertical = 3.dp).height(48.dp),
            verticalAlignment = Alignment.CenterVertically) {
            KaraokeButton("К обложке", Modifier.weight(1f)) { m.set("karaoke", false) }
            KaraokeButton(if (adjusting) "Готово" else "Сдвиг", Modifier.weight(.8f)) { adjusting = !adjusting }
        }
        BoxWithConstraints(Modifier.fillMaxSize().padding(top = 54.dp, bottom = 54.dp, start = 16.dp, end = 16.dp),
            contentAlignment = Alignment.Center) {
            val large = expanded && maxHeight >= 260.dp
            val translated = remember(rows) { rows.any { it.translation != null } }
            val neighbors = maxHeight >= if (translated) 190.dp else 145.dp
            val neighborLines = if (large || maxHeight >= 190.dp) 2 else 1
            val lyricStyle = LocalTextStyle.current.copy(
                lineBreak = LineBreak.Heading, textAlign = TextAlign.Center)
            val line = rows.getOrNull(index)
            val highlighted = remember(line, word, p.accent) {
                buildAnnotatedString {
                    append(line?.text?.ifBlank { "♪" } ?: "♪")
                    line?.words?.getOrNull(word)?.range?.let {
                        addStyle(SpanStyle(color = p.accent, textDecoration = TextDecoration.Underline),
                            it.first, it.last + 1)
                    }
                }
            }
            Column(Modifier.widthIn(max = 540.dp).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(if (large) 14.dp else 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally) {
                if (translated) Text(line?.translation.orEmpty(), color = p.textLight.copy(alpha = .8f),
                    modifier = Modifier.fillMaxWidth(), style = lyricStyle,
                    fontSize = if (large) 18.sp else 15.sp, lineHeight = if (large) 23.sp else 19.sp,
                    minLines = 2, maxLines = 2, overflow = TextOverflow.Ellipsis)
                else if (neighbors) Text(rows.getOrNull(index - 1)?.text.orEmpty(), color = p.textMuted,
                    modifier = Modifier.fillMaxWidth(), style = lyricStyle,
                    fontSize = if (large) 17.sp else 14.sp, lineHeight = if (large) 22.sp else 18.sp,
                    minLines = neighborLines, maxLines = neighborLines, overflow = TextOverflow.Ellipsis)
                Text(highlighted, modifier = Modifier.fillMaxWidth(), style = lyricStyle, color = p.textLight,
                    fontSize = if (large) 26.sp else 20.sp, lineHeight = if (large) 32.sp else 25.sp,
                    fontWeight = FontWeight.Bold, maxLines = if (large) 4 else 3, overflow = TextOverflow.Ellipsis)
                if (neighbors) Text(rows.getOrNull(index + 1)?.text.orEmpty(), color = p.textLight.copy(alpha = .7f),
                    modifier = Modifier.fillMaxWidth(), style = lyricStyle,
                    fontSize = if (large) 17.sp else 14.sp, lineHeight = if (large) 22.sp else 18.sp,
                    minLines = neighborLines, maxLines = neighborLines, overflow = TextOverflow.Ellipsis)
            }
        }
        val controls = Modifier.align(Alignment.BottomCenter).fillMaxWidth()
            .padding(start = 10.dp, end = if (expanded) 10.dp else 54.dp, bottom = 3.dp)
        if (!adjusting) KaraokeSpeed(m, controls)
        else Row(controls.height(48.dp)) {
            fun adjust(value: Int) {
                shift = value.coerceIn(-30000, 30000)
                m.prefs.edit().putInt(pref, shift).apply()
            }
            KaraokeButton("Раньше", Modifier.weight(1f)) { adjust(shift - 250) }
            KaraokeButton((if (shift > 0) "+" else "") + "${shift / 1000f} с", Modifier.weight(1f)) { adjust(0) }
            KaraokeButton("Позже", Modifier.weight(1f)) { adjust(shift + 250) }
        }
    }
}

@Composable
private fun KaraokeButton(label: String, modifier: Modifier, action: () -> Unit) {
    Box(modifier.fillMaxHeight().clip(CircleShape).clickable(role = Role.Button, onClick = action),
        contentAlignment = Alignment.Center) {
        Text(label, color = LocalPalette.current.accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
