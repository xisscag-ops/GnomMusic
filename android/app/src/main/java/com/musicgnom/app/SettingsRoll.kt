package com.musicgnom.app

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

internal fun rollDismiss(distance: Float, height: Float, velocity: Float): Boolean =
    height > 0 && (distance >= minOf(96f, height * .32f) || (distance >= 12f && velocity >= 550f))

internal val settingsHandleWidth = 80.dp

internal class SettingsRoll {
    var height = 0f
    var distance by mutableFloatStateOf(0f)
    var settling: Job? = null

    @Composable
    fun handle(close: () -> Unit): Modifier {
        val density = LocalDensity.current.density
        val scope = rememberCoroutineScope()
        val state = rememberDraggableState { delta -> distance = (distance + delta).coerceIn(0f, height) }
        return Modifier.draggable(state, Orientation.Vertical,
            onDragStarted = { settling?.cancel() },
            onDragStopped = { velocity ->
                val dismiss = rollDismiss(distance / density, height / density, velocity / density)
                settling = scope.launch {
                    animate(distance, if (dismiss) height else 0f, animationSpec = tween(if (dismiss) 275 else 200)) {
                        value, _ -> distance = value
                    }
                    if (dismiss) close()
                }
            })
    }

    fun surface(base: Color): Modifier = Modifier.onSizeChanged { height = it.height.toFloat() }.drawWithContent {
        val y = distance.coerceIn(0f, size.height)
        if (y <= 0f) {
            drawContent()
            return@drawWithContent
        }
        val roll = minOf(y * .55f, 35.dp.toPx(), size.height - y)
        if (roll <= 0f) return@drawWithContent
        val edge = y + roll
        val shadow = 14.dp.toPx()
        clipRect(top = y) {
            this@drawWithContent.drawContent()
            drawRect(Brush.verticalGradient(listOf(Color.Black.copy(.5f), Color.Transparent), edge, edge + shadow),
                Offset(0f, edge), Size(size.width, shadow))
        }
        // Mirror the folded strip underneath a tinted cylindrical highlight.
        clipRect(top = y, bottom = edge) {
            scale(1f, -1f, Offset(0f, y)) { this@drawWithContent.drawContent() }
            drawRect(base.copy(alpha = .88f))
            drawRect(Brush.verticalGradient(
                0f to Color.Black.copy(.35f), .18f to Color.White.copy(.28f),
                .5f to Color.White.copy(.08f), 1f to Color.Black.copy(.6f),
                startY = y, endY = edge))
            val w = settingsHandleWidth.toPx()
            val h = minOf(4.dp.toPx(), roll)
            drawRoundRect(Color.White.copy(.72f), Offset((size.width - w) / 2, y + (roll - h) / 2),
                Size(w, h), CornerRadius(h / 2))
        }
    }
}
