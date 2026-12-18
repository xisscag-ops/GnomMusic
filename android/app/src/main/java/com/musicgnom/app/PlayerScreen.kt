package com.musicgnom.app

import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.animation.core.*
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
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
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlin.math.*

internal val accent @Composable get() = LocalPalette.current.accent
internal val glassMode = staticCompositionLocalOf { true }

private val CardInnerShape = RoundedCornerShape(20.dp)
private val CardOuterShape = RoundedCornerShape(26.dp)
private val VinylCenter = Offset(100f, 94f)
private const val VinylRadius = 74f
private const val VinylArcR = VinylRadius * (68f / 82f)
private val VinylArcTopLeft = Offset(100f - VinylArcR, 94f - VinylArcR)
private val VinylArcSize = Size(VinylArcR * 2f, VinylArcR * 2f)
private const val VinylLabelR = VinylRadius * (27f / 82f)
private const val VinylSheenR = VinylRadius * (20f / 82f)
private val VinylSheenTopLeft = Offset(100f - VinylSheenR, 94f - VinylSheenR)
private val VinylSheenSize = Size(VinylSheenR * 2f, VinylSheenR * 2f)
private val VinylDiscStroke = Stroke(3.6f)
private val VinylGrooveDarkStroke = Stroke(1.4f)
private val VinylGrooveLightStroke = Stroke(1.2f)
private val VinylArcStroke = Stroke(4.4f, cap = StrokeCap.Round)
private val VinylLabelStroke = Stroke(2.2f)
private val VinylSheenStroke = Stroke(2.6f, cap = StrokeCap.Round)
private val VinylHoleStroke = Stroke(1.3f)
private val TonearmPivot = Offset(190f, 164f)
private val TonearmHeadCenter = Offset(124f, 142f)
private val TonearmCartTopLeft = Offset(118.5f, 131f)
private val TonearmCartSize = Size(11f, 17f)
private val TonearmCartCorner = CornerRadius(3f, 3f)
private val TonearmNeedleDot = Offset(124f, 136f)
private val TonearmBaseStroke = Stroke(2.6f)
private val TonearmShadowStroke = Stroke(7f, cap = StrokeCap.Round)
private val TonearmBodyStroke = Stroke(5.2f, cap = StrokeCap.Round)
private val TonearmSheenStroke = Stroke(1.6f, cap = StrokeCap.Round)
private val TonearmCartStroke = Stroke(2f)
private val TonearmShadowPath = Path().apply {
    moveTo(190f, 166f)
    cubicTo(174f, 170f, 164f, 176f, 152f, 174f)
    cubicTo(141f, 172f, 134f, 160f, 125f, 145f)
}
private val TonearmBodyPath = Path().apply {
    moveTo(190f, 164f)
    cubicTo(174f, 168f, 164f, 174f, 152f, 172f)
    cubicTo(141f, 170f, 134f, 158f, 125f, 143f)
}
private val TonearmSheenPath = Path().apply {
    moveTo(186f, 164.5f)
    cubicTo(172f, 168f, 163f, 172.5f, 153f, 170.8f)
    cubicTo(143.5f, 169f, 136f, 158f, 128f, 145f)
}

@Composable
internal fun GnomPlayer(m: PlayerModel) {
    val theme = m.options.text("theme")
    val glass = m.options.text("appearance") != "plain"
    val palette = remember(theme, glass) { paletteFor(theme, glass) }

    val colors = remember(palette) {
        darkColorScheme(
            primary = palette.accent,
            onPrimary = palette.pillDark,
            surface = palette.surface,
            background = palette.bgApp,
            onSurface = palette.textLight,
            onBackground = palette.textLight,
            secondary = palette.accent,
        )
    }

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
                        modifier = Modifier.fillMaxSize(),
                        alpha = 0.88f,
                        contentScale = ContentScale.Crop,
                    )
                    Box(
                        Modifier
                            .fillMaxSize()
                            .drawWithCache {
                                val glow = Brush.radialGradient(
                                    colors = listOf(palette.accent.copy(alpha = 0.22f), Color.Transparent),
                                    center = Offset(size.width * 0.86f, size.height * 0.60f),
                                    radius = size.maxDimension * 0.58f,
                                )
                                onDrawBehind { drawRect(glow) }
                            }
                    )
                }

                if (!m.ready) {
                    CircularProgressIndicator(Modifier.align(Alignment.Center), color = palette.accent)
                    return@Box
                }

                Box(Modifier.fillMaxSize().then(if (m.guide.current != null) Modifier.clearAndSetSemantics {} else Modifier)) {
                    PlayerStage(m)
                }
                LaunchedEffect(m) {
                    m.host.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                        while (true) {
                            m.checkUpdate(false)
                            delay(15 * 60_000L)
                        }
                    }
                }
                AnimatedVisibility(
                    visible = m.updateVisible && !m.newsVisible && m.sheet.isEmpty() && m.guide.current == null,
                    modifier = Modifier.align(Alignment.TopCenter).safeDrawingPadding().padding(10.dp),
                    enter = slideInVertically(tween(370)) { -it },
                    exit = slideOutVertically(tween(250)) { -it },
                ) { UpdateRow(m) }

                if (m.sheet.isNotEmpty()) Sheets(m)
                else if (m.newsVisible && m.guide.current == null) NewsBanner(m)
                else if (m.guide.current != null) GuideOverlay(m.guide)
            }
        }
    }
}

@Composable
private fun PlayerStage(m: PlayerModel) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val hasSongs = m.feed.isNotEmpty()
    var grid by rememberSaveable(m.lib.selected) { mutableStateOf(false) }
    var dense by rememberSaveable(m.lib.selected) { mutableStateOf(false) }
    val target = remember(m.lib.selected) { GridTarget() }
    LaunchedEffect(hasSongs, m.guide.current != null, m.sheet) {
        if (!hasSongs || m.guide.current != null || m.sheet == "mix") grid = false
    }
    // Playlist actions always return to the shelf, including actions from the track menu.
    LaunchedEffect(m.guide.current != null) {
        if (m.guide.current != null) expanded = false
    }
    LaunchedEffect(hasSongs, m.adding) {
        if (!hasSongs || m.adding) expanded = false
    }
    BackHandler(enabled = (grid || expanded) && m.sheet.isEmpty()) {
        if (grid && dense) dense = false else if (grid) grid = false else expanded = false
    }
    val fullDrag = remember { mutableFloatStateOf(-1f) }
    val dragging by remember { derivedStateOf { fullDrag.floatValue >= 0f } }
    val expansion = remember { Animatable(if (expanded) 1f else 0f) }
    val progress = expansion.asState()
    val returningFromGrid = remember { mutableStateOf(false) }
    val holdExpansion = hasSongs && returningFromGrid.value
    LaunchedEffect(expanded, dragging, holdExpansion) {
        // Keep the shared cover's destination fixed. Resume with the latest tap or pinch.
        if (holdExpansion && (expanded || dragging)) return@LaunchedEffect
        if (dragging) {
            snapshotFlow { fullDrag.floatValue }.collect { if (it >= 0f) expansion.snapTo(it) }
        } else {
            expansion.animateTo(if (expanded) 1f else 0f, spring(
                dampingRatio = Spring.DampingRatioNoBouncy,
                stiffness = 260f,
                visibilityThreshold = 0.0005f,
            ))
        }
    }
    val toggle = remember(m) {
        {
            m.adding = false
            m.touchInteraction()
            expanded = !expanded
        }
    }
    // Keep both panels in their original measured size (zero re-measure) and fade/glide them on GPU layers.
    val stageSize = remember { mutableStateOf(IntSize.Zero) }
    // Retain the pager inset across grid visits, including the first lookahead
    // measurement of the returning card. Its destination must not move by a frame.
    val normalDeckHeight = remember { mutableIntStateOf(0) }
    val controlsHeight = remember { mutableIntStateOf(0) }
    val fullCard = remember {
        derivedStateOf { IntSize(stageSize.value.width, (stageSize.value.height - controlsHeight.intValue).coerceAtLeast(0)) }
    }
    val pinch = if (!hasSongs) Modifier else Modifier.cardPinch(grid, expanded, dense, target, fullDrag) { path, id ->
        when (path) {
            ZoomPath.FULL -> toggle()
            ZoomPath.DENSITY -> dense = !dense
            ZoomPath.GRID -> {
                if (grid && id != null) {
                    val index = m.feed.indexOfFirst { it.id == id }
                    if (index >= 0 && index != m.index) m.play(index)
                }
                grid = !grid
            }
        }
    }
    val behind = if (expanded) Modifier.clearAndSetSemantics {} else Modifier
    Layout(
        modifier = Modifier.fillMaxSize().then(pinch).safeDrawingPadding().padding(10.dp).onSizeChanged { stageSize.value = it },
        content = {
            Box(behind.guideTarget(m, Hint.SHELF)) { Shelf(m) }
            Box(behind) { Sidebar(m) }
            Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                Box(Modifier.weight(1f).fillMaxWidth().guideTarget(m, Hint.FEED)
                    .onSizeChanged { sz ->
                        if (progress.value <= 0.001f) normalDeckHeight.intValue = sz.height
                        else if (normalDeckHeight.intValue == 0) normalDeckHeight.intValue = (sz.height * .72f).roundToInt()
                    }) {
                    if (!hasSongs) EmptyFeedCard(m)
                    else CardTransition(grid, target, returningFromGrid) { compact, cells, bounds ->
                        if (compact) {
                            // Keep the tapped tile in its column until the outgoing grid is gone.
                            DisposableEffect(cells) { onDispose { dense = false } }
                            TrackGrid(m, dense, { dense = !dense }, cells, bounds) { grid = false }
                        } else Deck(m, expanded, progress, toggle, fullCard, normalDeckHeight.intValue, bounds, grid,
                            if (grid) target.preview else null) { grid = true }
                    }
                }
                Transport(m, Modifier.onSizeChanged { controlsHeight.intValue = it.height })
            }
        },
    ) { children, constraints ->
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        val gap = 9.dp.roundToPx()
        val rail = children[1].measure(Constraints(maxWidth = width, maxHeight = height))
        val normalWidth = (width - rail.width - gap).coerceAtLeast(0)
        val shelf = children[0].measure(Constraints.fixedWidth(normalWidth).copy(maxHeight = height))
        val t = progress.value.coerceIn(0f, 1f)
        val normalHeight = (height - shelf.height - gap).coerceAtLeast(0)
        val playerWidth = (normalWidth + (width - normalWidth) * t).roundToInt()
        val playerHeight = (normalHeight + (height - normalHeight) * t).roundToInt().coerceAtLeast(0)
        val player = children[2].measure(Constraints.fixed(playerWidth, playerHeight))
        layout(width, height) {
            if (t < 0.995f) {
                val inv = 1f - t
                val opacity = inv * inv
                val panelScale = 1f - 0.03f * t
                shelf.placeRelativeWithLayer(0, height - shelf.height) {
                    alpha = opacity
                    translationY = t * (shelf.height * 0.28f)
                    scaleX = panelScale
                    scaleY = panelScale
                }
                rail.placeRelativeWithLayer(width - rail.width, 0) {
                    alpha = opacity
                    translationX = t * (rail.width * 0.35f)
                    scaleX = panelScale
                    scaleY = panelScale
                }
            }
            player.placeRelative(0, 0)
        }
    }
}

@Composable
private fun CardViewButton(expanded: Boolean, progress: State<Float>, onClick: () -> Unit, gridIcon: Boolean = false) {
    val p = LocalPalette.current
    val description = if (gridIcon) "Сетка треков" else if (expanded) "Свернуть плеер" else "Развернуть плеер"
    Box(
        Modifier.size(48.dp)
            .semantics { contentDescription = description }
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.size(34.dp).clip(CircleShape)
                .background(if (p.glass) Color(0xB8070F17) else p.raised.copy(alpha = .92f))
                .border(1.dp, Color.White.copy(alpha = if (p.glass) .28f else .12f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(Modifier.size(20.dp)) {
                if (gridIcon) {
                    val side = size.width * .32f
                    repeat(4) { i ->
                        drawRoundRect(p.textSoft, Offset(size.width * (.12f + .44f * (i % 2)),
                            size.height * (.12f + .44f * (i / 2))), Size(side, side), CornerRadius(1.5.dp.toPx()))
                    }
                    return@Canvas
                }
                val span = size.width * .225f
                val inset = size.width * .14f
                val pivot = Offset(inset + span / 2f, inset + span / 2f)
                repeat(4) { corner ->
                    rotate(90f * corner, center) {
                        rotate(progress.value * 180f, pivot) {
                            val start = Offset(inset, inset)
                            drawLine(p.textSoft, start, start + Offset(span, 0f), 2.dp.toPx(), StrokeCap.Round)
                            drawLine(p.textSoft, start, start + Offset(0f, span), 2.dp.toPx(), StrokeCap.Round)
                        }
                    }
                }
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
private fun Deck(m: PlayerModel, expanded: Boolean, progress: State<Float>, toggle: () -> Unit, fullCard: State<IntSize>,
    lockedNormalHeightPx: Int, cardBounds: @Composable (String) -> Modifier, leaving: Boolean, preview: String?, openGrid: () -> Unit,
) {
    val feed = m.feed
    val count = feed.size
    val base = if (count == 1) 0 else (500000 / count) * count
    val previewIndex = remember(feed, preview) {
        if (preview == null) -1 else feed.indexOfFirst { it.id == preview }
    }
    val pager = rememberPagerState(initialPage = base + (if (previewIndex >= 0) previewIndex else m.index)) { if (count == 1) 1 else max(1000000, count * 3) }
    var moving by remember { mutableStateOf(false) }

    LaunchedEffect(feed, m.index, leaving, previewIndex) {
        if (leaving) {
            if (previewIndex >= 0 && pager.currentPage % count != previewIndex)
                pager.scrollToPage(base + previewIndex)
            return@LaunchedEffect
        }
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
    LaunchedEffect(pager, feed, leaving) {
        if (leaving) return@LaunchedEffect
        // An interrupted animation can leave the same settledPage with a fractional offset.
        // Observe the idle boundary too, without collecting every frame of a drag.
        snapshotFlow {
            if (moving || pager.isScrollInProgress) null
            else pager.currentPage to pager.currentPageOffsetFraction
        }.collect { idle ->
            if (idle == null) return@collect
            val (page, offset) = idle
            if (abs(offset) > .001f) {
                delay(70)
                if (moving || pager.isScrollInProgress || page != pager.currentPage ||
                    offset != pager.currentPageOffsetFraction) return@collect
                // Keep cancellation by a fresh gesture local to the correction.
                coroutineScope {
                    launch { pager.animateScrollToPage(page, animationSpec = tween(150)) }
                }
            }
            if (!moving && !pager.isScrollInProgress && page == pager.currentPage &&
                abs(pager.currentPageOffsetFraction) <= .001f && page % count != m.index) {
                m.play(page % count, m.options.optBoolean("autoPlayOnScroll", true))
            }
        }
    }
    LaunchedEffect(pager) {
        snapshotFlow { pager.isScrollInProgress }.collect { scrolling ->
            m.userScrolling = scrolling
            m.touchInteraction()
        }
    }
    DisposableEffect(Unit) {
        onDispose { m.userScrolling = false }
    }
    val bakeCovers = m.options.optBoolean("bakeCovers", true)
    val showCovers = !m.options.optBoolean("noCovers")
    LaunchedEffect(m.index, feed, bakeCovers, showCovers) {
        if (showCovers && bakeCovers && count > 0) {
            delay(240L)
            while (pager.isScrollInProgress) delay(120L)
            val nearby = (-2..2).map { feed[Math.floorMod(m.index + it, count)] }.distinctBy { it.id }
            withContext(Dispatchers.IO) {
                prewarmCovers(m.host.filesDir, nearby, true)
            }
        }
    }

    val density = LocalDensity.current
    val isBusy = remember(pager, progress) {
        {
            val t = progress.value
            pager.isScrollInProgress || (t > 0.001f && t < 0.999f)
        }
    }
    val basePeek = remember(count, lockedNormalHeightPx, density) {
        if (count <= 1 || lockedNormalHeightPx <= 0) 0.dp
        else with(density) { minOf(108.dp, lockedNormalHeightPx.toDp() * 0.21f) }
    }
    val basePeekPx = with(density) { basePeek.roundToPx() }
    val pagerPadding = remember(basePeek) { PaddingValues(top = basePeek) }

    Layout(
        modifier = Modifier
            .fillMaxSize()
            .clip(CardOuterShape),
        content = {
            VerticalPager(
                state = pager,
                modifier = Modifier.fillMaxSize(),
                // Compose the adjacent card before it enters the viewport.
                beyondViewportPageCount = if (count > 1) 1 else 0,
                pageSpacing = 9.dp,
                contentPadding = pagerPadding,
                userScrollEnabled = count > 1 && !leaving,
                key = { it },
            ) { page ->
                val song = feed[page % count]
                val isActive = page == pager.settledPage
                TrackCard(m, song, isActive, if (isActive) expanded else false, progress, toggle, isBusy, fullCard,
                    if (isActive) cardBounds(song.id) else Modifier, openGrid)
            }
        },
    ) { measurables, constraints ->
        val deckW = constraints.maxWidth
        val deckH = constraints.maxHeight
        val t = progress.value.coerceIn(0f, 1f)
        val shiftY = (basePeekPx * t).roundToInt()
        val pagerPlaceable = measurables[0].measure(Constraints.fixed(deckW, (deckH + shiftY).coerceAtLeast(0)))
        layout(deckW, deckH) {
            pagerPlaceable.placeRelative(0, -shiftY)
        }
    }
}

@Composable
private fun PlayerArtwork(image: ImageBitmap, progress: State<Float>, fullCard: State<IntSize>) {
    val ink = LocalPalette.current.ink
    val bands = remember(ink) {
        Brush.verticalGradient(listOf(lerp(Color.Black, ink, .35f), Color(0xFF10151A), Color(0xFF050709)))
    }
    Canvas(Modifier.fillMaxSize().clipToBounds()) {
        val t = progress.value
        // Match the rounded layout insets exactly, independently of the pager peek.
        val inset = 2 * 6.dp.roundToPx()
        val full = fullCard.value
        val rect = artworkFrame(size.width, size.height,
            (full.width - inset).coerceAtLeast(1).toFloat(),
            (full.height - 9.dp.roundToPx() - inset).coerceAtLeast(1).toFloat(),
            image.width.toFloat() / image.height, density, t)
        drawRect(bands)
        translate(rect.left, rect.top) {
            drawImage(image, dstSize = IntSize(rect.width.roundToInt(), rect.height.roundToInt()),
                filterQuality = FilterQuality.Low)
        }
    }
}

@Composable
private fun TrackCard(
    m: PlayerModel, s: Song, active: Boolean,
    expanded: Boolean, progress: State<Float>, toggle: () -> Unit,
    isScrolling: () -> Boolean,
    fullCard: State<IntSize>,
    sharedCard: Modifier,
    openGrid: () -> Unit,
) {
    val p = LocalPalette.current
    val art by cover(m, s)
    val showArt = art != null && !m.options.optBoolean("noCovers")
    var heartTick by remember(s.id) { mutableIntStateOf(0) }
    val heartScale = remember { Animatable(0.35f) }
    val heartAlpha = remember { Animatable(0f) }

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
            .then(sharedCard)
            .glassFeedCard(p, 26.dp)
            .padding(6.dp)
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .clip(CardInnerShape)
                .background(if (p.glass) Color.Transparent else p.well)
                .then(
                    if (p.glass && !showArt) {
                        Modifier
                            .drawWithCache {
                                val vGrad = Brush.verticalGradient(listOf(p.ink.copy(0.12f), p.ink.copy(0.70f)))
                                val rGrad = Brush.radialGradient(
                                    listOf(p.accent.copy(0.20f), Color.Transparent),
                                    center = Offset(size.width * 0.43f, size.height * 0.46f),
                                    radius = size.maxDimension * 0.65f,
                                )
                                onDrawBehind {
                                    drawRect(vGrad)
                                    drawRect(rGrad)
                                }
                            }
                            .border(1.dp, Color.White.copy(alpha = 0.09f), CardInnerShape)
                    } else {
                        Modifier
                    }
                )
        ) {
            val likeCurrentTrack = remember(m, s.id, active) {
                {
                    if (active) {
                        m.lib.mixes.find { it.id == LIKES }?.let { m.include(it, s, onlyAdd = true) }
                        heartTick++
                    }
                }
            }
            val openTrackMenu = remember(m, active) { { if (active) m.sheet = "track" } }
            val toggleTrack = remember(m, active) { { if (active) m.toggle() } }
            val speedProvider = remember(m) { { m.liveSpeed } }
            val scratchHandler = remember(m) { { rate: Float, persist: Boolean -> m.setLiveSpeed(rate, persist) } }

            // Cover or Vinyl area (above the 40dp caption bar)
            // Single-tap play/pause is handled strictly on the circular vinyl disc inside Record().
            Box(
                Modifier
                    .fillMaxSize()
                    .pointerInput(s.id, active) {
                        detectTapGestures(
                            onLongPress = { openTrackMenu() },
                            onDoubleTap = { likeCurrentTrack() },
                        )
                    }
            ) {
                val armOnRecord = active && m.playing
                val spinning = active && m.playing && m.sheet.isEmpty()

                if (showArt) {
                    PlayerArtwork(art!!, progress, fullCard)
                    // Mini spinning vinyl turntable in bottom-left above caption (interactive even with cover art!)
                    Record(
                        armOnRecord = armOnRecord,
                        spinning = spinning,
                        speedProvider = speedProvider,
                        interactive = active,
                        onToggle = toggleTrack,
                        onDoubleTap = likeCurrentTrack,
                        onLongPress = openTrackMenu,
                        onScratchSpeed = scratchHandler,
                        mod = Modifier
                            .align(Alignment.BottomStart)
                            .padding(bottom = 38.dp)
                            .guideTarget(m, Hint.RECORD, active)
                            .width(116.dp)
                            .aspectRatio(220f / 206f),
                    )
                    // Speed control along right edge when cover art is shown (always clear of TopEnd ExpandButton and bottom caption)
                    if (active) {
                        Box(
                            Modifier
                                .fillMaxSize()
                                .padding(top = 56.dp, bottom = 58.dp, end = 4.dp),
                            contentAlignment = Alignment.CenterEnd,
                        ) {
                            SpeedControl15(
                                m = m,
                                modifier = Modifier
                                    .width(52.dp)
                                    .fillMaxHeight(0.84f)
                                    .heightIn(max = 216.dp),
                            )
                        }
                    }
                } else {
                    // Full centered vinyl stage with guaranteed clearance below TopEnd ExpandButton and above bottom spectrum/caption (zero subcomposition!)
                    Box(
                        Modifier
                            .fillMaxSize()
                            .padding(top = 48.dp, bottom = 52.dp, start = 4.dp, end = 4.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Layout(
                            modifier = Modifier
                                .fillMaxHeight(0.94f)
                                .heightIn(max = 260.dp)
                                .aspectRatio(220f / 206f),
                            content = {
                                Record(
                                    armOnRecord = armOnRecord,
                                    spinning = spinning,
                                    speedProvider = speedProvider,
                                    interactive = active,
                                    onToggle = toggleTrack,
                                    onDoubleTap = likeCurrentTrack,
                                    onLongPress = openTrackMenu,
                                    onScratchSpeed = scratchHandler,
                                    mod = Modifier.fillMaxSize().guideTarget(m, Hint.RECORD, active),
                                )
                                if (active) {
                                    SpeedControl15(m = m, modifier = Modifier)
                                }
                            },
                        ) { measurables, constraints ->
                            val stageW = constraints.maxWidth
                            val stageH = constraints.maxHeight
                            val recordPlaceable = measurables[0].measure(Constraints.fixed(stageW, stageH))
                            val speedPlaceable = if (measurables.size > 1) {
                                val sliderW = 52.dp.roundToPx().coerceAtMost(stageW)
                                val sliderH = (stageH * 0.67f).roundToInt().coerceAtLeast(0)
                                measurables[1].measure(Constraints.fixed(sliderW, sliderH))
                            } else null
                            layout(stageW, stageH) {
                                recordPlaceable.placeRelative(0, 0)
                                if (speedPlaceable != null) {
                                    val pivotX = stageW * 0.8636f
                                    val x = (pivotX - speedPlaceable.width / 2f).roundToInt()
                                        .coerceIn(0, (stageW - speedPlaceable.width).coerceAtLeast(0))
                                    val y = (stageH * 0.03f).roundToInt()
                                    speedPlaceable.placeRelative(x, y)
                                }
                            }
                        }
                    }
                }

                if (active) {
                    Box(Modifier.align(Alignment.TopEnd).padding(3.dp).guideTarget(m, Hint.EXPAND)) {
                        CardViewButton(expanded, progress, toggle)
                    }
                    if (!expanded) {
                        Box(Modifier.align(Alignment.BottomEnd).padding(end = 3.dp, bottom = 43.dp)) {
                            CardViewButton(false, progress, openGrid, gridIcon = true)
                        }
                    }
                }

                // Top-left Track Actions button (⋮ — share, rename, cover, playlist, delete)
                if (active) {
                    Box(
                        Modifier
                            .align(Alignment.TopStart)
                            .padding(10.dp)
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(if (p.glass) Color(0xB8070F17) else p.raised.copy(alpha = 0.92f))
                            .border(1.dp, Color.White.copy(alpha = if (p.glass) 0.28f else 0.12f), CircleShape)
                            .clickable { m.sheet = "track" },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.Default.MoreVert,
                            contentDescription = "Действия с треком",
                            tint = p.textSoft,
                            modifier = Modifier.size(19.dp),
                        )
                    }
                }

                // Double-tap heart burst animation
                val showHeart by remember { derivedStateOf { heartAlpha.value > 0.01f } }
                if (showHeart) {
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

            // Live 28-band reactive audio spectrum sitting flush on top of the title caption bar
            if (active) {
                AudioSpectrumBar(
                    active = m.playing && m.sheet.isEmpty(),
                    isScrolling = isScrolling,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 40.dp, start = 3.dp, end = if (expanded) 3.dp else 51.dp)
                        .fillMaxWidth()
                        .height(34.dp),
                )
            }

            // Bottom Caption Bar overlaying the cover (exact v1.5 .cover-caption)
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
    }
}

@Composable
private fun AudioSpectrumBar(active: Boolean, isScrolling: () -> Boolean, modifier: Modifier) {
    val p = LocalPalette.current
    val lifecycle = LocalLifecycleOwner.current
    val display = remember { FloatArray(SpectrumAudioProcessor.BANDS) }
    var frameTick by remember { mutableIntStateOf(0) }
    val latestScrolling by rememberUpdatedState(isScrolling)

    DisposableEffect(Unit) {
        onDispose { SpectrumAudioProcessor.observing = false }
    }

    LaunchedEffect(active, lifecycle) {
        if (active) {
            lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                SpectrumAudioProcessor.observing = true
                try {
                    var lastDrawNanos = 0L
                    while (isActive) {
                        withFrameNanos { now ->
                            if (latestScrolling()) {
                                lastDrawNanos = now
                                return@withFrameNanos
                            }
                            val dt = if (lastDrawNanos == 0L) 16f else ((now - lastDrawNanos) / 1_000_000f).coerceIn(1f, 45f)
                            lastDrawNanos = now
                            val src = SpectrumAudioProcessor.levels
                            val up = 1f - exp(-dt / 32f)
                            val down = 1f - exp(-dt / 120f)
                            var changed = false
                            for (i in display.indices) {
                                val target = if (i < src.size) src[i] else 0f
                                val cur = display[i]
                                val next = cur + (target - cur) * (if (target > cur) up else down)
                                if (abs(next - cur) > 0.002f) changed = true
                                display[i] = next
                            }
                            if (changed) frameTick++
                        }
                    }
                } finally {
                    SpectrumAudioProcessor.observing = false
                }
            }
        } else {
            SpectrumAudioProcessor.observing = false
            // Gently decay bars down to zero when paused
            var anyVisible = display.any { it > 0.008f }
            var lastNanos = 0L
            while (anyVisible && isActive) {
                withFrameNanos { now ->
                    val dt = if (lastNanos == 0L) 16f else ((now - lastNanos) / 1_000_000f).coerceIn(1f, 40f)
                    lastNanos = now
                    val decay = exp(-dt / 95f)
                    anyVisible = false
                    for (i in display.indices) {
                        display[i] *= decay
                        if (display[i] > 0.008f) anyVisible = true else display[i] = 0f
                    }
                    frameTick++
                }
            }
        }
    }

    val barBrush = remember(p.accent, p.glass) {
        Brush.verticalGradient(
            listOf(
                p.accent.copy(alpha = if (p.glass) 0.96f else 0.90f),
                p.accent.copy(alpha = if (p.glass) 0.42f else 0.45f),
            )
        )
    }

    Canvas(modifier) {
        // Read frameTick so Compose invalidates only this Canvas draw phase (zero recomposition!)
        @Suppress("UNUSED_EXPRESSION")
        frameTick
        val count = display.size
        if (count == 0) return@Canvas
        val slotW = size.width / count
        val barW = (slotW * 0.48f).coerceIn(2.dp.toPx(), 5.dp.toPx())
        val radius = barW / 2f
        val maxH = size.height - 2.dp.toPx()
        val minH = 2.dp.toPx()
        for (i in 0 until count) {
            val lvl = display[i]
            if (lvl <= 0.012f) continue
            val h = (minH + maxH * lvl).coerceAtMost(size.height)
            val x = i * slotW + (slotW - barW) / 2f
            val y = size.height - h
            drawRoundRect(
                brush = barBrush,
                topLeft = Offset(x, y),
                size = Size(barW, h),
                cornerRadius = CornerRadius(radius, radius),
            )
        }
    }
}

@Composable
private fun SpeedControl15(m: PlayerModel, modifier: Modifier) {
    val p = LocalPalette.current
    var dragging by remember { mutableStateOf(false) }
    val pct by remember(m) { derivedStateOf { ((m.liveSpeed - 1f) * 100f).roundToInt() } }
    val modified = pct != 0
    val label = if (pct > 0) "+$pct%" else "$pct%"

    Column(
        modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Box(
            Modifier
                .width(48.dp)
                .height(22.dp)
                .clip(CircleShape)
                .background(if (p.glass) Color(0xC8070F17) else p.well)
                .border(1.dp, if (modified) p.accent else Color.White.copy(alpha = 0.28f), CircleShape)
                .clickable { m.setLiveSpeed(1f, persist = true) },
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = label,
                maxLines = 1,
                softWrap = false,
                style = TextStyle(
                    color = if (modified) p.accent else p.textSoft,
                    fontSize = 10.sp,
                    lineHeight = 10.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    fontFeatureSettings = "tnum",
                    platformStyle = PlatformTextStyle(includeFontPadding = false),
                    lineHeightStyle = LineHeightStyle(
                        alignment = LineHeightStyle.Alignment.Center,
                        trim = LineHeightStyle.Trim.Both,
                    ),
                ),
            )
        }

        Box(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        down.consume()
                        dragging = true
                        var latestRate = m.liveSpeed
                        fun update(y: Float) {
                            val pad = 10.dp.toPx()
                            val span = (size.height - pad * 2).coerceAtLeast(1f)
                            val frac = (1f - (y - pad) / span).coerceIn(0f, 1f)
                            val raw = 0.5f + frac
                            latestRate = if (abs(raw - 1f) < 0.018f) 1f else raw
                            m.setLiveSpeed(latestRate, persist = false)
                        }
                        update(down.position.y)
                        try {
                            drag(down.id) {
                                update(it.position.y)
                                it.consume()
                            }
                        } finally {
                            dragging = false
                            m.setLiveSpeed(latestRate, persist = true)
                        }
                    }
                }
                .drawWithCache {
                    val cx = size.width / 2f
                    val trackW = 11.dp.toPx()
                    val pad = 10.dp.toPx()
                    val topY = pad
                    val botY = size.height - pad
                    val span = (botY - topY).coerceAtLeast(1f)
                    val midY = (topY + botY) / 2f
                    val trackLeft = cx - trackW / 2f
                    val trackCorner = CornerRadius(trackW / 2f, trackW / 2f)
                    val trackBg = if (p.glass) Color(0xB8070F17) else p.well
                    val trackStroke = Stroke(1.dp.toPx())
                    val borderColor = Color.White.copy(alpha = 0.28f)
                    val centerMarkColor = Color.White.copy(alpha = 0.8f)
                    val centerMarkW = 1.6.dp.toPx()
                    val fillX = trackLeft + 2.dp.toPx()
                    val fillW = trackW - 4.dp.toPx()
                    val fillCorner = CornerRadius(4.dp.toPx(), 4.dp.toPx())

                    val idleR = 9.dp.toPx()
                    val dragR = 10.dp.toPx()
                    val dragGlowR = dragR * 1.9f
                    val idleGlowR = idleR * 1.6f
                    val dragGlowBrush = Brush.radialGradient(listOf(Color.White.copy(0.92f), Color.Transparent), Offset.Zero, dragGlowR)
                    val idleGlowBrush = Brush.radialGradient(listOf(p.accent.copy(0.4f), Color.Transparent), Offset.Zero, idleGlowR)
                    val thumbIdleBrush = Brush.radialGradient(
                        listOf(Color.White, p.accent, Color.White.copy(0.68f)),
                        Offset(-idleR * 0.28f, -idleR * 0.35f),
                        idleR * 1.35f,
                    )
                    val thumbDragBrush = Brush.radialGradient(
                        listOf(Color.White, p.accent, Color.White.copy(0.68f)),
                        Offset(-dragR * 0.28f, -dragR * 0.35f),
                        dragR * 1.35f,
                    )
                    val thumbRingColor = Color.White.copy(0.75f)

                    onDrawBehind {
                        val frac = (m.liveSpeed - 0.5f).coerceIn(0f, 1f)
                        val thumbY = botY - span * frac

                        drawRoundRect(trackBg, Offset(trackLeft, 0f), Size(trackW, size.height), trackCorner)
                        drawRoundRect(borderColor, Offset(trackLeft, 0f), Size(trackW, size.height), trackCorner, style = trackStroke)
                        drawLine(centerMarkColor, Offset(trackLeft + 1.dp.toPx(), midY), Offset(trackLeft + trackW - 1.dp.toPx(), midY), centerMarkW)

                        val fillTop = min(midY, thumbY)
                        val fillH = abs(midY - thumbY)
                        if (fillH > 1f) {
                            drawRoundRect(p.accent, Offset(fillX, fillTop), Size(fillW, fillH), fillCorner)
                        }

                        val r = if (dragging) dragR else idleR
                        translate(cx, thumbY) {
                            if (dragging) {
                                drawCircle(dragGlowBrush, dragGlowR, Offset.Zero)
                            } else if (p.glass) {
                                drawCircle(idleGlowBrush, idleGlowR, Offset.Zero)
                            }
                            if (p.glass) {
                                drawCircle(if (dragging) thumbDragBrush else thumbIdleBrush, r, Offset.Zero)
                                drawCircle(thumbRingColor, r, Offset.Zero, style = trackStroke)
                            } else {
                                drawCircle(p.accent, r, Offset.Zero)
                            }
                        }
                    }
                }
        )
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
internal fun Record(
    armOnRecord: Boolean,
    spinning: Boolean,
    speedProvider: () -> Float,
    mod: Modifier,
    interactive: Boolean = false,
    onToggle: (() -> Unit)? = null,
    onDoubleTap: (() -> Unit)? = null,
    onLongPress: (() -> Unit)? = null,
    onScratchSpeed: ((Float, Boolean) -> Unit)? = null,
) {
    val v = LocalPalette.current.vinyl
    val lifecycle = LocalLifecycleOwner.current
    var angle by remember { mutableFloatStateOf(0f) }
    var scratching by remember { mutableStateOf(false) }
    var pressed by remember { mutableStateOf(false) }
    val latestSpeedProvider by rememberUpdatedState(speedProvider)
    val latestToggle by rememberUpdatedState(onToggle)
    val latestDoubleTap by rememberUpdatedState(onDoubleTap)
    val latestLongPress by rememberUpdatedState(onLongPress)
    val latestScratch by rememberUpdatedState(onScratchSpeed)

    // Initialize arm directly in its current state so opening/closing Settings never replays the drop animation
    val arm = remember { Animatable(if (armOnRecord) 0f else -28f) }
    LaunchedEffect(armOnRecord) {
        val target = if (armOnRecord) 0f else -28f
        if (abs(arm.value - target) > 0.1f) {
            arm.animateTo(target, tween(1350, easing = CubicBezierEasing(0.38f, 0f, 0.24f, 1f)))
        }
    }

    // Keep as State<Float> (not `by`) so reading in graphicsLayer skips recomposing Record() on press/release
    val pressScale = animateFloatAsState(
        targetValue = if (pressed) 0.94f else 1f,
        animationSpec = spring(dampingRatio = 0.52f, stiffness = 420f),
        label = "vinylPress",
    )

    // Native VSync-locked vinyl spin (60/90/120Hz smooth, zero frame-skip judder, pure RenderNode rotation)
    LaunchedEffect(spinning, scratching, lifecycle) {
        if (spinning && !scratching) {
            lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                var lastNanos = 0L
                while (isActive) {
                    withFrameNanos { now ->
                        if (lastNanos != 0L) {
                            val dtMs = ((now - lastNanos) / 1_000_000f).coerceIn(0f, 50f)
                            angle = (angle + dtMs * 0.04f * latestSpeedProvider()) % 360f
                        }
                        lastNanos = now
                    }
                }
            }
        }
    }

    val scratchModifier = if (interactive && onScratchSpeed != null) {
        Modifier.pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val sx = size.width / 220f
                val sy = size.height / 206f
                val s = min(sx, sy)
                val cx = 100f * sx
                val cy = 94f * sy
                val discR = 74f * s
                val startRx = down.position.x - cx
                val startRy = down.position.y - cy
                val startR = hypot(startRx, startRy)
                if (startR > discR * 1.08f) return@awaitEachGesture

                pressed = true
                var activeScratch = false
                var prevAngle = atan2(startRy, startRx)
                var smoothedDTheta = 0f
                var rawRate = latestSpeedProvider()
                val isMini = discR < 55.dp.toPx()
                val slopPx = if (isMini) 4.dp.toPx() else 7.dp.toPx()
                val minStartR = (discR * 0.15f).coerceAtLeast(5.dp.toPx())
                val minMoveR = (discR * 0.13f).coerceAtLeast(4.dp.toPx())

                try {
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed || event.changes.size > 1) break

                        val rx = change.position.x - cx
                        val ry = change.position.y - cy
                        val r = hypot(rx, ry)

                        if (!activeScratch) {
                            val dx = change.position.x - down.position.x
                            val dy = change.position.y - down.position.y
                            if (hypot(dx, dy) >= slopPx) {
                                // Near the left/right rim a vertical swipe is also tangent to
                                // the disc. Give scrolling priority before claiming the gesture.
                                if (change.isConsumed || abs(dy) > abs(dx) * 1.6f) break
                                val r0 = startR.coerceAtLeast(1f)
                                val radial = abs(dx * startRx + dy * startRy) / r0
                                val tangential = abs(-dx * startRy + dy * startRx) / r0
                                if (startR >= minStartR && tangential >= radial * (if (isMini) 0.65f else 0.85f)) {
                                    activeScratch = true
                                    scratching = true
                                    prevAngle = atan2(ry, rx)
                                    rawRate = latestSpeedProvider()
                                    smoothedDTheta = 0f
                                    change.consume()
                                } else {
                                    // Vertical/radial swipe — let VerticalPager handle it
                                    break
                                }
                            }
                        } else {
                            change.consume()
                            if (r >= minMoveR) {
                                val curAngle = atan2(ry, rx)
                                var dTheta = curAngle - prevAngle
                                if (dTheta > PI) dTheta -= (PI * 2).toFloat()
                                if (dTheta < -PI) dTheta += (PI * 2).toFloat()
                                prevAngle = curAngle

                                dTheta = dTheta.coerceIn(-0.32f, 0.32f)
                                smoothedDTheta = smoothedDTheta * 0.35f + dTheta * 0.65f
                                angle = (angle + smoothedDTheta * (180f / PI.toFloat())) % 360f

                                // Clockwise (+) speeds up; counter-clockwise (-) slows down (1 full turn = 32%)
                                val deltaRate = (smoothedDTheta / (PI.toFloat() * 2f)) * 0.32f
                                rawRate = (rawRate + deltaRate).coerceIn(0.5f, 1.5f)
                                latestScratch?.invoke(rawRate, false)
                            }
                        }
                    }
                } finally {
                    pressed = false
                    if (activeScratch) {
                        scratching = false
                        latestScratch?.invoke(rawRate, true)
                    }
                }
            }
        }
    } else {
        Modifier
    }

    val tapModifier = if (interactive && (onToggle != null || onDoubleTap != null || onLongPress != null)) {
        Modifier.pointerInput(Unit) {
            detectTapGestures(
                onTap = { pos ->
                    val sx = size.width / 220f
                    val sy = size.height / 206f
                    val s = min(sx, sy)
                    val cx = 100f * sx
                    val cy = 94f * sy
                    val discR = 74f * s
                    if (hypot(pos.x - cx, pos.y - cy) <= discR * 1.08f) {
                        latestToggle?.invoke()
                    }
                },
                onDoubleTap = { latestDoubleTap?.invoke() },
                onLongPress = { latestLongPress?.invoke() },
            )
        }
    } else {
        Modifier
    }

    // Exact v1.5 220x206 turntable coordinates
    Box(mod.then(scratchModifier).then(tapModifier)) {
        // Spinning Vinyl Disc using static 220x206 strokes inside hardware RenderNode (zero resize/frame allocations)
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    transformOrigin = TransformOrigin(0.4545f, 0.4563f)
                    val sc = pressScale.value
                    scaleX = sc
                    scaleY = sc
                    rotationZ = angle
                }
                .drawBehind {
                    val sx = size.width / 220f
                    val sy = size.height / 206f
                    val arcColor = v.arcHighlight.copy(alpha = 0.55f)
                    val sheenColor = v.labelSheen.copy(alpha = 0.85f)
                    scale(sx, sy, Offset.Zero) {
                        drawCircle(v.discFill, VinylRadius, VinylCenter)
                        drawCircle(v.discStroke, VinylRadius, VinylCenter, style = VinylDiscStroke)
                        drawCircle(v.grooveDark, VinylRadius * (71f / 82f), VinylCenter, style = VinylGrooveDarkStroke)
                        drawCircle(v.grooveLight, VinylRadius * (61f / 82f), VinylCenter, style = VinylGrooveLightStroke)
                        drawCircle(v.grooveDark, VinylRadius * (51f / 82f), VinylCenter, style = VinylGrooveDarkStroke)
                        drawCircle(v.grooveLight, VinylRadius * (41f / 82f), VinylCenter, style = VinylGrooveLightStroke)

                        drawArc(arcColor, 205f, 36f, false, VinylArcTopLeft, VinylArcSize, style = VinylArcStroke)
                        drawArc(arcColor, 25f, 36f, false, VinylArcTopLeft, VinylArcSize, style = VinylArcStroke)

                        drawCircle(v.labelFill, VinylLabelR, VinylCenter)
                        drawCircle(v.labelStroke, VinylLabelR, VinylCenter, style = VinylLabelStroke)
                        drawArc(sheenColor, 215f, 55f, false, VinylSheenTopLeft, VinylSheenSize, style = VinylSheenStroke)
                        drawCircle(v.innerRing, VinylRadius * (14f / 82f), VinylCenter)
                        drawCircle(v.discFill, VinylRadius * (6f / 82f), VinylCenter)
                        drawCircle(v.labelStroke, VinylRadius * (6f / 82f), VinylCenter, style = VinylHoleStroke)
                    }
                }
        )

        // Tonearm base + rotating tonearm using static normalized 220x206 Paths & Strokes (zero resize/frame allocations!)
        Box(
            Modifier
                .fillMaxSize()
                .drawBehind {
                    val sx = size.width / 220f
                    val sy = size.height / 206f
                    val shadowColor = v.armShadow.copy(alpha = 0.45f)
                    val sheenColor = v.armSheen.copy(alpha = 0.85f)
                    scale(sx, sy, Offset.Zero) {
                        drawCircle(v.armBaseFill, 15f, TonearmPivot)
                        drawCircle(v.armBaseStroke, 15f, TonearmPivot, style = TonearmBaseStroke)
                        drawCircle(v.armBaseInner, 10f, TonearmPivot)

                        rotate(arm.value, TonearmPivot) {
                            drawPath(TonearmShadowPath, shadowColor, style = TonearmShadowStroke)
                            drawPath(TonearmBodyPath, v.armBody, style = TonearmBodyStroke)
                            drawPath(TonearmSheenPath, sheenColor, style = TonearmSheenStroke)

                            rotate(34f, TonearmHeadCenter) {
                                drawRoundRect(v.cartFill, TonearmCartTopLeft, TonearmCartSize, TonearmCartCorner)
                                drawRoundRect(v.labelStroke, TonearmCartTopLeft, TonearmCartSize, TonearmCartCorner, style = TonearmCartStroke)
                                drawCircle(v.labelStroke, 1.8f, TonearmNeedleDot)
                            }

                            drawCircle(v.pivotFill, 7.5f, TonearmPivot)
                            drawCircle(v.labelStroke, 7.5f, TonearmPivot, style = TonearmCartStroke)
                            drawCircle(v.discFill, 2.8f, TonearmPivot)
                        }
                    }
                }
        )
    }
}

// Limit decoded pixel memory even for a run of large album covers.
private val artCache = object : android.util.LruCache<String, ImageBitmap>(
    (Runtime.getRuntime().maxMemory() / 12).coerceIn(4L shl 20, 20L shl 20).toInt()
) {
    override fun sizeOf(key: String, value: ImageBitmap) = value.asAndroidBitmap().allocationByteCount
}

private fun decodeSampledCover(path: String, maxSide: Int = 720): ImageBitmap? {
    val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(path, opts)
    if (opts.outWidth <= 0 || opts.outHeight <= 0) return null
    var sample = 1
    while (maxOf(opts.outWidth, opts.outHeight) / sample > maxSide && sample < 64) sample *= 2
    opts.inSampleSize = sample
    opts.inJustDecodeBounds = false
    opts.inPreferredConfig = android.graphics.Bitmap.Config.RGB_565
    return BitmapFactory.decodeFile(path, opts)?.also { it.prepareToDraw() }?.asImageBitmap()
}

// A fling must not start network searches or fill the full-size artwork cache.
@Composable
internal fun gridCover(m: PlayerModel, song: Song): State<ImageBitmap?> {
    val enabled = !m.options.optBoolean("noCovers")
    val baked = m.options.optBoolean("bakeCovers", true)
    return produceState<ImageBitmap?>(null, song.id, enabled, baked, coverGlobalRevision, coverRevisions[song.id]) {
        value = if (enabled) artCache.get(song.id) else null
        if (!enabled || value != null) return@produceState
        delay(65)
        value = withContext(Dispatchers.IO) {
            val file = CoverArtPlugin.existingCoverFile(m.host.filesDir, song.id, song.title, baked)
            file?.let { decodeSampledCover(it.absolutePath, 320) }
        }
    }
}

private val coverRevisions = mutableStateMapOf<String, Int>()
private var coverGlobalRevision by mutableIntStateOf(0)

internal fun prewarmCovers(filesDir: java.io.File, songs: List<Song>, bakeEnabled: Boolean) {
    for (song in songs) {
        if (artCache.get(song.id) != null) continue
        val file = CoverArtPlugin.existingCoverFile(filesDir, song.id, song.title, bakeEnabled) ?: continue
        val decoded = decodeSampledCover(file.absolutePath) ?: continue
        artCache.put(song.id, decoded)
    }
}

internal fun putPredecodedCover(songId: String, path: String) {
    val decoded = decodeSampledCover(path) ?: return
    artCache.put(songId, decoded)
}

internal fun notifyCoverUpdated(songId: String) {
    coverRevisions[songId] = (coverRevisions[songId] ?: 0) + 1
}

internal fun clearArtMemoryCache() {
    artCache.evictAll()
    coverGlobalRevision++
}

internal fun coverChanged(song: Song) {
    artCache.remove(song.id)
    coverRevisions[song.id] = (coverRevisions[song.id] ?: 0) + 1
    MediaPlaybackService.refreshArtwork(song.id)
}

@Composable
internal fun cover(m: PlayerModel, s: Song): State<ImageBitmap?> {
    val enabled = !m.options.optBoolean("noCovers")
    val online = m.options.optBoolean("onlineCovers")
    val bake = m.options.optBoolean("bakeCovers", true)
    val key = s.id
    val revision = coverRevisions[key]
    val globalRev = coverGlobalRevision
    return produceState<ImageBitmap?>(if (enabled) artCache.get(key) else null, key, enabled, online, bake, revision, globalRev) {
        value = if (enabled) artCache.get(key) else null
        if (!enabled || value != null) return@produceState
        try {
            val filesDir = m.host.filesDir
            if (bake) {
                // Fast path: already baked on disk (or custom cover) -> decode directly without worker queue
                val existing = withContext(Dispatchers.IO) {
                    CoverArtPlugin.existingCoverFile(filesDir, key, s.title, true)
                }
                if (existing != null) {
                    val decoded = withContext(Dispatchers.IO) { decodeSampledCover(existing.absolutePath) }
                    if (decoded != null && revision == coverRevisions[key] && globalRev == coverGlobalRevision) {
                        artCache.put(key, decoded)
                        value = decoded
                    }
                    return@produceState
                }
                // Fast negative hit: already checked and has no cover -> zero I/O & zero network
                val knownMiss = withContext(Dispatchers.IO) {
                    CoverArtPlugin.isKnownMiss(filesDir, key, online)
                }
                if (knownMiss) return@produceState

                var bakedPath = withContext(Dispatchers.IO) {
                    m.host.covers.bakeFromLocal(key, s.title, s.path, s.uri)
                }
                var onlineNetworkOk = false
                if (bakedPath.isBlank() && online) {
                    delay(260)
                    val lookup = m.catalog.findImage(s.title)
                    onlineNetworkOk = lookup.networkOk && lookup.url.isBlank()
                    if (lookup.url.isNotBlank()) {
                        bakedPath = withContext(Dispatchers.IO) {
                            m.host.covers.bakeFromUrl(key, lookup.url, false)
                        }
                        if (bakedPath.isNotBlank()) MediaPlaybackService.refreshArtwork(s.id)
                    }
                }
                if (bakedPath.isNotBlank()) {
                    val decoded = withContext(Dispatchers.IO) { decodeSampledCover(bakedPath) }
                    if (decoded != null && revision == coverRevisions[key] && globalRev == coverGlobalRevision) {
                        artCache.put(key, decoded)
                        value = decoded
                    }
                    m.refreshCoverCacheStats()
                } else {
                    withContext(Dispatchers.IO) {
                        CoverArtPlugin.markMiss(filesDir, key, online && onlineNetworkOk)
                    }
                }
            } else {
                // Baking disabled: still honor user-picked custom cover, otherwise load ephemerally into RAM only
                val custom = withContext(Dispatchers.IO) {
                    CoverArtPlugin.existingCoverFile(filesDir, key, s.title, false)
                }
                if (custom != null) {
                    val decoded = withContext(Dispatchers.IO) { decodeSampledCover(custom.absolutePath) }
                    if (decoded != null && revision == coverRevisions[key] && globalRev == coverGlobalRevision) {
                        artCache.put(key, decoded)
                        value = decoded
                    }
                    return@produceState
                }
                var bmp = withContext(Dispatchers.IO) {
                    m.host.covers.loadEphemeralBitmap(s.path, s.uri, null, 720)
                }
                if (bmp == null && online) {
                    delay(320)
                    val url = m.catalog.image(s.title)
                    if (url.isNotBlank()) {
                        bmp = withContext(Dispatchers.IO) {
                            m.host.covers.loadEphemeralBitmap(null, null, url, 720)
                        }
                    }
                }
                if (bmp != null) {
                    val img = withContext(Dispatchers.IO) {
                        bmp.prepareToDraw()
                        bmp.asImageBitmap()
                    }
                    if (revision == coverRevisions[key] && globalRev == coverGlobalRevision) {
                        artCache.put(key, img)
                        value = img
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
        }
    }
}

@Composable
internal fun PlaybackGlyph(isPlaying: Boolean, ink: Color, modifier: Modifier) {
    Canvas(modifier) {
        val dark = ink
        if (isPlaying) {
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
            drawPath(path, dark, style = Stroke(size.minDimension / 15f, join = StrokeJoin.Round))
        }
    }
}

@Composable
private fun Transport(m: PlayerModel, modifier: Modifier) {
    val p = LocalPalette.current
    Column(
        modifier.guideTarget(m, Hint.CONTROLS)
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
            Box(
                Modifier
                    .weight(1f)
                    .height(20.dp)
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            val down = awaitFirstDown()
                            fun frac(x: Float): Float {
                                val pad = 7.dp.toPx()
                                return ((x - pad) / (size.width - pad * 2).coerceAtLeast(1f)).coerceIn(0f, 1f)
                            }
                            var cur = frac(down.position.x)
                            drag = cur
                            var completed = false
                            try {
                                completed = drag(down.id) {
                                    cur = frac(it.position.x)
                                    drag = cur
                                    it.consume()
                                }
                            } finally {
                                val dur = m.duration
                                if (completed && dur > 0L) {
                                    m.position = (cur * dur).toLong()
                                    if (MediaPlaybackService.isUsingNativePlayer) {
                                        m.command(MediaPlaybackService.ACTION_SEEK_NATIVE, m.position)
                                    }
                                }
                                drag = null
                            }
                        }
                    }
                    .drawWithCache {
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
                            val f = drag ?: (m.position.toFloat() / m.duration.coerceAtLeast(1)).coerceIn(0f, 1f)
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
            )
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

        LazyRow(
            contentPadding = PaddingValues(horizontal = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(9.dp),
        ) {
            items(if (m.adding) m.lib.mixes else listOf(m.frequent) + m.lib.mixes, key = { it.id }) { mix ->
                val contains = if (mix.id == FREQUENT) false else {
                    val keys = remember(mix.keys) { if (mix.keys.size > 128) mix.keys.toHashSet() else mix.keys }
                    m.song?.key in keys
                }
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
                            onDoubleClick = if (m.adding) null else ({
                                val first = mix.firstAvailable(m.lib.songs)
                                if (first != null) m.select(mix.id, first)
                                else m.toast("В плейлисте пока нет треков")
                            }),
                            onLongClick = {
                                m.mixId = mix.id
                                m.sheet = if (mix.id == FREQUENT) "mix" else "mixEdit"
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
                        val art by produceState<ImageBitmap?>(cachedMixThumbnail(mix.art), mix.art) {
                            value = cachedMixThumbnail(mix.art)
                            if (value == null && mix.art.isNotBlank()) {
                                value = withContext(Dispatchers.Default) { mixThumbnail(mix.art) }
                            }
                        }
                        if (art != null) {
                            Image(art!!, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                        } else if (mix.id == FREQUENT) {
                            Icon(Icons.Default.Star, null, tint = p.accent, modifier = Modifier.size(28.dp))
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
                        softWrap = false,
                        modifier = Modifier.fillMaxWidth().basicMarquee(iterations = Int.MAX_VALUE, velocity = 28.dp),
                    )
                }
            }
        }
    }
}
