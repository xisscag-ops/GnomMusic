package com.musicgnom.app;

import android.content.Context;
import android.database.ContentObserver;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;

@CapacitorPlugin(name = "SystemVolume")
public class SystemVolumePlugin extends Plugin {
    private AudioManager audioManager;
    private ContentObserver volumeObserver;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private int lastReportedPercent = -1;
    private boolean observerRegistered = false;

    @Override
    public void load() {
        try {
            Context ctx = getContext();
            if (ctx == null) return;
            audioManager = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
            lastReportedPercent = getCurrentVolumePercent();
            registerVolumeObserver();
        } catch (Throwable ignored) {
        }
    }

    private void registerVolumeObserver() {
        if (observerRegistered) return;
        Context ctx = getContext();
        if (ctx == null) return;
        try {
            if (volumeObserver == null) {
                volumeObserver = new ContentObserver(mainHandler) {
                    @Override
                    public void onChange(boolean selfChange) {
                        onChange(selfChange, null);
                    }

                    @Override
                    public void onChange(boolean selfChange, Uri uri) {
                        try {
                            int current = getCurrentVolumePercent();
                            if (current != lastReportedPercent) {
                                lastReportedPercent = current;
                                JSObject data = new JSObject();
                                data.put("volume", current);
                                notifyListeners("volumeChange", data);
                            }
                        } catch (Throwable ignored) {
                        }
                    }
                };
            }
            ctx.getContentResolver().registerContentObserver(
                Settings.System.CONTENT_URI,
                true,
                volumeObserver
            );
            observerRegistered = true;
        } catch (Throwable ignored) {
        }
    }

    private void unregisterVolumeObserver() {
        if (!observerRegistered || volumeObserver == null) return;
        try {
            Context ctx = getContext();
            if (ctx != null) {
                ctx.getContentResolver().unregisterContentObserver(volumeObserver);
            }
        } catch (Throwable ignored) {
        }
        observerRegistered = false;
    }

    @Override
    protected void handleOnPause() {
        // В фоне слайдер не виден — отключаем наблюдатель, чтобы не будить приложение на каждое изменение яркости
        unregisterVolumeObserver();
        super.handleOnPause();
    }

    @Override
    protected void handleOnResume() {
        super.handleOnResume();
        registerVolumeObserver();
        int current = getCurrentVolumePercent();
        if (current != lastReportedPercent) {
            lastReportedPercent = current;
            JSObject data = new JSObject();
            data.put("volume", current);
            notifyListeners("volumeChange", data);
        }
    }

    private int getCurrentVolumePercent() {
        try {
            if (audioManager == null) return 100;
            int max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
            int cur = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC);
            if (max <= 0) return 0;
            return Math.round((cur * 100f) / max);
        } catch (Throwable ignored) {
            return 100;
        }
    }

    @PluginMethod
    public void getVolume(PluginCall call) {
        try {
            JSObject result = new JSObject();
            int percent = getCurrentVolumePercent();
            lastReportedPercent = percent;
            result.put("volume", percent);
            call.resolve(result);
        } catch (Throwable t) {
            call.reject("Failed to get volume: " + t.getMessage());
        }
    }

    @PluginMethod
    public void setVolume(PluginCall call) {
        try {
            Integer percent = call.getInt("volume");
            if (percent == null || audioManager == null) {
                call.reject("Missing volume parameter");
                return;
            }
            int clamped = Math.max(0, Math.min(100, percent));
            int max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
            int targetIndex = Math.round((clamped / 100f) * max);
            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, targetIndex, 0);

            int updated = getCurrentVolumePercent();
            lastReportedPercent = updated;
            JSObject result = new JSObject();
            result.put("volume", updated);
            call.resolve(result);
        } catch (Throwable t) {
            call.reject("Failed to set volume: " + t.getMessage());
        }
    }

    @Override
    protected void handleOnDestroy() {
        unregisterVolumeObserver();
        volumeObserver = null;
        super.handleOnDestroy();
    }
}
