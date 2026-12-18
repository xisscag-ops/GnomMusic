package com.musicgnom.app

import androidx.compose.ui.geometry.Rect
import kotlin.math.min
import kotlin.math.roundToInt

// The image is a fixed plane behind the animated card. Only the viewport and
// the image centre move, even when the spring reverses partway through.
internal fun artworkFrame(
    width: Float, height: Float, fullWidth: Float, fullHeight: Float,
    aspect: Float, density: Float, progress: Float,
): Rect {
    val top = min(66f * density, fullHeight * .14f)
    val bottom = min(144f * density, fullHeight * .29f)
    val fit = min(fullWidth / aspect, fullHeight - top - bottom)
    val w = (fit * aspect).roundToInt().coerceAtLeast(1)
    val h = fit.roundToInt().coerceAtLeast(1)
    val x = (width - w) * .5f
    val y = (height - h + (top - bottom) * progress.coerceIn(0f, 1f)) * .5f
    return Rect(x, y, x + w, y + h)
}

// Coordinates are relative to the artwork above the caption, including the top buttons.
internal data class CoverControls(val gridOnTop: Boolean, val speedY: Int, val speedHeight: Int)

internal fun coverControls(height: Int, button: Int, grid: Boolean, density: Float): CoverControls {
    val gap = (14 * density).roundToInt()
    val room = (height - button - 2 * gap).coerceAtLeast(0)
    val gridOnTop = grid && room - button < (120 * density).roundToInt()
    val available = if (grid && !gridOnTop) room - button else room
    val speedHeight = min(available, (216 * density).roundToInt())
    return CoverControls(gridOnTop, button + gap + (available - speedHeight) / 2, speedHeight)
}
