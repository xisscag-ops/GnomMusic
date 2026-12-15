package com.musicgnom.app;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.Assert.*;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.Map;
import okhttp3.Interceptor;
import okhttp3.OkHttpClient;
import okhttp3.Protocol;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;
import okio.Buffer;
import org.json.JSONObject;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class CloudLibraryTest {
    @Rule public TemporaryFolder temp = new TemporaryFolder();
    private final Map<String,byte[]> files = new HashMap<>();
    private int revision;
    private static final String MANIFEST = "library-v1.json";
    private static final byte[] SONG = { 9, 8, 7, 6 };

    private Response respond(Interceptor.Chain chain) throws IOException {
        Request request = chain.request();
        String path = request.url().encodedPath();
        String name = path.substring(path.lastIndexOf('/') + 1);
        Response.Builder response = new Response.Builder().request(request).protocol(Protocol.HTTP_1_1).message("fixture");
        int status = 200;
        byte[] body = new byte[0];
        if (path.endsWith("login/v2")) {
            body = "{'login':'/approve','poll':{'endpoint':'/poll','token':'test'}}".getBytes(UTF_8);
        } else if (path.equals("/poll")) {
            body = "{'server':'https://example.org','loginName':'test@example.org','appPassword':'fixture'}".getBytes(UTF_8);
        } else if (path.contains("/cloud/user")) {
            body = "{'ocs':{'data':{'id':'user1'}}}".getBytes(UTF_8);
        } else {
            assertNotNull(request.header("Authorization"));
            assertTrue(path.startsWith("/remote.php/dav/files/user1/GnomMusic/"));
            switch (request.method()) {
                case "MKCOL": status = 201; break;
                case "PUT":
                    if (files.containsKey(name) && !tag().equals(request.header("If-Match"))) {
                        status = 412;
                        break;
                    }
                    Buffer buffer = new Buffer();
                    request.body().writeTo(buffer);
                    files.put(name, buffer.readByteArray());
                    if (name.equals(MANIFEST)) revision++;
                    break;
                case "GET": case "HEAD":
                    if (!files.containsKey(name)) status = 404;
                    else {
                        body = files.get(name);
                        response.header("Content-Length", String.valueOf(body.length)).header("ETag", tag());
                    }
                    break;
                default: fail(request.method());
            }
        }
        return response.code(status).body(ResponseBody.create(null, body)).build();
    }

    private String tag() { return "\"" + revision + "\""; }

    private JSONObject snapshot() throws Exception {
        return new JSONObject("{'tracks':[{'id':'t1','importKey':'local','nativePath':'/test.mp3','title':'Song'}],"
            + "'playlists':[{'trackKeys':['local']}],'activeTrackKey':'local','settings':{'appearance':'plain'},'updatedAt':123}");
    }

    private NextcloudClient client() throws Exception {
        NextcloudClient client = new NextcloudClient(new OkHttpClient.Builder().addInterceptor(this::respond).build());
        client.use(new JSONObject("{'server':'https://example.org','login':'test','password':'fixture','uid':'user1'}"));
        return client;
    }

    @Test public void loginUsesAccountIdAndBrowser() throws Exception {
        NextcloudClient client = new NextcloudClient(new OkHttpClient.Builder().addInterceptor(this::respond).build());
        JSONObject session = client.connect("example.org", url -> assertEquals("https://example.org/approve", url));
        assertEquals("user1", session.getString("uid"));
        assertEquals("test@example.org", session.getString("login"));
        assertThrows(NextcloudClient.Problem.class, () -> client.connect("http://example.org", url -> fail()));
    }

    @Test public void roundTripSkipsUploadedAudioAndGuardsAgainstConflictingUpdates() throws Exception {
        File restored = temp.newFolder();
        CloudLibrary library = new CloudLibrary(client(), temp.newFolder(), restored, (u,i,n) -> {});
        CloudLibrary.Source source = row -> new ByteArrayInputStream(SONG);
        assertNull(library.inspect().data);
        assertEquals(1, library.backup(snapshot(), "", source));
        String oldTag = library.inspect().etag;
        assertFalse(new String(files.get(MANIFEST), UTF_8).contains("/test.mp3"));
        assertEquals(0, library.backup(snapshot(), oldTag, source));
        assertThrows(NextcloudClient.Problem.class, () -> library.backup(snapshot(), oldTag, source));
        assertThrows(NextcloudClient.Problem.class, () -> library.restore(oldTag));
        JSONObject data = library.restore(library.inspect().etag);
        JSONObject row = data.getJSONArray("tracks").getJSONObject(0);
        assertEquals(row.getString("importKey"), data.getString("activeTrackKey"));
        assertEquals(row.getString("importKey"), data.getJSONArray("playlists").getJSONObject(0).getJSONArray("trackKeys").getString(0));
        assertArrayEquals(SONG, Files.readAllBytes(new File(row.getString("nativePath")).toPath()));
        assertEquals("plain", data.getJSONObject("settings").getString("appearance"));
    }

    @Test public void autoSaveOnlyReadsNewSongsAndKeepsRemoteTracks() throws Exception {
        CloudLibrary library = new CloudLibrary(client(), temp.newFolder(), temp.newFolder(), (u,i,n) -> {});
        java.util.Set<String> ids = java.util.Collections.singleton("t1");
        assertEquals(1, library.append(snapshot(), ids, row -> new ByteArrayInputStream(SONG)));
        JSONObject next = snapshot();
        next.getJSONArray("tracks").getJSONObject(0).put("id", "t2");
        assertEquals(1, library.append(next, java.util.Collections.singleton("t2"),
            row -> new ByteArrayInputStream(new byte[]{1,2,3})));
        assertEquals(0, library.append(snapshot(), ids, row -> { throw new AssertionError("Reopened existing file"); }));
        JSONObject copy = library.restore(tag());
        assertEquals(2, copy.getJSONArray("tracks").length());
        assertEquals(2, copy.getJSONArray("playlists").getJSONObject(0).getJSONArray("trackKeys").length());
        assertEquals(2, revision);
    }

    @Test public void missingFileCorruptionAndCancellationDoNotPublishOrRestorePartialCopy() throws Exception {
        NextcloudClient client = client();
        File dir = temp.newFolder();
        CloudLibrary library = new CloudLibrary(client, temp.newFolder(), dir, (u,i,n) -> {});
        library.backup(snapshot(), "", row -> new ByteArrayInputStream(SONG));
        assertThrows(NextcloudClient.Problem.class, () -> library.backup(snapshot(), tag(), row -> null));
        assertEquals(1, revision);
        for (String key : files.keySet()) if (!key.equals(MANIFEST)) files.put(key, new byte[SONG.length]);
        assertThrows(NextcloudClient.Problem.class, () -> library.restore(tag()));
        assertEquals(0, dir.list().length);
        client.cancel();
        assertThrows(NextcloudClient.Problem.class, () -> library.restore(tag()));
        assertEquals(1, revision);
    }
}
