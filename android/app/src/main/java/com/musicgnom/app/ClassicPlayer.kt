package com.musicgnom.app

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlin.math.*

@Composable
internal fun ClassicSidebar(m: PlayerModel) {
    val p = LocalPalette.current

    Column(
        Modifier.width(46.dp).fillMaxHeight(),
        verticalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .height(112.dp)
                .glassPanel(p, 24.dp)
                .padding(vertical = 8.dp),
            verticalArrangement = Arrangement.SpaceEvenly,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                Modifier.size(32.dp).guideTarget(m, Hint.SEARCH).clip(CircleShape).clickable { m.sheet = "search" },
                contentAlignment = Alignment.Center,
            ) {
                IconSearch15(p.iconDark)
            }
            Box(
                Modifier.size(32.dp).guideTarget(m, Hint.EQ).clip(CircleShape).clickable { m.sheet = "eq" },
                contentAlignment = Alignment.Center,
            ) {
                IconEq15(p.iconDark)
            }
            Box(
                Modifier.size(32.dp).guideTarget(m, Hint.SETTINGS).clip(CircleShape).clickable { m.sheet = "settings" },
                contentAlignment = Alignment.Center,
            ) {
                IconGear15(p.iconDark, if (p.glass) p.ink else p.surface)
            }
        }

        VolumePanel(m, Modifier.weight(1f).fillMaxWidth().guideTarget(m, Hint.VOLUME))
    }
}

@Composable
private fun VolumePanel(m: PlayerModel, modifier: Modifier) {
    val p = LocalPalette.current
    val volume = m.musicVolume.state
    val draggingVol by remember(volume) { derivedStateOf { volume.dragging } }
    val targetVol by remember(volume) { derivedStateOf { volume.fraction } }
    var visualVol by remember(volume) { mutableFloatStateOf(volume.fraction) }
    val displayPercent by remember { derivedStateOf { (visualVol * 100f).roundToInt().coerceIn(0, 100) } }

    // Silky v1.5 exponential inertia glide: starts moving immediately on frame 1, lags slightly on fast drags, glides softly to a stop
    LaunchedEffect(Unit) {
        while (isActive) {
            snapshotFlow { abs(targetVol - visualVol) > 0.0004f }.first { it }
            var lastNanos = 0L
            while (abs(targetVol - visualVol) > 0.0004f) {
                withFrameNanos { now ->
                    val dtMs = if (lastNanos == 0L) 16f else ((now - lastNanos) / 1_000_000f).coerceIn(1f, 34f)
                    lastNanos = now
                    val tauMs = if (draggingVol) 45f else 95f
                    val alpha = 1f - exp(-dtMs / tauMs)
                    visualVol += (targetVol - visualVol) * alpha
                }
            }
            visualVol = targetVol
        }
    }

    Column(
        modifier
            .glassPanel(p, 24.dp)
            .padding(top = 10.dp, bottom = 14.dp, start = 4.dp, end = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            displayPercent.toString(),
            color = p.textLight,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
        )
        VolumeRail15(
            valueProvider = { visualVol },
            draggingProvider = { draggingVol },
            onDragState = volume::drag,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            onChange = volume::move,
        )
    }
}

@Composable
private fun VolumeRail15(
    valueProvider: () -> Float,
    draggingProvider: () -> Boolean,
    onDragState: (Boolean) -> Unit,
    modifier: Modifier,
    onChange: (Float) -> Unit,
) {
    val p = LocalPalette.current
    val latest by rememberUpdatedState(onChange)
    val latestDrag by rememberUpdatedState(onDragState)

    Box(
        modifier
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    latestDrag(true)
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
                        latestDrag(false)
                    }
                }
            }
            .drawWithCache {
                val cx = size.width / 2f
                val trackW = 12.dp.toPx()
                val pad = 14.dp.toPx()
                val topY = pad
                val botY = size.height - pad
                val trackH = (botY - topY).coerceAtLeast(1f)
                val trackCorner = CornerRadius(trackW / 2f, trackW / 2f)
                val trackBg = if (p.glass) Color(0x88040910) else p.well
                val fillColor = p.accent.copy(alpha = if (p.glass) 0.48f else 0.55f)
                val tickColor = if (p.glass) Color.White.copy(alpha = 0.48f) else p.textMuted.copy(alpha = 0.55f)
                val tickX0 = cx - trackW / 2f + 1.5.dp.toPx()
                val tickX1 = cx - trackW / 2f + 5.5.dp.toPx()
                val tickW = 1.2.dp.toPx()

                val baseR = min(size.width * 0.36f, 12.5.dp.toPx())
                val dragR = baseR * 1.12f
                val dragGlowR = dragR * 1.9f
                val idleGlowR = baseR * 1.7f
                val dragGlowBrush = Brush.radialGradient(listOf(Color.White.copy(alpha = 0.90f), Color.Transparent), Offset.Zero, dragGlowR)
                val idleGlowBrush = Brush.radialGradient(listOf(p.accent.copy(alpha = 0.38f), Color.Transparent), Offset.Zero, idleGlowR)
                val glassThumbIdle = Brush.radialGradient(
                    colors = listOf(Color.White, p.accent, Color.White.copy(alpha = 0.7f)),
                    center = Offset(-baseR * 0.28f, -baseR * 0.35f),
                    radius = baseR * 1.35f,
                )
                val glassThumbDrag = Brush.radialGradient(
                    colors = listOf(Color.White, p.accent, Color.White.copy(alpha = 0.7f)),
                    center = Offset(-dragR * 0.28f, -dragR * 0.35f),
                    radius = dragR * 1.35f,
                )
                val strokeIdle = Stroke(1.dp.toPx())
                val strokeDrag = Stroke(1.6.dp.toPx())
                val strokePlainDrag = Stroke(2.dp.toPx())

                onDrawBehind {
                    val value = valueProvider().coerceIn(0f, 1f)
                    val dragging = draggingProvider()
                    val thumbY = botY - trackH * value

                    drawRoundRect(trackBg, Offset(cx - trackW / 2f, 0f), Size(trackW, size.height), trackCorner)
                    val fillTop = thumbY.coerceIn(0f, size.height)
                    if (size.height - fillTop > 1f) {
                        drawRoundRect(fillColor, Offset(cx - trackW / 2f, fillTop), Size(trackW, size.height - fillTop), trackCorner)
                    }
                    for (i in 0 until 13) {
                        val ty = topY + trackH * i / 12f
                        drawLine(tickColor, Offset(tickX0, ty), Offset(tickX1, ty), tickW, StrokeCap.Round)
                    }

                    val r = if (dragging) dragR else baseR
                    translate(cx, thumbY) {
                        if (dragging) {
                            drawCircle(dragGlowBrush, dragGlowR, Offset.Zero)
                        } else if (p.glass) {
                            drawCircle(idleGlowBrush, idleGlowR, Offset.Zero)
                        }
                        if (p.glass) {
                            drawCircle(if (dragging) glassThumbDrag else glassThumbIdle, r, Offset.Zero)
                            drawCircle(
                                color = if (dragging) Color.White else Color.White.copy(alpha = 0.72f),
                                radius = r,
                                center = Offset.Zero,
                                style = if (dragging) strokeDrag else strokeIdle,
                            )
                        } else {
                            drawCircle(p.accent, r, Offset.Zero)
                            if (dragging) drawCircle(Color.White, r, Offset.Zero, style = strokePlainDrag)
                        }
                    }
                }
            }
    )
}

@Composable
internal fun ClassicTransport(m: PlayerModel, modifier: Modifier) {
    val p = LocalPalette.current
    Column(
        modifier.guideTarget(m, Hint.CONTROLS)
            .fillMaxWidth()
            .glassPanel(p, 26.dp)
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        PlayerTimeline(m, classic = true)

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
                val isPlaying = m.playing
                val iconScale by animateFloatAsState(
                    targetValue = if (isPlaying) 1f else 0.96f,
                    animationSpec = spring(dampingRatio = 0.65f, stiffness = 500f),
                    label = "playPauseScale",
                )
                Box(
                    Modifier
                        .size(64.dp)
                        .then(if (p.glass) Modifier.glowCircle(p.accent.copy(alpha = 0.28f), 10.dp) else Modifier)
                        .gemSurface(p, CircleShape)
                        .clickable { m.toggle() },
                    contentAlignment = Alignment.Center,
                ) {
                    PlaybackGlyph(isPlaying, p.pillDark,
                        Modifier.size(30.dp).graphicsLayer { scaleX = iconScale; scaleY = iconScale })
                }
            }

            Box(
                Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .then(if (shuffle && p.glass) Modifier.glowCircle(p.accent.copy(alpha = 0.28f), 6.dp) else Modifier)
                    .clickable { m.toggleShuffle() },
                contentAlignment = Alignment.Center,
            ) {
                IconShuffle15(if (shuffle) p.accent else p.iconMuted)
            }
        }
    }
}

internal fun Modifier.classicSeekTrack(p: GnomPalette, fraction: () -> Float): Modifier =
    this.drawWithCache {
        val cy = size.height / 2f
        val pad = 7.dp.toPx()
        val trackH = 4.dp.toPx()
        val startX = pad
        val endX = size.width - pad
        val trackColor = Color.White.copy(alpha = 0.27f)
        val r = 6.5.dp.toPx()
        val glowR = r * 1.8f
        val glowBrush = Brush.radialGradient(listOf(p.accent.copy(0.45f), Color.Transparent), Offset.Zero, glowR)
        val thumbBrush = Brush.radialGradient(
            listOf(Color.White, p.accent, Color.White.copy(0.65f)),
            Offset(-r * 0.25f, -r * 0.35f),
            r * 1.35f,
        )
        val ringColor = Color.White.copy(0.75f)
        val ringStroke = Stroke(1.dp.toPx())

        onDrawBehind {
            val f = fraction()
            val thumbX = startX + (endX - startX) * f
            drawLine(trackColor, Offset(startX, cy), Offset(endX, cy), trackH, StrokeCap.Round)
            drawLine(p.accent, Offset(startX, cy), Offset(thumbX, cy), trackH, StrokeCap.Round)

            translate(thumbX, cy) {
                if (p.glass) {
                    drawCircle(glowBrush, glowR, Offset.Zero)
                    drawCircle(thumbBrush, r, Offset.Zero)
                    drawCircle(ringColor, r, Offset.Zero, style = ringStroke)
                } else {
                    drawCircle(p.accent, r, Offset.Zero)
                }
            }
        }
    }

@Composable
internal fun BoxScope.ClassicCaption(m: PlayerModel, s: Song, active: Boolean) {
    val p = LocalPalette.current
    val captionBg = remember(p.glass, p.surface, active) {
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
    }
    Box(
        Modifier
            .align(Alignment.BottomCenter)
            .fillMaxWidth()
            .height(40.dp)
            .background(captionBg)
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

@Composable
internal fun ClassicShelfHeader(m: PlayerModel, shelfHeight: ShelfHeight) {
    val p = LocalPalette.current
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

        ShelfHandle(shelfHeight, classic = true, modifier = Modifier.width(56.dp))
        val rot by animateFloatAsState(if (m.adding) 45f else 0f, tween(180), label = "addRot")
        Box(
            Modifier.guideTarget(m, Hint.ADD)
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
}

internal fun Modifier.classicPlaylistTile(
    p: GnomPalette, selected: Boolean, adding: Boolean, contains: Boolean, shape: Shape,
): Modifier {
    val fill = when {
        selected -> p.accent.copy(.14f)
        p.glass -> Color(0x33030810)
        else -> p.well
    }
    val outline = when {
        adding && contains -> p.accent
        adding -> p.textSoft.copy(.55f)
        selected -> p.accent
        else -> Color.White.copy(.11f)
    }
    return width(82.dp).clip(shape).background(fill)
        .border(if (selected || (adding && contains)) 1.6.dp else 1.dp, outline, shape)
}
