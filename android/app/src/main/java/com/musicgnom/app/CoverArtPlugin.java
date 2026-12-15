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

    // The title was part of the filename through 2.0.10. Migrate once on first use.
    static synchronized File trackFile(File filesDir, String id, String title) {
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
    private File checkedFile(String key) {
        File checked = coverFile(key, ".v2.jpg");
        if (checked.isFile()) return checked;
        File legacy = coverFile(key, ".jpg");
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

    private static boolean isPlaceholder(Bitmap image) {
        return CoverPlaceholder.isMuzmo(image.getWidth(), image.getHeight(), image::getPixel);
    }

    public void savedCovers(NativeCall call) {
        JSONArray keys = call.getArray("keys");
        worker.execute(() -> {
            ResultData result = new ResultData();
            for (int i = 0; i < keys.length(); i++) {
                File file = checkedFile(keys.optString(i));
                if (file.isFile()) result.put(String.valueOf(i), file.getAbsolutePath());
            }
            call.resolve(result);
        });
    }

    public void removeCover(NativeCall call) {
        worker.execute(() -> {
            String key = call.getString("key", "");
            downloading.remove(key);
            coverFile(key, ".jpg").delete();
            coverFile(key, ".v2.jpg").delete();
            call.resolve();
        });
    }

    /** Saves a user-picked gallery image as the track's persistent cover (with EXIF rotation fix). */
    public void saveCustomCover(NativeCall call) {
        worker.execute(() -> {
            ResultData result = new ResultData();
            try {
                String key = call.getString("key", "");
                String title = call.getString("title", "");
                String uriText = call.getString("uri", "");
                if (key.isEmpty() || uriText.isEmpty()) {
                    call.resolve(result);
                    return;
                }
                downloading.remove(key);
                File target = trackFile(getContext().getFilesDir(), key, title);
                Uri uri = Uri.parse(uriText);
                if (saveCustomCoverUri(uri, target)) {
                    coverFile(key, ".jpg").delete();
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
                trackFile(getContext().getFilesDir(), key, call.getString("title", ""));
                File file = checkedFile(key);
                String url = call.getString("url", "");
                boolean refresh = !url.isEmpty() && Boolean.TRUE.equals(call.getBoolean("refresh", false));
                boolean ready = file.isFile();
                if (refresh || !ready) {
                    if (!url.isEmpty()) {
                        downloading.put(key, call);
                        downloads.execute(() -> fetchCover(call, key, file, url));
                        return;
                    }
                    byte[] data = embedded(call);
                    ready = data != null && saveThumbnail(data, file);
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

    private void fetchCover(NativeCall call, String key, File file, String url) {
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

    private byte[] embedded(NativeCall call) throws Exception {
        String uri = call.getString("contentUri", "");
        String path = call.getString("path", "");
        MediaMetadataRetriever reader = new MediaMetadataRetriever();
        try {
            if (uri.startsWith("content://")) reader.setDataSource(getContext(), Uri.parse(uri));
            else if (path.startsWith("/")) reader.setDataSource(path);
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
            if (isPlaceholder(image)) return false;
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
