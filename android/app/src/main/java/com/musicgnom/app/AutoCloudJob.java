package com.musicgnom.app;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import java.io.File;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import okhttp3.OkHttpClient;
import org.json.JSONArray;
import org.json.JSONObject;

/** Coalesce imports and let Android retry when connectivity returns. */
public final class AutoCloudJob extends JobService {
    private static final int JOB = 1401;
    private static final String PENDING = "ids";
    private static NextcloudClient running;
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences("nextcloud_queue", MODE_PRIVATE);
    }

    private static Set<String> pending(Context context) {
        return new HashSet<>(prefs(context).getStringSet(PENDING, Collections.emptySet()));
    }

    static synchronized void enqueue(Context context, JSONArray ids) {
        if (ids == null || ids.length() == 0 || !prefs(context).getBoolean("enabled", true) ||
            !new File(context.getNoBackupFilesDir(), "cloud-account").exists()) return;
        Set<String> queue = pending(context);
        for (int i = 0; i < ids.length(); i++) queue.add(ids.optString(i));
        prefs(context).edit().putStringSet(PENDING, queue).apply();
        schedule(context);
    }

    private static void schedule(Context context) {
        JobScheduler scheduler = context.getSystemService(JobScheduler.class);
        if (running != null || scheduler.getPendingJob(JOB) != null) return;
        scheduler.schedule(new JobInfo.Builder(JOB, new ComponentName(context, AutoCloudJob.class))
            .setPersisted(true).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
            .setMinimumLatency(6000).setBackoffCriteria(30000, JobInfo.BACKOFF_POLICY_EXPONENTIAL).build());
    }

    static synchronized void configure(Context context, boolean enabled) {
        context.getSystemService(JobScheduler.class).cancel(JOB);
        if (running != null) running.cancel();
        running = null;
        prefs(context).edit().clear().putBoolean("enabled", enabled).apply();
    }

    static synchronized void status(Context context, JSONObject result) throws Exception {
        int count = pending(context).size();
        if (count > 0) schedule(context);
        result.put("enabled", prefs(context).getBoolean("enabled", true));
        result.put("queued", count);
        result.put("syncing", running != null);
        result.put("lastSync", prefs(context).getLong("last", 0));
        result.put("problem", prefs(context).getString("problem", ""));
    }

    @Override public boolean onStartJob(JobParameters params) {
        if (!UserTerms.accepted(this)) return false;
        final Set<String> batch;
        final NextcloudClient client;
        synchronized (AutoCloudJob.class) {
            batch = pending(this);
            if (batch.isEmpty() || running != null) return false;
            client = new NextcloudClient(new OkHttpClient());
            running = client;
        }
        new Thread(() -> {
            String error = "";
            try {
                JSONObject session = new NextcloudAccount(this).read();
                client.check();
                client.use(session);
                JSONObject data = new JSONObject(LibraryStoragePlugin.readSavedLibraryJson(this));
                JSONArray tracks = data.getJSONArray("tracks");
                for (int i = 0; i < tracks.length(); i++) {
                    JSONObject row = tracks.getJSONObject(i);
                    row.put("extension", LibraryStoragePlugin.extractAudioExtension(row.optString("nativePath"), row.optString("title")));
                }
                CloudLibrary library = new CloudLibrary(client, getCacheDir(), new File(getFilesDir(), "imported_tracks"),
                    (upload, index, total) -> {});
                library.append(data, batch, row -> LibraryStoragePlugin.openTrackInputStream(
                    this, row.optString("nativePath"), row.optString("contentUri")));
            } catch (Exception ex) {
                error = ex instanceof NextcloudClient.Problem ? ex.getMessage() : "Проверьте сеть и доступ к Nextcloud.";
            }
            String problem = error;
            MAIN.post(() -> finish(params, client, batch, problem));
        }, "GnomMusic-Nextcloud").start();
        return true;
    }

    private void finish(JobParameters params, NextcloudClient client, Set<String> batch, String problem) {
        synchronized (AutoCloudJob.class) {
            if (running != client) return;
            running = null;
            Set<String> queue = pending(this);
            SharedPreferences.Editor editor = prefs(this).edit().putString("problem", problem);
            if (problem.isEmpty()) {
                queue.removeAll(batch);
                editor.putStringSet(PENDING, queue).putLong("last", System.currentTimeMillis());
            }
            editor.apply();
            jobFinished(params, !queue.isEmpty());
        }
    }

    @Override public boolean onStopJob(JobParameters params) {
        synchronized (AutoCloudJob.class) {
            if (running != null) running.cancel();
            running = null;
            return !pending(this).isEmpty();
        }
    }
}
