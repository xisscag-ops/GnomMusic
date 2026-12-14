package com.musicgnom.app;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.PowerManager;
import android.provider.Settings;
import com.getcapacitor.JSArray;
import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;

@CapacitorPlugin(name = "BackgroundMedia")
public class BackgroundMediaPlugin extends Plugin {
    private static volatile BackgroundMediaPlugin activeInstance;
    private static volatile boolean visible;

    static boolean isVisible() {
        return visible && activeInstance != null;
    }

    @Override
    protected void handleOnResume() {
        super.handleOnResume();
        visible = true;
        MediaPlaybackService.resumeProgress();
    }

    @Override
    protected void handleOnPause() {
        visible = false;
        super.handleOnPause();
    }

    @Override
    public void load() {
        activeInstance = this;
    }

    @Override
    protected void handleOnDestroy() {
        if (activeInstance == this) {
            activeInstance = null;
        }
        super.handleOnDestroy();
    }

    public static void dispatchRemoteCommand(String action) {
        BackgroundMediaPlugin instance = activeInstance;
        if (instance == null || action == null) return;
        try {
            JSObject payload = new JSObject();
            payload.put("action", action);
            instance.notifyListeners("remoteCommand", payload);
        } catch (Throwable ignored) {
        }
    }

    public static void dispatchProgress(long positionMs, long durationMs, boolean isPlaying) {
        BackgroundMediaPlugin instance = activeInstance;
        if (instance == null) return;
        try {
            JSObject payload = new JSObject();
            payload.put("positionMs", positionMs);
            payload.put("durationMs", durationMs);
            payload.put("isPlaying", isPlaying);
            instance.notifyListeners("playbackProgress", payload);
        } catch (Throwable ignored) {
        }
    }

    public static void dispatchPlaybackState(boolean isPlaying, long positionMs, long durationMs) {
        BackgroundMediaPlugin instance = activeInstance;
        if (instance == null) return;
        try {
            JSObject payload = new JSObject();
            payload.put("isPlaying", isPlaying);
            payload.put("positionMs", positionMs);
            payload.put("durationMs", durationMs);
            instance.notifyListeners("playbackState", payload);
        } catch (Throwable ignored) {
        }
    }

    public static void dispatchTrackChanged(String trackId, int queueIndex, boolean isPlaying, String queueIdsJson) {
        BackgroundMediaPlugin instance = activeInstance;
        if (instance == null) return;
        try {
            JSObject payload = new JSObject();
            payload.put("trackId", trackId != null ? trackId : "");
            payload.put("queueIndex", queueIndex);
            payload.put("isPlaying", isPlaying);
            payload.put("queueIdsJson", queueIdsJson != null ? queueIdsJson : "[]");
            instance.notifyListeners("trackChanged", payload);
        } catch (Throwable ignored) {
        }
    }

    private long getSafeLong(PluginCall call, String key, long def) {
        try {
            Long v = call.getLong(key);
            if (v != null) return v;
        } catch (Throwable ignored) {
        }
        try {
            Double d = call.getDouble(key);
            if (d != null) return d.longValue();
        } catch (Throwable ignored) {
        }
        try {
            Integer i = call.getInt(key);
            if (i != null) return i.longValue();
        } catch (Throwable ignored) {
        }
        return def;
    }

    private boolean sendServiceIntent(Intent intent) {
        Context ctx = getContext();
        if (ctx == null) return false;
        ComponentName cn = null;
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                intent.putExtra("isForegroundLaunch", true);
                cn = ctx.startForegroundService(intent);
            } else {
                cn = ctx.startService(intent);
            }
        } catch (Throwable ignored) {
            try {
                cn = ctx.startService(intent);
            } catch (Throwable ignored2) {
                cn = null;
            }
        }
        return cn != null;
    }

    @PluginMethod
    public void syncQueue(PluginCall call) {
        try {
            Context ctx = getContext();
            if (ctx == null) {
                call.resolve();
                return;
            }
            String queueJson = call.getString("queueJson", "[]");
            Integer activeIdx = call.getInt("activeIndex", -1);
            Intent intent = new Intent(ctx, MediaPlaybackService.class);
            intent.setAction(MediaPlaybackService.ACTION_SYNC_QUEUE);
            intent.putExtra("queueJson", queueJson);
            intent.putExtra("selectTrack", Boolean.TRUE.equals(call.getBoolean("selectTrack", false)));
            intent.putExtra("selectedId", call.getString("selectedId", ""));
            intent.putExtra("activeIndex", activeIdx != null ? activeIdx : -1);
            intent.putExtra("repeat", Boolean.TRUE.equals(call.getBoolean("repeat", false)));
            intent.putExtra("shuffle", Boolean.TRUE.equals(call.getBoolean("shuffle", false)));
            intent.putExtra("volumeKeyControls", Boolean.TRUE.equals(call.getBoolean("volumeKeyControls", true)));
            // Не форсируем ForegroundService, если музыка ещё не играет; достаточно startService
            try {
                ctx.startService(intent);
            } catch (Throwable ignored) {
                if (MediaPlaybackService.isPlayingNow) {
                    sendServiceIntent(intent);
                }
            }
            call.resolve();
        } catch (Throwable ignored) {
            call.resolve();
        }
    }


    @PluginMethod
    public void checkHealth(PluginCall call) {
        JSObject res = new JSObject();
        Context ctx = getContext();
        if (ctx == null) {
            res.put("serviceDeclared", false);
            res.put("ignoringBattery", false);
            call.resolve(res);
            return;
        }

        boolean serviceDeclared = false;
        try {
            ComponentName cn = new ComponentName(ctx, MediaPlaybackService.class);
            ctx.getPackageManager().getServiceInfo(cn, 0);
            serviceDeclared = true;
        } catch (Throwable ignored) {
            serviceDeclared = false;
        }

        boolean ignoringBattery = true;
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                PowerManager pm = (PowerManager) ctx.getSystemService(Context.POWER_SERVICE);
                if (pm != null) {
                    ignoringBattery = pm.isIgnoringBatteryOptimizations(ctx.getPackageName());
                }
            }
        } catch (Throwable ignored) {
        }

        res.put("serviceDeclared", serviceDeclared);
        res.put("ignoringBattery", ignoringBattery);
        res.put("isUsingNative", MediaPlaybackService.isUsingNativePlayer);
        res.put("isPlaying", MediaPlaybackService.isPlayingNow);
        call.resolve(res);
    }

    @PluginMethod
    public void openBatterySettings(PluginCall call) {
        try {
            Context ctx = getContext();
            if (ctx != null) {
                Intent intent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
                intent.setData(Uri.parse("package:" + ctx.getPackageName()));
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                ctx.startActivity(intent);
            }
        } catch (Throwable ignored) {
        }
        call.resolve();
    }

    @PluginMethod
    public void getState(PluginCall call) {
        try {
            JSObject result = new JSObject();
            result.put("isPlaying", MediaPlaybackService.isPlayingNow);
            result.put("isUsingNative", MediaPlaybackService.isUsingNativePlayer);
            result.put("trackId", MediaPlaybackService.activeTrackId);
            result.put("queueIndex", MediaPlaybackService.activeQueueIndex);
            result.put("positionMs", MediaPlaybackService.activePositionMs);
            result.put("durationMs", MediaPlaybackService.activeDurationMs);
            result.put("queueIdsJson", MediaPlaybackService.activeQueueIdsJson);
            result.put("playbackRate", MediaPlaybackService.activePlaybackSpeed);
            call.resolve(result);
        } catch (Throwable t) {
            call.resolve(new JSObject());
        }
    }

    @PluginMethod
    public void playNative(PluginCall call) {
        try {
            Context ctx = getContext();
            String path = call.getString("path");
            String contentUri = call.getString("contentUri", "");
            if (ctx == null || ((path == null || path.isEmpty()) && (contentUri == null || contentUri.isEmpty()))) {
                call.reject("Missing path");
                return;
            }
            Intent intent = new Intent(ctx, MediaPlaybackService.class);
            intent.setAction(MediaPlaybackService.ACTION_PLAY_NATIVE);
            intent.putExtra("trackId", call.getString("trackId", ""));
            intent.putExtra("path", path != null ? path : "");
            intent.putExtra("contentUri", contentUri != null ? contentUri : "");
            intent.putExtra("title", call.getString("title", "Music Gnom"));
            intent.putExtra("artist", call.getString("artist", "Music Gnom"));
            intent.putExtra("durationMs", getSafeLong(call, "durationMs", 0L));
            intent.putExtra("positionMs", getSafeLong(call, "positionMs", 0L));
            intent.putExtra("queueJson", call.getString("queueJson", ""));
            Integer activeIdx = call.getInt("activeIndex", -1);
            intent.putExtra("activeIndex", activeIdx != null ? activeIdx : -1);
            intent.putExtra("repeat", Boolean.TRUE.equals(call.getBoolean("repeat", false)));
            intent.putExtra("shuffle", Boolean.TRUE.equals(call.getBoolean("shuffle", false)));
            intent.putExtra("volumeKeyControls", Boolean.TRUE.equals(call.getBoolean("volumeKeyControls", true)));
            Double rateVal = call.getDouble("playbackRate");
            if (rateVal != null) {
                intent.putExtra("playbackRate", rateVal.floatValue());
            }
            JSArray eqArr = call.getArray("eqBands");
            if (eqArr != null && eqArr.length() == 5) {
                int[] bands = new int[5];
                for (int i = 0; i < 5; i++) {
                    bands[i] = eqArr.getInt(i);
                }
                intent.putExtra("eqBands", bands);
            }

            boolean started = sendServiceIntent(intent);
            if (!started) {
                call.reject("MediaPlaybackService not declared in AndroidManifest.xml");
                return;
            }
            call.resolve();
        } catch (Throwable t) {
            call.reject("Failed to start native playback: " + t.getMessage());
        }
    }

    @PluginMethod
    public void pauseNative(PluginCall call) {
        try {
            Context ctx = getContext();
            if (ctx != null) {
                Intent intent = new Intent(ctx, MediaPlaybackService.class);
                intent.setAction(MediaPlaybackService.ACTION_PAUSE_NATIVE);
                sendServiceIntent(intent);
            }
            call.resolve();
        } catch (Throwable ignored) {
            call.resolve();
        }
    }

    @PluginMethod
    public void seekNative(PluginCall call) {
        try {
            Context ctx = getContext();
            if (ctx != null) {
                Intent intent = new Intent(ctx, MediaPlaybackService.class);
                intent.setAction(MediaPlaybackService.ACTION_SEEK_NATIVE);
                intent.putExtra("positionMs", getSafeLong(call, "positionMs", 0L));
                sendServiceIntent(intent);
            }
            call.resolve();
        } catch (Throwable ignored) {
            call.resolve();
        }
    }

    @PluginMethod
    public void setSpeed(PluginCall call) {
        try {
            Double rateVal = call.getDouble("playbackRate");
            if (rateVal != null) {
                float speed = Math.max(0.5f, Math.min(1.5f, rateVal.floatValue()));
                // Прямой вызов без IPC startService — нулевые задержки и скачки при вращении пластинки!
                if (!MediaPlaybackService.setSpeedDirect(speed)) {
                    Context ctx = getContext();
                    if (ctx != null) {
                        Intent intent = new Intent(ctx, MediaPlaybackService.class);
                        intent.setAction(MediaPlaybackService.ACTION_SET_SPEED);
                        intent.putExtra("playbackRate", speed);
                        try {
                            ctx.startService(intent);
                        } catch (Throwable ignored) {
                            if (MediaPlaybackService.isPlayingNow) {
                                sendServiceIntent(intent);
                            }
                        }
                    }
                }
            }
            call.resolve();
        } catch (Throwable ignored) {
            call.resolve();
        }
    }

    @PluginMethod
    public void setEqualizer(PluginCall call) {
        try {
            Context ctx = getContext();
            JSArray arr = call.getArray("bands");
            if (ctx != null && arr != null && arr.length() == 5) {
                int[] bands = new int[5];
                for (int i = 0; i < 5; i++) {
                    bands[i] = arr.getInt(i);
                }
                MediaPlaybackService.activeEqBands = bands.clone();
                Intent intent = new Intent(ctx, MediaPlaybackService.class);
                intent.setAction(MediaPlaybackService.ACTION_SET_EQ);
                intent.putExtra("bands", bands);
                try {
                    ctx.startService(intent);
                } catch (Throwable ignored) {
                    if (MediaPlaybackService.isPlayingNow) {
                        sendServiceIntent(intent);
                    }
                }
            }
            call.resolve();
        } catch (Throwable ignored) {
            call.resolve();
        }
    }

    @PluginMethod
    public void updateState(PluginCall call) {
        try {
            Context ctx = getContext();
            if (ctx == null) {
                call.resolve();
                return;
            }

            Intent intent = new Intent(ctx, MediaPlaybackService.class);
            intent.setAction(MediaPlaybackService.ACTION_UPDATE_STATE);
            intent.putExtra("isPlaying", Boolean.TRUE.equals(call.getBoolean("isPlaying", false)));
            intent.putExtra("isNative", Boolean.TRUE.equals(call.getBoolean("isNative", false)));
            intent.putExtra("title", call.getString("title", "Music Gnom"));
            intent.putExtra("artist", call.getString("artist", "Music Gnom"));
            intent.putExtra("durationMs", getSafeLong(call, "durationMs", 0L));
            intent.putExtra("positionMs", getSafeLong(call, "positionMs", 0L));
            intent.putExtra("repeat", Boolean.TRUE.equals(call.getBoolean("repeat", false)));
            intent.putExtra("shuffle", Boolean.TRUE.equals(call.getBoolean("shuffle", false)));
            intent.putExtra("volumeKeyControls", Boolean.TRUE.equals(call.getBoolean("volumeKeyControls", true)));
            sendServiceIntent(intent);
            call.resolve();
        } catch (Throwable ignored) {
            call.resolve();
        }
    }
}
