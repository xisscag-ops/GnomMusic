package com.musicgnom.app

import org.json.JSONObject
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Immutable
internal data class VinylColors(
    val discFill: Color,
    val discStroke: Color,
    val grooveDark: Color,
    val grooveLight: Color,
    val arcHighlight: Color,
    val labelFill: Color,
    val labelStroke: Color,
    val labelSheen: Color,
    val innerRing: Color,
    val armBaseFill: Color,
    val armBaseStroke: Color,
    val armBaseInner: Color,
    val armShadow: Color,
    val armBody: Color,
    val armSheen: Color,
    val cartFill: Color,
    val pivotFill: Color,
)

@Immutable
internal data class GnomPalette(
    val themeId: String,
    val glass: Boolean,
    val bgApp: Color,
    val ink: Color,
    val accent: Color,
    val surface: Color,
    val raised: Color,
    val well: Color,
    val pillDark: Color,
    val textLight: Color,
    val textSoft: Color,
    val textMuted: Color,
    val textDim: Color,
    val iconDark: Color,
    val iconMuted: Color,
    val surfaceDark: Color,
    val surfaceSubtle: Color,
    val borderSoft: Color,
    val borderAccentDim: Color,
    val textureRes: Int,
    val vinyl: VinylColors,
    val backdropTint: Color = accent,
)

internal val JSONObject.classicPlayer: Boolean get() = optString("playerLayout") == "classic"
internal val JSONObject.playerThemeKey: String get() = if (classicPlayer) "theme" else "studioTheme"
internal val JSONObject.playerTheme: String get() = optString(playerThemeKey).takeIf { it in themeIds } ?: "green"

internal val themeIds = listOf("green", "taupe", "sand", "lavender")
internal val classicLabels = listOf("Зелёный", "Камень", "Песок", "Лаванда")
internal val studioLabels = listOf("Прилив", "Коралл", "Мёд", "Ирис")

internal val JSONObject.appearanceKey get() = if (classicPlayer) "appearance" else "studioAppearance"
internal val JSONObject.playerGlass get() = optString(appearanceKey, if (classicPlayer) "glass" else "plain") == "glass"
internal val JSONObject.followCover get() = optBoolean("coverColors", false)

internal fun playerPalette(classic: Boolean, theme: String, glass: Boolean): GnomPalette {
    if (classic) return paletteFor(theme, glass)
    val base = paletteFor(theme, glass)
    val (bg, surface, accent) = when (theme) {
        "taupe" -> Triple(Color(0xFF1B1215), Color(0xFF302127), Color(0xFFFF9887))
        "sand" -> Triple(Color(0xFF191610), Color(0xFF302A20), Color(0xFFFFCC65))
        "lavender" -> Triple(Color(0xFF141329), Color(0xFF272541), Color(0xFFBEADFF))
        else -> Triple(Color(0xFF09151C), Color(0xFF132933), Color(0xFF70E5CE))
    }
    val raised = lerp(surface, accent, .10f)
    val text = lerp(Color.White, accent, .07f)
    val muted = lerp(text, surface, .30f)
    return base.copy(
        bgApp = bg, ink = bg, surface = if (glass) bg.copy(.58f) else surface,
        raised = if (glass) base.raised else raised, well = if (glass) base.well else lerp(bg, surface, .54f),
        accent = accent, backdropTint = accent, borderAccentDim = accent.copy(.40f), borderSoft = text.copy(.13f),
        textLight = text, textSoft = lerp(text, surface, .10f), textMuted = muted, textDim = muted,
        iconDark = text, iconMuted = muted, surfaceDark = bg, surfaceSubtle = raised,
        vinyl = base.vinyl.copy(labelFill = lerp(surface, accent, .67f), labelStroke = accent,
            labelSheen = text, armBody = lerp(text, accent, .3f), armSheen = text)
    )
}

internal fun paletteFor(theme: String, glass: Boolean): GnomPalette {
    val id = when (theme) {
        "taupe", "sand", "lavender" -> theme
        else -> "green"
    }
    val vinyl = when (id) {
        "taupe" -> VinylColors(
            discFill = Color(0xFF1E1C1A), discStroke = Color(0xFF625C58),
            grooveDark = Color(0xFF312E2B), grooveLight = Color(0xFF3D3936),
            arcHighlight = Color(0xFF756D69), labelFill = Color(0xFF857B74),
            labelStroke = Color(0xFFD4BFA9), labelSheen = Color(0xFFEFE2D4),
            innerRing = Color(0xFF5E5854), armBaseFill = Color(0xFF221F1D),
            armBaseStroke = Color(0xFF66605C), armBaseInner = Color(0xFF46413E),
            armShadow = Color(0xFF12100F), armBody = Color(0xFFB5A89D),
            armSheen = Color(0xFFE9DDD0), cartFill = Color(0xFF262321),
            pivotFill = Color(0xFF8B8179),
        )
        "sand" -> VinylColors(
            discFill = Color(0xFF1F1B18), discStroke = Color(0xFF76685C),
            grooveDark = Color(0xFF332C27), grooveLight = Color(0xFF403731),
            arcHighlight = Color(0xFF988678), labelFill = Color(0xFFC2AC94),
            labelStroke = Color(0xFFF0DAC0), labelSheen = Color(0xFFFFF0DC),
            innerRing = Color(0xFF8B7968), armBaseFill = Color(0xFF241F1B),
            armBaseStroke = Color(0xFF7A6B5E), armBaseInner = Color(0xFF4F443C),
            armShadow = Color(0xFF120F0D), armBody = Color(0xFFD9C2A8),
            armSheen = Color(0xFFFAECDA), cartFill = Color(0xFF29231F),
            pivotFill = Color(0xFFB49D86),
        )
        "lavender" -> VinylColors(
            discFill = Color(0xFF191A24), discStroke = Color(0xFF5B5E79),
            grooveDark = Color(0xFF292B3B), grooveLight = Color(0xFF34374B),
            arcHighlight = Color(0xFF6D7290), labelFill = Color(0xFF9893BC),
            labelStroke = Color(0xFFD5C6F7), labelSheen = Color(0xFFEEE6FF),
            innerRing = Color(0xFF636385), armBaseFill = Color(0xFF1C1D29),
            armBaseStroke = Color(0xFF636785), armBaseInner = Color(0xFF3E4058),
            armShadow = Color(0xFF0F1018), armBody = Color(0xFFB0ADD4),
            armSheen = Color(0xFFE8E3FF), cartFill = Color(0xFF202130),
            pivotFill = Color(0xFF8F8BB8),
        )
        else -> VinylColors(
            discFill = Color(0xFF102E30), discStroke = Color(0xFF29877A),
            grooveDark = Color(0xFF1A4C46), grooveLight = Color(0xFF255D58),
            arcHighlight = Color(0xFF44978C), labelFill = Color(0xFF43A993),
            labelStroke = Color(0xFF74E1C4), labelSheen = Color(0xFFBEFFF0),
            innerRing = Color(0xFF29877A), armBaseFill = Color(0xFF0E3133),
            armBaseStroke = Color(0xFF29877A), armBaseInner = Color(0xFF21645E),
            armShadow = Color(0xFF0A1E22), armBody = Color(0xFF55BDA9),
            armSheen = Color(0xFFB6FFEA), cartFill = Color(0xFF163D39),
            pivotFill = Color(0xFF43A993),
        )
    }

    if (!glass) {
        val (bg, accent, surface, raised, well, tex) = when (id) {
            "taupe" -> Sextet(Color(0xFF201F20), Color(0xFFD4C0B2), Color(0xFF2E2C2D), Color(0xFF403D3D), Color(0xFF282627), R.drawable.glass_taupe)
            "sand" -> Sextet(Color(0xFF241F1C), Color(0xFFE2BA8D), Color(0xFF342E28), Color(0xFF443C34), Color(0xFF2A2520), R.drawable.glass_sand)
            "lavender" -> Sextet(Color(0xFF1D1C28), Color(0xFFC1B5E1), Color(0xFF2B2A3A), Color(0xFF3C394E), Color(0xFF232332), R.drawable.glass_lavender)
            else -> Sextet(Color(0xFF141E20), Color(0xFF93CFBA), Color(0xFF202F31), Color(0xFF2B3D3F), Color(0xFF192729), R.drawable.glass_green)
        }
        return GnomPalette(
            themeId = id, glass = false, bgApp = bg, ink = bg, accent = accent,
            surface = surface, raised = raised, well = well, pillDark = Color(0xFF0A1119),
            textLight = Color(0xFFE4E9E9), textSoft = Color(0xFFDCE4E5),
            textMuted = Color(0xFFB3BFC3), textDim = Color(0xFFABB6BC),
            iconDark = Color(0xFFE4E9E9), iconMuted = Color(0xFFCBD4D8),
            surfaceDark = raised, surfaceSubtle = well,
            borderSoft = Color.White.copy(alpha = 0.08f),
            borderAccentDim = accent.copy(alpha = 0.34f),
            textureRes = tex, vinyl = vinyl,
        )
    }

    val (ink, accent, tex) = when (id) {
        "taupe" -> Triple(Color(0xFF1C1819), Color(0xFFF0D8C7), R.drawable.glass_taupe)
        "sand" -> Triple(Color(0xFF241411), Color(0xFFFFCA8D), R.drawable.glass_sand)
        "lavender" -> Triple(Color(0xFF141028), Color(0xFFD0B8FF), R.drawable.glass_lavender)
        else -> Triple(Color(0xFF06161E), Color(0xFF5DF8D0), R.drawable.glass_green)
    }
    return GnomPalette(
        themeId = id, glass = true, bgApp = ink, ink = ink, accent = accent,
        surface = ink.copy(alpha = 0.49f), raised = Color.White.copy(alpha = 0.08f),
        well = Color.White.copy(alpha = 0.06f), pillDark = Color(0xFF0A1119),
        textLight = Color(0xFFF9FCFF), textSoft = Color(0xFFEFF6FC),
        textMuted = Color(0xFFC4CDD6), textDim = Color(0xFFB7C3D0),
        iconDark = Color(0xFFF8FCFF), iconMuted = Color(0xFFE0E9EF),
        surfaceDark = ink.copy(alpha = 0.84f), surfaceSubtle = ink.copy(alpha = 0.54f),
        borderSoft = Color.White.copy(alpha = 0.14f),
        borderAccentDim = accent.copy(alpha = 0.32f),
        textureRes = tex, vinyl = vinyl,
    )
}

private data class Sextet<A, B, C, D, E, F>(val a: A, val b: B, val c: C, val d: D, val e: E, val f: F)

internal val LocalPalette = compositionLocalOf { paletteFor("green", true) }

private val Shape26 = RoundedCornerShape(26.dp)
private val Shape24 = RoundedCornerShape(24.dp)
private val Shape28 = RoundedCornerShape(28.dp)
private val Shape18 = RoundedCornerShape(18.dp)

private fun cachedRoundedShape(radius: Dp): RoundedCornerShape = when (radius) {
    26.dp -> Shape26
    24.dp -> Shape24
    28.dp -> Shape28
    18.dp -> Shape18
    else -> RoundedCornerShape(radius)
}

// Note: Never share a single ShaderBrush (Brush.linearGradient / verticalGradient) singleton across
// multiple differently-sized nodes — ShaderBrush caches only 1 native Shader for 1 Size and thrashes JNI
// on every frame if shared. Distinct equal instances keep per-node Shader caches hot and pass Modifier equals().
internal fun Modifier.glassPanel(p: GnomPalette, radius: Dp = 26.dp, accentOutline: Boolean = false): Modifier {
    val shape = cachedRoundedShape(radius)
    if (!p.glass) {
        val border = if (accentOutline) p.accent else Color.White.copy(alpha = 0.06f)
        val width = if (accentOutline) 2.dp else 1.dp
        return this.clip(shape).background(p.surface).border(width, border, shape)
    }
    val edgeBrush = if (accentOutline) {
        SolidColor(p.accent)
    } else {
        Brush.verticalGradient(listOf(Color.White.copy(0.46f), Color.White.copy(0.14f), Color.White.copy(0.22f)))
    }
    return this
        .clip(shape)
        .background(p.ink.copy(alpha = 0.52f))
        .background(
            Brush.linearGradient(
                0f to Color.White.copy(alpha = 0.15f),
                0.35f to Color.White.copy(alpha = 0.03f),
                0.66f to Color.Transparent,
                1f to Color.White.copy(alpha = 0.08f),
            )
        )
        .border(if (accentOutline) 2.dp else 1.dp, edgeBrush, shape)
}

internal fun Modifier.glassFeedCard(p: GnomPalette, radius: Dp = 26.dp): Modifier {
    val shape = cachedRoundedShape(radius)
    if (!p.glass) {
        return this.clip(shape).background(p.surface).border(1.dp, Color.White.copy(0.06f), shape)
    }
    return this
        .clip(shape)
        .background(p.ink.copy(alpha = 0.42f))
        .background(
            Brush.linearGradient(
                0f to Color.White.copy(alpha = 0.28f),
                0.46f to Color.White.copy(alpha = 0.02f),
                1f to Color.White.copy(alpha = 0.11f),
            )
        )
        .border(
            1.dp,
            Brush.verticalGradient(listOf(Color.White.copy(0.52f), Color.White.copy(0.14f), Color.White.copy(0.24f))),
            shape,
        )
}

internal fun Modifier.glassLens(p: GnomPalette, shape: Shape = CircleShape): Modifier {
    if (!p.glass) return this.clip(shape).background(p.raised)
    return this
        .clip(shape)
        .background(Color.White.copy(alpha = 0.06f))
        .background(Brush.verticalGradient(listOf(Color.White.copy(0.15f), Color.Transparent)))
        .border(1.dp, Brush.verticalGradient(listOf(Color.White.copy(0.30f), Color.White.copy(0.08f))), shape)
}

internal fun Modifier.gemSurface(p: GnomPalette, shape: Shape = CircleShape): Modifier {
    if (!p.glass) return this.clip(shape).background(p.accent)
    return this
        .clip(shape)
        .background(p.accent)
        .background(
            Brush.linearGradient(
                0f to Color.White.copy(alpha = 0.85f),
                0.42f to Color.White.copy(alpha = 0.18f),
                0.62f to Color.Transparent,
                1f to Color.Black.copy(alpha = 0.08f),
            )
        )
        .border(1.dp, Color.White.copy(alpha = 0.55f), shape)
}

internal fun Modifier.modalSheetSurface(p: GnomPalette, radius: Dp = 28.dp): Modifier {
    val shape = cachedRoundedShape(radius)
    if (!p.glass) {
        return this.clip(shape).background(p.surface).border(1.dp, Color.White.copy(0.07f), shape)
    }
    return this
        .clip(shape)
        .background(p.ink.copy(alpha = 0.86f))
        .background(
            Brush.linearGradient(
                0f to Color.White.copy(alpha = 0.12f),
                0.38f to Color.Transparent,
                1f to p.accent.copy(alpha = 0.06f),
            )
        )
        .border(
            1.dp,
            Brush.verticalGradient(listOf(Color.White.copy(0.46f), Color.White.copy(0.12f), Color.White.copy(0.22f))),
            shape,
        )
}

internal fun Modifier.sheetGroupSurface(p: GnomPalette, radius: Dp = 18.dp, highlighted: Boolean = false): Modifier {
    val shape = cachedRoundedShape(radius)
    if (!p.glass) {
        val bg = if (highlighted) p.accent.copy(alpha = 0.14f) else p.well
        val border = if (highlighted) p.accent else Color.Transparent
        return this.clip(shape).background(bg).then(if (highlighted) Modifier.border(1.dp, border, shape) else Modifier)
    }
    val bg = if (highlighted) p.accent.copy(alpha = 0.14f) else Color.Transparent
    return this
        .clip(shape)
        .background(bg)
        .background(
            Brush.linearGradient(
                listOf(Color.White.copy(alpha = if (highlighted) 0.05f else 0.075f), Color.White.copy(alpha = 0.03f))
            )
        )
        .border(
            1.dp,
            if (highlighted) SolidColor(p.accent) else Brush.verticalGradient(listOf(Color.White.copy(0.16f), Color.White.copy(0.05f))),
            shape,
        )
}

@Composable
internal fun GnomPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    radius: Dp = 13.dp,
    minHeight: Dp = 42.dp,
) {
    val p = LocalPalette.current
    val shape = RoundedCornerShape(radius)
    Box(
        modifier
            .heightIn(min = minHeight)
            .graphicsLayer { alpha = if (enabled) 1f else 0.46f }
            .gemSurface(p, shape)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = p.pillDark, fontSize = 13.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
internal fun GnomGhostButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    radius: Dp = 13.dp,
    minHeight: Dp = 42.dp,
    accentText: Boolean = false,
) {
    val p = LocalPalette.current
    val shape = RoundedCornerShape(radius)
    val bg = if (p.glass) p.accent.copy(alpha = 0.08f) else p.raised
    val border = if (p.glass) Brush.verticalGradient(listOf(Color.White.copy(0.28f), Color.White.copy(0.08f))) else SolidColor(p.borderAccentDim)
    Box(
        modifier
            .heightIn(min = minHeight)
            .graphicsLayer { alpha = if (enabled) 1f else 0.42f }
            .clip(shape)
            .background(bg)
            .border(1.dp, border, shape)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            color = if (accentText) p.accent else p.textSoft,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
internal fun GnomDangerButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    confirming: Boolean = false,
    enabled: Boolean = true,
    radius: Dp = 12.dp,
    minHeight: Dp = 40.dp,
) {
    val shape = RoundedCornerShape(radius)
    val bg = if (confirming) Color(0xFFB82C26) else Color(0x40A82924)
    val border = if (confirming) Color(0xFFFF9A94) else Color(0x8CFF766E)
    val fg = if (confirming) Color.White else Color(0xFFFFB8B3)
    Box(
        modifier
            .heightIn(min = minHeight)
            .graphicsLayer { alpha = if (enabled) 1f else 0.40f }
            .clip(shape)
            .background(bg)
            .border(1.dp, border, shape)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = fg, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
internal fun GnomSwitch(checked: Boolean, onCheckedChange: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    val trackColor by animateColorAsState(
        if (checked) p.accent else Color.White.copy(alpha = 0.17f),
        tween(160),
        label = "swTrack",
    )
    val thumbOffset by animateDpAsState(if (checked) 17.dp else 0.dp, tween(160), label = "swThumb")
    val thumbColor = if (checked) p.pillDark else p.textLight
    Box(
        modifier
            .size(width = 42.dp, height = 25.dp)
            .clip(CircleShape)
            .background(trackColor)
            .then(
                if (p.glass) Modifier.border(1.dp, Color.White.copy(alpha = if (checked) 0.45f else 0.20f), CircleShape)
                else Modifier
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = { onCheckedChange(!checked) },
            )
            .padding(3.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            Modifier
                .offset(x = thumbOffset)
                .size(19.dp)
                .clip(CircleShape)
                .background(thumbColor)
        )
    }
}

@Composable
internal fun GnomSegmentedTabs(
    leftLabel: String,
    rightLabel: String,
    selectedRight: Boolean,
    onSelect: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val p = LocalPalette.current
    Row(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(if (p.glass) Color(0x44050A12) else p.well)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        listOf(false to leftLabel, true to rightLabel).forEach { (isRight, label) ->
            val active = selectedRight == isRight
            Box(
                Modifier
                    .weight(1f)
                    .heightIn(min = 40.dp)
                    .then(if (active) Modifier.glassLens(p, RoundedCornerShape(13.dp)) else Modifier.clip(RoundedCornerShape(13.dp)))
                    .clickable { onSelect(isRight) },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    label,
                    color = if (active) p.accent else p.textMuted,
                    fontSize = if (label.length > 12) 12.sp else 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                )
            }
        }
    }
}

@Composable
internal fun GnomCloseButton(onClick: () -> Unit, size: Dp = 36.dp) {
    val p = LocalPalette.current
    Box(
        Modifier
            .size(size)
            .glassLens(p, CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(size * 0.42f)) {
            val s = 2.dp.toPx()
            drawLine(p.textLight, Offset(0f, 0f), Offset(this.size.width, this.size.height), s, StrokeCap.Round)
            drawLine(p.textLight, Offset(0f, this.size.height), Offset(this.size.width, 0f), s, StrokeCap.Round)
        }
    }
}

/* ---------- Custom crisp v1.5 vector icons ---------- */

@Composable
internal fun IconSearch15(color: Color, modifier: Modifier = Modifier.size(20.dp)) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val sw = size.minDimension * 0.12f
        val r = size.minDimension * 0.25f
        val c = Offset(w * 0.43f, h * 0.43f)
        drawCircle(color, r, c, style = Stroke(sw))
        drawLine(color, Offset(w * 0.62f, h * 0.62f), Offset(w * 0.84f, h * 0.84f), sw, StrokeCap.Round)
    }
}

@Composable
internal fun IconEq15(color: Color, modifier: Modifier = Modifier.size(20.dp)) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val barW = w * 0.125f
        val cr = CornerRadius(barW * 0.35f, barW * 0.35f)
        val specs = listOf(
            0.15f to (0.40f to 0.34f),
            0.345f to (0.18f to 0.56f),
            0.54f to (0.48f to 0.26f),
            0.735f to (0.28f to 0.46f),
        )
        specs.forEach { (x, yh) ->
            drawRoundRect(color, Offset(w * x, h * yh.first), Size(barW, h * yh.second), cr)
        }
        drawRoundRect(color, Offset(w * 0.12f, h * 0.80f), Size(w * 0.76f, h * 0.08f), cr)
    }
}

@Composable
internal fun IconGear15(color: Color, holeColor: Color, modifier: Modifier = Modifier.size(20.dp)) {
    Canvas(modifier) {
        val c = center
        val outerR = size.minDimension * 0.36f
        val innerR = size.minDimension * 0.27f
        val teeth = 6
        val path = Path()
        for (i in 0 until teeth * 2) {
            val a = Math.toRadians((i * 360.0 / (teeth * 2)) - 90.0)
            val r = if (i % 2 == 0) outerR else innerR
            val x = c.x + (r * kotlin.math.cos(a)).toFloat()
            val y = c.y + (r * kotlin.math.sin(a)).toFloat()
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        drawPath(path, color, style = Stroke(width = size.minDimension * 0.13f, join = StrokeJoin.Round))
        drawCircle(color, innerR * 0.94f, c)
        drawCircle(holeColor, size.minDimension * 0.145f, c)
    }
}

@Composable
internal fun IconRepeat15(color: Color, modifier: Modifier = Modifier.size(26.dp)) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val sw = size.minDimension * 0.105f
        val topPath = Path().apply {
            moveTo(w * 0.82f, h * 0.18f)
            lineTo(w * 0.26f, h * 0.18f)
            quadraticTo(w * 0.18f, h * 0.18f, w * 0.18f, h * 0.28f)
            lineTo(w * 0.18f, h * 0.56f)
        }
        drawPath(topPath, color, style = Stroke(sw, cap = StrokeCap.Round, join = StrokeJoin.Round))
        val topArrow = Path().apply {
            moveTo(w * 0.07f, h * 0.44f)
            lineTo(w * 0.18f, h * 0.58f)
            lineTo(w * 0.29f, h * 0.44f)
        }
        drawPath(topArrow, color, style = Stroke(sw, cap = StrokeCap.Round, join = StrokeJoin.Round))

        val botPath = Path().apply {
            moveTo(w * 0.18f, h * 0.82f)
            lineTo(w * 0.74f, h * 0.82f)
            quadraticTo(w * 0.82f, h * 0.82f, w * 0.82f, h * 0.72f)
            lineTo(w * 0.82f, h * 0.44f)
        }
        drawPath(botPath, color, style = Stroke(sw, cap = StrokeCap.Round, join = StrokeJoin.Round))
        val botArrow = Path().apply {
            moveTo(w * 0.71f, h * 0.56f)
            lineTo(w * 0.82f, h * 0.42f)
            lineTo(w * 0.93f, h * 0.56f)
        }
        drawPath(botArrow, color, style = Stroke(sw, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
internal fun IconShuffle15(color: Color, modifier: Modifier = Modifier.size(26.dp)) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val sw = size.minDimension * 0.105f
        val p1 = Path().apply {
            moveTo(w * 0.09f, h * 0.25f)
            lineTo(w * 0.31f, h * 0.25f)
            lineTo(w * 0.60f, h * 0.75f)
            lineTo(w * 0.88f, h * 0.75f)
        }
        val a1 = Path().apply {
            moveTo(w * 0.76f, h * 0.62f)
            lineTo(w * 0.90f, h * 0.75f)
            lineTo(w * 0.76f, h * 0.88f)
        }
        val p2 = Path().apply {
            moveTo(w * 0.09f, h * 0.75f)
            lineTo(w * 0.31f, h * 0.75f)
            lineTo(w * 0.60f, h * 0.25f)
            lineTo(w * 0.88f, h * 0.25f)
        }
        val a2 = Path().apply {
            moveTo(w * 0.76f, h * 0.12f)
            lineTo(w * 0.90f, h * 0.25f)
            lineTo(w * 0.76f, h * 0.38f)
        }
        listOf(p1, a1, p2, a2).forEach {
            drawPath(it, color, style = Stroke(sw, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

@Composable
internal fun IconChevron15(left: Boolean, color: Color, modifier: Modifier = Modifier.size(20.dp)) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val sw = size.minDimension * 0.14f
        val path = Path().apply {
            if (left) {
                moveTo(w * 0.65f, h * 0.22f)
                lineTo(w * 0.35f, h * 0.50f)
                lineTo(w * 0.65f, h * 0.78f)
            } else {
                moveTo(w * 0.35f, h * 0.22f)
                lineTo(w * 0.65f, h * 0.50f)
                lineTo(w * 0.35f, h * 0.78f)
            }
        }
        drawPath(path, color, style = Stroke(sw, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
internal fun IconTrash15(color: Color, modifier: Modifier = Modifier.size(15.dp)) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val sw = size.minDimension * 0.10f
        drawLine(color, Offset(w * 0.20f, h * 0.28f), Offset(w * 0.80f, h * 0.28f), sw, StrokeCap.Round)
        val handle = Path().apply {
            moveTo(w * 0.37f, h * 0.28f)
            lineTo(w * 0.37f, h * 0.18f)
            lineTo(w * 0.63f, h * 0.18f)
            lineTo(w * 0.63f, h * 0.28f)
        }
        drawPath(handle, color, style = Stroke(sw, cap = StrokeCap.Round, join = StrokeJoin.Round))
        val body = Path().apply {
            moveTo(w * 0.28f, h * 0.28f)
            lineTo(w * 0.33f, h * 0.82f)
            lineTo(w * 0.67f, h * 0.82f)
            lineTo(w * 0.72f, h * 0.28f)
        }
        drawPath(body, color, style = Stroke(sw, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
internal fun IconNextcloud15(color: Color, modifier: Modifier = Modifier.size(width = 32.dp, height = 16.dp)) {
    Canvas(modifier) {
        val h = size.height
        val w = size.width
        val sw = h * 0.16f
        val cy = h / 2f
        drawCircle(color, h * 0.36f, Offset(w * 0.50f, cy), style = Stroke(sw))
        drawCircle(color, h * 0.21f, Offset(w * 0.15f, cy), style = Stroke(sw))
        drawCircle(color, h * 0.21f, Offset(w * 0.85f, cy), style = Stroke(sw))
    }
}

@Composable
internal fun MiniVinylSwatch(sample: Color, base: Color, modifier: Modifier = Modifier.size(38.dp)) {
    Canvas(modifier) {
        val r = size.minDimension / 2f
        drawCircle(Brush.linearGradient(listOf(base, Color(0xFF151412))), r)
        for (i in 1..4) {
            drawCircle(Color.White.copy(alpha = 0.16f), r * (0.42f + i * 0.13f), style = Stroke(1.dp.toPx()))
        }
        drawCircle(sample, r * 0.32f)
        drawCircle(Color(0xFF191919), r * 0.10f)
        drawCircle(Color.White.copy(alpha = 0.25f), r - 0.5.dp.toPx(), style = Stroke(1.dp.toPx()))
    }
}

internal fun Modifier.glowCircle(color: Color, radiusDp: Dp = 14.dp): Modifier = drawWithCache {
    val r = size.minDimension / 2f + radiusDp.toPx()
    val c = Offset(size.width / 2f, size.height / 2f)
    val brush = Brush.radialGradient(listOf(color, Color.Transparent), center = c, radius = r)
    onDrawBehind {
        drawCircle(brush, radius = r, center = c)
    }
}
