package com.musicgnom.app;

import android.content.ContentResolver;
import android.content.Context;
import android.database.ContentObserver;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import com.getcapacitor.JSArray;
import com.getcapacitor.JSObject;
import com.getcapacitor.PermissionState;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;
import com.getcapacitor.annotation.Permission;
import com.getcapacitor.annotation.PermissionCallback;

@CapacitorPlugin(
    name = "LocalMediaScanner",
    permissions = {
        @Permission(alias = "mediaAudio", strings = { "android.permission.READ_MEDIA_AUDIO" }),
        @Permission(alias = "storage", strings = { "android.permission.READ_EXTERNAL_STORAGE" })
    }
)
public class LocalMediaScannerPlugin extends Plugin {
    private ContentObserver mediaObserver;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private boolean watching = false;
    private Runnable pendingNotifyTask;

    private String getRequiredPermissionAlias() {
        return Build.VERSION.SDK_INT >= 33 ? "mediaAudio" : "storage";
    }

    private boolean hasAudioPermission() {
        try {
            return getPermissionState(getRequiredPermissionAlias()) == PermissionState.GRANTED;
        } catch (Throwable ignored) {
            return false;
        }
    }

    @PluginMethod
    public void requestPermissionsAndScan(PluginCall call) {
        try {
            if (hasAudioPermission()) {
                JSObject result = new JSObject();
                result.put("granted", true);
                result.put("tracks", queryMp3Tracks());
                call.resolve(result);
                return;
            }
            requestPermissionForAlias(getRequiredPermissionAlias(), call, "audioPermCallback");
        } catch (Throwable t) {
            JSObject result = new JSObject();
            result.put("granted", false);
            result.put("tracks", new JSArray());
            call.resolve(result);
        }
    }

    @PermissionCallback
    private void audioPermCallback(PluginCall call) {
        try {
            JSObject result = new JSObject();
            boolean granted = hasAudioPermission();
            result.put("granted", granted);
            result.put("tracks", granted ? queryMp3Tracks() : new JSArray());
            call.resolve(result);
        } catch (Throwable t) {
            JSObject result = new JSObject();
            result.put("granted", false);
            result.put("tracks", new JSArray());
            call.resolve(result);
        }
    }

    @PluginMethod
    public void scanMp3(PluginCall call) {
        try {
            JSObject result = new JSObject();
            boolean granted = hasAudioPermission();
            result.put("granted", granted);
            result.put("tracks", granted ? queryMp3Tracks() : new JSArray());
            call.resolve(result);
        } catch (Throwable t) {
            JSObject result = new JSObject();
            result.put("granted", false);
            result.put("tracks", new JSArray());
            call.resolve(result);
        }
    }

    @PluginMethod
    public void startWatching(PluginCall call) {
        try {
            watching = true;
            registerMediaObserver();
        } catch (Throwable ignored) {
        }
        JSObject result = new JSObject();
        result.put("watching", watching);
        call.resolve(result);
    }

    @PluginMethod
    public void stopWatching(PluginCall call) {
        watching = false;
        unregisterMediaObserver();
        JSObject result = new JSObject();
        result.put("watching", false);
        call.resolve(result);
    }

    private void registerMediaObserver() {
        if (mediaObserver != null) return;
        Context ctx = getContext();
        if (ctx == null) return;

        mediaObserver = new ContentObserver(mainHandler) {
            @Override
            public void onChange(boolean selfChange) {
                onChange(selfChange, null);
            }

            @Override
            public void onChange(boolean selfChange, Uri uri) {
                if (!watching || !hasAudioPermission()) return;
                if (pendingNotifyTask != null) {
                    mainHandler.removeCallbacks(pendingNotifyTask);
                }
                pendingNotifyTask = () -> {
                    try {
                        JSObject payload = new JSObject();
                        payload.put("tracks", queryMp3Tracks());
                        notifyListeners("newMp3Found", payload);
                    } catch (Throwable ignored) {
                    }
                };
                mainHandler.postDelayed(pendingNotifyTask, 1200);
            }
        };

        try {
            ctx.getContentResolver().registerContentObserver(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                true,
                mediaObserver
            );
        } catch (Throwable ignored) {
            mediaObserver = null;
        }
    }

    private void unregisterMediaObserver() {
        if (pendingNotifyTask != null) {
            mainHandler.removeCallbacks(pendingNotifyTask);
            pendingNotifyTask = null;
        }
        if (mediaObserver != null) {
            try {
                Context ctx = getContext();
                if (ctx != null) {
                    ctx.getContentResolver().unregisterContentObserver(mediaObserver);
                }
            } catch (Throwable ignored) {
            }
            mediaObserver = null;
        }
    }

    private JSArray queryMp3Tracks() {
        JSArray list = new JSArray();
        if (!hasAudioPermission()) return list;

        Context ctx = getContext();
        if (ctx == null) return list;

        ContentResolver resolver = ctx.getContentResolver();
        Uri uri = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI;

        String[] projection = new String[] {
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.DISPLAY_NAME,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.DATA,
            MediaStore.Audio.Media.DATE_ADDED
        };

        String selection = "(" + MediaStore.Audio.Media.MIME_TYPE + " = ? OR LOWER(" + MediaStore.Audio.Media.DISPLAY_NAME + ") LIKE ?)";
        if (Build.VERSION.SDK_INT >= 29) {
            selection += " AND " + MediaStore.Audio.Media.IS_PENDING + " = 0";
        }
        String[] selectionArgs = new String[] { "audio/mpeg", "%.mp3" };
        String sortOrder = MediaStore.Audio.Media.DATE_ADDED + " ASC";

        try (Cursor cursor = resolver.query(uri, projection, selection, selectionArgs, sortOrder)) {
            if (cursor == null) return list;

            int idCol = cursor.getColumnIndex(MediaStore.Audio.Media._ID);
            int titleCol = cursor.getColumnIndex(MediaStore.Audio.Media.TITLE);
            int artistCol = cursor.getColumnIndex(MediaStore.Audio.Media.ARTIST);
            int nameCol = cursor.getColumnIndex(MediaStore.Audio.Media.DISPLAY_NAME);
            int durCol = cursor.getColumnIndex(MediaStore.Audio.Media.DURATION);
            int dataCol = cursor.getColumnIndex(MediaStore.Audio.Media.DATA);
            int dateCol = cursor.getColumnIndex(MediaStore.Audio.Media.DATE_ADDED);

            while (cursor.moveToNext()) {
                if (dataCol < 0) continue;
                String path = cursor.getString(dataCol);
                if (path == null || path.isEmpty()) continue;

                JSObject item = new JSObject();
                item.put("id", idCol >= 0 ? String.valueOf(cursor.getLong(idCol)) : path);
                item.put("title", titleCol >= 0 ? cursor.getString(titleCol) : "");
                item.put("artist", artistCol >= 0 ? cursor.getString(artistCol) : "");
                item.put("displayName", nameCol >= 0 ? cursor.getString(nameCol) : "MP3");
                item.put("durationMs", durCol >= 0 ? cursor.getLong(durCol) : 0L);
                item.put("path", path);
                item.put("dateAdded", dateCol >= 0 ? cursor.getLong(dateCol) : 0L);
                list.put(item);
            }
        } catch (Throwable ignored) {
        }

        return list;
    }

    @Override
    protected void handleOnResume() {
        super.handleOnResume();
        try {
            if (watching && hasAudioPermission()) {
                JSObject payload = new JSObject();
                payload.put("tracks", queryMp3Tracks());
                notifyListeners("newMp3Found", payload);
            }
        } catch (Throwable ignored) {
        }
    }

    @Override
    protected void handleOnDestroy() {
        unregisterMediaObserver();
        super.handleOnDestroy();
    }
}
