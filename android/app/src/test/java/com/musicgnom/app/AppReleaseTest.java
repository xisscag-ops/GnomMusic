package com.musicgnom.app;

import static org.junit.Assert.*;
import java.io.IOException;
import org.json.JSONObject;
import org.junit.Test;

public class AppReleaseTest {
    @Test public void checksRespectFreshCacheAndRejectInvalidResponses() {
        String list = "[{'tag_name':'v2.0.38','assets':[]}]";
        assertTrue(AppRelease.validFeed(list, true));
        assertFalse(AppRelease.validFeed(list, false));
        assertFalse(AppRelease.validFeed("<html>error</html>", true));
        assertFalse(AppRelease.validFeed("[]", true));
        assertFalse(AppRelease.refresh(list, 5000, true));
        assertTrue(AppRelease.refresh(list, 10000, true));
        assertFalse(AppRelease.refresh(list, 10000, false));
        assertTrue(AppRelease.refresh(null, 0, false));
        assertTrue(AppRelease.refresh(list, -1, false));
    }

    @Test public void stableVersionsOnly() {
        assertTrue(AppRelease.newer("1.10.0", "1.9.9"));
        assertFalse(AppRelease.newer("1.5.0", "1.5.0"));
        assertFalse(AppRelease.newer("1.4.1", "1.5.0"));
        assertFalse(AppRelease.newer("2.0.0-beta", "1.5.0"));
    }

    @Test public void onlyOfficialVerifiedApk() throws Exception {
        JSONObject data = new JSONObject("{'tag_name':'v1.5.1','assets':[{'name':'GnomMusic-1.5.1.apk',"
            + "'size':123,'digest':'sha256:" + "a".repeat(64) + "',"
            + "'browser_download_url':'https://github.com/xisscag-ops/GnomMusic/releases/download/v1.5.1/GnomMusic-1.5.1.apk'}]}");
        assertEquals("1.5.1", AppRelease.parse(data, "1.5.0").version);
        assertNull(AppRelease.parse(data, "1.5.1"));
        assertNull(AppRelease.parse(data.put("prerelease", true), "1.5.0"));
        data.put("prerelease", false);
        data.getJSONArray("assets").getJSONObject(0).put("browser_download_url", "https://example.com/other.apk");
        assertThrows(IOException.class, () -> AppRelease.parse(data, "1.5.0"));
    }
}
