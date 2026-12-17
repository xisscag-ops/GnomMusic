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
