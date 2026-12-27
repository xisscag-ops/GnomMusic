package com.musicgnom.app

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import org.json.JSONObject

internal class MainActivity : VolumeActivity() {
    internal val files = LibraryStoragePlugin()
    internal val scanner = LocalMediaScannerPlugin()
    internal val covers = CoverArtPlugin()
    internal val downloads = MusicDownloadsPlugin()
    internal val cloud = NextcloudPlugin()
    internal val updates = AppUpdatesPlugin()
    private val features = listOf(files, scanner, covers, downloads, cloud, updates)
    private var picking: NativeCall? = null
    private var requesting: NativeCall? = null
    internal lateinit var model: PlayerModel
    private val playbackListener = PlaybackEvents.Listener { message -> model.receive(message) }
    private val audio = registerForActivityResult(StartActivityForResult()) { result ->
        picking?.let { files.onPickAudioResult(it, result) }
        picking = null
    }
    private val archive = registerForActivityResult(StartActivityForResult()) { result ->
        picking?.let { files.onImportBackupResult(it, result) }
        picking = null
    }
    private val permission = registerForActivityResult(RequestPermission()) {
        requesting?.let { scanner.audioPermCallback(it) }
        requesting = null
    }

    fun pick(call: NativeCall, intent: Intent, backup: Boolean) {
        picking = call
        (if (backup) archive else audio).launch(intent)
    }
    fun permission(call: NativeCall) {
        requesting = call
        permission.launch(scanner.permission())
    }
    fun event(source: NativeFeature, event: String, data: ResultData) {
        if (!::model.isInitialized) return
        lifecycleScope.launch {
            if (event == "mp3Changed") model.mp3.scan(automatic = true, fast = true)
            else if (source == updates) model.updateText = "Скачивание · " + data.optInt("percent") + "%"
            else model.progress = when (source) {
                downloads -> "Загружено " + data.optLong("bytes") / 1024 + " КБ"
                else -> "Обработано " + data.optInt("index", data.optInt("current")) + " из " + data.optInt("total")
            }
        }
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        features.forEach { it.host = this }
        if (UserTerms.accepted(this)) startPlayer()
        else setContent {
            TermsGate(onAccept = {
                if (UserTerms.accept(this)) {
                    startPlayer()
                    MusicWidgetProvider.updateAllWidgets(this)
                } else android.widget.Toast.makeText(this, "Не удалось сохранить выбор. Проверьте свободное место.", android.widget.Toast.LENGTH_LONG).show()
            }, onDecline = { finish() })
        }
    }

    private fun startPlayer() {
        if (::model.isInitialized) return
        model = PlayerModel(this)
        WidgetLikeReceiver.attach(model)
        setContent { GnomPlayer(model) }
        if (lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)) attachPlayer()
        model.load()
        lifecycleScope.launch {
            // Let the first-run guide finish before Android covers it with a permission dialog.
            androidx.compose.runtime.snapshotFlow { model.ready && model.guide.current == null && !model.newsVisible }.first { it }
            if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != 0)
                requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1001)
        }
    }
    override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean {
        val handled = super.dispatchKeyEvent(event)
        if (::model.isInitialized && event.action == android.view.KeyEvent.ACTION_UP &&
            (event.keyCode == android.view.KeyEvent.KEYCODE_VOLUME_UP ||
             event.keyCode == android.view.KeyEvent.KEYCODE_VOLUME_DOWN)) {
            window.decorView.post { model.musicVolume.state.sync() }
        }
        return handled
    }
    internal fun ensurePlaybackListener() {
        if (lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)
            && PlaybackEvents.listener !== playbackListener) {
            PlaybackEvents.listener = playbackListener
            MediaPlaybackService.resumeProgress()
        }
    }
    override fun onStart() {
        super.onStart()
        if (::model.isInitialized) attachPlayer()
    }
    private fun attachPlayer() {
        model.musicVolume.start()
        if (model.ready) model.receive("listens")
        PlaybackEvents.listener = playbackListener
        MediaPlaybackService.resumeProgress()
        model.receive("resume")
        scanner.handleOnResume()
    }
    override fun onResume() {
        super.onResume()
        if (!::model.isInitialized) return
        model.musicVolume.state.sync()
        if (PlaybackEvents.listener !== playbackListener) {
            PlaybackEvents.listener = playbackListener
            MediaPlaybackService.resumeProgress()
            model.receive("state")
        }
    }
    override fun onStop() {
        if (PlaybackEvents.listener === playbackListener) {
            PlaybackEvents.listener = null
        }
        if (::model.isInitialized) model.musicVolume.stop()
        super.onStop()
    }
    override fun onDestroy() {
        if (::model.isInitialized) WidgetLikeReceiver.detach(model)
        features.forEach { it.handleOnDestroy() }
        super.onDestroy()
    }
}
