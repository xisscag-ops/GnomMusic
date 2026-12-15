package com.musicgnom.app;

import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.provider.Settings;
import androidx.core.content.FileProvider;
import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;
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

@CapacitorPlugin(name = "AppUpdates")
public class AppUpdatesPlugin extends Plugin {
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

    @PluginMethod public void check(PluginCall call) {
        worker.execute(() -> {
            try {
                String current = installed().versionName;
                android.content.SharedPreferences prefs = getContext().getSharedPreferences("app_updates", 0);
                String cached = prefs.getString("latest", null);
                long age = System.currentTimeMillis() - prefs.getLong("time", 0);
                boolean refresh = call.getBoolean("force", false) || cached == null || age < 0 || age > 21600000;
                String data = cached;
                if (refresh) {
                    try (Response response = request(AppRelease.API).execute()) {
                        if (!response.isSuccessful()) throw new IOException();
                        data = response.body().string();
                    } catch (IOException e) {
                        if (cached == null || call.getBoolean("force", false)) throw e;
                        data = cached;
                        refresh = false;
                    }
                }
                release = AppRelease.parse(new JSONObject(data), current);
                if (refresh) prefs.edit().putString("latest", data).putLong("time", System.currentTimeMillis()).apply();
                JSObject result = new JSObject();
                result.put("installed", current);
                if (release != null) {
                    result.put("version", release.version);
                    result.put("size", release.size);
                    result.put("ready", verified(apk()));
                } else apk().delete();
                call.resolve(result);
            } catch (Exception e) { call.reject("Не удалось проверить обновления. Попробуйте позже."); }
        });
    }

    @PluginMethod public void download(PluginCall call) {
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
                                JSObject event = new JSObject();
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

    @PluginMethod public void cancel(PluginCall call) {
        Call active = transfer;
        if (active != null) active.cancel();
        call.resolve();
    }

    @PluginMethod public void install(PluginCall call) {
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
                JSObject result = new JSObject();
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
