package com.musicgnom.app;

import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.Context;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Build;
import android.provider.MediaStore;
import android.util.Size;
import java.io.File;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Local, track-bound artwork sources. It never scans a general-purpose folder for pictures. */
final class LocalArtwork {
    private static final int MAX_EMBEDDED_BYTES = 8 * 1024 * 1024;
    private static final long MAX_SIDE_CAR_BYTES = 12L * 1024L * 1024L;

    private LocalArtwork() {}

    static byte[] embeddedArtwork(Context context, String path, String contentUri) {
        for (String source : sources(path, contentUri)) {
            MediaMetadataRetriever retriever = new MediaMetadataRetriever();
            try {
                setDataSource(context, retriever, source);
                byte[] image = retriever.getEmbeddedPicture();
                if (image != null && image.length > 0 && image.length <= MAX_EMBEDDED_BYTES) return image;
            } catch (Exception ignored) {
            } finally {
                release(retriever);
            }
        }
        return null;
    }

    static String[] readTrackTags(Context context, String path, String contentUri) {
        String artist = "", albumArtist = "", title = "", album = "";
        for (String source : sources(path, contentUri)) {
            MediaMetadataRetriever retriever = new MediaMetadataRetriever();
            try {
                setDataSource(context, retriever, source);
                String foundArtist = metadata(retriever, MediaMetadataRetriever.METADATA_KEY_ARTIST);
                if (artist.isEmpty()) artist = foundArtist;
                if (albumArtist.isEmpty()) {
                    albumArtist = metadata(retriever, MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST);
                }
                if (title.isEmpty()) title = metadata(retriever, MediaMetadataRetriever.METADATA_KEY_TITLE);
                if (album.isEmpty()) album = metadata(retriever, MediaMetadataRetriever.METADATA_KEY_ALBUM);
                if (!artist.isEmpty() && !title.isEmpty() && !album.isEmpty() && !albumArtist.isEmpty()) break;
            } catch (Exception ignored) {
            } finally {
                release(retriever);
            }
        }
        return new String[] { artist.isEmpty() ? albumArtist : artist, title, album };
    }

    static Bitmap load(Context context, String path, String contentUri, int maxSide) {
        int target = Math.max(128, Math.min(1024, maxSide));
        Bitmap candidate = decodeBytes(embeddedArtwork(context, path, contentUri), target);
        if (candidate != null) return candidate;

        candidate = loadMediaStoreThumbnail(context, path, contentUri, target);
        if (candidate != null) return candidate;

        File audio = safeAudioFile(path);
        if (audio == null) return null;
        candidate = loadMatchingSibling(audio, target);
        if (candidate != null) return candidate;

        File parent = audio.getParentFile();
        if (parent == null || isInDownloads(audio) || !hasAlbumCoverCandidate(parent)) return null;
        String album = readTrackTags(context, path, contentUri)[2];
        if (album.isEmpty()) return null;
        String normalizedAlbum = normalize(album);
        String normalizedDirectory = normalize(parent.getName());
        if (normalizedAlbum.isEmpty() || !normalizedDirectory.equals(normalizedAlbum)) return null;
        for (String name : new String[] { "cover.jpg", "cover.jpeg", "cover.png", "cover.webp",
            "folder.jpg", "folder.jpeg", "folder.png", "folder.webp" }) {
            candidate = decodeFile(new File(parent, name), target);
            if (candidate != null) return candidate;
        }
        return null;
    }

    private static Bitmap loadMediaStoreThumbnail(Context context, String path, String contentUri, int target) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null;
        if (isPrivatePath(context, path)) return null;
        Uri audioUri = mediaStoreAudioUri(context.getContentResolver(), path, contentUri);
        if (audioUri == null) return null;
        Bitmap image = null;
        try {
            image = context.getContentResolver().loadThumbnail(audioUri, new Size(target, target), null);
            return prepare(image, target);
        } catch (Exception ignored) {
            if (image != null && !image.isRecycled()) image.recycle();
            return null;
        }
    }

    private static Uri mediaStoreAudioUri(ContentResolver resolver, String path, String contentUri) {
        if (contentUri != null && contentUri.startsWith("content://")) {
            try {
                Uri candidate = Uri.parse(contentUri);
                String uriPath = candidate.getPath();
                if ("media".equals(candidate.getAuthority()) && uriPath != null && uriPath.contains("/audio/")) {
                    return candidate;
                }
            } catch (Exception ignored) {
            }
        }
        if (path == null || !path.startsWith("/")) return null;
        Cursor cursor = null;
        try {
            cursor = resolver.query(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                new String[] { MediaStore.Audio.Media._ID }, MediaStore.Audio.Media.DATA + " = ?",
                new String[] { path }, null);
            if (cursor != null && cursor.moveToFirst()) {
                int idColumn = cursor.getColumnIndex(MediaStore.Audio.Media._ID);
                if (idColumn >= 0) {
                    long id = cursor.getLong(idColumn);
                    return ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id);
                }
            }
        } catch (Exception ignored) {
        } finally {
            if (cursor != null) cursor.close();
        }
        return null;
    }

    private static Bitmap loadMatchingSibling(File audio, int target) {
        String filename = audio.getName();
        int dot = filename.lastIndexOf('.');
        String stem = dot > 0 ? filename.substring(0, dot) : filename;
        File parent = audio.getParentFile();
        if (parent == null || stem.isEmpty()) return null;
        for (String extension : new String[] { ".jpg", ".jpeg", ".png", ".webp" }) {
            Bitmap image = decodeFile(new File(parent, stem + extension), target);
            if (image != null) return image;
        }
        return null;
    }

    private static Bitmap decodeBytes(byte[] bytes, int target) {
        if (bytes == null || bytes.length == 0 || bytes.length > MAX_EMBEDDED_BYTES) return null;
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(bytes, 0, bytes.length, bounds);
        if (!validBounds(bounds)) return null;
        BitmapFactory.Options decode = decodeOptions(bounds, target);
        Bitmap image = BitmapFactory.decodeByteArray(bytes, 0, bytes.length, decode);
        return prepare(image, target);
    }

    private static Bitmap decodeFile(File file, int target) {
        if (file == null || !file.isFile() || !file.canRead() || file.length() <= 0 || file.length() > MAX_SIDE_CAR_BYTES) {
            return null;
        }
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(file.getAbsolutePath(), bounds);
        if (!validBounds(bounds)) return null;
        BitmapFactory.Options decode = decodeOptions(bounds, target);
        return prepare(BitmapFactory.decodeFile(file.getAbsolutePath(), decode), target);
    }

    private static BitmapFactory.Options decodeOptions(BitmapFactory.Options bounds, int target) {
        BitmapFactory.Options decode = new BitmapFactory.Options();
        decode.inSampleSize = 1;
        int side = Math.max(bounds.outWidth, bounds.outHeight);
        while (side / decode.inSampleSize > target && decode.inSampleSize < 128) decode.inSampleSize *= 2;
        decode.inPreferredConfig = Bitmap.Config.RGB_565;
        return decode;
    }

    private static boolean validBounds(BitmapFactory.Options options) {
        return options.outWidth >= 32 && options.outHeight >= 32 &&
            (long) options.outWidth * (long) options.outHeight <= 300_000_000L;
    }

    private static Bitmap prepare(Bitmap image, int target) {
        if (image == null) return null;
        Bitmap result = image;
        try {
            int side = Math.max(image.getWidth(), image.getHeight());
            if (side > target) {
                float scale = (float) target / (float) side;
                Bitmap scaled = Bitmap.createScaledBitmap(image,
                    Math.max(1, Math.round(image.getWidth() * scale)),
                    Math.max(1, Math.round(image.getHeight() * scale)), true);
                if (scaled != image) {
                    image.recycle();
                    result = scaled;
                }
            }
            if (result.getWidth() < 32 || result.getHeight() < 32 || CoverArtPlugin.isPlaceholder(result)) {
                result.recycle();
                return null;
            }
            return result;
        } catch (Exception ignored) {
            if (!image.isRecycled()) image.recycle();
            if (result != image && !result.isRecycled()) result.recycle();
            return null;
        }
    }

    private static File safeAudioFile(String path) {
        if (path == null || !path.startsWith("/")) return null;
        File file = new File(path);
        return file.isFile() && file.canRead() ? file : null;
    }

    private static boolean isInDownloads(File file) {
        File current = file.getParentFile();
        while (current != null) {
            String name = current.getName().toLowerCase(Locale.ROOT);
            if ("download".equals(name) || "downloads".equals(name)) return true;
            current = current.getParentFile();
        }
        return false;
    }

    private static boolean isPrivatePath(Context context, String path) {
        if (path == null || !path.startsWith("/")) return false;
        try {
            String candidate = new File(path).getCanonicalPath();
            File[] roots = new File[] {
                context.getFilesDir(), context.getCacheDir(), context.getNoBackupFilesDir(), context.getCodeCacheDir()
            };
            for (File root : roots) {
                String privateRoot = root.getCanonicalPath();
                if (candidate.equals(privateRoot) || candidate.startsWith(privateRoot + File.separator)) return true;
            }
            return false;
        } catch (Exception ignored) {
            return false;
        }
    }

    private static boolean hasAlbumCoverCandidate(File parent) {
        for (String name : new String[] { "cover.jpg", "cover.jpeg", "cover.png", "cover.webp",
            "folder.jpg", "folder.jpeg", "folder.png", "folder.webp" }) {
            File candidate = new File(parent, name);
            if (candidate.isFile() && candidate.canRead() && candidate.length() > 0 &&
                candidate.length() <= MAX_SIDE_CAR_BYTES) return true;
        }
        return false;
    }

    private static String normalize(String value) {
        if (value == null) return "";
        return Normalizer.normalize(value, Normalizer.Form.NFD)
            .replaceAll("\\p{M}+", "")
            .toLowerCase(Locale.ROOT)
            .replaceAll("[^\\p{L}\\p{N}]", "");
    }

    private static List<String> sources(String path, String contentUri) {
        List<String> sources = new ArrayList<>(2);
        if (contentUri != null && contentUri.startsWith("content://")) sources.add(contentUri);
        if (path != null && path.startsWith("/") && !sources.contains(path)) sources.add(path);
        return sources;
    }

    private static void setDataSource(Context context, MediaMetadataRetriever retriever, String source) throws Exception {
        if (source.startsWith("content://")) retriever.setDataSource(context, Uri.parse(source));
        else retriever.setDataSource(source);
    }

    private static String metadata(MediaMetadataRetriever retriever, int key) {
        String value = retriever.extractMetadata(key);
        if (value == null) return "";
        value = value.trim();
        return value.isEmpty() || "unknown".equalsIgnoreCase(value) || "<unknown>".equalsIgnoreCase(value)
            ? "" : value;
    }

    private static void release(MediaMetadataRetriever retriever) {
        try {
            retriever.release();
        } catch (Exception ignored) {
        }
    }
}
