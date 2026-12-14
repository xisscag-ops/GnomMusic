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
    private int lastReportedPercent = -1;

    @Override
    public void load() {
        try {
            Context ctx = getContext();
            if (ctx == null) return;
            audioManager = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
            lastReportedPercent = getCurrentVolumePercent();

            volumeObserver = new ContentObserver(new Handler(Looper.getMainLooper())) {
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

            ctx.getContentResolver().registerContentObserver(
                Settings.System.CONTENT_URI,
                true,
                volumeObserver
            );
        } catch (Throwable ignored) {
            // Never allow plugin initialization to crash app startup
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
        if (volumeObserver != null) {
            try {
                Context ctx = getContext();
                if (ctx != null) {
                    ctx.getContentResolver().unregisterContentObserver(volumeObserver);
                }
            } catch (Throwable ignored) {
            }
            volumeObserver = null;
        }
        super.handleOnDestroy();
    }
}
