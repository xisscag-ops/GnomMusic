package com.musicgnom.app;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.media.AudioManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.KeyEvent;
import android.webkit.WebView;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import com.getcapacitor.BridgeActivity;

public class MainActivity extends BridgeActivity {
    private static final long VOLUME_HOLD_SKIP_MS = 850L;

    private final Handler keyHandler = new Handler(Looper.getMainLooper());
    private boolean volUpPressed = false;
    private boolean volDownPressed = false;
    private boolean volActionHandled = false;
    private Runnable volHoldRunnable = null;

    @Override
    public void onCreate(Bundle savedInstanceState) {
        registerPlugin(SystemVolumePlugin.class);
        registerPlugin(LocalMediaScannerPlugin.class);
        registerPlugin(CoverArtPlugin.class);
        registerPlugin(MusicDownloadsPlugin.class);
        registerPlugin(NextcloudPlugin.class);
        registerPlugin(AppUpdatesPlugin.class);
        registerPlugin(BackgroundMediaPlugin.class);
        registerPlugin(LibraryStoragePlugin.class);
        super.onCreate(savedInstanceState);

        try {
            if (getBridge() != null && getBridge().getWebView() != null) {
                getBridge().getWebView().getSettings().setMediaPlaybackRequiresUserGesture(false);
            }
        } catch (Throwable ignored) {
        }

        // На Android 13+ запрашиваем разрешение на уведомления для стабильной работы фонового медиа-сервиса
        try {
            if (Build.VERSION.SDK_INT >= 33) {
                String notifPerm = "android.permission.POST_NOTIFICATIONS";
                if (ContextCompat.checkSelfPermission(this, notifPerm) != PackageManager.PERMISSION_GRANTED) {
                    ActivityCompat.requestPermissions(this, new String[] { notifPerm }, 1001);
                }
            }
        } catch (Throwable ignored) {
        }
    }

    @Override
    public void onPause() {
        super.onPause();
        if (MediaPlaybackService.isPlayingNow && !MediaPlaybackService.isUsingNativePlayer && getBridge() != null) {
            WebView wv = getBridge().getWebView();
            if (wv != null) {
                try {
                    wv.onResume();
                    wv.resumeTimers();
                } catch (Throwable ignored) {
                }
            }
        }
    }

    private void dispatchVolumeMediaAction(String serviceAction, String jsFallbackAction) {
        if (MediaPlaybackService.isUsingNativePlayer) {
            try {
                Intent i = new Intent(this, MediaPlaybackService.class);
                i.setAction(serviceAction);
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    startForegroundService(i);
                } else {
                    startService(i);
                }
                return;
            } catch (Throwable ignored) {
            }
        }
        BackgroundMediaPlugin.dispatchRemoteCommand(jsFallbackAction);
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (!MediaPlaybackService.volumeKeyControlsEnabled) {
            return super.dispatchKeyEvent(event);
        }

        int keyCode = event.getKeyCode();
        if (keyCode != KeyEvent.KEYCODE_VOLUME_UP && keyCode != KeyEvent.KEYCODE_VOLUME_DOWN) {
            return super.dispatchKeyEvent(event);
        }

        int action = event.getAction();
        if (action == KeyEvent.ACTION_DOWN) {
            if (event.getRepeatCount() > 0) {
                return true;
            }
            if (keyCode == KeyEvent.KEYCODE_VOLUME_UP) volUpPressed = true;
            if (keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) volDownPressed = true;

            if (volUpPressed && volDownPressed) {
                cancelVolHold();
                if (!volActionHandled) {
                    volActionHandled = true;
                    dispatchVolumeMediaAction(MediaPlaybackService.ACTION_PLAY_PAUSE, "togglePlayPause");
                }
                return true;
            }

            volActionHandled = false;
            cancelVolHold();
            final boolean isUp = (keyCode == KeyEvent.KEYCODE_VOLUME_UP);
            volHoldRunnable = () -> {
                volHoldRunnable = null;
                volActionHandled = true;
                dispatchVolumeMediaAction(
                    isUp ? MediaPlaybackService.ACTION_NEXT : MediaPlaybackService.ACTION_PREV,
                    isUp ? "next" : "prev"
                );
            };
            keyHandler.postDelayed(volHoldRunnable, VOLUME_HOLD_SKIP_MS);
            return true;
        } else if (action == KeyEvent.ACTION_UP) {
            cancelVolHold();
            if (!volActionHandled) {
                AudioManager am = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
                if (am != null) {
                    int dir = keyCode == KeyEvent.KEYCODE_VOLUME_UP
                        ? AudioManager.ADJUST_RAISE
                        : AudioManager.ADJUST_LOWER;
                    am.adjustStreamVolume(AudioManager.STREAM_MUSIC, dir, AudioManager.FLAG_SHOW_UI);
                }
            }
            if (keyCode == KeyEvent.KEYCODE_VOLUME_UP) volUpPressed = false;
            if (keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) volDownPressed = false;
            if (!volUpPressed && !volDownPressed) {
                volActionHandled = false;
            }
            return true;
        }

        return super.dispatchKeyEvent(event);
    }

    private void cancelVolHold() {
        if (volHoldRunnable != null) {
            keyHandler.removeCallbacks(volHoldRunnable);
            volHoldRunnable = null;
        }
    }
}
