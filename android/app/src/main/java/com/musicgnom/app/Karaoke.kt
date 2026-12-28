package com.musicgnom.app

import androidx.compose.ui.draw.drawWithCache
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.foundation.border
import androidx.compose.foundation.Canvas
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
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
import androidx.compose.ui.graphics.Color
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

internal enum class LyricHighlight(val label: String) {
    WORD("По словам"), FILL("Плавно"), OFF("Без подсветки")
}

internal fun org.json.JSONObject.lyricHighlight(): LyricHighlight =
    LyricHighlight.entries.firstOrNull { it.name == optString("lyricHighlight") }
        ?: if (optBoolean("karaokeByWord", true)) LyricHighlight.WORD else LyricHighlight.FILL

@Composable
internal fun Karaoke(m: PlayerModel, id: String, source: List<LyricLine>, expanded: Boolean, modifier: Modifier) {
    val p = LocalPalette.current
    val pref = "lyrics_delay_$id"
    var manual by remember(id) { mutableIntStateOf(m.prefs.getInt(pref, 0)) }
    val auto = m.options.optBoolean("autoVocalStart", true)
    val song = m.song
    val timing by key(id, source, auto, manual) {
        produceState(0 to source, song) {
            if (auto && manual == 0 && song?.id == id) {
                delay(180)
                m.host.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                    m.vocalStart.follow(m.host, song, source, { m.position }) { base, revised ->
                        value = base to revised
                    }
                }
            }
        }
    }
    val rows = timing.second
    val shift = if (manual != 0) manual else timing.first
    var adjusting by remember(id) { mutableStateOf(false) }
    var index by remember(id, rows) { mutableIntStateOf(rows.lineAt(m.position - shift)) }
    val clock = remember(id, rows) { mutableLongStateOf(m.position - shift) }
    val playing = m.playing
    val speed = m.liveSpeed
    val mode = m.options.lyricHighlight()
    val byWord = mode == LyricHighlight.WORD
    LaunchedEffect(id, rows, playing, speed, shift, m.sheet, mode) {
        if (m.sheet.isNotEmpty()) return@LaunchedEffect
        m.host.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            snapshotFlow { m.position }.collectLatest { tick ->
                while (true) {
                    val now = (if (playing) MediaPlaybackService.lyricPosition(id, tick) else tick) - shift
                    index = rows.lineAt(now)
                    clock.longValue = now
                    if (!playing) break
                    val line = rows.getOrNull(index)
                    if (mode == LyricHighlight.FILL && line != null && line.words.isNotEmpty() && now < line.endMs) {
                        withFrameNanos { }
                    } else {
                        val nextLine = rows.getOrNull(index + 1)?.startMs ?: Long.MAX_VALUE
                        val nextWord = if (byWord && line != null && now < line.endMs)
                            line.words.getOrNull(line.wordAt(now) + 1)?.startMs ?: line.endMs
                            else Long.MAX_VALUE
                        val next = minOf(nextLine, nextWord)
                        if (next == Long.MAX_VALUE) break
                        delay(((next - now) / speed).toLong().coerceIn(12L, 500L))
                    }
                }
            }
        }
    }

    BoxWithConstraints(modifier.background(Brush.verticalGradient(listOf(p.ink, p.well, p.ink)))) {
        // Keep the 72 dp drag target clear even in a narrow split-screen window.
        val stacked = maxWidth < if (expanded) 270.dp else 198.dp
        val top = if (stacked) 51.dp else 3.dp
        Row(Modifier.align(Alignment.TopCenter).fillMaxWidth()
            .padding(horizontal = if (stacked) 3.dp else 51.dp).padding(top = top).height(48.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically) {
            KaraokeIcon(KaraokeAction.COVER) { m.set("karaoke", false) }
            KaraokeIcon(if (adjusting) KaraokeAction.DONE else KaraokeAction.TIMING) { adjusting = !adjusting }
        }
        BoxWithConstraints(Modifier.fillMaxSize().padding(top = top + 51.dp, bottom = 54.dp, start = 16.dp, end = 16.dp).clipToBounds(),
            contentAlignment = Alignment.Center) {
            val large = expanded && maxHeight >= 260.dp
            val focus = remember(id, source) { Animatable(index.toFloat()) }
            LaunchedEffect(index, focus) {
                val target = index.toFloat()
                val start = rows.getOrNull(index)?.startMs
                if (!playing || start == null || target - focus.value !in .01f..1.1f ||
                    clock.longValue - start !in 0L..300L) {
                    focus.snapTo(target)
                } else {
                    val span = rows.getOrNull(index + 1)?.let { it.startMs - start } ?: 2000L
                    val duration = (span * .7f / speed).toInt().coerceIn(90, 600)
                    focus.animateTo(target, tween(duration, easing = CubicBezierEasing(.35f, 0f, .25f, 1f)))
                }
            }
            // Keep each phrase composed as it travels from preview to active to past.
            // Only placement and scale change, so the text never rewraps mid-flight.
            val first = maxOf(-1, index - 2)
            val last = minOf(index + 1, rows.lastIndex)
            Layout(modifier = Modifier.widthIn(max = 540.dp).fillMaxSize(), content = {
                for (i in first..last) key(i) {
                    val line = rows.getOrNull(i)
                    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                        if (!line?.translation.isNullOrBlank()) {
                            Text(line?.translation.orEmpty(), color = p.textLight.copy(alpha = .8f),
                                modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
                                style = LocalTextStyle.current.copy(lineBreak = LineBreak.Heading),
                                textAlign = TextAlign.Center, fontSize = if (large) 18.sp else 15.sp,
                                lineHeight = if (large) 23.sp else 19.sp, maxLines = 2,
                                overflow = TextOverflow.Ellipsis)
                        }
                        KaraokePhrase(line, large, clock, mode)
                    }
                }
            }) { items, constraints ->
                val blocks = items.map { it.measure(constraints.copy(minHeight = 0)) }
                val gap = (if (large) 18.dp else 12.dp).toPx()
                val center = constraints.maxHeight / 2f
                layout(constraints.maxWidth, constraints.maxHeight) {
                    val current = focus.value.coerceIn(first.toFloat(), last.toFloat())
                    val anchor = kotlin.math.floor(current).toInt() - first
                    val fraction = current - (anchor + first)
                    fun scaleAt(i: Int) = 1f - .28f * kotlin.math.abs(first + i - current).coerceAtMost(1f)
                    fun distance(i: Int) = gap +
                        (blocks[i].height * scaleAt(i) + blocks[i+1].height * scaleAt(i+1)) / 2f
                    var y = center - if (anchor < blocks.lastIndex) distance(anchor) * fraction else 0f
                    for (i in 0 until anchor) y -= distance(i)
                    blocks.forEachIndexed { i, block ->
                        val d = kotlin.math.abs(first + i - current)
                        val scale = scaleAt(i)
                        block.placeRelativeWithLayer(0, (y - block.height / 2f).toInt()) {
                            scaleX = scale
                            scaleY = scale
                            alpha = if (d <= 1f) 1f - .38f * d else .62f * (2f - d).coerceIn(0f, 1f)
                        }
                        if (i < blocks.lastIndex) y += distance(i)
                    }
                }
            }
        }
        val controls = Modifier.align(Alignment.BottomCenter).fillMaxWidth()
            .padding(start = 10.dp, end = if (expanded) 10.dp else 54.dp, bottom = 3.dp)
        if (!adjusting) KaraokeSpeed(m, controls)
        else Row(controls.height(48.dp)) {
            fun adjust(value: Int) {
                manual = value.coerceIn(-30000, 30000)
                m.prefs.edit().putInt(pref, manual).apply()
            }
            KaraokeButton("Раньше", Modifier.weight(1f)) { adjust(shift - 250) }
            KaraokeButton((if (shift > 0) "+" else "") + "${shift / 1000f} с", Modifier.weight(1f)) { adjust(0) }
            KaraokeButton("Позже", Modifier.weight(1f)) { adjust(shift + 250) }
        }
    }
}

private enum class KaraokeAction(val label: String) {
    COVER("К обложке"), TIMING("Сдвиг текста"), DONE("Готово")
}

@Composable
private fun KaraokeIcon(icon: KaraokeAction, action: () -> Unit) {
    val p = LocalPalette.current
    Box(Modifier.size(48.dp).clip(CircleShape).semantics { contentDescription = icon.label }
        .clickable(role = Role.Button, onClick = action),
        contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(34.dp)
            .background(if (p.glass) Color(0xB8070F17) else p.raised.copy(alpha = .92f), CircleShape)
            .border(1.dp, Color.White.copy(alpha = if (p.glass) .28f else .12f), CircleShape)
            .padding(7.dp)) {
            val u = size.minDimension / 20f
            val color = if (icon == KaraokeAction.DONE) p.accent else p.textSoft
            val stroke = Stroke(1.8f * u)
            fun segment(x: Float, y: Float, a: Float, b: Float) =
                drawLine(color, Offset(x * u, y * u), Offset(a * u, b * u), stroke.width, StrokeCap.Round)
            when (icon) {
                KaraokeAction.COVER -> {
                    drawRoundRect(color, Offset(2*u, 2*u), androidx.compose.ui.geometry.Size(16*u, 16*u),
                        androidx.compose.ui.geometry.CornerRadius(3*u), style = stroke)
                    drawCircle(color, 1.6f*u, Offset(7*u, 7*u))
                    segment(3f, 15f, 8f, 11f)
                    segment(8f, 11f, 10f, 13f)
                    segment(10f, 13f, 14f, 9f)
                    segment(14f, 9f, 18f, 13f)
                }
                KaraokeAction.TIMING -> {
                    drawCircle(color, 8*u, style = stroke)
                    segment(10f, 5f, 10f, 10f)
                    segment(10f, 10f, 13.5f, 12f)
                }
                KaraokeAction.DONE -> {
                    segment(3f, 10f, 8f, 15f)
                    segment(8f, 15f, 17f, 5f)
                }
            }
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

@Composable
private fun KaraokePhrase(line: LyricLine?, large: Boolean, clock: LongState, mode: LyricHighlight) {
    val p = LocalPalette.current
    val text = line?.text?.ifBlank { "♪" } ?: "♪"
    var measured by remember { mutableStateOf<TextLayoutResult?>(null) }
    Text(text, style = LocalTextStyle.current.copy(lineBreak = LineBreak.Heading),
        textAlign = TextAlign.Center, color = p.textLight.copy(alpha = .7f),
        fontSize = if (large) 26.sp else 20.sp, lineHeight = if (large) 32.sp else 25.sp,
        fontWeight = FontWeight.Bold, maxLines = if (large) 4 else 3, overflow = TextOverflow.Ellipsis,
        onTextLayout = { measured = it },
        modifier = Modifier.fillMaxWidth().drawWithCache {
            val result = measured
            if (mode == LyricHighlight.OFF || line == null || line.words.isEmpty() || result == null || result.layoutInput.text.text != text) {
                return@drawWithCache onDrawWithContent { drawContent() }
            }
            // Treat wrapped rows as one strip of ink, excluding the centering margins.
            val widths = FloatArray(result.lineCount + 1)
            for (i in 0 until result.lineCount) {
                widths[i + 1] = widths[i] + result.getLineRight(i) - result.getLineLeft(i)
            }
            val advances = FloatArray(line.words.size + 1)
            for (i in 1 until line.words.size) {
                val offset = line.words[i].range.first
                val row = result.getLineForOffset(offset)
                val x = if (offset >= result.getLineEnd(row, visibleEnd = true)) widths[row + 1]
                    else widths[row] + result.getHorizontalPosition(offset, true) - result.getLineLeft(row)
                advances[i] = x.coerceIn(advances[i - 1], widths.last())
            }
            advances[advances.lastIndex] = widths.last()
            onDrawWithContent {
                drawContent()
                // Only invalidate drawing on a frame tick. Text layout stays cached.
                val filled = if (mode == LyricHighlight.WORD) advances[line.litWords(clock.longValue)]
                    else line.filledWidth(clock.longValue, advances)
                for (i in 0 until result.lineCount) {
                    if (filled <= widths[i]) break
                    val right = if (filled >= widths[i + 1]) size.width
                        else result.getLineLeft(i) + filled - widths[i]
                    clipRect(0f, result.getLineTop(i), right, result.getLineBottom(i)) {
                        drawText(result, color = p.accent)
                    }
                }
            }
        })
}
