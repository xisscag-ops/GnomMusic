package com.musicgnom.app

import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.MediaRouter
import android.os.Handler
import android.os.Looper
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.Dp
import kotlin.math.abs
import kotlin.math.sign

/** Only explicit user input can write to STREAM_MUSIC. System events are read-only. */
internal class VolumeState(
    private val maximum: () -> Int,
    private val read: () -> Int,
    private val write: (Int) -> Unit,
    private val setGain: (Float) -> Unit = {},
) {
    private var limit = 0
    private var lastStep = -1
    var dragging by mutableStateOf(false)
        private set
    var fraction by mutableFloatStateOf(0f)
        private set

    init { sync() }

    fun sync(routeChanged: Boolean = false) {
        if (routeChanged) dragging = false
        if (dragging) return
        val max = maximum().coerceAtLeast(0)
        val actual = read().coerceIn(0, max)
        // A notification for our own write must not round the thumb to the nearest hardware step.
        if (!routeChanged && max == limit && actual == lastStep) return
        limit = max
        lastStep = actual
        fraction = lastStep.toFloat() / limit.coerceAtLeast(1)
        setGain(1f)
    }

    fun drag(active: Boolean) {
        dragging = false
        sync()
        dragging = active
    }

    fun adjust(value: Float): Boolean {
        if (dragging || !value.isFinite()) return false
        drag(true)
        val original = fraction
        try {
            move(value)
        } finally {
            drag(false)
        }
        return fraction != original
    }

    val stepSize: Float get() = 1f / limit.coerceAtLeast(1)

    fun move(value: Float) {
        if (!dragging || limit == 0 || !value.isFinite()) return
        fraction = value.coerceIn(0f, 1f)
        // Media3 only attenuates. Choose the upper system step and apply the remainder
        // in the player, including the range between mute and the first audible step.
        val exact = fraction * limit
        val step = kotlin.math.ceil(exact - .0001f).toInt().coerceIn(0, limit)
        val gain = if (step == 0) 1f else (exact / step).coerceIn(0f, 1f)
        val previous = lastStep
        if (step > previous) setGain(gain)
        if (step != previous) write(step)
        lastStep = step
        if (step <= previous) setGain(gain)
    }
}

// Distances are relative to the initial touch, never to the thumb's position.
internal class VolumeSwipe(private val volume: VolumeState, private val slop: Float, private val span: Float) {
    private var previous: Float? = null
    private var cancelled = false

    fun update(along: Float, across: Float) {
        if (cancelled || span <= 0f) return
        var last = previous
        if (last == null) {
            if (abs(across) > slop && abs(across) >= abs(along)) {
                cancelled = true
                return
            }
            if (abs(along) <= slop) return
            volume.drag(true)
            last = sign(along) * slop
        }
        if (!volume.dragging) return // The audio output changed during the gesture.
        previous = along
        volume.move(volume.fraction + (along - last) / span)
    }

    fun finish() {
        if (previous != null && volume.dragging) volume.drag(false)
    }
}

internal fun Modifier.volumeDrag(volume: VolumeState, vertical: Boolean, inset: Dp): Modifier =
    semantics {
        contentDescription = "Громкость"
        progressBarRangeInfo = ProgressBarRangeInfo(volume.fraction, 0f..1f)
        setProgress { volume.adjust(it) }
    }.onKeyEvent { event ->
        if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
        when (event.key) {
            Key.DirectionRight, Key.DirectionUp -> volume.adjust(volume.fraction + volume.stepSize)
            Key.DirectionLeft, Key.DirectionDown -> volume.adjust(volume.fraction - volume.stepSize)
            else -> false
        }
    }.focusable().pointerInput(volume, vertical, inset) {
        awaitEachGesture {
            val down = awaitFirstDown()
            val length = if (vertical) size.height else size.width
            val swipe = VolumeSwipe(volume, viewConfiguration.touchSlop, length - 2f * inset.toPx())
            try {
                while (true) {
                    val change = awaitPointerEvent().changes.singleOrNull() ?: break
                    if (change.isConsumed || !change.pressed || change.id != down.id) break
                    val delta = change.position - down.position
                    if (vertical) swipe.update(-delta.y, delta.x) else swipe.update(delta.x, delta.y)
                    if (volume.dragging) change.consume()
                }
            } finally {
                swipe.finish()
            }
        }
    }

internal class MusicVolume private constructor(private val audio: AudioManager, private val router: MediaRouter) {
    companion object {
        private var shared: MusicVolume? = null
        @JvmStatic fun get(context: Context): MusicVolume {
            val app = context.applicationContext
            return shared ?: MusicVolume(app.getSystemService(AudioManager::class.java),
                app.getSystemService(MediaRouter::class.java)).also { shared = it }
        }
    }

    private val handler = Handler(Looper.getMainLooper())
    private var clients = 0
    private val started get() = clients > 0
    val state = VolumeState(
        { audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC) },
        { audio.getStreamVolume(AudioManager.STREAM_MUSIC) },
        { audio.setStreamVolume(AudioManager.STREAM_MUSIC, it, 0) },
        MediaPlaybackService::setSliderGain,
    )
    private val reread = Runnable { if (started) state.sync() }

    // Some Bluetooth devices disappear before Android restores the speaker volume.
    private fun routeChanged() {
        if (!started) return
        state.sync(routeChanged = true)
        handler.removeCallbacks(reread)
        for (ms in longArrayOf(120, 450, 1200, 2500)) handler.postDelayed(reread, ms)
    }

    private val devices = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>) {
            if (added.any { it.isSink }) routeChanged()
        }
        override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>) {
            if (removed.any { it.isSink }) routeChanged()
        }
    }
    private val routes = object : MediaRouter.SimpleCallback() {
        override fun onRouteSelected(router: MediaRouter, type: Int, info: MediaRouter.RouteInfo) = routeChanged()
        override fun onRouteUnselected(router: MediaRouter, type: Int, info: MediaRouter.RouteInfo) = routeChanged()
        override fun onRouteVolumeChanged(router: MediaRouter, info: MediaRouter.RouteInfo) {
            if (started) state.sync()
        }
    }

    fun start() {
        if (++clients > 1) return
        audio.registerAudioDeviceCallback(devices, handler)
        router.addCallback(MediaRouter.ROUTE_TYPE_LIVE_AUDIO, routes)
        routeChanged()
    }

    fun stop() {
        if (!started) return
        if (--clients > 0) return
        handler.removeCallbacks(reread)
        audio.unregisterAudioDeviceCallback(devices)
        router.removeCallback(routes)
    }
}
