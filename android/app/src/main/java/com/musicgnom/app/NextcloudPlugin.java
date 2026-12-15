package com.musicgnom.app;

import android.content.Intent;
import android.net.Uri;
import java.io.File;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicReference;
import okhttp3.OkHttpClient;
import org.json.JSONArray;
import org.json.JSONObject;

public class NextcloudPlugin extends NativeFeature {
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final OkHttpClient http = new OkHttpClient();
    private final AtomicReference<NextcloudClient> current = new AtomicReference<>();

    private interface Task {
        void run(NextcloudClient client, NextcloudAccount account, ResultData result) throws Exception;
    }

    private void run(NativeCall call, Task task) {
        NextcloudClient client = new NextcloudClient(http);
        if (!current.compareAndSet(null, client)) {
            call.reject("Дождитесь окончания операции с облаком");
            return;
        }
        worker.execute(() -> {
            ResultData result = new ResultData();
            String error = null;
            try {
                task.run(client, new NextcloudAccount(getContext()), result);
            } catch (Exception ex) {
                if (client.cancelled) error = "Операция остановлена";
                else if (ex instanceof NextcloudClient.Problem) error = ex.getMessage();
                else if (ex instanceof org.json.JSONException) error = "Проверьте адрес Nextcloud и формат копии";
                else error = "Не удалось выполнить операцию. Проверьте адрес сервера, сеть и свободное место.";
            } finally { current.compareAndSet(client, null); }
            if (error == null) call.resolve(result);
            else call.reject(error);
        });
    }

    private void open(String url) {
        Intent browser = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
        browser.addCategory(Intent.CATEGORY_BROWSABLE);
        browser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        getContext().startActivity(browser);
    }

    public void signup(NativeCall call) {
        try {
            open("https://nextcloud.com/sign-up/");
            call.resolve();
        } catch (Exception ex) { call.reject("Нужен браузер для регистрации"); }
    }

    private void describe(JSONObject account, ResultData result) throws Exception {
        if (account == null) return;
        result.put("host", Uri.parse(account.getString("server")).getHost());
        result.put("server", account.getString("server"));
        result.put("user", account.getString("login"));
    }

    public void account(NativeCall call) {
        run(call, (client, store, result) -> describe(store.read(), result));
    }

    public void connect(NativeCall call) {
        run(call, (client, store, result) -> {
            JSONObject account = client.connect(call.getString("server", ""), this::open);
            client.check();
            AutoCloudJob.configure(getContext(), true);
            store.save(account);
            describe(account, result);
        });
    }

    public void logout(NativeCall call) {
        run(call, (client, store, result) -> {
            AutoCloudJob.configure(getContext(), false);
            boolean revoked = false;
            try {
                client.use(store.read());
                revoked = client.revoke();
            } catch (Exception ignored) {
                // Local sign-out must also work offline.
            } finally { store.clear(); }
            result.put("revoked", revoked);
        });
    }

    public void autoSave(NativeCall call) {
        try {
            if (call.getData().has("enabled")) AutoCloudJob.configure(getContext(), call.getBoolean("enabled", true));
            ResultData result = new ResultData();
            AutoCloudJob.status(getContext(), result);
            call.resolve(result);
        } catch (Exception ex) { call.reject("Не удалось проверить очередь Nextcloud"); }
    }

    private CloudLibrary library(NextcloudClient client, NextcloudAccount store) throws Exception {
        JSONObject session = store.read();
        if (session == null) throw new NextcloudClient.Problem("Войдите в Nextcloud");
        client.use(session);
        return new CloudLibrary(client, getContext().getCacheDir(), new File(getContext().getFilesDir(), "imported_tracks"),
            (upload, index, total) -> {
                ResultData event = new ResultData();
                event.put("upload", upload);
                event.put("index", index);
                event.put("total", total);
                notifyListeners("progress", event);
            });
    }

    public void inspect(NativeCall call) {
        run(call, (client, store, result) -> {
            CloudLibrary.Copy copy = library(client, store).inspect();
            result.put("etag", copy.etag);
            result.put("exists", copy.data != null);
            if (copy.data != null) {
                result.put("count", copy.data.getJSONArray("tracks").length());
                result.put("date", copy.data.getLong("updatedAt"));
            }
        });
    }

    public void backup(NativeCall call) {
        run(call, (client, store, result) -> {
            JSONObject data = new JSONObject(call.getString("json", ""));
            JSONArray tracks = data.getJSONArray("tracks");
            for (int i = 0; i < tracks.length(); i++) {
                JSONObject t = tracks.getJSONObject(i);
                t.put("extension", LibraryStoragePlugin.extractAudioExtension(t.optString("nativePath"), t.optString("title")));
            }
            int added = library(client, store).backup(data, call.getString("etag", ""),
                t -> LibraryStoragePlugin.openTrackInputStream(getContext(), t.optString("nativePath"), t.optString("contentUri")));
            result.put("count", tracks.length());
            result.put("uploaded", added);
        });
    }

    public void restore(NativeCall call) {
        run(call, (client, store, result) -> {
            JSONObject data = library(client, store).restore(call.getString("etag", ""));
            result.put("count", data.getJSONArray("tracks").length());
            result.put("json", data.toString());
        });
    }

    private void stop() {
        NextcloudClient client = current.get();
        if (client != null) client.cancel();
    }

    public void cancel(NativeCall call) { stop(); call.resolve(); }

    @Override protected void handleOnDestroy() {
        stop();
        worker.shutdownNow();
        super.handleOnDestroy();
    }
}
