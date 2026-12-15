package com.musicgnom.app;

import static java.nio.charset.StandardCharsets.UTF_8;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.concurrent.TimeUnit;
import okhttp3.Call;
import okhttp3.Credentials;
import okhttp3.FormBody;
import okhttp3.HttpUrl;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import org.json.JSONObject;

/** One cancellable user operation. Never follow redirects with account data. */
final class NextcloudClient {
    static final class Problem extends IOException {
        Problem(String message) { super(message); }
    }

    interface Browser { void open(String url) throws Exception; }
    private static final RequestBody EMPTY = RequestBody.create(null, new byte[0]);
    private final OkHttpClient http;
    private volatile Call current;
    volatile boolean cancelled;
    private String auth;
    private HttpUrl root;
    private HttpUrl folder;

    NextcloudClient(OkHttpClient http) {
        this.http = http.newBuilder().followRedirects(false).followSslRedirects(false)
            .connectTimeout(15, TimeUnit.SECONDS).readTimeout(45, TimeUnit.SECONDS)
            .writeTimeout(45, TimeUnit.SECONDS).build();
    }

    void cancel() {
        cancelled = true;
        Call call = current;
        if (call != null) call.cancel();
    }

    void check() throws Problem {
        if (cancelled || Thread.currentThread().isInterrupted()) throw new Problem("Операция остановлена");
    }

    private static HttpUrl server(String value) throws Problem {
        String input = value.trim();
        if (!input.contains("://")) input = "https://" + input;
        HttpUrl url = HttpUrl.parse(input);
        if (url == null || !url.isHttps() || url.query() != null || url.fragment() != null ||
            !url.username().isEmpty() || !url.password().isEmpty()) {
            throw new Problem("Укажите адрес HTTPS без логина и пароля");
        }
        return url.newBuilder().encodedPath(url.encodedPath().replaceAll("/+$", "") + "/").build();
    }

    private HttpUrl trusted(String value) throws Problem {
        HttpUrl url = root.resolve(value);
        if (url == null || !url.isHttps() || !root.host().equals(url.host()) ||
            root.port() != url.port() || !url.username().isEmpty() || !url.password().isEmpty()) {
            throw new Problem("Адрес входа не совпадает с сервером Nextcloud");
        }
        return url;
    }

    private Request.Builder request(HttpUrl url) {
        Request.Builder builder = new Request.Builder().url(url).header("User-Agent", "GnomMusic Android");
        if (auth != null) builder.header("Authorization", auth);
        return builder;
    }

    private Response execute(Request.Builder builder) throws IOException {
        current = http.newCall(builder.build());
        check();
        return current.execute();
    }

    static void requireSuccess(Response response) throws Problem {
        if (response.isSuccessful()) return;
        switch (response.code()) {
            case 401: case 403: throw new Problem("Нет доступа к Nextcloud. Войдите заново.");
            case 404: throw new Problem("Не найден файл или сервер Nextcloud. Проверьте адрес.");
            case 409: case 412: case 423: throw new Problem("Копия изменилась или занята. Проверьте её ещё раз.");
            case 413: throw new Problem("Трек превышает лимит загрузки сервера");
            case 507: throw new Problem("Недостаточно места в Nextcloud");
            default: throw new Problem("Nextcloud ответил HTTP " + response.code() + ". Проверьте адрес сервера.");
        }
    }

    JSONObject readJson(Response response, int limit) throws Exception {
        requireSuccess(response);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        InputStream in = response.body().byteStream();
        byte[] buffer = new byte[16384];
        int n;
        while ((n = in.read(buffer)) != -1) {
            check();
            if (out.size() + n > limit) throw new Problem("Слишком большой ответ Nextcloud");
            out.write(buffer, 0, n);
        }
        return new JSONObject(new String(out.toByteArray(), UTF_8));
    }

    JSONObject connect(String address, Browser browser) throws Exception {
        root = server(address);
        JSONObject flow;
        try (Response response = execute(request(root.resolve("index.php/login/v2")).post(EMPTY))) {
            flow = readJson(response, 65536);
        }
        JSONObject poll = flow.getJSONObject("poll");
        HttpUrl endpoint = trusted(poll.getString("endpoint"));
        FormBody form = new FormBody.Builder().add("token", poll.getString("token")).build();
        browser.open(trusted(flow.getString("login")).toString());
        long deadline = System.nanoTime() + TimeUnit.MINUTES.toNanos(20);
        while (System.nanoTime() < deadline) {
            check();
            Thread.sleep(1500);
            JSONObject result;
            try (Response response = execute(request(endpoint).post(form))) {
                if (response.code() == 404) continue;
                result = readJson(response, 65536);
            }
            root = server(trusted(result.getString("server")).toString());
            String login = result.getString("loginName"), password = result.getString("appPassword");
            auth = Credentials.basic(login, password, UTF_8);
            HttpUrl profile = root.resolve("ocs/v2.php/cloud/user?format=json");
            try (Response response = execute(request(profile).header("OCS-APIRequest", "true"))) {
                String id = readJson(response, 1024 * 1024).getJSONObject("ocs").getJSONObject("data").getString("id");
                if (id.isEmpty() || id.equals(".") || id.equals("..") || id.contains("/")) throw new Problem("Неизвестный пользователь");
                return new JSONObject().put("server", root.toString()).put("login", login)
                    .put("password", password).put("uid", id);
            }
        }
        throw new Problem("Время входа истекло. Попробуйте ещё раз.");
    }

    void use(JSONObject session) throws Exception {
        root = server(session.getString("server"));
        auth = Credentials.basic(session.getString("login"), session.getString("password"), UTF_8);
        folder = root.resolve("remote.php/dav/files/").newBuilder().addPathSegment(session.getString("uid"))
            .addPathSegment("GnomMusic").addPathSegment("").build();
    }

    boolean revoke() throws IOException {
        try (Response response = execute(request(root.resolve("ocs/v2.php/core/apppassword?format=json"))
                .header("OCS-APIRequest", "true").delete())) {
            return response.isSuccessful() || response.code() == 401;
        }
    }

    void mkdir() throws IOException {
        try (Response response = execute(request(folder).method("MKCOL", EMPTY))) {
            if (response.code() != 405) requireSuccess(response);
        }
    }

    private Request.Builder file(String name) {
        return request(folder.newBuilder().addPathSegment(name).build());
    }

    Response get(String name) throws IOException { return execute(file(name)); }

    boolean exists(String name, long size) throws IOException {
        try (Response response = execute(file(name).head())) {
            if (response.code() == 404) return false;
            requireSuccess(response);
            if (!Long.toString(size).equals(response.header("Content-Length"))) {
                throw new Problem("Размер файла в Nextcloud не совпадает. Старая копия сохранена.");
            }
            return true;
        }
    }

    void put(String name, RequestBody body, String etag) throws IOException {
        Request.Builder builder = file(name).put(body);
        if (etag.isEmpty()) builder.header("If-None-Match", "*");
        else builder.header("If-Match", etag);
        try (Response response = execute(builder)) {
            requireSuccess(response);
        }
    }
}
