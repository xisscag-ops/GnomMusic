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
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

@CapacitorPlugin(name = "CoverArt")
public class CoverArtPlugin extends Plugin {
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private File coverFile(String key) {
        File dir = new File(getContext().getFilesDir(), "covers");
        return new File(dir, UUID.nameUUIDFromBytes(key.getBytes(StandardCharsets.UTF_8)) + ".jpg");
    }

    @PluginMethod
    public void savedCovers(PluginCall call) {
        JSONArray keys = call.getArray("keys");
        worker.execute(() -> {
            JSObject result = new JSObject();
            for (int i = 0; i < keys.length(); i++) {
                File file = coverFile(keys.optString(i));
                if (file.isFile()) result.put(String.valueOf(i), file.getAbsolutePath());
            }
            call.resolve(result);
        });
    }

    @PluginMethod
    public void removeCover(PluginCall call) {
        worker.execute(() -> {
            coverFile(call.getString("key", "")).delete();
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
                File file = coverFile(key);
                if (!file.exists()) {
                    String url = call.getString("url", "");
                    byte[] data = url.isEmpty() ? embedded(call) : download(url);
                    if (data != null) saveThumbnail(data, file);
                }
                if (file.isFile()) {
                    result.put("path", file.getAbsolutePath());
                }
            } catch (Exception ignored) {
                result.put("failed", true);
            }
            call.resolve(result);
        });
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

    private void saveThumbnail(byte[] bytes, File file) throws Exception {
        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(bytes, 0, bytes.length, opts);
        opts.inJustDecodeBounds = false;
        opts.inSampleSize = 1;
        while (Math.max(opts.outWidth, opts.outHeight) / opts.inSampleSize > 800) opts.inSampleSize *= 2;
        Bitmap image = BitmapFactory.decodeByteArray(bytes, 0, bytes.length, opts);
        if (image == null) return;
        file.getParentFile().mkdirs();
        File temp = File.createTempFile("cover-", ".tmp", file.getParentFile());
        try {
            try (FileOutputStream stream = new FileOutputStream(temp)) {
                if (!image.compress(Bitmap.CompressFormat.JPEG, 85, stream)) return;
            }
            temp.renameTo(file);
        } finally {
            image.recycle();
            temp.delete();
        }
    }

    @Override
    protected void handleOnDestroy() {
        worker.shutdownNow();
        super.handleOnDestroy();
    }
}
