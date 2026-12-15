package com.musicgnom.app;

import android.media.MediaMetadataRetriever;
import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;
import java.io.File;
import java.io.IOException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicReference;

@CapacitorPlugin(name = "MusicDownloads")
public class MusicDownloadsPlugin extends Plugin {
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final AtomicReference<AudiusDownload> current = new AtomicReference<>();

    @PluginMethod
    public void cancel(PluginCall call) {
        AudiusDownload task = current.get();
        if (task != null) task.cancel();
        call.resolve();
    }

    private String extension(String mime) throws IOException {
        if (mime != null) switch (mime) {
            case "audio/mpeg": return "mp3";
            case "audio/vnd.wave": case "audio/x-wav": case "audio/wav": case "audio/wave": return "wav";
            case "audio/flac": case "audio/x-flac": return "flac";
            case "audio/mp4": case "audio/x-m4a": return "m4a";
            case "audio/ogg": case "application/ogg": return "ogg";
            case "audio/aac": return "aac";
        }
        throw new IOException("Формат не поддерживается");
    }

    @PluginMethod
    public void download(PluginCall call) {
        String id = call.getString("id", "");
        AudiusDownload job = new AudiusDownload();
        if (!current.compareAndSet(null, job)) {
            call.reject("Дождитесь завершения загрузки");
            return;
        }
        worker.execute(() -> {
            File temp = null;
            JSObject result = new JSObject();
            String error = null;
            try {
                File dir = new File(getContext().getFilesDir(), "imported_tracks");
                if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("Не удалось создать папку");
                temp = File.createTempFile("audio-", ".part", dir);
                job.copy(id, temp, (bytes, total) -> {
                    JSObject progress = new JSObject();
                    progress.put("id", id);
                    progress.put("bytes", bytes);
                    progress.put("total", total);
                    notifyListeners("progress", progress);
                });
                MediaMetadataRetriever reader = new MediaMetadataRetriever();
                String ext;
                long duration;
                try {
                    reader.setDataSource(temp.getAbsolutePath());
                    ext = extension(reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_MIMETYPE));
                    duration = Long.parseLong(reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION));
                    if (duration <= 0) throw new IOException("Пустая запись");
                } finally {
                    reader.release();
                }
                job.check();
                File target = new File(dir, "audius-" + id + "." + ext);
                if (!temp.renameTo(target)) throw new IOException("Не удалось сохранить файл");
                result.put("path", target.getAbsolutePath());
                result.put("durationMs", duration);
            } catch (Exception ex) {
                error = ex instanceof IOException && ex.getMessage() != null && ex.getMessage().matches("^[А-ЯЁ].*")
                    ? ex.getMessage() : "Не удалось загрузить аудио";
            } finally {
                if (temp != null) temp.delete();
                current.compareAndSet(job, null);
            }
            if (error == null) call.resolve(result);
            else call.reject(error);
        });
    }

    @Override protected void handleOnDestroy() {
        AudiusDownload task = current.get();
        if (task != null) task.cancel();
        worker.shutdownNow();
        super.handleOnDestroy();
    }
}
