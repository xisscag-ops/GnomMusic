package com.musicgnom.app;

import static com.musicgnom.app.NextcloudClient.Problem;
import static java.nio.charset.StandardCharsets.UTF_8;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.HashSet;
import okhttp3.MediaType;
import okhttp3.RequestBody;
import okhttp3.Response;
import okio.ByteString;
import org.json.JSONArray;
import org.json.JSONObject;

/** Audio is immutable. Publish the new manifest last, conditional on the copy the user saw. */
final class CloudLibrary {
    private static final String MANIFEST = "library-v1.json";
    private static final int MAX_JSON = 16 * 1024 * 1024;
    private static final long RESERVE = 12L * 1024 * 1024;
    private static final MediaType AUDIO = MediaType.get("application/octet-stream");
    private static final MediaType JSON = MediaType.get("application/json");
    private final NextcloudClient client;
    private final File cache, tracks;
    private final Progress progress;
    private final byte[] buffer = new byte[65536];

    interface Progress { void report(boolean upload, int index, int total); }
    interface Source { InputStream open(JSONObject track) throws Exception; }

    CloudLibrary(NextcloudClient client, File cache, File tracks, Progress progress) {
        this.client = client;
        this.cache = cache;
        this.tracks = tracks;
        this.progress = progress;
    }

    static final class Copy {
        final JSONObject data;
        final String etag;
        Copy(JSONObject data, String etag) { this.data = data; this.etag = etag; }
    }

    Copy inspect() throws Exception {
        try (Response response = client.get(MANIFEST)) {
            if (response.code() == 404) return new Copy(null, "");
            JSONObject data = client.readJson(response, MAX_JSON);
            String etag = response.header("ETag");
            if (etag == null || etag.isEmpty()) throw new Problem("Сервер не сообщил версию копии");
            if (data.optInt("cloudVersion") != 1 || data.getJSONArray("tracks").length() == 0 ||
                data.optJSONArray("playlists") == null || data.optJSONObject("settings") == null) {
                throw new Problem("Неподдерживаемая копия Nextcloud");
            }
            return new Copy(data, etag);
        }
    }

    private String digest(InputStream input, File target, long expected) throws Exception {
        MessageDigest sha = MessageDigest.getInstance("SHA-256");
        long count = 0, available = target == null ? Long.MAX_VALUE : target.getParentFile().getUsableSpace() - RESERVE;
        try (FileOutputStream output = target == null ? null : new FileOutputStream(target)) {
            int n;
            while ((n = input.read(buffer)) != -1) {
                client.check();
                count += n;
                if (count > available) throw new Problem("Недостаточно места на телефоне");
                if (expected >= 0 && count > expected) throw new Problem("Неверный размер записи в облаке");
                sha.update(buffer, 0, n);
                if (output != null) output.write(buffer, 0, n);
            }
        }
        if (count == 0 || (expected >= 0 && count != expected)) throw new Problem("Запись прочитана не полностью");
        return ByteString.of(sha.digest()).hex();
    }

    int backup(JSONObject data, String etag, Source source) throws Exception {
        return write(data, etag, source, null, null);
    }

    // Only the explicit manual backup may replace an existing library.
    int append(JSONObject data, Set<String> added, Source source) throws Exception {
        Copy remote = inspect();
        return write(data, remote.etag, source, remote.data, added);
    }

    private int write(JSONObject data, String etag, Source source, JSONObject previous, Set<String> added) throws Exception {
        JSONArray rows = data.getJSONArray("tracks");
        if (rows.length() == 0 && added != null) return 0;
        if (rows.length() == 0) throw new Problem("Нет треков для сохранения");
        if (etag.isEmpty()) client.mkdir();
        Map<String,String> keys = new HashMap<>();
        JSONArray output = new JSONArray();
        Map<String,String> known = new HashMap<>();
        if (previous != null) {
            JSONArray old = previous.getJSONArray("tracks");
            for (int i = 0; i < old.length(); i++) {
                JSONObject track = old.getJSONObject(i);
                known.put(track.getString("id"), track.getString("importKey"));
            }
        }
        int uploaded = 0;
        for (int i = 0; i < rows.length(); i++) {
            client.check();
            progress.report(true, i + 1, rows.length());
            JSONObject row = rows.getJSONObject(i);
            if (added != null) {
                String id = row.getString("id");
                if (known.containsKey(id)) {
                    keys.put(row.getString("importKey"), known.get(id));
                    continue;
                }
                if (previous != null && !added.contains(id)) continue;
                if (row.optBoolean("isBlobStored")) continue;
            }
            String ext = row.optString("extension", ".mp3");
            if (!ext.matches("\\.(mp3|wav|ogg|flac|m4a|aac|opus|mp4|webm)")) throw new Problem("Неизвестный формат трека");
            File temp = File.createTempFile("nextcloud-", ".part", cache);
            try {
                String hash;
                try (InputStream input = source.open(row)) {
                    if (input == null) throw new Problem("Не удалось открыть «" + row.optString("title") +
                        "». Проверьте доступ к аудио. Копия не обновлена.");
                    hash = digest(input, temp, -1);
                }
                String name = hash + ext;
                if (!client.exists(name, temp.length())) {
                    client.put(name, RequestBody.create(AUDIO, temp), "");
                    uploaded++;
                }
                String key = previous == null ? "cloud-" + i + "-" + hash : "cloud-" + java.util.UUID.randomUUID();
                keys.put(row.getString("importKey"), key);
                row.put("importKey", key).put("cloudFile", name).put("size", temp.length());
                row.remove("nativePath");
                row.remove("contentUri");
                row.remove("extension");
                output.put(row);
            } finally { temp.delete(); }
        }
        if (output.length() == 0) return 0;
        data.put("tracks", output);
        data.put("activeTrackKey", keys.get(data.optString("activeTrackKey")));
        data.put("cloudVersion", 1).put("deletedMp3Keys", new JSONArray()).put("renamedTitles", new JSONObject());
        JSONArray lists = data.getJSONArray("playlists");
        for (int i = 0; i < lists.length(); i++) {
            JSONObject list = lists.getJSONObject(i);
            JSONArray original = list.getJSONArray("trackKeys"), mapped = new JSONArray();
            for (int j = 0; j < original.length(); j++) {
                String key = keys.get(original.getString(j));
                if (key != null) mapped.put(key);
            }
            list.put("trackKeys", mapped);
        }
        if (previous != null) {
            JSONArray old = previous.getJSONArray("tracks");
            for (int i = 0; i < old.length(); i++) output.put(old.get(i));
            previous.put("tracks", output).put("updatedAt", data.getLong("updatedAt"));
            JSONArray originals = previous.getJSONArray("playlists");
            Map<String,JSONObject> byId = new HashMap<>();
            for (int i = 0; i < originals.length(); i++) {
                JSONObject list = originals.getJSONObject(i);
                byId.put(list.optString("id"), list);
            }
            for (int i = 0; i < lists.length(); i++) {
                JSONObject list = lists.getJSONObject(i);
                JSONArray incoming = list.getJSONArray("trackKeys");
                JSONObject existing = byId.get(list.optString("id"));
                if (existing == null) {
                    if (incoming.length() > 0) originals.put(list);
                    continue;
                }
                JSONArray members = existing.getJSONArray("trackKeys");
                Set<String> seen = new HashSet<>();
                for (int k = 0; k < members.length(); k++) seen.add(members.getString(k));
                for (int k = 0; k < incoming.length(); k++) {
                    String key = incoming.getString(k);
                    if (seen.add(key)) members.put(key);
                }
            }
            data = previous;
        }
        byte[] manifest = data.toString().getBytes(UTF_8);
        if (manifest.length > MAX_JSON) throw new Problem("Список медиатеки превышает 16 МБ");
        client.check();
        client.put(MANIFEST, RequestBody.create(JSON, manifest), etag);
        return uploaded;
    }

    JSONObject restore(String etag) throws Exception {
        Copy copy = inspect();
        if (copy.data == null || !copy.etag.equals(etag)) throw new Problem("Копия изменилась. Выберите восстановление заново.");
        JSONArray rows = copy.data.getJSONArray("tracks");
        if (!tracks.isDirectory() && !tracks.mkdirs()) throw new Problem("Не удалось создать папку");
        List<File> created = new ArrayList<>();
        boolean complete = false;
        try {
            for (int i = 0; i < rows.length(); i++) {
                client.check();
                progress.report(false, i + 1, rows.length());
                JSONObject row = rows.getJSONObject(i);
                String name = row.getString("cloudFile");
                long size = row.getLong("size");
                if (!name.matches("[0-9a-f]{64}\\.(mp3|wav|ogg|flac|m4a|aac|opus|mp4|webm)") || size <= 0) {
                    throw new Problem("Некорректный трек в облачной копии");
                }
                String hash = name.substring(0, 64);
                File target = new File(tracks, "cloud-" + i + "-" + name);
                boolean cached = false;
                if (target.isFile() && target.length() == size) {
                    try (InputStream in = new FileInputStream(target)) {
                        cached = hash.equals(digest(in, null, size));
                    }
                }
                if (!cached) {
                    if (size > tracks.getUsableSpace() - RESERVE) throw new Problem("Недостаточно места на телефоне");
                    File temp = File.createTempFile("nextcloud-", ".part", tracks);
                    try (Response response = client.get(name)) {
                        NextcloudClient.requireSuccess(response);
                        if (!hash.equals(digest(response.body().byteStream(), temp, size))) {
                            throw new Problem("Запись повреждена. Восстановление отменено.");
                        }
                        client.check();
                        if (!temp.renameTo(target)) throw new Problem("Ошибка записи на телефон");
                        created.add(target);
                    } finally { temp.delete(); }
                }
                row.put("nativePath", target.getAbsolutePath()).put("contentUri", "").put("isBlobStored", false);
                row.remove("size");
                row.remove("cloudFile");
            }
            client.check();
            complete = true;
            return copy.data;
        } finally {
            if (!complete) for (File file : created) file.delete();
        }
    }
}
