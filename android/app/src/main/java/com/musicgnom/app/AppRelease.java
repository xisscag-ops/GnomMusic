package com.musicgnom.app;

import java.io.IOException;
import org.json.JSONArray;
import org.json.JSONObject;

final class AppRelease {
    private static final String REPO = "xisscag-ops/GnomMusic";
    static final String API = "https://api.github.com/repos/" + REPO + "/releases/latest";
    static final String API_ALL = "https://api.github.com/repos/" + REPO + "/releases?per_page=10";
    final String version, url, digest;
    final long size;

    private AppRelease(String version, String url, String digest, long size) {
        this.version = version;
        this.url = url;
        this.digest = digest;
        this.size = size;
    }

    static boolean refresh(String cached, long age, boolean force) {
        // Debounce repeated taps, but keep the longer interval for automatic checks.
        return cached == null || age < 0 || age >= (force ? 10000L : 900000L);
    }

    static boolean validFeed(String data, boolean preview) {
        try {
            JSONArray releases = preview ? new JSONArray(data) : new JSONArray().put(new JSONObject(data));
            for (int i = 0; i < releases.length(); i++) {
                JSONObject release = releases.optJSONObject(i);
                if (release != null && !release.optString("tag_name").isEmpty()
                    && release.optJSONArray("assets") != null) return true;
            }
        } catch (Exception ignored) {
            // Do not replace a usable cached feed with a proxy error page.
        }
        return false;
    }

    static boolean newer(String candidate, String installed) {
        if (!candidate.matches("[0-9]{1,6}(\\.[0-9]{1,6}){2}")) return false;
        String[] parts = candidate.split("\\."), current = installed.split("\\.");
        for (int i = 0; i < 3; i++) {
            int diff = Integer.parseInt(parts[i]) - Integer.parseInt(current[i]);
            if (diff != 0) return diff > 0;
        }
        return false;
    }

    static AppRelease parse(JSONObject release, String installed) throws Exception {
        return parse(release, installed, false, false);
    }

    static AppRelease parse(JSONObject release, String installed, boolean allowPrerelease, boolean compat) throws Exception {
        if (release.optBoolean("draft") || (!allowPrerelease && release.optBoolean("prerelease"))) return null;
        String version = release.getString("tag_name").replaceFirst("^v", "");
        if (!newer(version, installed)) return null;
        String file = "GnomMusic-" + version + (compat ? "-compat.apk" : ".apk");
        String url = "https://github.com/" + REPO + "/releases/download/v" + version + "/" + file;
        JSONArray assets = release.getJSONArray("assets");
        for (int i = 0; i < assets.length(); i++) {
            JSONObject asset = assets.getJSONObject(i);
            String hash = asset.optString("digest");
            long size = asset.optLong("size");
            if (file.equals(asset.optString("name")) && url.equals(asset.optString("browser_download_url"))
                && hash.matches("sha256:[0-9a-f]{64}") && size > 0 && size <= 100L * 1024 * 1024) {
                return new AppRelease(version, url, hash.substring(7), size);
            }
        }
        throw new IOException("Missing verified release asset");
    }

    static AppRelease parseList(JSONArray releases, String installed, boolean compat) {
        boolean includePre = installed != null && installed.startsWith("2.");
        AppRelease best = null;
        for (int i = 0; i < releases.length(); i++) {
            try {
                JSONObject item = releases.optJSONObject(i);
                if (item == null) continue;
                AppRelease cand = parse(item, installed, includePre, compat);
                if (cand != null && (best == null || newer(cand.version, best.version))) {
                    best = cand;
                }
            } catch (Exception ignored) {
            }
        }
        return best;
    }
}
