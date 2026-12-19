package com.musicgnom.app

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONObject

internal enum class CoverBackground(val key: String, val title: String, val level: Float?) {
    AUTO("auto", "Авто", null),
    GRAY("gray", "Серый", .13f),
    GRAPHITE("graphite", "Графит", .065f),
    BLACK("black", "Чёрный", 0f);

    companion object {
        fun from(key: String?) = entries.firstOrNull { it.key == key } ?: AUTO
    }
}

internal val JSONObject.coverBackground: CoverBackground
    get() = if (followCover) CoverBackground.from(optString("coverBackground")) else CoverBackground.AUTO

private const val GRAY_MIN = 174
private const val GRAY_RANGE = 70

// Group pixels by hue so that a saturated subject can win over black borders or white lettering.
internal fun coverAccent(pixels: IntArray): Int? {
    val weights = IntArray(18)
    val red = LongArray(18)
    val green = LongArray(18)
    val blue = LongArray(18)
    var visible = 0
    var brightness = 0L
    for (pixel in pixels) {
        if (pixel ushr 24 < 128) continue
        visible++
        val r = pixel ushr 16 and 255
        val g = pixel ushr 8 and 255
        val b = pixel and 255
        brightness += 54 * r + 183 * g + 19 * b
        val max = maxOf(r,g,b)
        val range = max - minOf(r,g,b)
        if (range < 22 || max < 40) continue
        val hue = when (max) {
            r -> (g-b).toFloat() / range + 6f
            g -> (b-r).toFloat() / range + 2f
            else -> (r-g).toFloat() / range + 4f
        }
        val bin = (hue * 3f + .5f).toInt() % weights.size
        val weight = range + 48
        weights[bin] += weight
        red[bin] += (weight * r).toLong()
        green[bin] += (weight * g).toLong()
        blue[bin] += (weight * b).toLong()
    }
    if (visible == 0) return null
    val i = weights.indices.maxBy { weights[it] }
    if (weights[i] < visible * 2) {
        // Use the brightness of neutral artwork, keeping controls light against the dark surfaces.
        val gray = GRAY_MIN + (brightness * GRAY_RANGE / (visible * 256L * 255)).toInt()
        return 0xff000000.toInt() or (gray * 0x010101)
    }
    val high = maxOf(red[i], green[i], blue[i])
    // Keep a light enough accent for both dark backgrounds and dark playback glyphs.
    fun channel(value: Long) = 139 + (116 * value / high).toInt()
    return (255 shl 24) or (channel(red[i]) shl 16) or (channel(green[i]) shl 8) or channel(blue[i])
}

internal fun sampleCover(bitmap: Bitmap?): Int? {
    if (bitmap == null || bitmap.isRecycled) return null
    return try {
        val small = Bitmap.createScaledBitmap(bitmap, 40, 40, true)
        val pixels = IntArray(1600)
        try { small.getPixels(pixels, 0, 40, 0, 0, 40, 40) }
        finally { if (small !== bitmap) small.recycle() }
        coverAccent(pixels)
    } catch (_: RuntimeException) { null }
}

private fun gray(level: Float) = Color(level, level, level)

private fun GnomPalette.neutralBackground(level: Float): GnomPalette {
    val bg = gray(level)
    return copy(
        bgApp = bg, ink = bg, backdropTint = gray(.12f + level * 4f),
        surface = if (glass) bg.copy(.62f) else gray(level + .065f),
        raised = if (glass) raised else gray(level + .135f),
        well = if (glass) well else gray(level + .035f),
        surfaceDark = if (glass) bg.copy(.86f) else gray(level + .02f),
        surfaceSubtle = if (glass) bg.copy(.56f) else gray(level + .09f),
    )
}

internal fun GnomPalette.tinted(tint: Color): GnomPalette {
    fun shade(level: Float) = Color(tint.red * level, tint.green * level, tint.blue * level)
    val bg = shade(.108f)
    val sheen = lerp(tint, Color.White, .62f)
    // All parts of the record, including the grooves and tonearm, follow the same cover.
    val record = VinylColors(
        discFill = shade(.13f), discStroke = shade(.45f),
        grooveDark = shade(.21f), grooveLight = shade(.29f), arcHighlight = shade(.59f),
        labelFill = shade(.72f), labelStroke = tint, labelSheen = sheen,
        innerRing = shade(.46f), armBaseFill = shade(.15f), armBaseStroke = shade(.46f),
        armBaseInner = shade(.29f), armShadow = shade(.07f), armBody = tint,
        armSheen = sheen, cartFill = shade(.18f), pivotFill = shade(.70f),
    )
    val colored = copy(bgApp = bg, ink = bg, accent = tint, backdropTint = tint,
        surface = if (glass) bg.copy(.54f) else shade(.20f),
        raised = if (glass) raised else shade(.28f),
        well = if (glass) well else shade(.15f),
        surfaceDark = if (glass) bg.copy(.84f) else shade(.13f),
        surfaceSubtle = if (glass) bg.copy(.54f) else shade(.23f),
        borderAccentDim = tint.copy(.4f), vinyl = record)
    if (tint.red != tint.green || tint.green != tint.blue) return colored
    val brightness = ((tint.red * 255f - GRAY_MIN) / GRAY_RANGE).coerceIn(0f, 1f)
    return colored.neutralBackground(.13f * brightness)
}

internal fun GnomPalette.withCover(seed: Int?, background: CoverBackground): GnomPalette {
    val palette = if (seed == null) this else tinted(Color(seed))
    return background.level?.let { palette.neutralBackground(it) } ?: palette
}

internal data class PlayingCover(val id: String, val art: State<ImageBitmap?>)
internal val LocalPlayingCover = compositionLocalOf<PlayingCover?> { null }

@Composable
internal fun animatedPalette(m: PlayerModel, base: GnomPalette, playing: PlayingCover?): GnomPalette {
    val image = playing?.art?.value
    var seed by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(playing?.id, image) {
        // Avoid flashing the fallback between two asynchronous decodes.
        if (playing != null && image == null) delay(420)
        seed = if (image == null) null else withContext(Dispatchers.Default) { sampleCover(image.asAndroidBitmap()) }
        if (playing != null && m.song?.id == playing.id) {
            WidgetTheme.publish(m.host.applicationContext, playing.id, seed)
        }
    }
    val background = m.options.coverBackground
    val target = remember(base, seed, background) { base.withCover(seed, background) }
    // One animation clock for the entire palette. A rapid skip starts from the displayed colors.
    var shown by remember { mutableStateOf(target) }
    LaunchedEffect(target) {
        val start = shown
        if (start != target) {
            animate(0f, 1f, animationSpec = tween(560, easing = FastOutSlowInEasing)) { progress, _ ->
                shown = start.blendTo(target, progress)
            }
            shown = target
        }
    }
    return shown
}

internal fun GnomPalette.blendTo(target: GnomPalette, fraction: Float): GnomPalette {
    fun blend(from: Color, to: Color) = if (from == to) to else lerp(from, to, fraction)
    return target.copy(
        accent = blend(accent, target.accent),
        bgApp = blend(bgApp, target.bgApp),
        ink = blend(ink, target.ink),
        backdropTint = blend(backdropTint, target.backdropTint),
        surface = blend(surface, target.surface),
        raised = blend(raised, target.raised),
        well = blend(well, target.well),
        surfaceDark = blend(surfaceDark, target.surfaceDark),
        surfaceSubtle = blend(surfaceSubtle, target.surfaceSubtle),
        borderAccentDim = blend(borderAccentDim, target.borderAccentDim),
        vinyl = VinylColors(
            discFill = blend(vinyl.discFill, target.vinyl.discFill),
            discStroke = blend(vinyl.discStroke, target.vinyl.discStroke),
            grooveDark = blend(vinyl.grooveDark, target.vinyl.grooveDark),
            grooveLight = blend(vinyl.grooveLight, target.vinyl.grooveLight),
            arcHighlight = blend(vinyl.arcHighlight, target.vinyl.arcHighlight),
            labelFill = blend(vinyl.labelFill, target.vinyl.labelFill),
            labelStroke = blend(vinyl.labelStroke, target.vinyl.labelStroke),
            labelSheen = blend(vinyl.labelSheen, target.vinyl.labelSheen),
            innerRing = blend(vinyl.innerRing, target.vinyl.innerRing),
            armBaseFill = blend(vinyl.armBaseFill, target.vinyl.armBaseFill),
            armBaseStroke = blend(vinyl.armBaseStroke, target.vinyl.armBaseStroke),
            armBaseInner = blend(vinyl.armBaseInner, target.vinyl.armBaseInner),
            armShadow = blend(vinyl.armShadow, target.vinyl.armShadow),
            armBody = blend(vinyl.armBody, target.vinyl.armBody),
            armSheen = blend(vinyl.armSheen, target.vinyl.armSheen),
            cartFill = blend(vinyl.cartFill, target.vinyl.cartFill),
            pivotFill = blend(vinyl.pivotFill, target.vinyl.pivotFill),
        )
    )
}

internal data class WidgetColors(val accent: Int, val background: Int, val glass: Boolean, val glow: Int)

internal fun widgetColors(
    classic: Boolean, theme: String, glass: Boolean, tint: Int?,
    background: CoverBackground = CoverBackground.AUTO,
): WidgetColors {
    val palette = playerPalette(classic, theme, glass).withCover(tint, background)
    return WidgetColors(palette.accent.toArgb(), palette.surface.copy(alpha = 1f).toArgb(),
        palette.glass, palette.backdropTint.toArgb())
}

internal object WidgetTheme {
    private const val CLASSIC = "widget_classic"
    private const val AUTO = "widget_cover_colors"
    private const val BACKGROUND = "widget_cover_background"
    private const val TRACK = "widget_palette_track"
    private const val COLOR = "widget_palette_color"

    fun sync(prefs: SharedPreferences, options: JSONObject) {
        prefs.edit().putString(LibraryStoragePlugin.KEY_ACTIVE_THEME, options.playerTheme)
            .putBoolean(CLASSIC, options.classicPlayer)
            .putString(MusicWidgetProvider.KEY_ACTIVE_APPEARANCE, if (options.playerGlass) "glass" else "plain")
            .putBoolean(AUTO, options.followCover)
            .putString(BACKGROUND, options.coverBackground.key)
            .also { if (!options.followCover) it.remove(TRACK).remove(COLOR) }
            .apply()
    }

    private fun prefs(context: Context) =
        context.getSharedPreferences(LibraryStoragePlugin.PREFS_NAME, Context.MODE_PRIVATE)

    @JvmStatic fun sample(context: Context, art: Bitmap?): Int? =
        if (prefs(context).getBoolean(AUTO, false)) sampleCover(art) else null

    @JvmStatic fun publish(context: Context, id: String, color: Int?) {
        val pref = prefs(context)
        if (!pref.getBoolean(AUTO, false)) return
        val value = color ?: 0
        if (pref.getString(TRACK, "") == id && pref.getInt(COLOR, 0) == value) return
        pref.edit().putString(TRACK, id).putInt(COLOR, value).apply()
        MusicWidgetProvider.refreshProgress(context)
    }

    @JvmStatic fun colors(pref: SharedPreferences): WidgetColors {
        val classic = pref.getBoolean(CLASSIC, true)
        val glass = pref.getString(MusicWidgetProvider.KEY_ACTIVE_APPEARANCE, "glass") != "plain"
        val theme = pref.getString(LibraryStoragePlugin.KEY_ACTIVE_THEME, "green") ?: "green"
        val track = MediaPlaybackService.activeTrackId.ifBlank { pref.getString("widget_track_id", "") }
        val color = pref.getInt(COLOR, 0)
        val tint = color.takeIf { it != 0 && pref.getBoolean(AUTO, false) && pref.getString(TRACK, "") == track }
        return widgetColors(classic, theme, glass, tint, CoverBackground.from(pref.getString(BACKGROUND, null)))
    }
}
