package com.musicgnom.app;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;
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

@CapacitorPlugin(name = "CoverArt")
public class CoverArtPlugin extends Plugin {
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    // Network latency must not block reading local tags or restoring the disk cache.
    private final ExecutorService downloads = Executors.newFixedThreadPool(2);
    // Owned by worker; deleting a track also invalidates a late download.
    private final HashMap<String, PluginCall> downloading = new HashMap<>();

    private File coverFile(String key, String suffix) {
        File dir = new File(getContext().getFilesDir(), "covers");
        return new File(dir, UUID.nameUUIDFromBytes(key.getBytes(StandardCharsets.UTF_8)) + suffix);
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

    @PluginMethod
    public void savedCovers(PluginCall call) {
        JSONArray keys = call.getArray("keys");
        worker.execute(() -> {
            JSObject result = new JSObject();
            for (int i = 0; i < keys.length(); i++) {
                File file = checkedFile(keys.optString(i));
                if (file.isFile()) result.put(String.valueOf(i), file.getAbsolutePath());
            }
            call.resolve(result);
        });
    }

    @PluginMethod
    public void removeCover(PluginCall call) {
        worker.execute(() -> {
            String key = call.getString("key", "");
            downloading.remove(key);
            coverFile(key, ".jpg").delete();
            coverFile(key, ".v2.jpg").delete();
            call.resolve();
        });
    }

    // Сначала проверяем кэш и теги файла. Сетевой адрес передаётся только после поиска.
    @PluginMethod
    public void loadCover(PluginCall call) {
        worker.execute(() -> {
            JSObject result = new JSObject();
            try {
                String key = call.getString("key", "");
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

    private void fetchCover(PluginCall call, String key, File file, String url) {
        byte[] bytes;
        try {
            bytes = download(url);
        } catch (Exception ignored) {
            bytes = null;
        }
        final byte[] data = bytes;
        try {
            worker.execute(() -> {
                JSObject result = new JSObject();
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

    private byte[] embedded(PluginCall call) throws Exception {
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
