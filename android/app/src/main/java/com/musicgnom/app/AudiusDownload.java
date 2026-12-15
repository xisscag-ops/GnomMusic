package com.musicgnom.app;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.CancellationException;

final class AudiusDownload {
    private static final long LIMIT = 200L * 1024 * 1024;
    private volatile boolean cancelled;
    private volatile HttpURLConnection connection;

    interface Progress {
        void report(long bytes, long total);
    }

    void cancel() {
        cancelled = true;
        HttpURLConnection active = connection;
        if (active != null) active.disconnect();
    }

    void check() {
        if (cancelled || Thread.currentThread().isInterrupted()) throw new CancellationException();
    }

    private static final String USER_AGENT = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36";

    void copy(String id, File temp, Progress progress) throws IOException {
        if (!id.matches("[A-Za-z0-9]{3,30}")) throw new IOException("Некорректный трек");
        // Request the artist-enabled original. Never substitute the streaming endpoint.
        copyFrom(new URL("https://api.audius.co/v1/tracks/" + id + "/download"), temp, progress);
    }

    void copyArchive(String rawUrl, File temp, Progress progress) throws IOException {
        URL parsed = new URL(rawUrl);
        String host = parsed.getHost() == null ? "" : parsed.getHost().toLowerCase(java.util.Locale.ROOT);
        String path = parsed.getPath() == null ? "" : parsed.getPath();
        boolean allowed = ("archive.org".equals(host) && path.startsWith("/download/"))
            || ("ccmixter.org".equals(host) && path.startsWith("/content/"))
            || (host.endsWith(".storage.jamendo.com") || "storage.jamendo.com".equals(host))
            || ("upload.wikimedia.org".equals(host) && path.startsWith("/wikipedia/"));
        if (!"https".equals(parsed.getProtocol()) || !allowed) {
            throw new IOException("Недопустимый адрес файла");
        }
        copyFrom(parsed, temp, progress);
    }

    private void copyFrom(URL url, File temp, Progress progress) throws IOException {
        for (int hop = 0; hop < 6; hop++) {
            check();
            if (!"https".equals(url.getProtocol()) || url.getUserInfo() != null || url.getPort() != -1) {
                throw new IOException("Недопустимый адрес файла");
            }
            HttpURLConnection conn = (HttpURLConnection) url.openConnection();
            connection = conn;
            try {
                check();
                conn.setInstanceFollowRedirects(false);
                conn.setConnectTimeout(12000);
                conn.setReadTimeout(20000);
                conn.setRequestProperty("User-Agent", USER_AGENT);
                conn.setRequestProperty("Accept", "*/*");
                conn.setRequestProperty("Accept-Encoding", "identity");
                int code = conn.getResponseCode();
                if (code >= 300 && code < 400 && conn.getHeaderField("Location") != null) {
                    url = new URL(url, conn.getHeaderField("Location"));
                    continue;
                }
                if (code != 200) throw new IOException("Скачивание недоступно (HTTP " + code + ")");
                long total = conn.getContentLengthLong();
                long room = temp.getParentFile().getUsableSpace() - 10L * 1024 * 1024;
                if (total > LIMIT) throw new IOException("Файл больше 200 МБ");
                if (room <= 0 || total > room) throw new IOException("Недостаточно места");
                try (InputStream input = conn.getInputStream(); FileOutputStream out = new FileOutputStream(temp)) {
                    byte[] buffer = new byte[65536];
                    long bytes = 0, last = 0;
                    int count;
                    while ((count = input.read(buffer)) != -1) {
                        check();
                        bytes += count;
                        if (bytes > LIMIT || bytes > room) throw new IOException("Файл слишком большой");
                        out.write(buffer, 0, count);
                        long now = System.nanoTime();
                        if (now - last >= 250000000L) {
                            progress.report(bytes, total);
                            last = now;
                        }
                    }
                    check();
                    if (bytes == 0 || (total >= 0 && bytes != total)) throw new IOException("Неполный файл");
                    return;
                }
            } finally {
                connection = null;
                conn.disconnect();
            }
        }
        throw new IOException("Источник не ответил");
    }
}
