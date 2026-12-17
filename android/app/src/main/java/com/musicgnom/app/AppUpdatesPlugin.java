package com.musicgnom.app;

import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.provider.Settings;
import androidx.core.content.FileProvider;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import okhttp3.Call;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okio.ByteString;
import org.json.JSONObject;

public class AppUpdatesPlugin extends NativeFeature {
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final OkHttpClient http = new OkHttpClient.Builder().followSslRedirects(false).build();
    private AppRelease release;
    private volatile Call transfer;

    private File apk() { return new File(getContext().getCacheDir(), "GnomMusic-update.apk"); }

    private Call request(String url) {
        return http.newCall(new Request.Builder().url(url).header("User-Agent", "GnomMusic Android").build());
    }

    private PackageInfo installed() throws Exception {
        return getContext().getPackageManager().getPackageInfo(getContext().getPackageName(), PackageManager.GET_SIGNATURES);
    }

    private boolean verified(File file) throws Exception {
        if (release == null || !file.isFile() || file.length() != release.size) return false;
        MessageDigest hash = MessageDigest.getInstance("SHA-256");
        try (InputStream input = new FileInputStream(file)) {
            byte[] buffer = new byte[65536];
            int n;
            while ((n = input.read(buffer)) != -1) hash.update(buffer, 0, n);
        }
        if (!release.digest.equals(ByteString.of(hash.digest()).hex())) return false;
        PackageInfo local = installed();
        PackageInfo next = getContext().getPackageManager().getPackageArchiveInfo(file.getPath(), PackageManager.GET_SIGNATURES);
        return next != null && local.packageName.equals(next.packageName) && release.version.equals(next.versionName)
            && next.versionCode > local.versionCode && local.signatures != null && local.signatures.length > 0
            && Arrays.equals(local.signatures, next.signatures);
    }

    public void check(NativeCall call) {
        worker.execute(() -> {
            try {
                PackageInfo local = installed();
                String current = local.versionName;
                boolean compat = local.signatures != null && local.signatures.length == 1
                    && "b30f38bb00dc2d7cb3f7adecdf5ff6f30d6cc9d94cf5236ebfec20bd5848e112".equals(
                        ByteString.of(local.signatures[0].toByteArray()).sha256().hex());
                android.content.SharedPreferences prefs = getContext().getSharedPreferences("app_updates", 0);
                boolean preview = current != null && current.startsWith("2.");
                String endpoint = preview ? AppRelease.API_ALL : AppRelease.API;
                String cached = prefs.getString("latest", null);
                if (cached != null && !AppRelease.validFeed(cached, preview)) cached = null;
                long age = System.currentTimeMillis() - prefs.getLong("time", 0);
                String data = cached;
                String warning = "";
                if (AppRelease.refresh(cached, age, call.getBoolean("force", false))) {
                    String tag = cached == null ? null : prefs.getString("etag", null);
                    Request.Builder builder = new Request.Builder().url(endpoint)
                        .header("User-Agent", "GnomMusic Android");
                    if (tag != null) builder.header("If-None-Match", tag);
                    for (int attempt = 0; attempt < 2; attempt++) {
                        if (attempt > 0) Thread.sleep(650);
                        try (Response response = http.newCall(builder.build()).execute()) {
                            int code = response.code();
                            if (code == 403 || code == 429) {
                                warning = "GitHub ограничил запросы. Повторите позже";
                                break;
                            }
                            if (code == 304 && cached != null) {
                                data = cached;
                            } else if (response.isSuccessful() && response.body() != null) {
                                data = response.body().string();
                                if (!AppRelease.validFeed(data, preview)) throw new IOException();
                                tag = response.header("ETag");
                            } else {
                                warning = "GitHub ответил с ошибкой " + code;
                                if (code >= 500 || code == 408) continue;
                                break;
                            }
                            prefs.edit().putString("latest", data).putString("etag", tag)
                                .putLong("time", System.currentTimeMillis()).apply();
                            warning = "";
                            break;
                        } catch (IOException e) {
                            warning = "Нет ответа от GitHub. Проверьте подключение";
                        }
                    }
                    if (!warning.isEmpty()) {
                        if (cached == null) {
                            call.reject(warning);
                            return;
                        }
                        data = cached;
                    }
                }
                release = preview ? AppRelease.parseList(new org.json.JSONArray(data), current, compat)
                    : AppRelease.parse(new JSONObject(data), current, false, compat);
                ResultData result = new ResultData();
                result.put("installed", current);
                result.put("warning", warning);
                if (release != null) {
                    result.put("version", release.version);
                    result.put("size", release.size);
                    result.put("ready", verified(apk()));
                } else apk().delete();
                call.resolve(result);
            } catch (Exception e) { call.reject("Не удалось проверить обновления. Попробуйте позже."); }
        });
    }

    public void download(NativeCall call) {
        worker.execute(() -> {
            File temp = new File(getContext().getCacheDir(), "GnomMusic-part.apk");
            try {
                if (release == null) throw new IOException();
                transfer = request(release.url);
                try (Response response = transfer.execute()) {
                    if (!response.isSuccessful()) throw new IOException();
                    try (InputStream in = response.body().byteStream(); FileOutputStream out = new FileOutputStream(temp)) {
                        byte[] buffer = new byte[65536];
                        long bytes = 0;
                        int n, last = -1;
                        while ((n = in.read(buffer)) != -1) {
                            bytes += n;
                            if (bytes > release.size || transfer.isCanceled()) throw new IOException();
                            out.write(buffer, 0, n);
                            int percent = (int) (bytes * 100 / release.size);
                            if (percent != last) {
                                ResultData event = new ResultData();
                                event.put("percent", percent);
                                notifyListeners("progress", event);
                                last = percent;
                            }
                        }
                    }
                }
                if (!verified(temp)) {
                    call.reject("APK не прошёл проверку файла или подписи.");
                    return;
                }
                if (transfer.isCanceled() || !temp.renameTo(apk())) throw new IOException();
                call.resolve();
            } catch (Exception e) {
                call.reject(transfer != null && transfer.isCanceled() ? "Загрузка отменена" : "Не удалось скачать APK");
            } finally { transfer = null; temp.delete(); }
        });
    }

    public void cancel(NativeCall call) {
        Call active = transfer;
        if (active != null) active.cancel();
        call.resolve();
    }

    public void install(NativeCall call) {
        worker.execute(() -> {
            try {
                if (!verified(apk())) {
                    call.reject("Скачайте обновление заново", "MISSING");
                    return;
                }
                boolean permission = !getContext().getPackageManager().canRequestPackageInstalls();
                Intent intent;
                if (permission) {
                    intent = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:" + getContext().getPackageName()));
                } else {
                    Uri uri = FileProvider.getUriForFile(getContext(), getContext().getPackageName() + ".fileprovider", apk());
                    intent = new Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                }
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                getContext().startActivity(intent);
                ResultData result = new ResultData();
                result.put("permission", permission);
                call.resolve(result);
            } catch (Exception e) { call.reject("Не удалось открыть установщик Android"); }
        });
    }

    @Override protected void handleOnDestroy() {
        Call active = transfer;
        if (active != null) active.cancel();
        worker.shutdownNow();
        super.handleOnDestroy();
    }
}
