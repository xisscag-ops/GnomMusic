package com.musicgnom.app

import android.graphics.BitmapFactory
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.pager.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import org.json.JSONArray
import kotlin.math.*

internal val accent @Composable get() = LocalPalette.current.accent
internal val glassMode = staticCompositionLocalOf { true }

@Composable
internal fun GnomPlayer(m: PlayerModel) {
    val theme = m.options.text("theme")
    val glass = m.options.text("appearance") != "plain"
    val palette = remember(theme, glass) { paletteFor(theme, glass) }

    val colors = darkColorScheme(
        primary = palette.accent,
        onPrimary = palette.pillDark,
        surface = palette.surface,
        background = palette.bgApp,
        onSurface = palette.textLight,
        onBackground = palette.textLight,
        secondary = palette.accent,
    )

    MaterialTheme(colorScheme = colors) {
        CompositionLocalProvider(
            LocalContentColor provides palette.textLight,
            LocalPalette provides palette,
            glassMode provides glass,
        ) {
            Box(Modifier.fillMaxSize().background(palette.bgApp)) {
                if (glass) {
                    Image(
                        painterResource(palette.textureRes),
                        contentDescription = null,
                        modifier = Modifier.fillMaxSize().alpha(0.88f),
                        contentScale = ContentScale.Crop,
                    )
                    Box(
                        Modifier
                            .fillMaxSize()
                            .drawBehind {
                                drawRect(
                                    Brush.radialGradient(
                                        colors = listOf(palette.accent.copy(alpha = 0.22f), Color.Transparent),
                                        center = Offset(size.width * 0.86f, size.height * 0.60f),
                                        radius = size.maxDimension * 0.58f,
                                    )
                                )
                            }
                    )
                }

                if (!m.ready) {
                    CircularProgressIndicator(Modifier.align(Alignment.Center), color = palette.accent)
                    return@Box
                }

                Row(
                    Modifier
                        .fillMaxSize()
                        .safeDrawingPadding()
                        .padding(10.dp),
                    horizontalArrangement = Arrangement.spacedBy(9.dp),
                ) {
                    Column(
                        Modifier.weight(1f).fillMaxHeight(),
                        verticalArrangement = Arrangement.spacedBy(9.dp),
                    ) {
                        Box(Modifier.weight(1f).fillMaxWidth()) {
                            if (m.feed.isEmpty()) EmptyFeedCard(m) else Deck(m)
                            if (m.updateVisible) UpdateRow(m)
                        }
                        Transport(m)
                        Shelf(m)
                    }

                    Sidebar(m)
                }

                if (m.sheet.isNotEmpty()) Sheets(m)
            }
        }
    }
}

@Composable
private fun EmptyFeedCard(m: PlayerModel) {
    val p = LocalPalette.current
    Column(
        Modifier
            .fillMaxSize()
            .glassPanel(p, 26.dp)
            .padding(horizontal = 20.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        VinylDiscBadge(Modifier.size(78.dp))
        Spacer(Modifier.height(12.dp))
        Text(
            "Пока нет треков",
            color = p.textLight,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            "Добавьте аудиофайлы с устройства или включите автопоиск MP3 в настройках",
            color = p.textMuted,
            fontSize = 13.sp,
            lineHeight = 18.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(max = 250.dp),
        )
        Spacer(Modifier.height(16.dp))
        GnomPrimaryButton(
            text = "Загрузить треки",
            onClick = {
                m.job {
                    val res = call(action = m.host.files::pickAudioFiles)
                    m.importTracks(res)
                }
            },
            radius = 999.dp,
            minHeight = 42.dp,
            modifier = Modifier.widthIn(min = 190.dp),
        )
        Spacer(Modifier.height(8.dp))
        GnomGhostButton(
            text = "Все MP3 с телефона",
            onClick = { m.job { m.scan() } },
            radius = 999.dp,
            minHeight = 42.dp,
            accentText = true,
            modifier = Modifier.widthIn(min = 190.dp),
        )
    }
}

@Composable
private fun Sidebar(m: PlayerModel) {
    val p = LocalPalette.current
    Column(
        Modifier.width(46.dp).fillMaxHeight(),
        verticalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .height(104.dp)
                .glassPanel(p, 24.dp)
                .padding(vertical = 6.dp),
            verticalArrangement = Arrangement.SpaceEvenly,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                Modifier.size(34.dp).clip(CircleShape).clickable { m.sheet = "search" },
                contentAlignment = Alignment.Center,
            ) {
                IconSearch15(p.iconDark)
            }
            Box(
                Modifier.size(34.dp).clip(CircleShape).clickable { m.sheet = "eq" },
                contentAlignment = Alignment.Center,
            ) {
                IconEq15(p.iconDark)
            }
            Box(
                Modifier.size(34.dp).clip(CircleShape).clickable { m.sheet = "settings" },
                contentAlignment = Alignment.Center,
            ) {
                IconGear15(p.iconDark, if (p.glass) p.ink else p.surface)
            }
        }

        Column(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .glassPanel(p, 24.dp)
                .padding(top = 10.dp, bottom = 14.dp, start = 4.dp, end = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val pct = if (m.maxVolume > 0) (100f * m.volume / m.maxVolume).roundToInt() else 0
            Text(
                pct.toString(),
                color = p.textLight,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )
            VolumeRail15(
                value = if (m.maxVolume > 0) m.volume.toFloat() / m.maxVolume else 0f,
                modifier = Modifier.weight(1f).fillMaxWidth(),
            ) { frac ->
                val level = (frac * m.maxVolume).roundToInt().coerceIn(0, m.maxVolume)
                if (level != m.volume) {
                    m.audio.setStreamVolume(3, level, 0)
                    m.volume = level
                }
            }
        }
    }
}

@Composable
private fun VolumeRail15(value: Float, modifier: Modifier, onChange: (Float) -> Unit) {
    val p = LocalPalette.current
    val latest by rememberUpdatedState(onChange)
    var dragging by remember { mutableStateOf(false) }

    Canvas(
        modifier.pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown()
                dragging = true
                fun update(y: Float) {
                    val pad = 14.dp.toPx()
                    val span = (size.height - pad * 2).coerceAtLeast(1f)
                    latest((1f - (y - pad) / span).coerceIn(0f, 1f))
                }
                update(down.position.y)
                try {
                    drag(down.id) {
                        update(it.position.y)
                        it.consume()
                    }
                } finally {
                    dragging = false
                }
            }
        }
    ) {
        val cx = size.width / 2f
        val trackW = 12.dp.toPx()
        val pad = 14.dp.toPx()
        val topY = pad
        val botY = size.height - pad
        val trackH = (botY - topY).coerceAtLeast(1f)
        val thumbY = botY - trackH * value.coerceIn(0f, 1f)

        // Track background
        drawRoundRect(
            color = if (p.glass) Color(0x88040910) else p.well,
            topLeft = Offset(cx - trackW / 2f, 0f),
            size = Size(trackW, size.height),
            cornerRadius = CornerRadius(trackW / 2f, trackW / 2f),
        )
        // Filled bottom portion
        val fillTop = thumbY.coerceIn(0f, size.height)
        if (size.height - fillTop > 1f) {
            drawRoundRect(
                color = p.accent.copy(alpha = if (p.glass) 0.48f else 0.55f),
                topLeft = Offset(cx - trackW / 2f, fillTop),
                size = Size(trackW, size.height - fillTop),
                cornerRadius = CornerRadius(trackW / 2f, trackW / 2f),
            )
        }
        // Subtle tick marks along the left side of the track (exact v1.5 .vol-tick)
        val tickCount = 13
        val tickColor = if (p.glass) Color.White.copy(alpha = 0.48f) else p.textMuted.copy(alpha = 0.55f)
        for (i in 0 until tickCount) {
            val ty = topY + trackH * i / (tickCount - 1)
            drawLine(
                color = tickColor,
                start = Offset(cx - trackW / 2f + 1.5.dp.toPx(), ty),
                end = Offset(cx - trackW / 2f + 5.5.dp.toPx(), ty),
                strokeWidth = 1.2.dp.toPx(),
                cap = StrokeCap.Round,
            )
        }

        // Thumb with v1.5 white glow on hold
        val baseR = min(size.width * 0.36f, 12.5.dp.toPx())
        val r = if (dragging) baseR * 1.12f else baseR
        if (dragging) {
            drawCircle(
                Brush.radialGradient(
                    listOf(Color.White.copy(alpha = 0.90f), Color.Transparent),
                    center = Offset(cx, thumbY),
                    radius = r * 1.9f,
                ),
                radius = r * 1.9f,
                center = Offset(cx, thumbY),
            )
        } else if (p.glass) {
            drawCircle(
                Brush.radialGradient(
                    listOf(p.accent.copy(alpha = 0.38f), Color.Transparent),
                    center = Offset(cx, thumbY),
                    radius = r * 1.7f,
                ),
                radius = r * 1.7f,
                center = Offset(cx, thumbY),
            )
        }

        if (p.glass) {
            drawCircle(
                Brush.radialGradient(
                    colors = listOf(Color.White, p.accent, Color.White.copy(alpha = 0.7f)),
                    center = Offset(cx - r * 0.28f, thumbY - r * 0.35f),
                    radius = r * 1.35f,
                ),
                radius = r,
                center = Offset(cx, thumbY),
            )
            drawCircle(
                color = if (dragging) Color.White else Color.White.copy(alpha = 0.72f),
                radius = r,
                center = Offset(cx, thumbY),
                style = Stroke(if (dragging) 1.6.dp.toPx() else 1.dp.toPx()),
            )
        } else {
            drawCircle(p.accent, r, Offset(cx, thumbY))
            if (dragging) drawCircle(Color.White, r, Offset(cx, thumbY), style = Stroke(2.dp.toPx()))
        }
    }
}

@Composable
private fun Deck(m: PlayerModel) {
    val feed = m.feed
    val count = feed.size
    val base = if (count == 1) 0 else (500000 / count) * count
    val pager = rememberPagerState(initialPage = base + m.index) { if (count == 1) 1 else max(1000000, count * 3) }
    var moving by remember { mutableStateOf(false) }

    LaunchedEffect(feed, m.index) {
        if (pager.currentPage % count != m.index || (count == 1 && pager.currentPage != 0)) {
            moving = true
            try {
                val d = m.index - pager.currentPage % count
                val delta = listOf(d, d + count, d - count).minBy { abs(it) }
                if (count > 1 && abs(delta) == 1 && pager.currentPage + delta in 0 until pager.pageCount) {
                    pager.animateScrollToPage(pager.currentPage + delta, animationSpec = tween(330))
                } else {
                    pager.scrollToPage(base + m.index)
                }
            } finally {
                moving = false
            }
        }
    }
    LaunchedEffect(pager, feed) {
        snapshotFlow { pager.settledPage }.drop(1).collect {
            if (!moving && it % count != m.index) m.play(it % count, m.options.optBoolean("autoPlayOnScroll", true))
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize().clip(RoundedCornerShape(26.dp))) {
        val peek = if (count == 1) 0.dp else minOf(108.dp, maxHeight * 0.21f)
        VerticalPager(
            state = pager,
            modifier = Modifier.fillMaxSize(),
            pageSpacing = 9.dp,
            contentPadding = PaddingValues(top = peek),
            userScrollEnabled = count > 1,
        ) { page ->
            val song = feed[page % count]
            TrackCard(m, song, page == pager.currentPage)
        }
    }
}

@Composable
private fun TrackCard(m: PlayerModel, s: Song, active: Boolean) {
    val p = LocalPalette.current
    val art by cover(m, s)
    val showArt = art != null && !m.options.optBoolean("noCovers")
    var confirmDelete by remember(s.id, active) { mutableStateOf(false) }
    var heartTick by remember(s.id) { mutableIntStateOf(0) }
    val heartScale = remember { Animatable(0.35f) }
    val heartAlpha = remember { Animatable(0f) }

    LaunchedEffect(confirmDelete) {
        if (confirmDelete) {
            delay(3000)
            confirmDelete = false
        }
    }
    LaunchedEffect(heartTick) {
        if (heartTick > 0) {
            heartScale.snapTo(0.35f)
            heartAlpha.snapTo(1f)
            coroutineScope {
                launch {
                    heartScale.animateTo(1.18f, tween(170, easing = FastOutSlowInEasing))
                    heartScale.animateTo(0.96f, tween(150))
                    heartScale.animateTo(1.25f, tween(260))
                }
                launch {
                    delay(320)
                    heartAlpha.animateTo(0f, tween(260))
                }
            }
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .glassFeedCard(p, 26.dp)
            .padding(6.dp)
    ) {
        val innerShape = RoundedCornerShape(20.dp)
        Box(
            Modifier
                .fillMaxSize()
                .clip(innerShape)
                .background(if (p.glass) Color.Transparent else p.well)
                .then(
                    if (p.glass) {
                        Modifier
                            .drawBehind {
                                drawRect(
                                    Brush.verticalGradient(listOf(p.ink.copy(0.12f), p.ink.copy(0.70f)))
                                )
                                drawRect(
                                    Brush.radialGradient(
                                        listOf(p.accent.copy(0.20f), Color.Transparent),
                                        center = Offset(size.width * 0.43f, size.height * 0.46f),
                                        radius = size.maxDimension * 0.65f,
                                    )
                                )
                            }
                            .border(1.dp, Color.White.copy(alpha = 0.09f), innerShape)
                    } else {
                        Modifier
                    }
                )
        ) {
            // Cover or Vinyl area (above the 40dp caption bar)
            Box(
                Modifier
                    .fillMaxSize()
                    .pointerInput(s.id, active) {
                        detectTapGestures(
                            onTap = { if (active) m.toggle() },
                            onLongPress = { if (active) m.sheet = "track" },
                            onDoubleTap = {
                                if (active) {
                                    m.lib.mixes.find { it.id == LIKES }?.let { m.include(it, s, onlyAdd = true) }
                                    heartTick++
                                }
                            },
                        )
                    }
            ) {
                if (showArt) {
                    Image(art!!, contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                    // Mini spinning vinyl turntable in bottom-left above caption (exact v1.5)
                    Record(
                        playing = active && m.playing && m.sheet.isEmpty(),
                        speed = m.speed,
                        mod = Modifier
                            .align(Alignment.BottomStart)
                            .padding(bottom = 38.dp)
                            .width(108.dp)
                            .aspectRatio(220f / 206f),
                    )
                } else {
                    // Full centered vinyl turntable above caption (exact v1.5)
                    Box(
                        Modifier
                            .fillMaxSize()
                            .padding(bottom = 40.dp, start = 4.dp, end = 4.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Record(
                            playing = active && m.playing && m.sheet.isEmpty(),
                            speed = m.speed,
                            mod = Modifier
                                .fillMaxHeight(0.86f)
                                .heightIn(max = 260.dp)
                                .aspectRatio(220f / 206f),
                        )
                    }
                }

                // Top-left 2-step Delete pill button (exact v1.5 .track-delete-btn)
                if (active) {
                    val delBg = if (confirmDelete) Color(0xFFA82924) else Color(0xB8070F17)
                    val delBorder = if (confirmDelete) Color(0xFFFF9A94) else Color.White.copy(alpha = 0.28f)
                    val delFg = if (confirmDelete) Color(0xFFFFF5F5) else p.textSoft
                    Row(
                        Modifier
                            .align(Alignment.TopStart)
                            .padding(10.dp)
                            .height(30.dp)
                            .widthIn(min = 30.dp)
                            .clip(CircleShape)
                            .background(delBg)
                            .border(1.dp, delBorder, CircleShape)
                            .clickable {
                                if (confirmDelete) {
                                    confirmDelete = false
                                    m.remove(s)
                                } else {
                                    confirmDelete = true
                                }
                            }
                            .padding(horizontal = if (confirmDelete) 10.dp else 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        IconTrash15(delFg)
                        if (confirmDelete) {
                            Text("Удалить?", color = delFg, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }

                    // Right-side vertical speed control above the tonearm (exact v1.5 .speed-control)
                    SpeedControl15(
                        m = m,
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .padding(end = 10.dp, bottom = 52.dp, top = 16.dp)
                            .fillMaxHeight(0.62f)
                            .width(40.dp),
                    )
                }

                // Double-tap heart burst animation
                if (heartAlpha.value > 0.01f) {
                    Icon(
                        Icons.Default.Favorite,
                        contentDescription = null,
                        tint = p.accent,
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(bottom = 30.dp)
                            .size(78.dp)
                            .graphicsLayer {
                                scaleX = heartScale.value
                                scaleY = heartScale.value
                                alpha = heartAlpha.value
                            },
                    )
                }
            }

            // Bottom Caption Bar overlaying the cover (exact v1.5 .cover-caption)
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(40.dp)
                    .background(
                        if (p.glass) {
                            Brush.verticalGradient(
                                listOf(
                                    Color(if (active) 0xBF0B0F16.toInt() else 0x990B0F16.toInt()),
                                    Color(if (active) 0xF2070B12.toInt() else 0xEB070B12.toInt()),
                                )
                            )
                        } else {
                            SolidColor(p.surface)
                        }
                    )
                    .drawBehind {
                        if (p.glass) {
                            drawLine(Color.White.copy(0.14f), Offset(0f, 0.5f), Offset(size.width, 0.5f), 1.dp.toPx())
                        }
                    }
                    .clickable(enabled = active) { m.sheet = "track" }
                    .padding(horizontal = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    s.title,
                    color = p.textLight,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
private fun SpeedControl15(m: PlayerModel, modifier: Modifier) {
    val p = LocalPalette.current
    var value by remember(m.speed) { mutableFloatStateOf(m.speed) }
    var dragging by remember { mutableStateOf(false) }
    val pct = ((value - 1f) * 100f).roundToInt()
    val modified = pct != 0
    val label = if (pct > 0) "+$pct%" else "$pct%"

    LaunchedEffect(value) {
        delay(90)
        if (abs(value - m.speed) > 0.005f) m.set("playbackRate", value)
    }

    Column(
        modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Box(
            Modifier
                .widthIn(min = 36.dp)
                .height(22.dp)
                .clip(CircleShape)
                .background(if (p.glass) Color(0xB8070F17) else p.well)
                .border(1.dp, if (modified) p.accent else Color.White.copy(alpha = 0.28f), CircleShape)
                .clickable {
                    value = 1f
                    m.set("playbackRate", 1f)
                }
                .padding(horizontal = 5.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                label,
                color = if (modified) p.accent else p.textSoft,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
            )
        }

        Canvas(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        dragging = true
                        fun update(y: Float) {
                            val pad = 10.dp.toPx()
                            val span = (size.height - pad * 2).coerceAtLeast(1f)
                            val frac = (1f - (y - pad) / span).coerceIn(0f, 1f)
                            val snapped = (frac * 100f).roundToInt() / 100f + 0.5f
                            value = if (abs(snapped - 1f) < 0.025f) 1f else snapped
                        }
                        update(down.position.y)
                        try {
                            drag(down.id) {
                                update(it.position.y)
                                it.consume()
                            }
                        } finally {
                            dragging = false
                        }
                    }
                }
        ) {
            val cx = size.width / 2f
            val trackW = 11.dp.toPx()
            val pad = 10.dp.toPx()
            val topY = pad
            val botY = size.height - pad
            val span = (botY - topY).coerceAtLeast(1f)
            val midY = (topY + botY) / 2f
            val frac = (value - 0.5f).coerceIn(0f, 1f)
            val thumbY = botY - span * frac

            // Track pill
            drawRoundRect(
                color = if (p.glass) Color(0xB8070F17) else p.well,
                topLeft = Offset(cx - trackW / 2f, 0f),
                size = Size(trackW, size.height),
                cornerRadius = CornerRadius(trackW / 2f, trackW / 2f),
            )
            drawRoundRect(
                color = Color.White.copy(alpha = 0.28f),
                topLeft = Offset(cx - trackW / 2f, 0f),
                size = Size(trackW, size.height),
                cornerRadius = CornerRadius(trackW / 2f, trackW / 2f),
                style = Stroke(1.dp.toPx()),
            )
            // Center 0% mark
            drawLine(
                color = Color.White.copy(alpha = 0.8f),
                start = Offset(cx - trackW / 2f + 1.dp.toPx(), midY),
                end = Offset(cx + trackW / 2f - 1.dp.toPx(), midY),
                strokeWidth = 1.6.dp.toPx(),
            )
            // Accent fill from center to thumb
            val fillTop = min(midY, thumbY)
            val fillH = abs(midY - thumbY)
            if (fillH > 1f) {
                drawRoundRect(
                    color = p.accent,
                    topLeft = Offset(cx - trackW / 2f + 2.dp.toPx(), fillTop),
                    size = Size(trackW - 4.dp.toPx(), fillH),
                    cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx()),
                )
            }
            // Gem thumb
            val r = (if (dragging) 10.dp else 9.dp).toPx()
            if (dragging) {
                drawCircle(
                    Brush.radialGradient(listOf(Color.White.copy(0.92f), Color.Transparent), Offset(cx, thumbY), r * 1.9f),
                    r * 1.9f,
                    Offset(cx, thumbY),
                )
            } else if (p.glass) {
                drawCircle(
                    Brush.radialGradient(listOf(p.accent.copy(0.4f), Color.Transparent), Offset(cx, thumbY), r * 1.6f),
                    r * 1.6f,
                    Offset(cx, thumbY),
                )
            }
            if (p.glass) {
                drawCircle(
                    Brush.radialGradient(
                        listOf(Color.White, p.accent, Color.White.copy(0.68f)),
                        Offset(cx - r * 0.28f, thumbY - r * 0.35f),
                        r * 1.35f,
                    ),
                    r,
                    Offset(cx, thumbY),
                )
                drawCircle(Color.White.copy(0.75f), r, Offset(cx, thumbY), style = Stroke(1.dp.toPx()))
            } else {
                drawCircle(p.accent, r, Offset(cx, thumbY))
            }
        }
    }
}

@Composable
internal fun VinylDiscBadge(modifier: Modifier = Modifier) {
    val v = LocalPalette.current.vinyl
    Canvas(modifier) {
        val r = size.minDimension * 0.46f
        val c = center
        drawCircle(v.discFill, r, c)
        drawCircle(v.discStroke, r, c, style = Stroke(r * 0.05f))
        drawCircle(v.grooveDark, r * 0.86f, c, style = Stroke(r * 0.02f))
        drawCircle(v.grooveLight, r * 0.74f, c, style = Stroke(r * 0.018f))
        drawCircle(v.grooveDark, r * 0.62f, c, style = Stroke(r * 0.02f))
        drawCircle(v.labelFill, r * 0.34f, c)
        drawCircle(v.labelStroke, r * 0.34f, c, style = Stroke(r * 0.032f))
        drawCircle(v.innerRing, r * 0.17f, c)
        drawCircle(v.discFill, r * 0.08f, c)
    }
}

@Composable
internal fun Record(playing: Boolean, speed: Float, mod: Modifier) {
    val v = LocalPalette.current.vinyl
    val lifecycle = LocalLifecycleOwner.current
    var angle by remember { mutableFloatStateOf(0f) }
    val arm by animateFloatAsState(
        targetValue = if (playing) 0f else -28f,
        animationSpec = tween(1400, easing = CubicBezierEasing(0.38f, 0f, 0.24f, 1f)),
        label = "needle",
    )

    LaunchedEffect(playing, speed, lifecycle) {
        if (playing) {
            lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                var time = android.os.SystemClock.elapsedRealtime()
                while (isActive) {
                    delay(32)
                    val now = android.os.SystemClock.elapsedRealtime()
                    angle = (angle + (now - time) * 0.04f * speed) % 360f
                    time = now
                }
            }
        }
    }

    // Exact v1.5 220x206 turntable coordinates
    Box(mod) {
        // Spinning Vinyl Disc positioned at left=11.82%, top=9.71%, w=67.27%, h=71.84%
        Canvas(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    transformOrigin = TransformOrigin(0.4545f, 0.4563f)
                    rotationZ = angle
                }
        ) {
            val sx = size.width / 220f
            val sy = size.height / 206f
            val s = min(sx, sy)
            val cx = 100f * sx
            val cy = 94f * sy
            val c = Offset(cx, cy)
            val r = 74f * s

            drawCircle(v.discFill, r, c)
            drawCircle(v.discStroke, r, c, style = Stroke(3.6f * s))
            drawCircle(v.grooveDark, r * (71f / 82f), c, style = Stroke(1.4f * s))
            drawCircle(v.grooveLight, r * (61f / 82f), c, style = Stroke(1.2f * s))
            drawCircle(v.grooveDark, r * (51f / 82f), c, style = Stroke(1.4f * s))
            drawCircle(v.grooveLight, r * (41f / 82f), c, style = Stroke(1.2f * s))

            // Specular highlight arcs
            val arcR = r * (68f / 82f)
            val arcTopLeft = Offset(cx - arcR, cy - arcR)
            val arcSize = Size(arcR * 2f, arcR * 2f)
            drawArc(v.arcHighlight.copy(alpha = 0.55f), 205f, 36f, false, arcTopLeft, arcSize, style = Stroke(4.4f * s, cap = StrokeCap.Round))
            drawArc(v.arcHighlight.copy(alpha = 0.55f), 25f, 36f, false, arcTopLeft, arcSize, style = Stroke(4.4f * s, cap = StrokeCap.Round))

            // Center label
            val lr = r * (27f / 82f)
            drawCircle(v.labelFill, lr, c)
            drawCircle(v.labelStroke, lr, c, style = Stroke(2.2f * s))
            val sheenR = r * (20f / 82f)
            drawArc(
                v.labelSheen.copy(alpha = 0.85f),
                215f,
                55f,
                false,
                Offset(cx - sheenR, cy - sheenR),
                Size(sheenR * 2f, sheenR * 2f),
                style = Stroke(2.6f * s, cap = StrokeCap.Round),
            )
            drawCircle(v.innerRing, r * (14f / 82f), c)
            drawCircle(v.discFill, r * (6f / 82f), c)
            drawCircle(v.labelStroke, r * (6f / 82f), c, style = Stroke(1.3f * s))
        }

        // Tonearm base + rotating tonearm (exact pivot at 190, 164 in 220x206)
        Canvas(Modifier.fillMaxSize()) {
            val sx = size.width / 220f
            val sy = size.height / 206f
            val s = min(sx, sy)
            val pivot = Offset(190f * sx, 164f * sy)

            // Base
            drawCircle(v.armBaseFill, 15f * s, pivot)
            drawCircle(v.armBaseStroke, 15f * s, pivot, style = Stroke(2.6f * s))
            drawCircle(v.armBaseInner, 10f * s, pivot)

            rotate(arm, pivot) {
                val shadowPath = Path().apply {
                    moveTo(190f * sx, 166f * sy)
                    cubicTo(174f * sx, 170f * sy, 164f * sx, 176f * sy, 152f * sx, 174f * sy)
                    cubicTo(141f * sx, 172f * sy, 134f * sx, 160f * sy, 125f * sx, 145f * sy)
                }
                drawPath(shadowPath, v.armShadow.copy(alpha = 0.45f), style = Stroke(7f * s, cap = StrokeCap.Round))

                val armPath = Path().apply {
                    moveTo(190f * sx, 164f * sy)
                    cubicTo(174f * sx, 168f * sy, 164f * sx, 174f * sy, 152f * sx, 172f * sy)
                    cubicTo(141f * sx, 170f * sy, 134f * sx, 158f * sy, 125f * sx, 143f * sy)
                }
                drawPath(armPath, v.armBody, style = Stroke(5.2f * s, cap = StrokeCap.Round))

                val sheenPath = Path().apply {
                    moveTo(186f * sx, 164.5f * sy)
                    cubicTo(172f * sx, 168f * sy, 163f * sx, 172.5f * sy, 153f * sx, 170.8f * sy)
                    cubicTo(143.5f * sx, 169f * sy, 136f * sx, 158f * sy, 128f * sx, 145f * sy)
                }
                drawPath(sheenPath, v.armSheen.copy(alpha = 0.85f), style = Stroke(1.6f * s, cap = StrokeCap.Round))

                // Cartridge head at (124, 142) rotated 34 deg
                val headCenter = Offset(124f * sx, 142f * sy)
                rotate(34f, headCenter) {
                    val rectTopLeft = Offset(headCenter.x - 5.5f * s, headCenter.y - 11f * s)
                    val rectSize = Size(11f * s, 17f * s)
                    val cr = CornerRadius(3f * s, 3f * s)
                    drawRoundRect(v.cartFill, rectTopLeft, rectSize, cr)
                    drawRoundRect(v.labelStroke, rectTopLeft, rectSize, cr, style = Stroke(2f * s))
                    drawCircle(v.labelStroke, 1.8f * s, Offset(headCenter.x, headCenter.y - 6f * s))
                }

                // Pivot cap
                drawCircle(v.pivotFill, 7.5f * s, pivot)
                drawCircle(v.labelStroke, 7.5f * s, pivot, style = Stroke(2f * s))
                drawCircle(v.discFill, 2.8f * s, pivot)
            }
        }
    }
}

private val artCache = android.util.LruCache<String, ImageBitmap>(6)

internal fun evictArtCache(song: Song) {
    val key = JSONArray(listOf(song.id, song.title)).toString()
    artCache.remove(key)
}

@Composable
internal fun cover(m: PlayerModel, s: Song): State<ImageBitmap?> {
    val enabled = !m.options.optBoolean("noCovers")
    val online = m.options.optBoolean("onlineCovers")
    val key = remember(s.id, s.title) { JSONArray(listOf(s.id, s.title)).toString() }
    return produceState<ImageBitmap?>(if (enabled) artCache.get(key) else null, key, enabled, online) {
        value = if (enabled) artCache.get(key) else null
        if (!enabled || value != null) return@produceState
        val args = json("key" to key, "path" to s.path, "contentUri" to s.uri)
        try {
            var file = call(args, m.host.covers::loadCover).text("path")
            if (file.isBlank() && online) {
                delay(480)
                val url = m.catalog.image(s.title)
                if (url.isNotBlank()) file = call(args.put("url", url), m.host.covers::loadCover).text("path")
            }
            if (file.isNotBlank()) {
                value = withContext(Dispatchers.IO) {
                    BitmapFactory.decodeFile(file)?.asImageBitmap()?.also { artCache.put(key, it) }
                }
            }
        } catch (_: Exception) {
        }
    }
}

@Composable
private fun Transport(m: PlayerModel) {
    val p = LocalPalette.current
    Column(
        Modifier
            .fillMaxWidth()
            .glassPanel(p, 26.dp)
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Timeline15(m)

        Row(
            Modifier.fillMaxWidth().padding(vertical = 2.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val repeat = m.options.optBoolean("repeat")
            val shuffle = m.options.optBoolean("shuffle")

            Box(
                Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .then(if (repeat && p.glass) Modifier.glowCircle(p.accent.copy(alpha = 0.28f), 6.dp) else Modifier)
                    .clickable { m.set("repeat", !repeat) },
                contentAlignment = Alignment.Center,
            ) {
                IconRepeat15(if (repeat) p.accent else p.iconMuted)
            }

            // Center Transport Pill with overlapping glowing Play/Pause orb (exact v1.5)
            Box(
                Modifier.width(156.dp).height(64.dp),
                contentAlignment = Alignment.Center,
            ) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .glassLens(p, CircleShape)
                        .padding(horizontal = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier
                            .width(48.dp)
                            .fillMaxHeight()
                            .clip(CircleShape)
                            .clickable { m.play(m.index - 1) },
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        IconChevron15(left = true, color = p.iconDark, modifier = Modifier.padding(start = 10.dp).size(20.dp))
                    }
                    Box(
                        Modifier
                            .width(48.dp)
                            .fillMaxHeight()
                            .clip(CircleShape)
                            .clickable { m.play(m.index + 1) },
                        contentAlignment = Alignment.CenterEnd,
                    ) {
                        IconChevron15(left = false, color = p.iconDark, modifier = Modifier.padding(end = 10.dp).size(20.dp))
                    }
                }

                // Glowing Play / Pause Gem Orb
                Box(
                    Modifier
                        .size(64.dp)
                        .then(if (p.glass) Modifier.glowCircle(p.accent.copy(alpha = 0.28f), 10.dp) else Modifier)
                        .gemSurface(p, CircleShape)
                        .clickable { m.toggle() },
                    contentAlignment = Alignment.Center,
                ) {
                    Canvas(Modifier.size(30.dp)) {
                        val dark = p.pillDark
                        if (m.playing) {
                            val barW = size.width * 0.19f
                            val barH = size.height * 0.62f
                            val top = (size.height - barH) / 2f
                            val cr = CornerRadius(barW / 2f, barW / 2f)
                            drawRoundRect(dark, Offset(size.width * 0.25f, top), Size(barW, barH), cr)
                            drawRoundRect(dark, Offset(size.width * 0.56f, top), Size(barW, barH), cr)
                        } else {
                            val path = Path().apply {
                                moveTo(size.width * 0.34f, size.height * 0.21f)
                                lineTo(size.width * 0.78f, size.height * 0.50f)
                                lineTo(size.width * 0.34f, size.height * 0.79f)
                                close()
                            }
                            drawPath(path, dark)
                            drawPath(path, dark, style = Stroke(2.dp.toPx(), join = StrokeJoin.Round))
                        }
                    }
                }
            }

            Box(
                Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .then(if (shuffle && p.glass) Modifier.glowCircle(p.accent.copy(alpha = 0.28f), 6.dp) else Modifier)
                    .clickable { m.set("shuffle", !shuffle) },
                contentAlignment = Alignment.Center,
            ) {
                IconShuffle15(if (shuffle) p.accent else p.iconMuted)
            }
        }
    }
}

@Composable
private fun Timeline15(m: PlayerModel) {
    val p = LocalPalette.current
    var drag by remember { mutableStateOf<Float?>(null) }
    val fraction = drag ?: (m.position.toFloat() / m.duration.coerceAtLeast(1)).coerceIn(0f, 1f)
    fun fmt(ms: Long): String {
        val s = (ms / 1000.0 / m.speed).toInt().coerceAtLeast(0)
        return "${s / 60}:${(s % 60).toString().padStart(2, '0')}"
    }
    val curText = fmt((fraction * m.duration).toLong())
    val durText = fmt(m.duration)

    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        // Centered bold current time on top (exact v1.5 .time-current)
        Text(curText, color = p.textLight, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Text(curText, color = if (p.glass) Color(0xFFE4EDF5) else p.textMuted, fontSize = 11.5.sp, fontWeight = FontWeight.Medium)
            Canvas(
                Modifier
                    .weight(1f)
                    .height(20.dp)
                    .pointerInput(m.duration) {
                        awaitEachGesture {
                            val down = awaitFirstDown()
                            fun frac(x: Float): Float {
                                val pad = 7.dp.toPx()
                                return ((x - pad) / (size.width - pad * 2).coerceAtLeast(1f)).coerceIn(0f, 1f)
                            }
                            var cur = frac(down.position.x)
                            drag = cur
                            drag(down.id) {
                                cur = frac(it.position.x)
                                drag = cur
                                it.consume()
                            }
                            m.position = (cur * m.duration).toLong()
                            if (MediaPlaybackService.isUsingNativePlayer) {
                                m.command(MediaPlaybackService.ACTION_SEEK_NATIVE, m.position)
                            }
                            drag = null
                        }
                    }
            ) {
                val cy = size.height / 2f
                val pad = 7.dp.toPx()
                val trackH = 4.dp.toPx()
                val startX = pad
                val endX = size.width - pad
                val thumbX = startX + (endX - startX) * fraction

                drawLine(Color.White.copy(alpha = 0.27f), Offset(startX, cy), Offset(endX, cy), trackH, StrokeCap.Round)
                drawLine(p.accent, Offset(startX, cy), Offset(thumbX, cy), trackH, StrokeCap.Round)

                val r = 6.5.dp.toPx()
                if (p.glass) {
                    drawCircle(
                        Brush.radialGradient(listOf(p.accent.copy(0.45f), Color.Transparent), Offset(thumbX, cy), r * 1.8f),
                        r * 1.8f,
                        Offset(thumbX, cy),
                    )
                    drawCircle(
                        Brush.radialGradient(listOf(Color.White, p.accent, Color.White.copy(0.65f)), Offset(thumbX - r * 0.25f, cy - r * 0.35f), r * 1.35f),
                        r,
                        Offset(thumbX, cy),
                    )
                    drawCircle(Color.White.copy(0.75f), r, Offset(thumbX, cy), style = Stroke(1.dp.toPx()))
                } else {
                    drawCircle(p.accent, r, Offset(thumbX, cy))
                }
            }
            Text(durText, color = if (p.glass) Color(0xFFE4EDF5) else p.textMuted, fontSize = 11.5.sp, fontWeight = FontWeight.Medium)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Shelf(m: PlayerModel) {
    val p = LocalPalette.current
    Column(
        Modifier
            .fillMaxWidth()
            .glassPanel(p, 26.dp, accentOutline = m.adding)
            .padding(top = 8.dp, bottom = 8.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Box(
                Modifier
                    .weight(1f)
                    .height(30.dp)
                    .then(if (m.adding) Modifier.gemSurface(p, CircleShape) else Modifier.glassLens(p, CircleShape))
                    .clickable {
                        if (m.adding) m.adding = false else m.sheet = "add"
                    }
                    .padding(horizontal = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    if (m.adding) "Выберите плейлист" else "Создать плейлист",
                    color = if (m.adding) p.pillDark else p.textSoft,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            val rot by animateFloatAsState(if (m.adding) 45f else 0f, tween(180), label = "addRot")
            Box(
                Modifier
                    .size(30.dp)
                    .then(if (m.adding) Modifier.gemSurface(p, CircleShape) else Modifier.glassLens(p, CircleShape))
                    .clickable {
                        if (m.song != null) m.adding = !m.adding else m.sheet = "add"
                    },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Default.Add,
                    contentDescription = "Добавить в плейлист",
                    tint = if (m.adding) p.pillDark else p.textLight,
                    modifier = Modifier.size(18.dp).graphicsLayer { rotationZ = rot },
                )
            }
        }

        LazyRow(
            contentPadding = PaddingValues(horizontal = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(9.dp),
        ) {
            items(m.lib.mixes, key = { it.id }) { mix ->
                val keys = remember(mix.keys) { if (mix.keys.size > 128) mix.keys.toHashSet() else mix.keys }
                val contains = m.song?.key in keys
                val selected = mix.id == m.lib.selected
                val itemShape = RoundedCornerShape(14.dp)
                val itemBg = when {
                    selected -> p.accent.copy(alpha = 0.14f)
                    p.glass -> Color(0x33030810)
                    else -> p.well
                }
                val borderColor = when {
                    m.adding && contains -> p.accent
                    m.adding -> p.textSoft.copy(alpha = 0.55f)
                    selected -> p.accent
                    else -> Color.White.copy(alpha = 0.11f)
                }
                val borderWidth = if (selected || (m.adding && contains)) 1.6.dp else 1.dp

                Column(
                    Modifier
                        .width(82.dp)
                        .clip(itemShape)
                        .background(itemBg)
                        .border(borderWidth, borderColor, itemShape)
                        .combinedClickable(
                            onClick = {
                                if (m.adding) m.song?.let { m.include(mix, it) }
                                else {
                                    m.mixId = mix.id
                                    m.sheet = "mix"
                                }
                            },
                            onLongClick = {
                                m.mixId = mix.id
                                m.sheet = "mixEdit"
                            },
                        )
                        .padding(horizontal = 5.dp, vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Box(
                        Modifier
                            .size(46.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(p.accent.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        val art by produceState<ImageBitmap?>(null, mix.art) {
                            value = withContext(Dispatchers.Default) { mixThumbnail(mix.art) }
                        }
                        if (art != null && !m.options.optBoolean("noCovers")) {
                            Image(art!!, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                        } else if (mix.id == LIKES) {
                            Icon(Icons.Default.Favorite, "Избранное", tint = p.accent, modifier = Modifier.size(26.dp))
                        } else {
                            VinylDiscBadge(Modifier.size(38.dp))
                        }

                        if (contains) {
                            Box(
                                Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(2.dp)
                                    .size(17.dp)
                                    .clip(CircleShape)
                                    .background(p.accent)
                                    .border(1.5.dp, Color(0xFF181810), CircleShape),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(Icons.Default.Check, "В плейлисте", tint = p.pillDark, modifier = Modifier.size(12.dp))
                            }
                        }

                        if (selected) {
                            Box(
                                Modifier
                                    .align(Alignment.BottomStart)
                                    .padding(3.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(p.surfaceDark)
                                    .padding(horizontal = 4.dp, vertical = 1.dp),
                            ) {
                                Text("▶", color = p.accent, fontSize = 8.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }

                    Text(
                        mix.name,
                        color = p.textLight,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().basicMarquee(),
                    )
                }
            }
        }
    }
}
