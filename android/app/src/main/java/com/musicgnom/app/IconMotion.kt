package com.musicgnom.app

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer

internal val LikePink = Color(0xFFFF5996)

// Motion adapted from pqoqubbw/icons (heart.tsx, settings.tsx).
// MIT license included in assets/pqoqubbw-icons-LICENSE.txt.
@Composable
internal fun Modifier.turnGear(): Modifier {
    val turn = remember { Animatable(0f) }
    LaunchedEffect(turn) { turn.animateTo(180f, tween(480, easing = FastOutSlowInEasing)) }
    return graphicsLayer { rotationZ = turn.value }
}

@Composable
internal fun Modifier.likePulse(count: Int): Modifier {
    val last = remember { androidx.compose.runtime.mutableIntStateOf(count) }
    val scale = remember { Animatable(1f) }
    LaunchedEffect(count) {
        val added = count > last.intValue
        last.intValue = count
        scale.snapTo(1f)
        if (added) scale.animateTo(1f, keyframes {
            durationMillis = 450
            1f at 0 using FastOutSlowInEasing
            1.08f at 210 using FastOutSlowInEasing
            1f at 450
        })
    }
    return graphicsLayer { scaleX = scale.value; scaleY = scale.value }
}
