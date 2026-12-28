package com.musicgnom.app

import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.selection.toggleable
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
private fun PlayerBackdrop(textureRes: Int, tinted: Boolean, tint: Color) {
    Image(
        painterResource(textureRes),
        contentDescription = null,
        modifier = Modifier.fillMaxSize(),
        alpha = if (tinted) .68f else .88f,
        colorFilter = if (tinted) remember(tint) {
            val c = tint
            val matrix = ColorMatrix().apply {
                setToSaturation(0f)
                for (column in 0..2) {
                    this[0,column] *= c.red
                    this[1,column] *= c.green
                    this[2,column] *= c.blue
                }
            }
            ColorFilter.colorMatrix(matrix)
        } else null,
        contentScale = ContentScale.Crop,
    )
    Box(
        Modifier
            .fillMaxSize()
            .drawWithCache {
                val glow = Brush.radialGradient(
                    colors = listOf(tint.copy(alpha = 0.22f), Color.Transparent),
                    center = Offset(size.width * 0.86f, size.height * 0.60f),
                    radius = size.maxDimension * 0.58f,
                )
                onDrawBehind { drawRect(glow) }
            }
    )
}

@Composable
internal fun GnomPlayer(m: PlayerModel) {
    val taiga = BuildConfig.TAIGA && m.options.optBoolean("taigaPanel", true) && m.guide.current == null
    val classic = m.options.classicPlayer
    val theme = m.options.playerTheme
    val glass = !taiga && m.options.playerGlass
    val auto = !taiga && m.options.followCover
    val base = remember(classic, theme, glass, taiga) {
        if (taiga) playerPalette(false,"sand",false).copy(
            bgApp=Color(0xff10271f), surface=Color(0xff18392e), well=Color(0xff10261f),
            raised=Color(0xff294c3e), accent=Color(0xffffd477), textLight=Color(0xfffff1cc)
        ) else playerPalette(classic, theme, glass)
    }
    val playing = if (auto && m.ready) m.song?.let { song ->
        key(song.id) {
            val art = cover(m, song, forPalette = true)
            remember(art) { PlayingCover(song.id, art) }
        }
    } else null
    val palette = animatedPalette(m, base, playing)

    val gridLoads = remember(m) { SharedLoads<GridCoverKey, ImageBitmap?>(m.scope) }
    val colors = remember(palette.accent, palette.pillDark, palette.surface, palette.bgApp, palette.textLight) {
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
            LocalPlayingCover provides playing,
            LocalGridLoads provides gridLoads,
            glassMode provides glass,
        ) {
            Box(Modifier.fillMaxSize().background(palette.bgApp)) {
                if (glass) PlayerBackdrop(palette.textureRes, auto || !classic, palette.backdropTint)

                if (!m.ready) {
                    CircularProgressIndicator(Modifier.align(Alignment.Center), color = palette.accent)
                    return@Box
                }

                Box(Modifier.fillMaxSize().then(if (m.guide.current != null) Modifier.clearAndSetSemantics {} else Modifier)) {
                    if (taiga) TaigaPlayer(m) else PlayerStage(m)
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
                else if (m.guide.current != null) GuideOverlay(m.guide, classic)
            }
        }
    }
}

@OptIn(androidx.compose.animation.ExperimentalSharedTransitionApi::class)
@Composable
private fun PlayerStage(m: PlayerModel) {
    val classic = m.options.classicPlayer
    var expanded by rememberSaveable { mutableStateOf(false) }
    val hasSongs = m.feed.isNotEmpty()
    val browsing = if (m.browsingId.isEmpty()) null else m.shelfMixes.find { it.id == m.browsingId }
    var grid by rememberSaveable(m.lib.selected) { mutableStateOf(false) }
    var columns by rememberSaveable(m.lib.selected) { mutableIntStateOf(2) }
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
        when {
            grid && columns > 2 -> columns /= 2
            grid -> grid = false
            else -> expanded = false
        }
    }
    val fullDrag = remember { mutableFloatStateOf(-1f) }
    val dragging by remember { derivedStateOf { fullDrag.floatValue >= 0f } }
    val expansion = remember { Animatable(if (expanded) 1f else 0f) }
    val progress = expansion.asState()
    val returningFromGrid = remember { mutableStateOf(false) }
    LaunchedEffect(m.browsingId, m.guide.current, m.adding) {
        if (m.guide.current != null || m.adding) m.browsingId = ""
        if (m.browsingId.isNotEmpty()) {
            grid = false
            columns = 2
            returningFromGrid.value = false
        }
    }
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
    BackHandler(enabled = browsing != null && m.sheet.isEmpty()) { m.browsingId = "" }
    // Enter the selected track only after the list is dismissed. No second pager during the transition.
    val reveal = remember { Animatable(1f) }
    LaunchedEffect(browsing != null) {
        if (browsing != null) reveal.snapTo(0f)
        else if (reveal.value < 1f) reveal.animateTo(1f, tween(220, easing = FastOutSlowInEasing))
    }
    val pinch = if (!hasSongs || browsing != null) Modifier else Modifier.cardPinch(grid, expanded, columns, target, fullDrag) { path, id ->
        when (path) {
            ZoomPath.FULL -> toggle()
            ZoomPath.DENSITY -> columns = target.pinchColumns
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
    Box(Modifier.fillMaxSize()) {
      Layout(
        modifier = Modifier.fillMaxSize().then(pinch).safeDrawingPadding().padding(10.dp).onSizeChanged { stageSize.value = it },
        content = {
            Box(behind.guideTarget(m, Hint.SHELF)) {
                Shelf(m) {
                    if (hasSongs && !m.adding) {
                        m.touchInteraction()
                        m.browsingId = ""
                        grid = false
                        columns = 2
                        expanded = true
                    }
                }
            }
            Box(behind) { if (classic) ClassicSidebar(m) }
            Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                Box(Modifier.weight(1f).fillMaxWidth().guideTarget(m, Hint.FEED)
                    .then(if (browsing != null) Modifier else Modifier.graphicsLayer {
                        scaleX = .94f + .06f * reveal.value
                        scaleY = .84f + .16f * reveal.value
                        alpha = reveal.value
                    })
                    .onSizeChanged { sz ->
                        if (progress.value <= 0.001f) normalDeckHeight.intValue = sz.height
                        else if (normalDeckHeight.intValue == 0) normalDeckHeight.intValue = (sz.height * .72f).roundToInt()
                    }) {
                    if (browsing != null) {
                        key(browsing.id) { PlaylistTracks(m, browsing) }
                    } else if (!hasSongs) EmptyFeedCard(m)
                    else CardTransition(grid, target, returningFromGrid) { compact, cells, bounds ->
                        if (compact) {
                            // Keep the tapped tile in its column until the outgoing grid is gone.
                            DisposableEffect(cells) { onDispose { columns = 2 } }
                            TrackGrid(m, columns, { columns = it }, cells, bounds) { grid = false }
                        } else Deck(m, expanded, progress, toggle, fullCard, normalDeckHeight, bounds, grid,
                            if (grid) target.preview else null) { grid = true }
                    }
                }
                val controls = Modifier.onSizeChanged { controlsHeight.intValue = it.height }
                if (classic) ClassicTransport(m, controls) else Transport(m, controls)
            }
        },
      ) { children, constraints ->
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        val gap = 9.dp.roundToPx()
        val side = !classic && height < 510.dp.roundToPx() && width >= 580.dp.roundToPx()
        val rail = children[1].measure(Constraints(maxWidth = width, maxHeight = height))
        val panelWidth = when {
            classic -> (width - rail.width - gap).coerceAtLeast(0)
            side -> minOf(width / 2, 380.dp.roundToPx())
            else -> width
        }
        val shelf = children[0].measure(Constraints.fixedWidth(panelWidth).copy(maxHeight = height))
        val t = progress.value.coerceIn(0f, 1f)
        val bottom = if (side) 0 else ((shelf.height + gap) * (1f - t)).roundToInt()
        val right = when {
            side -> panelWidth + gap
            classic -> width - panelWidth
            else -> 0
        }
        val playerWidth = width - (right * (1f - t)).roundToInt()
        val player = children[2].measure(Constraints.fixed(playerWidth, (height - bottom).coerceAtLeast(0)))
        layout(width, height) {
            if (t < 0.995f) {
                val inv = 1f - t
                val opacity = inv * inv
                val panelScale = 1f - 0.03f * t
                shelf.placeRelativeWithLayer(if (side) width - panelWidth else 0, height - shelf.height) {
                    alpha = opacity
                    translationY = t * (shelf.height * 0.28f)
                    scaleX = panelScale
                    scaleY = panelScale
                }
                rail.placeRelativeWithLayer(width - rail.width, 0) {
                    alpha = opacity
                    translationX = t * rail.width * .35f
                    scaleX = panelScale
                    scaleY = panelScale
                }
            }
            player.placeRelative(0, 0)
        }
      }
      if (expanded) FullscreenShelfHandle(
          Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 2.dp),
      ) {
          m.touchInteraction()
          expanded = false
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
            text = "Папки и поиск MP3",
            onClick = { m.mp3.open() },
            radius = 999.dp,
            minHeight = 42.dp,
            accentText = true,
            modifier = Modifier.widthIn(min = 190.dp),
        )
    }
}

@Composable
private fun PlayerToolbar(m: PlayerModel) {
    val p = LocalPalette.current
    val volume = m.musicVolume.state

    // Equal side slots keep the track centred on Play, including with large text.
    Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.width(96.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ m.sheet = "search" }, Modifier.guideTarget(m, Hint.SEARCH)
                .semantics { contentDescription = "Поиск" }) { IconSearch15(p.textLight) }
            Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                if (volume.dragging) {
                    Text("${(volume.fraction * 100).roundToInt()}%", color = p.accent,
                        style = MaterialTheme.typography.labelMedium, maxLines = 1)
                } else {
                    Canvas(Modifier.size(17.dp)) {
                        val u = size.width / 20
                        val speaker = Path().apply {
                            moveTo(u, 7*u); lineTo(5*u, 7*u); lineTo(10*u, 3*u)
                            lineTo(10*u, 17*u); lineTo(5*u, 13*u); lineTo(u, 13*u); close()
                        }
                        drawPath(speaker, p.textMuted)
                        repeat(2) { i ->
                            val r = (5 + 3*i)*u
                            drawArc(p.textMuted, -48f, 96f, false, Offset(10*u-r,10*u-r),
                                Size(2*r,2*r), style = Stroke(1.6f*u, cap = StrokeCap.Round))
                        }
                    }
                }
            }
        }
        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
            Canvas(
                Modifier.widthIn(max = 184.dp).fillMaxWidth().height(48.dp)
                    .guideTarget(m, Hint.VOLUME)
                    .volumeDrag(volume, vertical = false, inset = 7.dp)
            ) {
                val radius = 7.dp.toPx()
                val start = Offset(radius, center.y)
                val end = Offset((size.width - radius).coerceAtLeast(radius), center.y)
                val thumb = Offset(radius + (end.x - radius) * volume.fraction, center.y)
                val stroke = 5.dp.toPx()
                drawLine(p.textMuted.copy(.30f), start, end, stroke, StrokeCap.Round)
                drawLine(p.accent, start, thumb, stroke, StrokeCap.Round)
                drawCircle(p.accent, radius, thumb)
            }
        }
        Row(Modifier.width(96.dp)) {
            IconButton({ m.sheet = "eq" }, Modifier.guideTarget(m, Hint.EQ)
                .semantics { contentDescription = "Эквалайзер" }) { IconEq15(p.textLight) }
            IconButton({ m.sheet = "settings" }, Modifier.guideTarget(m, Hint.SETTINGS)
                .semantics { contentDescription = "Настройки" }) { IconGear15(p.textLight, p.surface) }
        }
    }
}

@Composable
private fun Deck(m: PlayerModel, expanded: Boolean, progress: State<Float>, toggle: () -> Unit, fullCard: State<IntSize>,
    normalHeight: IntState, cardBounds: @Composable (String) -> Modifier, leaving: Boolean, preview: String?, openGrid: () -> Unit,
) {
    val feed = m.feed
    val count = feed.size
    val base = if (count == 1) 0 else (500000 / count) * count
    val previewIndex = remember(feed, preview) {
        if (preview == null) -1 else feed.indexOfFirst { it.id == preview }
    }
    // A page number from a different playlist can refer to a different song.
    val pager = key(m.lib.selected, m.shuffled) {
        rememberPagerState(initialPage = base + (if (previewIndex >= 0) previewIndex else m.index)) {
            if (count == 1) 1 else max(1000000, count * 3)
        }
    }
    var moving by remember(pager) { mutableStateOf(false) }

    LaunchedEffect(pager, feed, m.index, leaving, previewIndex) {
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
            if (feed === m.feed && !moving && !pager.isScrollInProgress && page == pager.currentPage &&
                abs(pager.currentPageOffsetFraction) <= .001f && page % count != m.index) {
                val destination = page % count
                val forwardWrap = m.index == count - 1 && destination == 0
                m.play(if (forwardWrap) count else destination, m.options.optBoolean("autoPlayOnScroll", true))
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
    val classic = m.options.classicPlayer
    val basePeek by remember(count, normalHeight, density, classic) {
        derivedStateOf {
            val h = normalHeight.intValue
            if (count <= 1 || h <= 0) 0.dp
            else with(density) {
                if (classic) minOf(108.dp, h.toDp() * .21f) else minOf(14.dp, h.toDp() * .04f)
            }
        }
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
                TrackCard(m, song, page % count, isActive, expanded, progress, toggle, isBusy, fullCard,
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
    m: PlayerModel, s: Song, trackIndex: Int, active: Boolean,
    expanded: Boolean, progress: State<Float>, toggle: () -> Unit,
    isScrolling: () -> Boolean,
    fullCard: State<IntSize>,
    sharedCard: Modifier,
    openGrid: () -> Unit,
) {
    val p = LocalPalette.current
    val classic = m.options.classicPlayer
    val captionHeight = if (classic) 40.dp else 52.dp
    val art by (LocalPlayingCover.current?.takeIf { it.id == s.id }?.art ?: cover(m, s))
    val showArt = art != null && !m.options.optBoolean("noCovers")
    val lyrics = if (active && m.options.optBoolean("karaoke") && m.guide.current == null) lyricsFor(m, s) else emptyList()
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
                                    listOf(p.backdropTint.copy(0.20f), Color.Transparent),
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

            // Cover or Vinyl area (above the caption bar)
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

                if (lyrics.isNotEmpty()) {
                    Karaoke(m, s.id, lyrics, expanded, Modifier.fillMaxSize().padding(bottom = captionHeight))
                } else if (showArt) {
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
                            .padding(bottom = if (classic) 38.dp else captionHeight)
                            .guideTarget(m, Hint.RECORD, active)
                            .width(116.dp)
                            .aspectRatio(220f / 206f),
                    )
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
                    if (showArt && lyrics.isEmpty()) {
                        CoverActions(m, expanded, progress, toggle, openGrid,
                            Modifier.fillMaxSize().padding(bottom = captionHeight).padding(3.dp))
                    } else {
                        Box(Modifier.align(Alignment.TopEnd).padding(3.dp).guideTarget(m, Hint.EXPAND)) {
                            CardViewButton(expanded, progress, toggle)
                        }
                        if (!expanded) {
                            Box(Modifier.align(Alignment.BottomEnd).padding(end = 3.dp, bottom = captionHeight + 3.dp)) {
                                CardViewButton(false, progress, openGrid, gridIcon = true)
                            }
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
                        tint = LikePink,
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
            if (active && lyrics.isEmpty()) {
                AudioSpectrumBar(
                    active = m.playing && m.sheet.isEmpty(),
                    isScrolling = isScrolling,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = captionHeight, start = 3.dp, end = if (expanded) 3.dp else 51.dp)
                        .fillMaxWidth()
                        .height(34.dp),
                )
            }

            if (classic) {
                ClassicCaption(m, s, active)
            } else Row(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(captionHeight)
                    .background(p.ink.copy(.94f))
                    .clickable(enabled = active) { m.sheet = "track" }
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                val parts = remember(s.title) {
                    s.title.split(" — ", " – ", " - ", limit = 2).filter { it.isNotBlank() }
                }
                val splitTitle = parts.size == 2 && LocalDensity.current.fontScale <= 1.15f
                Column(Modifier.weight(1f)) {
                    if (splitTitle) {
                        Text(parts.first(), color = p.accent, style = MaterialTheme.typography.labelMedium,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    // A fixed caption in full screen prevents marquee resets during pager resizes.
                    val wrap = expanded && !splitTitle && LocalDensity.current.fontScale <= 1.15f
                    Text(if (splitTitle) parts.last() else s.title, color = p.textLight,
                        style = if (splitTitle || wrap) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge,
                        lineHeight = if (wrap) 21.sp else TextUnit.Unspecified,
                        fontWeight = FontWeight.Bold, maxLines = if (wrap) 2 else 1, softWrap = wrap,
                        overflow = TextOverflow.Ellipsis,
                        modifier = if (active && !expanded) Modifier.basicMarquee(initialDelayMillis = 1800, velocity = 30.dp) else Modifier)
                }
                // Reserve the same caption width while the next page is sliding into place.
                if ((active || expanded) && m.feed.size > 1 && LocalDensity.current.fontScale <= 1.4f) Text("${trackIndex + 1} / ${m.feed.size}",
                    color = p.accent, style = MaterialTheme.typography.labelMedium, maxLines = 1)
            }
        }
    }
}

@Composable
private fun CoverActions(
    m: PlayerModel, expanded: Boolean, progress: State<Float>, toggle: () -> Unit,
    openGrid: () -> Unit, modifier: Modifier,
) {
    Layout(modifier = modifier, content = {
        Box(Modifier.guideTarget(m, Hint.EXPAND)) { CardViewButton(expanded, progress, toggle) }
        SpeedControl15(m, Modifier)
        if (!expanded) CardViewButton(false, progress, openGrid, gridIcon = true)
    }) { items, constraints ->
        val w = constraints.maxWidth
        val h = constraints.maxHeight
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val expand = items[0].measure(loose)
        val grid = items.getOrNull(2)?.measure(loose)
        val positions = coverControls(h, expand.height, grid != null, density)
        val speed = items[1].measure(Constraints.fixed(minOf(w, 52.dp.roundToPx()), positions.speedHeight))
        val gap = 6.dp.roundToPx()
        layout(w, h) {
            expand.placeRelative(w - expand.width, 0)
            if (positions.speedHeight > 0) speed.placeRelative(w - speed.width, positions.speedY)
            if (grid != null) {
                if (positions.gridOnTop) grid.placeRelative(w - expand.width - gap - grid.width, 0)
                else grid.placeRelative(w - grid.width, h - grid.height)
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
private fun SpeedReset(m: PlayerModel) {
    val p = LocalPalette.current
    val pct = ((m.liveSpeed - 1f) * 100f).roundToInt()
    val modified = pct != 0
    val label = if (pct > 0) "+$pct%" else "$pct%"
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
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun KaraokeSpeed(m: PlayerModel, modifier: Modifier) {
    val p = LocalPalette.current
    Row(modifier.height(48.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SpeedReset(m)
        Slider(
            value = m.liveSpeed, valueRange = .5f..1.5f,
            onValueChange = { m.setLiveSpeed(if (abs(it - 1f) < .018f) 1f else it) },
            onValueChangeFinished = { m.setLiveSpeed(m.liveSpeed, persist = true) },
            colors = SliderDefaults.colors(thumbColor = p.accent, activeTrackColor = p.accent,
                inactiveTrackColor = p.textMuted.copy(alpha = .35f)),
            thumb = { Box(Modifier.size(4.dp, 36.dp).background(p.accent, CircleShape)) },
            modifier = Modifier.weight(1f).height(48.dp).semantics { contentDescription = "Скорость воспроизведения" },
        )
    }
}

@Composable
private fun SpeedControl15(m: PlayerModel, modifier: Modifier) {
    val p = LocalPalette.current
    var dragging by remember { mutableStateOf(false) }
    Column(
        modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        SpeedReset(m)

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

// Grid flings should neither evict the playing cover nor start a decoder per visible tile.
private val gridDecoders = Dispatchers.IO.limitedParallelism(2)
private val gridArt = object : android.util.LruCache<String, ImageBitmap>(
    (Runtime.getRuntime().maxMemory() / 48).coerceIn(1L shl 20, 4L shl 20).toInt()
) {
    override fun sizeOf(key: String, value: ImageBitmap) = value.asAndroidBitmap().allocationByteCount
}

private data class GridCoverKey(val id: String, val baked: Boolean, val global: Int, val revision: Int?)
private val LocalGridLoads = staticCompositionLocalOf<SharedLoads<GridCoverKey, ImageBitmap?>> {
    error("Grid covers require GnomPlayer")
}

// Only the zoom level owns these small bitmaps. Lazy item disposal must not evict them.
internal class MiniGrid {
    private val tiles = mutableMapOf<String, MutableState<ImageBitmap?>>()
    fun retain(ids: Set<String>) { tiles.keys.retainAll(ids) }
    fun tile(id: String) = tiles.getOrPut(id) { mutableStateOf(null) }
}

private fun ImageBitmap.thumbnail(side: Int): ImageBitmap {
    val scale = side.toFloat() / maxOf(width, height)
    if (scale >= 1f) return this
    return android.graphics.Bitmap.createScaledBitmap(asAndroidBitmap(),
        (width * scale).toInt().coerceAtLeast(1), (height * scale).toInt().coerceAtLeast(1), true).asImageBitmap()
}

@Composable
internal fun miniGrid(m: PlayerModel, rows: List<Song>, state: androidx.compose.foundation.lazy.grid.LazyGridState): MiniGrid {
    val baked = m.options.optBoolean("bakeCovers", true)
    val online = m.options.optBoolean("onlineCovers")
    val grid = remember(state, baked, coverGlobalRevision) { MiniGrid() }
    val files = m.host.filesDir
    LaunchedEffect(grid, rows, online) {
        val side = miniSide(rows.size, Runtime.getRuntime().maxMemory())
        fun preview(song: Song): ImageBitmap? {
            val id = song.id
            val art = gridArt.get("$id/mini") ?: gridArt.get(id) ?: artCache.get(id)
                ?: CoverArtPlugin.existingCoverFile(files, id, song.title, baked)
                    ?.let { decodeSampledCover(it.absolutePath, side) }
            return art?.thumbnail(side)
        }
        // Refresh edited covers and new results from the background library scan.
        val byId = withContext(Dispatchers.Default) { rows.associateBy { it.id } }
        grid.retain(byId.keys)
        launch {
            var previous = coverRevisions.toMap()
            snapshotFlow { coverRevisions.toMap() }.collect { revisions ->
                for ((id, rev) in revisions) {
                    if (previous[id] == rev) continue
                    val song = byId[id] ?: continue
                    val art = withContext(gridDecoders) { runCatching { preview(song) }.getOrNull() }
                    if (rev == coverRevisions[id] && art != null) grid.tile(id).value = art
                }
                previous = revisions
            }
        }
        val pending = MiniQueue(rows.size)
        val missing = mutableListOf<Song>()
        while (true) {
            val visible = state.layoutInfo.visibleItemsInfo
            val indices = pending.take(visible.firstOrNull()?.index ?: 0, visible.lastOrNull()?.index ?: -1)
            if (indices.isEmpty()) break
            val group = indices.map { rows[it] }.filter { grid.tile(it.id).value == null }
            val batch = withContext(gridDecoders) {
                group.map { song ->
                    ensureActive()
                    val rev = coverRevisions[song.id]
                    Triple(song, rev, runCatching { preview(song) }.getOrNull())
                }
            }
            for ((song, rev, art) in batch) {
                if (rev != coverRevisions[song.id]) continue
                if (art != null) grid.tile(song.id).value = art else missing.add(song)
            }
            if (state.isScrollInProgress) delay(16) else yield()
        }
        // Resolve uncached artwork only after the quick disk pass.
        for (song in missing) {
            ensureActive()
            if (grid.tile(song.id).value != null) continue
            val rev = coverRevisions[song.id]
            try {
                val art = if (baked) {
                    val result = m.covers.bake(song, online, background = true)
                    if (result.created && rev == coverRevisions[song.id]) notifyCoverUpdated(song.id)
                    if (result.path.isBlank() || result.created) continue
                    withContext(gridDecoders) { preview(song) }
                } else {
                    val bitmap = m.covers.ephemeral(song, online) ?: continue
                    withContext(gridDecoders) { bitmap.asImageBitmap().thumbnail(side) }
                }
                if (art != null && rev == coverRevisions[song.id]) grid.tile(song.id).value = art
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // A broken media file must not stop the rest of the queue.
            }
            yield()
        }
    }
    return grid
}

@Composable
internal fun gridCover(m: PlayerModel, song: Song, tiny: Boolean = false): State<ImageBitmap?> {
    val enabled = !m.options.optBoolean("noCovers")
    val baked = m.options.optBoolean("bakeCovers", true)
    val id = song.id
    val revision = coverRevisions[id]
    val global = coverGlobalRevision
    val loads = LocalGridLoads.current
    val cacheKey = if (tiny) "$id/mini" else id
    return key(cacheKey, enabled, baked, global, revision) {
        val cached = remember { if (enabled) artCache.get(id) ?: gridArt.get(id) ?: gridArt.get(cacheKey) else null }
        produceState(cached, loads) {
            if (!enabled || cached != null) return@produceState
            val result = loads.get(GridCoverKey(cacheKey, baked, global, revision)) {
                delay(65)
                (artCache.get(id) ?: gridArt.get(id) ?: gridArt.get(cacheKey))?.let { return@get it }
                val decoded = withContext(gridDecoders) {
                    val file = CoverArtPlugin.existingCoverFile(m.host.filesDir, id, song.title, baked)
                    file?.let { decodeSampledCover(it.absolutePath, if (tiny) 96 else 320) }
                }
                if (global != coverGlobalRevision || revision != coverRevisions[id]) return@get null
                artCache.get(id) ?: decoded?.also { gridArt.put(cacheKey, it) }
            }
            if (global == coverGlobalRevision && revision == coverRevisions[id]) value = result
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
    gridArt.remove(songId)
    gridArt.remove("$songId/mini")
    coverRevisions[songId] = (coverRevisions[songId] ?: 0) + 1
}

internal fun clearArtMemoryCache() {
    artCache.evictAll()
    gridArt.evictAll()
    coverGlobalRevision++
}

internal fun coverChanged(song: Song) {
    artCache.remove(song.id)
    notifyCoverUpdated(song.id)
    MediaPlaybackService.refreshArtwork(song.id)
}

@Composable
internal fun cover(m: PlayerModel, s: Song, forPalette: Boolean = false): State<ImageBitmap?> {
    val visible = !m.options.optBoolean("noCovers")
    val enabled = visible || forPalette
    val online = visible && m.options.optBoolean("onlineCovers")
    val bake = m.options.optBoolean("bakeCovers", true)
    val key = s.id
    val revision = coverRevisions[key]
    val globalRev = coverGlobalRevision
    return produceState<ImageBitmap?>(if (enabled) artCache.get(key) else null, key, s.title, enabled, online, bake, revision, globalRev) {
        value = if (enabled) artCache.get(key) else null
        if (!enabled || value != null) return@produceState
        try {
            val filesDir = m.host.filesDir
            val result = if (bake) m.covers.bake(s, online) else null
            val path = result?.path ?: withContext(Dispatchers.IO) {
                CoverArtPlugin.existingCoverFile(filesDir, key, s.title, false)?.absolutePath
            }
            val decoded = when {
                !path.isNullOrBlank() -> withContext(Dispatchers.IO) { decodeSampledCover(path) }
                !bake -> m.covers.ephemeral(s, online)?.let { bitmap ->
                    withContext(Dispatchers.IO) {
                        bitmap.prepareToDraw()
                        bitmap.asImageBitmap()
                    }
                }
                else -> null
            }
            if (decoded != null && revision == coverRevisions[key] && globalRev == coverGlobalRevision) {
                artCache.put(key, decoded)
                value = decoded
                if (result?.created == true) {
                    notifyCoverUpdated(key)
                    if (m.song?.id == key) MediaPlaybackService.refreshArtwork(key)
                    m.refreshCoverCacheStats()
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

internal fun Modifier.transportButton(label: String, click: () -> Unit) =
    semantics { contentDescription = label }
        .clickable(interactionSource = null, indication = null, role = Role.Button, onClick = click)

internal fun Modifier.transportToggle(label: String, checked: Boolean, change: (Boolean) -> Unit) =
    semantics { contentDescription = label }
        .toggleable(checked, interactionSource = null, indication = null, role = Role.Switch, onValueChange = change)

@Composable
private fun Transport(m: PlayerModel, modifier: Modifier) {
    val p = LocalPalette.current
    Column(
        modifier.guideTarget(m, Hint.CONTROLS)
            .fillMaxWidth()
            .then(if (p.glass) Modifier.glassPanel(p, 24.dp) else Modifier.clip(RoundedCornerShape(24.dp)).background(p.surface))
            .padding(horizontal = 8.dp, vertical = 4.dp),
    ) {
        PlayerTimeline(m, classic = false)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically) {
            val repeat = m.options.optBoolean("repeat")
            val shuffle = m.options.optBoolean("shuffle")
            Box(Modifier.size(48.dp).transportToggle("Повтор", repeat) { m.set("repeat", it) }, Alignment.Center) {
                IconRepeat15(if (repeat) p.accent else p.textMuted, Modifier.size(23.dp))
            }
            SkipButton(true) { m.play(m.index - 1) }
            val playing = m.playing
            val radius by animateDpAsState(if (playing) 20.dp else 32.dp, tween(220), label = "playShape")
            Box(Modifier.weight(1f, fill = false).widthIn(max = 100.dp).fillMaxWidth().height(64.dp)
                .background(p.accent, RoundedCornerShape(radius))
                .transportButton(if (playing) "Пауза" else "Воспроизвести") { m.toggle() }, contentAlignment = Alignment.Center) {
                PlaybackGlyph(playing, p.pillDark, Modifier.size(28.dp))
            }
            SkipButton(false) { m.play(m.index + 1) }
            Box(Modifier.size(48.dp).transportToggle("Случайный порядок", shuffle) { m.toggleShuffle() }, Alignment.Center) {
                IconShuffle15(if (shuffle) p.accent else p.textMuted, Modifier.size(23.dp))
            }
        }
        HorizontalDivider(Modifier.padding(top = 8.dp, start = 8.dp, end = 8.dp), color = p.borderSoft)
        PlayerToolbar(m)
    }
}

@Composable
private fun SkipButton(previous: Boolean, onClick: () -> Unit) {
    val color = LocalPalette.current.textLight
    Box(Modifier.size(48.dp).transportButton(if (previous) "Предыдущий трек" else "Следующий трек", onClick), Alignment.Center) {
        Canvas(Modifier.size(24.dp).graphicsLayer { scaleX = if (previous) -1f else 1f }) {
            val u = size.width / 24
            drawPath(Path().apply {
                moveTo(4*u, 4*u); lineTo(16*u, 12*u); lineTo(4*u, 20*u); close()
            }, color)
            drawRoundRect(color, Offset(17*u,4*u), Size(3*u,16*u), CornerRadius(u))
        }
    }
}

@Composable
internal fun PlayerTimeline(m: PlayerModel, classic: Boolean) {
    val p = LocalPalette.current
    var drag by remember { mutableStateOf<Float?>(null) }
    // Playback ticks invalidate the painted indicator. Recompose labels only on a new second.
    val fraction by remember(m) {
        derivedStateOf { drag ?: (m.position.toFloat() / m.duration.coerceAtLeast(1)).coerceIn(0f, 1f) }
    }
    val elapsed by remember(m) {
        derivedStateOf {
            val ms = drag?.let { (it.toDouble() * m.duration).toLong() } ?: m.position.coerceIn(0L, m.duration.coerceAtLeast(0L))
            (ms / 1000.0 / m.speed).toInt().coerceAtLeast(0)
        }
    }
    fun fmt(seconds: Int) = "${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')}"
    val curText = remember(elapsed) { fmt(elapsed) }
    val durText = remember(m.duration, m.speed) { fmt((m.duration / 1000.0 / m.speed).toInt().coerceAtLeast(0)) }
    fun seek(value: Float): Boolean {
        if (m.duration <= 0L) return false
        m.position = (value.coerceIn(0f, 1f).toDouble() * m.duration).toLong()
        if (MediaPlaybackService.isUsingNativePlayer) {
            m.command(MediaPlaybackService.ACTION_SEEK_NATIVE, m.position)
        }
        return true
    }

    val timeColor = if (classic && p.glass) Color(0xFFE4EDF5) else p.textMuted
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        if (classic) Text(curText, color = p.textLight, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Text(curText, color = if (classic) timeColor else p.accent, style = MaterialTheme.typography.labelMedium)
            Box(
                Modifier
                    .weight(1f)
                    .height(if (classic) 20.dp else 48.dp)
                    .semantics {
                        contentDescription = "Перемотка"
                        progressBarRangeInfo = ProgressBarRangeInfo(fraction, 0f..1f)
                        setProgress { seek(it) }
                    }
                    .pointerInput(m.song?.id) {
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
                                if (completed) seek(cur)
                                drag = null
                            }
                        }
                    }
                    .then(if (classic) Modifier.classicSeekTrack(p) { fraction } else Modifier.drawWithCache {
                        val cy = size.height / 2f
                        val pad = 7.dp.toPx()
                        val end = size.width - pad
                        val stroke = 2.dp.toPx()
                        val step = 5.dp.toPx()
                        val count = ((end - pad) / step).toInt().coerceAtLeast(1)
                        val major = 6.dp.toPx()
                        val minor = 3.dp.toPx()
                        val remaining = p.textLight.copy(.34f)
                        onDrawBehind {
                            val x = pad + (end - pad) * fraction
                            for (i in 0..count) {
                                val tick = pad + (end - pad) * i / count
                                val h = if (i % 5 == 0) major else minor
                                drawLine(if (tick <= x) p.accent else remaining,
                                    Offset(tick, cy-h), Offset(tick, cy+h), stroke, StrokeCap.Round)
                            }
                            val h = if (drag == null) 10.dp.toPx() else 15.dp.toPx()
                            drawLine(p.textLight, Offset(x, cy-h), Offset(x, cy+h), 4.dp.toPx(), StrokeCap.Round)
                        }
                    })
            )
            Text(durText, color = timeColor, style = MaterialTheme.typography.labelMedium)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Shelf(m: PlayerModel, onEnterFullscreen: () -> Unit) {
    val shelfHeight = rememberShelfHeight()
    val p = LocalPalette.current
    val classic = m.options.classicPlayer
    Column(
        Modifier
            .fillMaxWidth()
            .then(if (classic) Modifier.glassPanel(p, 26.dp, accentOutline = m.adding).padding(vertical = 8.dp)
                else if (p.glass) Modifier.glassPanel(p, 24.dp, accentOutline = m.adding).padding(horizontal = 6.dp, vertical = 4.dp)
                else Modifier.padding(horizontal = 4.dp)
                    .drawBehind { drawLine(p.borderSoft, Offset.Zero, Offset(size.width, 0f), 1.dp.toPx()) }),
        verticalArrangement = Arrangement.spacedBy(if (classic) 7.dp else 0.dp),
    ) {
        if (classic) ClassicShelfHeader(m, shelfHeight, onEnterFullscreen)
        else {
            val adding = m.adding
            val handleGap = 10.dp
            Layout(modifier = Modifier.fillMaxWidth(), content = {
                Text(if (adding) "Куда добавить?" else "Плейлисты", color = p.textLight,
                    style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                ShelfHandle(shelfHeight, classic = false, modifier = Modifier,
                    canEnterFullscreen = !adding && m.feed.isNotEmpty(), onEnterFullscreen = onEnterFullscreen)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (!adding) TextButton(onClick = { m.sheet = "add" },
                        contentPadding = PaddingValues(horizontal = handleGap, vertical = 8.dp)) { Text("Создать") }
                    val rot by animateFloatAsState(if (adding) 45f else 0f, tween(180), label = "addRot")
                    IconButton(onClick = {
                        if (m.song != null) m.adding = !m.adding else m.sheet = "add"
                    }, modifier = Modifier.guideTarget(m, Hint.ADD)) {
                        Icon(Icons.Default.Add, if (adding) "Отмена" else "Добавить в плейлист",
                            tint = p.accent, modifier = Modifier.size(26.dp).graphicsLayer { rotationZ = rot })
                    }
                }
            }) { items, constraints ->
                val width = constraints.maxWidth
                val loose = constraints.copy(minWidth = 0, minHeight = 0)
                val title = items[0].measure(loose)
                val actions = items[2].measure(loose)
                val available = width - actions.width
                val gap = if (adding) 0 else handleGap.roundToPx()
                // Preserve the usual 1 : .82 split until the title needs more space.
                val minTitle = title.width + gap
                val stacked = available < minTitle + 48.dp.roundToPx()
                val handleX = if (stacked) 0 else maxOf(minTitle, (available / 1.82f).roundToInt())
                val handle = items[1].measure(Constraints.fixedWidth(available - handleX))
                val top = if (stacked) title.height else 0
                val rowHeight = maxOf(handle.height, actions.height, if (stacked) 0 else title.height)
                layout(width, top + rowHeight) {
                    title.placeRelative(if (stacked || adding) 0 else handleX - minTitle,
                        if (stacked) 0 else (rowHeight - title.height) / 2)
                    handle.placeRelative(handleX, top + (rowHeight - handle.height) / 2)
                    actions.placeRelative(available, top + (rowHeight - actions.height) / 2)
                }
            }
        }

        ShelfAlbums(m, classic, shelfHeight)
    }
}

@Composable
internal fun FrequentGraph(color: Color, modifier: Modifier) {
    Canvas(modifier) {
        val u = size.minDimension / 24f
        val graph = Path().apply {
            moveTo(2.5f*u, 18f*u)
            lineTo(9f*u, 11.5f*u)
            lineTo(13f*u, 15.5f*u)
            lineTo(21.5f*u, 6f*u)
            moveTo(15f*u, 6f*u)
            lineTo(21.5f*u, 6f*u)
            lineTo(21.5f*u, 12.5f*u)
        }
        drawPath(graph, color, style = Stroke(2.6f*u, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
internal fun ShelfTile(m: PlayerModel, mix: Mix, classic: Boolean, interaction: Modifier) {
    val p = LocalPalette.current
    val contains = if (mix.id == FREQUENT) false else {
        val keys = remember(mix.keys) { if (mix.keys.size > 128) mix.keys.toHashSet() else mix.keys }
        m.song?.key in keys
    }
    val selected = mix.id == m.browsingId.ifEmpty { m.lib.selected }
    val itemShape = RoundedCornerShape(if (classic) 14.dp else 10.dp)
    Column(
        (if (classic) Modifier.classicPlaylistTile(p, selected, m.adding, contains, itemShape)
        else Modifier.width(80.dp).clip(itemShape))
            .then(interaction)
            .then(if (classic) Modifier.padding(horizontal = 5.dp, vertical = 6.dp) else Modifier.padding(bottom = 2.dp)),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Box(
            Modifier
                .size(if (classic) 46.dp else 76.dp)
                .clip(if (classic) RoundedCornerShape(12.dp) else itemShape)
                .then(if (!classic && (selected || (m.adding && contains))) Modifier.border(2.dp, p.accent, itemShape) else Modifier)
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
                FrequentGraph(p.accent, Modifier.size(32.dp))
            } else if (mix.id == LIKES) {
                Icon(Icons.Default.Favorite, "Избранное", tint = p.accent, modifier = Modifier.size(26.dp).likePulse(mix.keys.size))
            } else {
                VinylDiscBadge(Modifier.size(if (classic) 38.dp else 58.dp))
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
            color = if (selected && !classic) p.accent else p.textLight,
            fontSize = if (classic) 11.5.sp else 12.sp, lineHeight = 18.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            textAlign = TextAlign.Center,
            softWrap = false,
            modifier = Modifier.fillMaxWidth().basicMarquee(iterations = Int.MAX_VALUE, velocity = 28.dp),
        )
    }
}
