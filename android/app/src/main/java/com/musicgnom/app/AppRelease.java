package com.musicgnom.app;

import java.io.IOException;
import org.json.JSONArray;
import org.json.JSONObject;

final class AppRelease {
    static final String API = "https://api.github.com/repos/GnomJioff/GnomMusic/releases/latest";
    final String version, url, digest;
    final long size;

    private AppRelease(String version, String url, String digest, long size) {
        this.version = version;
        this.url = url;
        this.digest = digest;
        this.size = size;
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
        if (release.optBoolean("draft") || release.optBoolean("prerelease")) return null;
        String version = release.getString("tag_name").replaceFirst("^v", "");
        if (!newer(version, installed)) return null;
        String file = "GnomMusic-" + version + ".apk";
        String url = "https://github.com/GnomJioff/GnomMusic/releases/download/v" + version + "/" + file;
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
}
