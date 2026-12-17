package com.musicgnom.app;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.media.ExifInterface;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import org.json.JSONArray;
import java.util.HashMap;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class CoverArtPlugin extends NativeFeature {
    public static final String KEY_BAKE_COVERS = "bake_covers";
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    // Network latency must not block reading local tags or restoring the disk cache.
    private final ExecutorService downloads = Executors.newFixedThreadPool(2);
    // Owned by worker; deleting a track also invalidates a late download.
    private final HashMap<String, NativeCall> downloading = new HashMap<>();

    private File coverFile(String key, String suffix) {
        return coverFile(getContext().getFilesDir(), key, suffix);
    }

    static File coverFile(File filesDir, String key, String suffix) {
        File dir = new File(filesDir, "covers");
        return new File(dir, UUID.nameUUIDFromBytes(key.getBytes(StandardCharsets.UTF_8)) + suffix);
    }

    static File customFile(File filesDir, String id) {
        return coverFile(filesDir, id, ".custom.jpg");
    }

    static File missFile(File filesDir, String id) {
        return coverFile(filesDir, id, ".miss");
    }

    // The title was part of the filename through 2.0.10. Migrate once on first use.
    static synchronized File trackFile(File filesDir, String id, String title) {
        File reviewed = coverFile(filesDir, id, ".v4.jpg");
        if (reviewed.isFile()) return reviewed;
        File prior = coverFile(filesDir, id, ".v3.jpg");
        if (prior.isFile()) return prior;
        File target = coverFile(filesDir, id, ".v2.jpg");
        if (!target.isFile()) {
            String oldKey = new JSONArray().put(id).put(title).toString();
            File old = coverFile(filesDir, oldKey, ".v2.jpg");
            if (old.isFile()) old.renameTo(target);
            else {
                File legacy = coverFile(filesDir, oldKey, ".jpg");
                if (legacy.isFile()) legacy.renameTo(coverFile(filesDir, id, ".jpg"));
            }
        }
        return target;
    }

    // Only the old, unclassified cache needs a one-time thumbnail check.
    private static File checkedFile(File filesDir, String key) {
        File checked = coverFile(filesDir, key, ".v4.jpg");
        if (checked.isFile()) return checked;
        File prior = coverFile(filesDir, key, ".v3.jpg");
        if (prior.isFile()) return prior;
        File previous = coverFile(filesDir, key, ".v2.jpg");
        if (previous.isFile()) return previous;
        File legacy = coverFile(filesDir, key, ".jpg");
        if (!legacy.isFile()) return checked;
        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(legacy.getPath(), opts);
        opts.inJustDecodeBounds = false;
        opts.inSampleSize = 1;
        while (Math.max(opts.outWidth, opts.outHeight) / opts.inSampleSize > 128) opts.inSampleSize *= 2;
        Bitmap thumb = BitmapFactory.decodeFile(legacy.getPath(), opts);
        try {
            if (thumb == null || isPlaceholder(thumb)) {
                legacy.delete();
            } else if (!legacy.renameTo(checked)) {
                return legacy;
            }
        } finally {
            if (thumb != null) thumb.recycle();
        }
        return checked;
    }

    private File checkedFile(String key) {
        return checkedFile(getContext().getFilesDir(), key);
    }

    static File existingCoverFile(File filesDir, String id, String title, boolean allowBaked) {
        if (filesDir == null || id == null || id.isEmpty()) return null;
        File custom = customFile(filesDir, id);
        if (custom.isFile()) return custom;
        if (!allowBaked) return null;
        trackFile(filesDir, id, title != null ? title : "");
        File baked = checkedFile(filesDir, id);
        return baked.isFile() ? baked : null;
    }

    static boolean isKnownMiss(File filesDir, String id, boolean includeOnline) {
        if (filesDir == null || id == null || id.isEmpty()) return false;
        File miss = missFile(filesDir, id);
        if (!miss.isFile()) return false;
        long age = System.currentTimeMillis() - miss.lastModified();
        if (age < 0 || age >= 86400000L) return false;
        try (java.io.FileInputStream in = new java.io.FileInputStream(miss)) {
            int b = in.read();
            // Ignore permanent misses written by versions through 2.0.22.
            return b == 'Y' || (!includeOnline && b == 'N');
        } catch (Exception ignored) {
            return false;
        }
    }

    static void markMiss(File filesDir, String id, boolean checkedOnline) {
        if (filesDir == null || id == null || id.isEmpty()) return;
        if (customFile(filesDir, id).isFile() || coverFile(filesDir, id, ".v4.jpg").isFile() || coverFile(filesDir, id, ".v3.jpg").isFile() || coverFile(filesDir, id, ".v2.jpg").isFile()) return;
        if (!checkedOnline && isKnownMiss(filesDir, id, true)) return;
        File miss = missFile(filesDir, id);
        File parent = miss.getParentFile();
        if (parent != null) parent.mkdirs();
        try (FileOutputStream out = new FileOutputStream(miss)) {
            out.write(checkedOnline ? 'Y' : 'N');
        } catch (Exception ignored) {
        }
    }

    static void clearMiss(File filesDir, String id) {
        if (filesDir == null || id == null || id.isEmpty()) return;
        missFile(filesDir, id).delete();
    }

    static void clearAllMisses(File filesDir) {
        if (filesDir == null) return;
        File dir = new File(filesDir, "covers");
        File[] files = dir.listFiles();
        if (files == null) return;
        for (File f : files) {
            if (f.isFile() && f.getName().endsWith(".miss")) {
                f.delete();
            }
        }
    }

    /** Returns [bakedImageCount, bakedTotalBytes, customImageCount]. */
    static long[] cacheStats(File filesDir) {
        long bakedCount = 0L;
        long bakedBytes = 0L;
        long customCount = 0L;
        if (filesDir != null) {
            File dir = new File(filesDir, "covers");
            File[] files = dir.listFiles();
            if (files != null) {
                for (File f : files) {
                    if (!f.isFile()) continue;
                    String name = f.getName();
                    if (name.endsWith(".custom.jpg")) {
                        customCount++;
                    } else if (name.endsWith(".v2.jpg") || name.endsWith(".jpg")) {
                        bakedCount++;
                        bakedBytes += f.length();
                    } else if (name.endsWith(".miss")) {
                        bakedBytes += f.length();
                    }
                }
            }
        }
        return new long[] { bakedCount, bakedBytes, customCount };
    }

    /** Deletes all auto-baked covers and miss markers while keeping user-picked custom covers intact. */
    static int clearBakedCache(File filesDir) {
        if (filesDir == null) return 0;
        File dir = new File(filesDir, "covers");
        File[] files = dir.listFiles();
        if (files == null) return 0;
        int deletedImages = 0;
        for (File f : files) {
            if (!f.isFile()) continue;
            String name = f.getName();
            if (name.endsWith(".custom.jpg")) continue;
            if (name.endsWith(".v2.jpg") || name.endsWith(".jpg")) {
                if (f.delete()) deletedImages++;
            } else if (name.endsWith(".miss") || name.endsWith(".tmp")) {
                f.delete();
            }
        }
        return deletedImages;
    }

    static void deleteTrackCovers(File filesDir, String id) {
        if (filesDir == null || id == null || id.isEmpty()) return;
        customFile(filesDir, id).delete();
        coverFile(filesDir, id, ".v2.jpg").delete();
        coverFile(filesDir, id, ".v3.jpg").delete();
        coverFile(filesDir, id, ".v4.jpg").delete();
        coverFile(filesDir, id, ".jpg").delete();
        missFile(filesDir, id).delete();
    }

    static boolean isPlaceholder(Bitmap image) {
        return CoverPlaceholder.isMuzmo(image.getWidth(), image.getHeight(), image::getPixel)
            || CoverText.containsSite(image);
    }

    // Only the background queue performs the one-time audit of old automatic thumbnails.
    static boolean auditOldCover(File dir, String id) {
        File old = coverFile(dir, id, ".v3.jpg");
        if (!old.isFile()) old = coverFile(dir, id, ".v2.jpg");
        File reviewed = coverFile(dir, id, ".v4.jpg");
        if (!old.isFile() || reviewed.isFile() || customFile(dir, id).isFile()) return false;
        Bitmap image = BitmapFactory.decodeFile(old.getPath());
        try {
            if (image == null || isPlaceholder(image)) {
                clearMiss(dir, id);
                return old.delete();
            }
            if (!reviewed.exists()) old.renameTo(reviewed);
            return false;
        } finally {
            if (image != null) image.recycle();
        }
    }

    public void savedCovers(NativeCall call) {
        JSONArray keys = call.getArray("keys");
        worker.execute(() -> {
            ResultData result = new ResultData();
            File filesDir = getContext().getFilesDir();
            for (int i = 0; i < keys.length(); i++) {
                File file = existingCoverFile(filesDir, keys.optString(i), "", true);
                if (file != null && file.isFile()) result.put(String.valueOf(i), file.getAbsolutePath());
            }
            call.resolve(result);
        });
    }

    public void removeCover(NativeCall call) {
        worker.execute(() -> {
            String key = call.getString("key", "");
            downloading.remove(key);
            deleteTrackCovers(getContext().getFilesDir(), key);
            call.resolve();
        });
    }

    /** Saves a user-picked gallery image as the track's persistent custom cover (with EXIF rotation fix). */
    public void saveCustomCover(NativeCall call) {
        worker.execute(() -> {
            ResultData result = new ResultData();
            try {
                String key = call.getString("key", "");
                String uriText = call.getString("uri", "");
                if (key.isEmpty() || uriText.isEmpty()) {
                    call.resolve(result);
                    return;
                }
                downloading.remove(key);
                File filesDir = getContext().getFilesDir();
                File target = customFile(filesDir, key);
                Uri uri = Uri.parse(uriText);
                if (saveCustomCoverUri(uri, target)) {
                    coverFile(filesDir, key, ".v2.jpg").delete();
                    coverFile(filesDir, key, ".v3.jpg").delete();
                    coverFile(filesDir, key, ".v4.jpg").delete();
                    coverFile(filesDir, key, ".jpg").delete();
                    missFile(filesDir, key).delete();
                    result.put("path", target.getAbsolutePath());
                }
            } catch (Exception ignored) {
                result.put("failed", true);
            }
            call.resolve(result);
        });
    }

    private boolean saveCustomCoverUri(Uri uri, File target) throws Exception {
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        try (InputStream s = getContext().getContentResolver().openInputStream(uri)) {
            if (s == null) return false;
            BitmapFactory.decodeStream(s, null, bounds);
        }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return false;

        int orientation = ExifInterface.ORIENTATION_NORMAL;
        try (InputStream exifStream = getContext().getContentResolver().openInputStream(uri)) {
            if (exifStream != null) {
                orientation = new ExifInterface(exifStream)
                    .getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
            }
        } catch (Throwable ignored) {
        }

        BitmapFactory.Options decode = new BitmapFactory.Options();
        decode.inSampleSize = 1;
        while (Math.max(bounds.outWidth, bounds.outHeight) / decode.inSampleSize > 1024 && decode.inSampleSize < 64) {
            decode.inSampleSize *= 2;
        }
        Bitmap decoded;
        try (InputStream s = getContext().getContentResolver().openInputStream(uri)) {
            if (s == null) return false;
            decoded = BitmapFactory.decodeStream(s, null, decode);
        }
        if (decoded == null) return false;

        Bitmap oriented = applyExifOrientation(decoded, orientation);
        if (oriented != decoded) decoded.recycle();

        Bitmap finalBmp = oriented;
        int maxSide = Math.max(oriented.getWidth(), oriented.getHeight());
        if (maxSide > 1024) {
            float scale = 1024f / maxSide;
            int w = Math.max(1, Math.round(oriented.getWidth() * scale));
            int h = Math.max(1, Math.round(oriented.getHeight() * scale));
            finalBmp = Bitmap.createScaledBitmap(oriented, w, h, true);
            if (finalBmp != oriented) oriented.recycle();
        }

        File temp = null;
        try {
            File parent = target.getParentFile();
            if (parent != null) parent.mkdirs();
            temp = File.createTempFile("custom-cover-", ".tmp", parent);
            try (FileOutputStream out = new FileOutputStream(temp)) {
                if (!finalBmp.compress(Bitmap.CompressFormat.JPEG, 90, out)) return false;
            }
            if (target.exists() && !target.delete()) {
                // On some filesystems renameTo fails if destination exists; fall through and still try renameTo
            }
            return temp.renameTo(target);
        } finally {
            finalBmp.recycle();
            if (temp != null && temp.exists()) temp.delete();
        }
    }

    static Bitmap applyExifOrientation(Bitmap src, int orientation) {
        Matrix m = new Matrix();
        switch (orientation) {
            case ExifInterface.ORIENTATION_ROTATE_90:
                m.postRotate(90f);
                break;
            case ExifInterface.ORIENTATION_ROTATE_180:
                m.postRotate(180f);
                break;
            case ExifInterface.ORIENTATION_ROTATE_270:
                m.postRotate(270f);
                break;
            case ExifInterface.ORIENTATION_FLIP_HORIZONTAL:
                m.postScale(-1f, 1f);
                break;
            case ExifInterface.ORIENTATION_FLIP_VERTICAL:
                m.postScale(1f, -1f);
                break;
            case ExifInterface.ORIENTATION_TRANSPOSE:
                m.postRotate(90f);
                m.postScale(-1f, 1f);
                break;
            case ExifInterface.ORIENTATION_TRANSVERSE:
                m.postRotate(270f);
                m.postScale(-1f, 1f);
                break;
            default:
                return src;
        }
        return Bitmap.createBitmap(src, 0, 0, src.getWidth(), src.getHeight(), m, true);
    }

    // Сначала проверяем кэш и теги файла. Сетевой адрес передаётся только после поиска.
    public void loadCover(NativeCall call) {
        worker.execute(() -> {
            ResultData result = new ResultData();
            try {
                String key = call.getString("key", "");
                String title = call.getString("title", "");
                File filesDir = getContext().getFilesDir();
                String url = call.getString("url", "");
                boolean refresh = !url.isEmpty() && Boolean.TRUE.equals(call.getBoolean("refresh", false));
                boolean asCustom = Boolean.TRUE.equals(call.getBoolean("custom", false));

                File custom = customFile(filesDir, key);
                if (!refresh && custom.isFile()) {
                    result.put("path", custom.getAbsolutePath());
                    call.resolve(result);
                    return;
                }

                trackFile(filesDir, key, title);
                File file = asCustom ? custom : checkedFile(filesDir, key);
                boolean ready = !asCustom && file.isFile();
                if (refresh || !ready) {
                    if (!url.isEmpty()) {
                        downloading.put(key, call);
                        downloads.execute(() -> fetchCover(call, key, file, url, asCustom));
                        return;
                    }
                    byte[] data = embedded(call.getString("path", ""), call.getString("contentUri", ""));
                    ready = data != null && saveThumbnail(data, file);
                    if (ready) clearMiss(filesDir, key);
                }
                if (ready) {
                    result.put("path", file.getAbsolutePath());
                }
            } catch (Exception ignored) {
                result.put("failed", true);
            }
            call.resolve(result);
        });
    }

    /** Extracts embedded artwork from audio file and bakes it to disk (IO thread safe). */
    public String bakeFromLocal(String key, String title, String path, String contentUri) {
        try {
            File filesDir = getContext().getFilesDir();
            File existing = existingCoverFile(filesDir, key, title, true);
            if (existing != null) return existing.getAbsolutePath();
            byte[] data = embedded(path, contentUri);
            if (data == null || data.length == 0) return "";
            File target = coverFile(filesDir, key, ".v4.jpg");
            if (saveThumbnail(data, target)) {
                clearMiss(filesDir, key);
                return target.getAbsolutePath();
            }
        } catch (Throwable ignored) {
        }
        return "";
    }

    /** Downloads artwork from allowlisted CDN and bakes it to disk (IO thread safe). */
    public String bakeFromUrl(String key, String url, boolean asCustom) {
        if (url == null || url.isEmpty()) return "";
        try {
            byte[] data = download(url);
            if (data == null || data.length == 0) return "";
            File filesDir = getContext().getFilesDir();
            File target = asCustom ? customFile(filesDir, key) : coverFile(filesDir, key, ".v4.jpg");
            if (saveThumbnail(data, target)) {
                clearMiss(filesDir, key);
                if (asCustom) {
                    coverFile(filesDir, key, ".v2.jpg").delete();
                    coverFile(filesDir, key, ".v3.jpg").delete();
                    coverFile(filesDir, key, ".v4.jpg").delete();
                    coverFile(filesDir, key, ".jpg").delete();
                }
                return target.getAbsolutePath();
            }
        } catch (Throwable ignored) {
        }
        return "";
    }

    /** Loads cover directly into RAM without baking anything to disk (used when cover baking is disabled). */
    public Bitmap loadEphemeralBitmap(String path, String contentUri, String url, int maxSide) {
        try {
            byte[] data = (url != null && !url.isEmpty()) ? download(url) : embedded(path, contentUri);
            if (data == null || data.length == 0) return null;
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(data, 0, data.length, opts);
            if (opts.outWidth <= 0 || opts.outHeight <= 0) return null;
            int sample = 1;
            int target = Math.max(128, maxSide);
            while (Math.max(opts.outWidth, opts.outHeight) / sample > target && sample < 64) {
                sample *= 2;
            }
            opts.inSampleSize = sample;
            opts.inJustDecodeBounds = false;
            opts.inPreferredConfig = Bitmap.Config.RGB_565;
            Bitmap bmp = BitmapFactory.decodeByteArray(data, 0, data.length, opts);
            if (bmp == null) return null;
            if (isPlaceholder(bmp)) {
                bmp.recycle();
                return null;
            }
            return bmp;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private void fetchCover(NativeCall call, String key, File file, String url, boolean asCustom) {
        byte[] bytes;
        try {
            bytes = download(url);
        } catch (Exception ignored) {
            bytes = null;
        }
        final byte[] data = bytes;
        try {
            worker.execute(() -> {
                ResultData result = new ResultData();
                if (downloading.remove(key, call)) {
                    try {
                        if (data != null && saveThumbnail(data, file)) {
                            File filesDir = getContext().getFilesDir();
                            clearMiss(filesDir, key);
                            if (asCustom) {
                                coverFile(filesDir, key, ".v2.jpg").delete();
                                coverFile(filesDir, key, ".v3.jpg").delete();
                                coverFile(filesDir, key, ".v4.jpg").delete();
                                coverFile(filesDir, key, ".jpg").delete();
                            } else {
                                customFile(filesDir, key).delete();
                            }
                            result.put("path", file.getAbsolutePath());
                        }
                    } catch (Exception ignored) {
                        result.put("failed", true);
                    }
                }
                call.resolve(result);
            });
        } catch (java.util.concurrent.RejectedExecutionException ignored) {
            // The WebView was destroyed while the request was in flight.
        }
    }

    private byte[] embedded(String path, String uri) throws Exception {
        String safeUri = uri != null ? uri : "";
        String safePath = path != null ? path : "";
        MediaMetadataRetriever reader = new MediaMetadataRetriever();
        try {
            if (safeUri.startsWith("content://")) reader.setDataSource(getContext(), Uri.parse(safeUri));
            else if (safePath.startsWith("/")) reader.setDataSource(safePath);
            else return null;
            return reader.getEmbeddedPicture();
        } finally {
            reader.release();
        }
    }

    private byte[] download(String url) throws Exception {
        URL source = new URL(url);
        String host = source.getHost();
        if (!"https".equals(source.getProtocol()) || source.getPort() != -1 ||
            !(host.endsWith(".dzcdn.net") || host.endsWith(".mzstatic.com"))) return null;
        HttpURLConnection conn = (HttpURLConnection) source.openConnection();
        conn.setInstanceFollowRedirects(false);
        conn.setConnectTimeout(5000);
        conn.setReadTimeout(6000);
        try {
            if (conn.getResponseCode() != 200) return null;
            try (InputStream stream = conn.getInputStream(); ByteArrayOutputStream bytes = new ByteArrayOutputStream()) {
                byte[] buffer = new byte[8192];
                int n;
                while ((n = stream.read(buffer)) != -1) {
                    if (bytes.size() + n > 4 * 1024 * 1024) return null;
                    bytes.write(buffer, 0, n);
                }
                return bytes.toByteArray();
            }
        } finally {
            conn.disconnect();
        }
    }

    private boolean saveThumbnail(byte[] bytes, File file) throws Exception {
        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(bytes, 0, bytes.length, opts);
        opts.inJustDecodeBounds = false;
        opts.inSampleSize = 1;
        while (Math.max(opts.outWidth, opts.outHeight) / opts.inSampleSize > 800) opts.inSampleSize *= 2;
        Bitmap image = BitmapFactory.decodeByteArray(bytes, 0, bytes.length, opts);
        if (image == null) return false;
        File temp = null;
        try {
            if (!file.getName().endsWith(".custom.jpg") && isPlaceholder(image)) return false;
            file.getParentFile().mkdirs();
            temp = File.createTempFile("cover-", ".tmp", file.getParentFile());
            try (FileOutputStream stream = new FileOutputStream(temp)) {
                if (!image.compress(Bitmap.CompressFormat.JPEG, 85, stream)) return false;
            }
            return temp.renameTo(file);
        } finally {
            image.recycle();
            if (temp != null) temp.delete();
        }
    }

    @Override
    protected void handleOnDestroy() {
        downloads.shutdownNow();
        worker.shutdownNow();
        super.handleOnDestroy();
    }
}
