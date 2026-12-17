package com.musicgnom.app

import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.MediaRouter
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.*

/** Only a live finger gesture can write to STREAM_MUSIC. All system events are read-only. */
internal class VolumeState(
    private val maximum: () -> Int,
    private val read: () -> Int,
    private val write: (Int) -> Unit,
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
        limit = maximum().coerceAtLeast(0)
        lastStep = read().coerceIn(0, limit)
        fraction = lastStep.toFloat() / limit.coerceAtLeast(1)
    }

    fun drag(active: Boolean) {
        dragging = false
        sync()
        dragging = active
    }

    fun move(value: Float) {
        if (!dragging || limit == 0) return
        fraction = value.coerceIn(0f, 1f)
        val step = Math.round(fraction * limit)
        if (step != lastStep) {
            write(step)
            lastStep = step
        }
    }
}

internal class MusicVolume(private val audio: AudioManager, private val router: MediaRouter) {
    private val handler = Handler(Looper.getMainLooper())
    private var started = false
    val state = VolumeState(
        { audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC) },
        { audio.getStreamVolume(AudioManager.STREAM_MUSIC) },
        { audio.setStreamVolume(AudioManager.STREAM_MUSIC, it, 0) },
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
        if (started) return
        started = true
        audio.registerAudioDeviceCallback(devices, handler)
        router.addCallback(MediaRouter.ROUTE_TYPE_LIVE_AUDIO, routes)
        routeChanged()
    }

    fun stop() {
        if (!started) return
        started = false
        handler.removeCallbacks(reread)
        audio.unregisterAudioDeviceCallback(devices)
        router.removeCallback(routes)
    }
}
