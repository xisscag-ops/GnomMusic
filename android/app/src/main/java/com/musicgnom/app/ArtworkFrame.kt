package com.musicgnom.app

import androidx.compose.ui.geometry.Rect
import kotlin.math.max
import kotlin.math.min

// Interpolate the actual image rectangle, not two copies of the artwork.
// The collapsed card keeps its old crop. Expansion can only reduce the image scale.
internal fun artworkFrame(
    width: Float, height: Float, normalHeight: Float, aspect: Float, density: Float, progress: Float,
): Rect {
    val t = progress.coerceIn(0f, 1f)
    val normalWidth = (width - 55f * density * t).coerceAtLeast(1f) // 46 dp sidebar + 9 dp gap
    val cropHeight = max(normalHeight.takeIf { it > 0 } ?: height, normalWidth / aspect)
    val top = min(66f * density, height * .14f)
    val bottom = min(144f * density, height * .29f)
    val fitHeight = minOf(width / aspect, height - top - bottom, cropHeight)
    val h = cropHeight + (fitHeight - cropHeight) * t
    val w = h * aspect
    val y = (height - h + (top - bottom) * t) * .5f
    return Rect((width - w) * .5f, y, (width + w) * .5f, y + h)
}
