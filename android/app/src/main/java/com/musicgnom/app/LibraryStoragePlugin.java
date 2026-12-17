package com.musicgnom.app;

import android.app.Activity;
import android.content.ClipData;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.provider.OpenableColumns;
import androidx.activity.result.ActivityResult;
import androidx.core.content.FileProvider;
import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.zip.Deflater;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;
import org.json.JSONArray;
import org.json.JSONObject;

public class LibraryStoragePlugin extends NativeFeature {
    public static final String PREFS_NAME = "MusicGnomLibraryPrefs";
    public static final String KEY_STATE_JSON = "library_state_json";
    public static final String KEY_ACTIVE_THEME = "active_theme";
    public static final String KEY_LAST_TITLE = "last_track_title";
    public static final String BACKUP_FILENAME = "music_gnom_library_v1.json";

    private static final String BUNDLE_LIBRARY_ENTRY = "library.json";
    private static final String BUNDLE_TRACKS_PREFIX = "tracks/";
    private static final String IMPORTED_TRACKS_DIR = "imported_tracks";

    private static final String[] TELEGRAM_PACKAGES = new String[] {
        "org.telegram.messenger",
        "org.telegram.messenger.web",
        "org.thunderdog.challegram",
        "org.telegram.plus",
        "nekox.messenger"
    };

    private final ExecutorService ioExecutor = Executors.newSingleThreadExecutor();

    private void emitBackupProgress(String phase, int current, int total) {
        try {
            ResultData payload = new ResultData();
            payload.put("phase", phase);
            payload.put("current", current);
            payload.put("total", total);
            notifyListeners("backupProgress", payload);
        } catch (Throwable ignored) {
        }
    }

    private synchronized boolean writeAtomicFile(Context ctx, String json) {
        try {
            File target = new File(ctx.getFilesDir(), BACKUP_FILENAME);
            File tmp = new File(ctx.getFilesDir(), BACKUP_FILENAME + ".tmp");
            byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
            try (FileOutputStream fos = new FileOutputStream(tmp, false)) {
                fos.write(bytes);
                fos.getFD().sync();
            }
            if (target.exists()) {
                //noinspection ResultOfMethodCallIgnored
                target.delete();
            }
            return tmp.renameTo(target);
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static String readSavedLibraryJson(Context ctx) {
        if (ctx == null) return "";
        String current = LibraryDb.saved(ctx);
        return current != null ? current : legacy(ctx);
    }

    static String legacy(Context ctx) {
        if (ctx == null) return "";
        try {
            File target = new File(ctx.getFilesDir(), BACKUP_FILENAME);
            if (target.exists() && target.length() > 0L) {
                try (FileInputStream fis = new FileInputStream(target);
                     ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
                    byte[] buf = new byte[8192];
                    int n;
                    while ((n = fis.read(buf)) != -1) {
                        bos.write(buf, 0, n);
                    }
                    String text = new String(bos.toByteArray(), StandardCharsets.UTF_8);
                    if (!text.isEmpty()) return text;
                }
            }
        } catch (Throwable ignored) {
        }
        try {
            SharedPreferences prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
            String s = prefs.getString(KEY_STATE_JSON, "");
            return s != null ? s : "";
        } catch (Throwable ignored) {
            return "";
        }
    }

    private String findInstalledTelegramPackage(Context ctx) {
        if (ctx == null) return null;
        PackageManager pm = ctx.getPackageManager();
        for (String pkg : TELEGRAM_PACKAGES) {
            try {
                pm.getPackageInfo(pkg, 0);
                return pkg;
            } catch (Throwable ignored) {
            }
        }
        return null;
    }

    private void launchShareIntent(Context ctx, Uri uri, String mimeType, String subject, String chooserTitle, String target) {
        Intent sendIntent = new Intent(Intent.ACTION_SEND);
        sendIntent.setType(mimeType);
        sendIntent.putExtra(Intent.EXTRA_STREAM, uri);
        if (subject != null && !subject.isEmpty()) {
            sendIntent.putExtra(Intent.EXTRA_SUBJECT, subject);
        }
        sendIntent.setClipData(ClipData.newRawUri(subject != null ? subject : "Music Gnom", uri));
        sendIntent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);

        if ("telegram".equals(target)) {
            String tgPkg = findInstalledTelegramPackage(ctx);
            if (tgPkg != null) {
                try {
                    sendIntent.setPackage(tgPkg);
                    ctx.startActivity(sendIntent);
                    return;
                } catch (Throwable ignored) {
                    sendIntent.setPackage(null);
                }
            }
        }

        Intent chooser = Intent.createChooser(sendIntent, chooserTitle);
        chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        ctx.startActivity(chooser);
    }

    static InputStream openTrackInputStream(Context ctx, String path, String contentUriStr) {
        if (contentUriStr != null && !contentUriStr.isEmpty()) {
            try {
                InputStream is = ctx.getContentResolver().openInputStream(Uri.parse(contentUriStr));
                if (is != null) return is;
            } catch (Throwable ignored) {
            }
        }
        if (path != null && !path.isEmpty()) {
            try {
                File f = new File(path);
                if (f.exists() && f.isFile() && f.canRead()) {
                    return new FileInputStream(f);
                }
            } catch (Throwable ignored) {
            }
        }
        return null;
    }

    static String extractAudioExtension(String path, String title) {
        String source = (path != null && !path.isEmpty()) ? path : (title != null ? title : "");
        int dot = source.lastIndexOf('.');
        if (dot >= 0 && dot < source.length() - 1) {
            String ext = source.substring(dot).toLowerCase(Locale.ROOT);
            if (ext.matches("\\.(mp3|wav|ogg|flac|m4a|aac|opus|mp4|webm)")) {
                return ext;
            }
        }
        return ".mp3";
    }

    private String sanitizeFileName(String raw) {
        if (raw == null) return "track.mp3";
        String safe = raw.replaceAll("[^a-zA-Z0-9._\u0400-\u04FF -]", "_").trim();
        safe = safe.replaceAll("\\s+", " ");
        while (safe.startsWith(".")) {
            safe = safe.substring(1);
        }
        if (safe.isEmpty()) safe = "track.mp3";
        if (safe.length() > 80) {
            int dot = safe.lastIndexOf('.');
            String ext = (dot > 0 && dot > safe.length() - 8) ? safe.substring(dot) : ".mp3";
            safe = safe.substring(0, Math.min(68, safe.length())).trim() + ext;
        }
        return safe;
    }

    private String stripExtension(String name) {
        if (name == null) return "";
        int dot = name.lastIndexOf('.');
        if (dot > 0 && dot >= name.length() - 6) {
            return name.substring(0, dot);
        }
        return name;
    }

    public void saveState(NativeCall call) {
        try {
            Context ctx = getContext();
            String json = call.getString("json");
            if (ctx == null || json == null) {
                call.resolve();
                return;
            }

            boolean fileOk = writeAtomicFile(ctx, json);
            try {
                SharedPreferences prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
                SharedPreferences.Editor ed = prefs.edit();
                ed.putString(KEY_STATE_JSON, json);
                try {
                    JSONObject obj = new JSONObject(json);
                    JSONObject settings = obj.optJSONObject("settings");
                    if (settings != null) {
                        String theme = settings.optString("theme", "green");
                        ed.putString(KEY_ACTIVE_THEME, theme);
                    }
                } catch (Throwable ignored) {
                }
                ed.apply();
            } catch (Throwable ignored) {
            }

            AutoCloudJob.enqueue(ctx, call.getArray("addedIds"));
            MusicWidgetProvider.updateAllWidgets(ctx);

            ResultData res = new ResultData();
            res.put("saved", true);
            res.put("fileOk", fileOk);
            call.resolve(res);
        } catch (Throwable t) {
            ResultData res = new ResultData();
            res.put("saved", false);
            call.resolve(res);
        }
    }

    public void loadState(NativeCall call) {
        ResultData res = new ResultData();
        try {
            Context ctx = getContext();
            res.put("json", readSavedLibraryJson(ctx));
            call.resolve(res);
        } catch (Throwable t) {
            res.put("json", "");
            call.resolve(res);
        }
    }

    public void deleteImportedFile(NativeCall call) {
        try {
            Context ctx = getContext();
            String path = call.getString("path", "");
            if (ctx != null && path != null && !path.isEmpty()) {
                File importDir = new File(ctx.getFilesDir(), IMPORTED_TRACKS_DIR);
                File target = new File(path);
                if (target.exists() && target.isFile()) {
                    String dirCanon = importDir.getCanonicalPath() + File.separator;
                    String targetCanon = target.getCanonicalPath();
                    if (targetCanon.startsWith(dirCanon)) {
                        //noinspection ResultOfMethodCallIgnored
                        target.delete();
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        call.resolve();
    }

    /**
     * Экспортирует полный архив music-gnom-backup.zip, содержащий:
     * - library.json (плейлисты, переименования, обложки плейлистов, настройки, тема)
     * - tracks/<hash>_<name>.mp3 (сами аудиофайлы треков!)
     * Упаковка выполняется потоково в фоновом потоке с нулевым сжатием MP3 (максимальная скорость и минимум RAM).
     */
    private volatile boolean exportCancelled;

    public void cancelExport(NativeCall call) {
        exportCancelled = true;
        call.resolve();
    }

    // Only successfully packed audio travels with a shared archive. Paths, settings
    // and playlist membership are private to the sender.
    static JSONObject sharedManifest(JSONArray tracks) throws Exception {
        JSONArray packed = new JSONArray();
        for (int i = 0; i < tracks.length(); i++) {
            JSONObject row = tracks.optJSONObject(i);
            if (row == null || row.optString("bundleEntry").isEmpty()) continue;
            packed.put(new JSONObject()
                .put("id", row.getString("id"))
                .put("title", row.optString("title"))
                .put("duration", row.optDouble("duration", 0))
                .put("bundleEntry", row.getString("bundleEntry")));
        }
        return new JSONObject().put("version", 1).put("tracksOnly", true).put("tracks", packed);
    }

    public void exportBackup(NativeCall call) {
        Context ctx = getContext();
        String json = call.getString("json");
        String target = call.getString("target", "share");
        boolean tracksOnly = Boolean.TRUE.equals(call.getBoolean("tracksOnly", false));
        boolean includeTracks = Boolean.TRUE.equals(call.getBoolean("includeTracks", true));

        if (ctx == null || json == null || json.isEmpty()) {
            call.reject("Empty backup data");
            return;
        }

        exportCancelled = false;
        ioExecutor.execute(() -> {
            try {
                JSONObject snap = new JSONObject(json);
                JSONArray tracksArr = snap.optJSONArray("tracks");
                int totalTracks = (includeTracks && tracksArr != null) ? tracksArr.length() : 0;

                if (tracksOnly && totalTracks == 0) throw new java.io.IOException("Нет треков для отправки");
                if (totalTracks > 0) {
                    File zipFile = new File(ctx.getCacheDir(), tracksOnly ? "music-gnom-tracks.zip" : "music-gnom-backup.zip");
                    if (zipFile.exists()) {
                        //noinspection ResultOfMethodCallIgnored
                        zipFile.delete();
                    }

                    int packedCount = 0;
                    byte[] buffer = new byte[32768];

                    try (ZipOutputStream zos = new ZipOutputStream(new BufferedOutputStream(new FileOutputStream(zipFile), 65536))) {
                        // MP3 уже сжаты — NO_COMPRESSION делает архивацию мгновенной (в ~10 раз быстрее)
                        zos.setLevel(Deflater.NO_COMPRESSION);

                        for (int i = 0; i < totalTracks; i++) {
                            if (exportCancelled) break;
                            JSONObject tObj = tracksArr.optJSONObject(i);
                            if (tObj == null) continue;

                            String path = tObj.optString("nativePath", tObj.optString("path", ""));
                            String contentUri = tObj.optString("contentUri", "");
                            String importKey = tObj.optString("importKey", tObj.optString("id", "track_" + i));
                            String title = tObj.optString("title", "track");

                            InputStream trackStream = openTrackInputStream(ctx, path, contentUri);
                            if (trackStream != null) {
                                String ext = extractAudioExtension(path, title);
                                String baseTitle = stripExtension(sanitizeFileName(title));
                                if (baseTitle.isEmpty()) baseTitle = "track";
                                String keyHash = Integer.toHexString(Math.abs(importKey.hashCode()));
                                String entryName = BUNDLE_TRACKS_PREFIX + keyHash + "_" + i + "_" + baseTitle + ext;

                                try (InputStream is = trackStream) {
                                    zos.putNextEntry(new ZipEntry(entryName));
                                    int n;
                                    while ((n = is.read(buffer)) != -1) {
                                        if (exportCancelled) break;
                                        zos.write(buffer, 0, n);
                                    }
                                    zos.closeEntry();
                                    tObj.put("bundleEntry", entryName);
                                    packedCount++;
                                } catch (Throwable ignored) {
                                    try { zos.closeEntry(); } catch (Throwable ignored2) {}
                                }
                            }

                            emitBackupProgress("export", i + 1, totalTracks);
                        }

                        // Записываем library.json с привязками bundleEntry к упакованным файлам
                        byte[] jsonBytes = (tracksOnly ? sharedManifest(tracksArr) : snap).toString().getBytes(StandardCharsets.UTF_8);
                        zos.putNextEntry(new ZipEntry(BUNDLE_LIBRARY_ENTRY));
                        zos.write(jsonBytes);
                        zos.closeEntry();
                        zos.flush();
                    }

                    if (exportCancelled) {
                        if (!zipFile.delete() && zipFile.exists()) throw new java.io.IOException("Cannot remove partial archive");
                        ResultData cancelled = new ResultData();
                        cancelled.put("cancelled", true);
                        call.resolve(cancelled);
                        return;
                    }

                    if (tracksOnly && packedCount == 0) throw new java.io.IOException("Не удалось прочитать аудиофайлы");
                    Uri shareUri = FileProvider.getUriForFile(
                        ctx,
                        ctx.getPackageName() + ".fileprovider",
                        zipFile
                    );

                    launchShareIntent(
                        ctx,
                        shareUri,
                        "application/zip",
                        "Music Gnom — " + packedCount + " треков",
                        "telegram".equals(target) ? "Отправить треки в Telegram" : tracksOnly ? "Поделиться треками" : "Поделиться копией",
                        target
                    );

                    ResultData res = new ResultData();
                    res.put("shared", true);
                    res.put("isBundle", true);
                    res.put("packedTracks", packedCount);
                    res.put("totalTracks", totalTracks);
                    res.put("fileSizeBytes", zipFile.length());
                    res.put("telegramInstalled", findInstalledTelegramPackage(ctx) != null);
                    call.resolve(res);
                    return;
                }

                // Если треков нет — сохраняем компактный .json (настройки и пустые плейлисты)
                File outFile = new File(ctx.getCacheDir(), "music-gnom-backup.json");
                try (FileOutputStream fos = new FileOutputStream(outFile, false)) {
                    fos.write(json.getBytes(StandardCharsets.UTF_8));
                    fos.flush();
                }

                Uri shareUri = FileProvider.getUriForFile(
                    ctx,
                    ctx.getPackageName() + ".fileprovider",
                    outFile
                );

                launchShareIntent(
                    ctx,
                    shareUri,
                    "application/json",
                    "Music Gnom — резервная копия",
                    "telegram".equals(target) ? "Отправить копию в Telegram" : "Поделиться резервной копией",
                    target
                );

                ResultData res = new ResultData();
                res.put("shared", true);
                res.put("isBundle", false);
                res.put("packedTracks", 0);
                res.put("totalTracks", 0);
                res.put("fileSizeBytes", outFile.length());
                res.put("telegramInstalled", findInstalledTelegramPackage(ctx) != null);
                call.resolve(res);
            } catch (Throwable t) {
                call.reject("Failed to export backup: " + t.getMessage());
            }
        });
    }

    public void importBackupFile(NativeCall call) {
        try {
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("*/*");
            intent.putExtra(Intent.EXTRA_MIME_TYPES, new String[] {
                "application/zip",
                "application/x-zip-compressed",
                "application/json",
                "text/plain",
                "application/octet-stream",
                "*/*"
            });
            host.pick(call, intent, true);
        } catch (Throwable t) {
            call.reject("Failed to open file picker: " + t.getMessage());
        }
    }

    private String readStreamToUtf8(InputStream is) throws Exception {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[16384];
        int n;
        while ((n = is.read(buf)) != -1) {
            bos.write(buf, 0, n);
        }
        return new String(bos.toByteArray(), StandardCharsets.UTF_8);
    }

    void onImportBackupResult(NativeCall call, ActivityResult result) {
        if (call == null) return;
        if (result == null || result.getResultCode() != Activity.RESULT_OK || result.getData() == null) {
            ResultData res = new ResultData();
            res.put("cancelled", true);
            res.put("json", "");
            call.resolve(res);
            return;
        }

        Uri uri = result.getData().getData();
        Context ctx = getContext();
        if (uri == null || ctx == null) {
            ResultData res = new ResultData();
            res.put("cancelled", true);
            res.put("json", "");
            call.resolve(res);
            return;
        }

        ioExecutor.execute(() -> {
            try (InputStream rawIs = ctx.getContentResolver().openInputStream(uri)) {
                if (rawIs == null) {
                    call.reject("Cannot open file");
                    return;
                }

                BufferedInputStream bis = new BufferedInputStream(rawIs, 65536);
                bis.mark(8);
                byte[] header = new byte[4];
                int readHead = bis.read(header, 0, 4);
                bis.reset();

                boolean isZip = readHead >= 2 && header[0] == 0x50 && header[1] == 0x4B;

                if (!isZip) {
                    // Обычная старая резервная копия .json
                    String text = readStreamToUtf8(bis);
                    ResultData res = new ResultData();
                    res.put("cancelled", false);
                    res.put("isBundle", false);
                    res.put("importedTracksCount", 0);
                    res.put("json", text);
                    call.resolve(res);
                    return;
                }

                // Полная копия .zip: распаковываем все аудиофайлы в filesDir/imported_tracks/ и перепривязываем пути!
                File importDir = new File(ctx.getFilesDir(), IMPORTED_TRACKS_DIR);
                if (!importDir.exists()) {
                    //noinspection ResultOfMethodCallIgnored
                    importDir.mkdirs();
                }
                String importDirCanon = importDir.getCanonicalPath() + File.separator;

                Map<String, String> extractedPathByEntry = new HashMap<>();
                String libraryJsonStr = null;
                int extractedFilesCount = 0;
                byte[] buf = new byte[32768];

                try (ZipInputStream zis = new ZipInputStream(bis)) {
                    ZipEntry entry;
                    while ((entry = zis.getNextEntry()) != null) {
                        String entryName = entry.getName();
                        if (entry.isDirectory() || entryName == null) {
                            zis.closeEntry();
                            continue;
                        }

                        if (BUNDLE_LIBRARY_ENTRY.equals(entryName)) {
                            libraryJsonStr = readStreamToUtf8(zis);
                        } else if (entryName.startsWith(BUNDLE_TRACKS_PREFIX)) {
                            int slash = entryName.lastIndexOf('/');
                            String rawBase = slash >= 0 ? entryName.substring(slash + 1) : entryName;
                            String safeBase = sanitizeFileName(rawBase);
                            File destFile = new File(importDir, "tr_" + safeBase);
                            String destCanon = destFile.getCanonicalPath();
                            if (!destCanon.startsWith(importDirCanon)) {
                                zis.closeEntry();
                                continue;
                            }

                            try (BufferedOutputStream bos = new BufferedOutputStream(new FileOutputStream(destFile, false), 65536)) {
                                int n;
                                while ((n = zis.read(buf)) != -1) {
                                    bos.write(buf, 0, n);
                                }
                                bos.flush();
                            }

                            if (destFile.exists() && destFile.length() > 0L) {
                                extractedPathByEntry.put(entryName, destFile.getAbsolutePath());
                                extractedFilesCount++;
                                emitBackupProgress("import", extractedFilesCount, 0);
                            }
                        }
                        zis.closeEntry();
                    }
                }

                if (libraryJsonStr == null || libraryJsonStr.trim().isEmpty()) {
                    call.reject("Invalid backup archive: library.json not found");
                    return;
                }

                JSONObject snap = new JSONObject(libraryJsonStr);
                JSONArray tracksArr = snap.optJSONArray("tracks");
                JSONArray updatedTracks = new JSONArray();
                int linkedTracks = 0;

                if (tracksArr != null) {
                    for (int i = 0; i < tracksArr.length(); i++) {
                        JSONObject tObj = tracksArr.optJSONObject(i);
                        if (tObj == null) continue;

                        String bundleEntry = tObj.optString("bundleEntry", "");
                        String oldPath = tObj.optString("nativePath", "");

                        if (!bundleEntry.isEmpty() && extractedPathByEntry.containsKey(bundleEntry)) {
                            String newLocalPath = extractedPathByEntry.get(bundleEntry);
                            tObj.put("nativePath", newLocalPath);
                            tObj.put("contentUri", "");
                            tObj.put("isBlobStored", false);
                            tObj.remove("bundleEntry");

                            if (tObj.optDouble("duration", 0.0) <= 0.0) {
                                MediaMetadataRetriever mmr = null;
                                try {
                                    mmr = new MediaMetadataRetriever();
                                    mmr.setDataSource(newLocalPath);
                                    String durStr = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
                                    if (durStr != null) {
                                        long durMs = Long.parseLong(durStr);
                                        if (durMs > 0L) {
                                            tObj.put("duration", Math.max(1L, Math.round(durMs / 1000.0)));
                                        }
                                    }
                                } catch (Throwable ignored) {
                                } finally {
                                    if (mmr != null) {
                                        try { mmr.release(); } catch (Throwable ignored) {}
                                    }
                                }
                            }

                            updatedTracks.put(tObj);
                            linkedTracks++;
                        } else if (!oldPath.isEmpty() && new File(oldPath).exists()) {
                            tObj.remove("bundleEntry");
                            updatedTracks.put(tObj);
                            linkedTracks++;
                        }
                    }
                    snap.put("tracks", updatedTracks);
                }

                ResultData res = new ResultData();
                res.put("cancelled", false);
                res.put("isBundle", true);
                res.put("importedTracksCount", linkedTracks);
                res.put("extractedFilesCount", extractedFilesCount);
                res.put("json", snap.toString());
                call.resolve(res);
            } catch (Throwable t) {
                call.reject("Failed to read backup file: " + t.getMessage());
            }
        });
    }

    public void pickAudioFiles(NativeCall call) {
        try {
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("audio/*");
            intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
            intent.putExtra(Intent.EXTRA_MIME_TYPES, new String[] {
                "audio/*",
                "audio/mpeg",
                "audio/mp3",
                "audio/wav",
                "audio/x-wav",
                "audio/ogg",
                "audio/flac",
                "audio/mp4",
                "audio/x-m4a"
            });
            host.pick(call, intent, false);
        } catch (Throwable t) {
            call.reject("Failed to open audio picker: " + t.getMessage());
        }
    }

    private String queryDisplayName(Context ctx, Uri uri) {
        String name = null;
        try (Cursor cursor = ctx.getContentResolver().query(uri, null, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                int idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (idx >= 0) {
                    name = cursor.getString(idx);
                }
            }
        } catch (Throwable ignored) {
        }
        if (name == null || name.trim().isEmpty()) {
            String last = uri.getLastPathSegment();
            name = (last != null && !last.isEmpty()) ? last : ("track_" + System.currentTimeMillis() + ".mp3");
        }
        return name;
    }

    void onPickAudioResult(NativeCall call, ActivityResult result) {
        if (call == null) return;
        if (result == null || result.getResultCode() != Activity.RESULT_OK || result.getData() == null) {
            ResultData res = new ResultData();
            res.put("cancelled", true);
            res.put("tracks", new org.json.JSONArray());
            call.resolve(res);
            return;
        }

        Intent data = result.getData();
        List<Uri> uris = new ArrayList<>();
        if (data.getClipData() != null) {
            ClipData clip = data.getClipData();
            for (int i = 0; i < clip.getItemCount(); i++) {
                Uri u = clip.getItemAt(i).getUri();
                if (u != null) uris.add(u);
            }
        } else if (data.getData() != null) {
            uris.add(data.getData());
        }

        Context ctx = getContext();
        if (ctx == null || uris.isEmpty()) {
            ResultData res = new ResultData();
            res.put("cancelled", true);
            res.put("tracks", new org.json.JSONArray());
            call.resolve(res);
            return;
        }

        ioExecutor.execute(() -> {
            org.json.JSONArray imported = new org.json.JSONArray();
            File importDir = new File(ctx.getFilesDir(), IMPORTED_TRACKS_DIR);
            if (!importDir.exists()) {
                //noinspection ResultOfMethodCallIgnored
                importDir.mkdirs();
            }

            ContentResolver cr = ctx.getContentResolver();
            for (Uri u : uris) {
                try {
                    String displayName = queryDisplayName(ctx, u);
                    String safeName = sanitizeFileName(displayName);
                    File destFile = new File(importDir, System.currentTimeMillis() + "_" + safeName);

                    try (InputStream is = cr.openInputStream(u);
                         FileOutputStream fos = new FileOutputStream(destFile)) {
                        if (is == null) continue;
                        byte[] buf = new byte[16384];
                        int n;
                        while ((n = is.read(buf)) != -1) {
                            fos.write(buf, 0, n);
                        }
                    }

                    if (!destFile.exists() || destFile.length() <= 0L) continue;

                    String destPath = destFile.getAbsolutePath();
                    long durationMs = 0L;
                    String title = "";
                    String artist = "";
                    MediaMetadataRetriever retriever = null;
                    try {
                        retriever = new MediaMetadataRetriever();
                        retriever.setDataSource(destPath);
                        String durStr = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
                        if (durStr != null) durationMs = Long.parseLong(durStr);
                        String t = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE);
                        String a = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST);
                        if (t != null) title = t;
                        if (a != null) artist = a;
                    } catch (Throwable ignored) {
                    } finally {
                        if (retriever != null) {
                            try { retriever.release(); } catch (Throwable ignored) {}
                        }
                    }

                    ResultData item = new ResultData();
                    item.put("id", "imp_" + Math.abs(destPath.hashCode()));
                    item.put("path", destPath);
                    item.put("contentUri", "");
                    item.put("title", title);
                    item.put("artist", artist);
                    item.put("displayName", displayName);
                    item.put("durationMs", durationMs);
                    imported.put(item);
                } catch (Throwable ignored) {
                }
            }

            ResultData res = new ResultData();
            res.put("cancelled", false);
            res.put("tracks", imported);
            call.resolve(res);
        });
    }

    public void shareTrack(NativeCall call) {
        try {
            Context ctx = getContext();
            if (ctx == null) {
                call.reject("No context");
                return;
            }
            String path = call.getString("path", "");
            String contentUriStr = call.getString("contentUri", "");
            String title = call.getString("title", "Music Gnom");
            String target = call.getString("target", "telegram");

            Uri shareUri = null;
            if (contentUriStr != null && !contentUriStr.isEmpty()) {
                shareUri = Uri.parse(contentUriStr);
            } else if (path != null && !path.isEmpty()) {
                File srcFile = new File(path);
                if (srcFile.exists()) {
                    try {
                        shareUri = FileProvider.getUriForFile(ctx, ctx.getPackageName() + ".fileprovider", srcFile);
                    } catch (Throwable ignored) {
                        String safeName = sanitizeFileName((title != null && !title.isEmpty() ? title : "track") + ".mp3");
                        File tmpCopy = new File(ctx.getCacheDir(), safeName);
                        try (FileInputStream fis = new FileInputStream(srcFile);
                             FileOutputStream fos = new FileOutputStream(tmpCopy)) {
                            byte[] buf = new byte[16384];
                            int n;
                            while ((n = fis.read(buf)) != -1) {
                                fos.write(buf, 0, n);
                            }
                        }
                        shareUri = FileProvider.getUriForFile(ctx, ctx.getPackageName() + ".fileprovider", tmpCopy);
                    }
                }
            }

            if (shareUri == null) {
                call.reject("Track file unavailable for sharing");
                return;
            }

            launchShareIntent(
                ctx,
                shareUri,
                "audio/*",
                title,
                "telegram".equals(target) ? "Отправить трек в Telegram" : "Поделиться треком",
                target
            );
            call.resolve();
        } catch (Throwable t) {
            call.reject("Failed to share track: " + t.getMessage());
        }
    }

    @Override
    protected void handleOnDestroy() {
        try {
            ioExecutor.shutdownNow();
        } catch (Throwable ignored) {
        }
        super.handleOnDestroy();
    }
}
