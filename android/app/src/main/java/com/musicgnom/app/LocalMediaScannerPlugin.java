package com.musicgnom.app;

import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.Context;
import android.database.ContentObserver;
import android.database.Cursor;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.provider.DocumentsContract;
import java.io.File;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class LocalMediaScannerPlugin extends NativeFeature {
    private ContentObserver mediaObserver;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService scanExecutor = Executors.newSingleThreadExecutor();
    private final Map<String, ResultData> fsMetadataCache = new HashMap<>();
    private boolean watching = false;
    private Runnable pendingNotifyTask;
    private long lastResumeScanTime = 0L;

    String permission() {
        return Build.VERSION.SDK_INT >= 33 ? "android.permission.READ_MEDIA_AUDIO" : "android.permission.READ_EXTERNAL_STORAGE";
    }

    private boolean hasAudioPermission() {
        return getContext().checkSelfPermission(permission()) == android.content.pm.PackageManager.PERMISSION_GRANTED;
    }

    private void resolveScanAsync(NativeCall call, boolean granted, boolean includeDeepFolderScan) {
        if (!granted) {
            ResultData result = new ResultData();
            result.put("granted", false);
            result.put("tracks", new org.json.JSONArray());
            call.resolve(result);
            return;
        }

        scanExecutor.execute(() -> {
            org.json.JSONArray tracks = queryAllMp3Tracks(includeDeepFolderScan);
            ResultData result = new ResultData();
            result.put("granted", true);
            result.put("tracks", tracks);
            call.resolve(result);
        });
    }

    public void requestPermissionsAndScan(NativeCall call) {
        try {
            if (hasAudioPermission()) {
                resolveScanAsync(call, true, true);
                return;
            }
            host.permission(call);
        } catch (Throwable t) {
            resolveScanAsync(call, false, false);
        }
    }

    void audioPermCallback(NativeCall call) {
        resolveScanAsync(call, hasAudioPermission(), true);
    }

    public void scanMp3(NativeCall call) {
        resolveScanAsync(call, hasAudioPermission(), false);
    }

    public void startWatching(NativeCall call) {
        try {
            unregisterMediaObserver();
            watching = true;
            registerMediaObserver(call.getArray("folders"));
        } catch (Throwable ignored) {
        }
        ResultData result = new ResultData();
        result.put("watching", watching);
        call.resolve(result);
    }

    public void stopWatching(NativeCall call) {
        watching = false;
        unregisterMediaObserver();
        ResultData result = new ResultData();
        result.put("watching", false);
        call.resolve(result);
    }

    private void notifyMediaChanged() {
        // The player chooses between granted document trees and the device-wide index.
        if (watching) notifyListeners("mp3Changed", new ResultData());
    }

    private void registerMediaObserver(org.json.JSONArray folders) {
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
                if (!watching) return;
                if (pendingNotifyTask != null) {
                    mainHandler.removeCallbacks(pendingNotifyTask);
                }
                pendingNotifyTask = LocalMediaScannerPlugin.this::notifyMediaChanged;
                mainHandler.postDelayed(pendingNotifyTask, 2000);
            }
        };

        try {
            ctx.getContentResolver().registerContentObserver(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                true,
                mediaObserver
            );
        } catch (Throwable ignored) {
            // Folder grants work without device-wide audio access.
        }
        if (folders != null) {
            for (int i = 0; i < folders.length(); i++) {
                try {
                    Uri tree = Uri.parse(folders.optString(i));
                    Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(tree,
                        DocumentsContract.getTreeDocumentId(tree));
                    ctx.getContentResolver().registerContentObserver(children, true, mediaObserver);
                } catch (RuntimeException ignored) {
                    // Some providers only report changes when the app returns to the foreground.
                }
            }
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

    private String normalizePathKey(String rawPath) {
        if (rawPath == null) return "";
        try {
            return new File(rawPath).getCanonicalPath();
        } catch (Throwable ignored) {
            return rawPath;
        }
    }

    private org.json.JSONArray queryAllMp3Tracks(boolean includeDeepFolderScan) {
        org.json.JSONArray list = new org.json.JSONArray();
        if (!hasAudioPermission()) return list;

        Context ctx = getContext();
        if (ctx == null) return list;

        Set<String> seenPaths = new HashSet<>();

        ContentResolver resolver = ctx.getContentResolver();
        Uri uri = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI;

        String[] projection = new String[] {
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.DISPLAY_NAME,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.DATA,
            MediaStore.Audio.Media.DATE_ADDED,
            MediaStore.Audio.Media.SIZE
        };

        String selection = "(" +
            MediaStore.Audio.Media.MIME_TYPE + " = ? OR " +
            "LOWER(" + MediaStore.Audio.Media.DISPLAY_NAME + ") LIKE ? OR " +
            "LOWER(" + MediaStore.Audio.Media.DATA + ") LIKE ?)";
        if (Build.VERSION.SDK_INT >= 29) {
            selection += " AND " + MediaStore.Audio.Media.IS_PENDING + " = 0";
        }
        String[] selectionArgs = new String[] { "audio/mpeg", "%.mp3", "%.mp3" };
        String sortOrder = MediaStore.Audio.Media.DATE_ADDED + " ASC";

        try (Cursor cursor = resolver.query(uri, projection, selection, selectionArgs, sortOrder)) {
            if (cursor != null) {
                int idCol = cursor.getColumnIndex(MediaStore.Audio.Media._ID);
                int titleCol = cursor.getColumnIndex(MediaStore.Audio.Media.TITLE);
                int artistCol = cursor.getColumnIndex(MediaStore.Audio.Media.ARTIST);
                int nameCol = cursor.getColumnIndex(MediaStore.Audio.Media.DISPLAY_NAME);
                int durCol = cursor.getColumnIndex(MediaStore.Audio.Media.DURATION);
                int dataCol = cursor.getColumnIndex(MediaStore.Audio.Media.DATA);
                int dateCol = cursor.getColumnIndex(MediaStore.Audio.Media.DATE_ADDED);
                int sizeCol = cursor.getColumnIndex(MediaStore.Audio.Media.SIZE);

                while (cursor.moveToNext()) {
                    if (dataCol < 0) continue;
                    String path = cursor.getString(dataCol);
                    if (path == null || path.isEmpty()) continue;

                    long size = sizeCol >= 0 ? cursor.getLong(sizeCol) : 0L;
                    if (size > 0 && size < 10240L) continue;

                    String key = normalizePathKey(path);
                    if (seenPaths.contains(key)) continue;
                    seenPaths.add(key);

                    long mediaId = idCol >= 0 ? cursor.getLong(idCol) : -1L;
                    String contentUri = mediaId >= 0
                        ? ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, mediaId).toString()
                        : "";

                    ResultData item = new ResultData();
                    item.put("id", mediaId >= 0 ? String.valueOf(mediaId) : key);
                    item.put("contentUri", contentUri);
                    item.put("title", titleCol >= 0 ? cursor.getString(titleCol) : "");
                    item.put("artist", artistCol >= 0 ? cursor.getString(artistCol) : "");
                    item.put("displayName", nameCol >= 0 ? cursor.getString(nameCol) : new File(path).getName());
                    item.put("durationMs", durCol >= 0 ? cursor.getLong(durCol) : 0L);
                    item.put("path", path);
                    item.put("dateAdded", dateCol >= 0 ? cursor.getLong(dateCol) : 0L);
                    list.put(item);
                }
            }
        } catch (Throwable ignored) {
        }

        if (includeDeepFolderScan) {
            try {
                File root = Environment.getExternalStorageDirectory();
                if (root != null && root.exists()) {
                    String[] folders = new String[] {
                        "Download",
                        "Music",
                        "Documents",
                        "Telegram",
                        "Podcasts",
                        "Audiobooks"
                    };
                    for (String folder : folders) {
                        File dir = new File(root, folder);
                        if (dir.exists() && dir.isDirectory()) {
                            scanDirectoryForMp3(dir, 0, seenPaths, list);
                        }
                    }
                }
            } catch (Throwable ignored) {
            }
        }

        return list;
    }

    private void scanDirectoryForMp3(File dir, int depth, Set<String> seenPaths, org.json.JSONArray list) {
        if (depth > 3 || dir == null) return;
        File[] children;
        try {
            children = dir.listFiles();
        } catch (Throwable ignored) {
            return;
        }
        if (children == null) return;

        for (File child : children) {
            if (child == null) continue;
            if (child.isDirectory()) {
                String name = child.getName();
                if (!name.startsWith(".")) {
                    scanDirectoryForMp3(child, depth + 1, seenPaths, list);
                }
            } else if (child.isFile()) {
                String lower = child.getName().toLowerCase(Locale.ROOT);
                if (!lower.endsWith(".mp3")) continue;
                if (child.length() < 10240L) continue;

                String path = child.getAbsolutePath();
                String key = normalizePathKey(path);
                if (seenPaths.contains(key)) continue;
                seenPaths.add(key);

                ResultData cached = fsMetadataCache.get(key);
                if (cached != null) {
                    list.put(cached);
                    continue;
                }

                long durationMs = 0L;
                String title = "";
                String artist = "";
                MediaMetadataRetriever retriever = null;
                try {
                    retriever = new MediaMetadataRetriever();
                    retriever.setDataSource(path);
                    String durStr = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
                    if (durStr != null) durationMs = Long.parseLong(durStr);
                    String t = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE);
                    String a = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST);
                    if (t != null) title = t;
                    if (a != null) artist = a;
                } catch (Throwable ignored) {
                } finally {
                    if (retriever != null) {
                        try {
                            retriever.release();
                        } catch (Throwable ignored) {
                        }
                    }
                }

                ResultData item = new ResultData();
                item.put("id", "fs_" + Math.abs(key.hashCode()));
                item.put("contentUri", "");
                item.put("title", title);
                item.put("artist", artist);
                item.put("displayName", child.getName());
                item.put("durationMs", durationMs);
                item.put("path", path);
                item.put("dateAdded", child.lastModified() / 1000L);
                fsMetadataCache.put(key, item);
                list.put(item);
            }
        }
    }

    @Override
    protected void handleOnResume() {
        super.handleOnResume();
        long now = System.currentTimeMillis();
        if (watching && (now - lastResumeScanTime > 15000L)) {
            lastResumeScanTime = now;
            notifyMediaChanged();
        }
    }

    @Override
    protected void handleOnDestroy() {
        watching = false;
        unregisterMediaObserver();
        try {
            scanExecutor.shutdownNow();
        } catch (Throwable ignored) {
        }
        super.handleOnDestroy();
    }
}
