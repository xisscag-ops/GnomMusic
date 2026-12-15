package com.musicgnom.app;

import android.content.Context;
import org.json.JSONObject;
import org.json.JSONArray;
import java.util.function.BiConsumer;

abstract class NativeFeature {
    MainActivity host;
    Context getContext() { return host.getApplicationContext(); }
    void notifyListeners(String event, ResultData value) { host.event(this, event, value); }
    protected void handleOnResume() {}
    protected void handleOnDestroy() {}
}

final class ResultData extends JSONObject {
    public ResultData put(String key, Object value) {
        try { super.put(key, value); return this; }
        catch (org.json.JSONException e) { throw new IllegalArgumentException(e); }
    }
    public ResultData put(String k, boolean v) { return put(k, (Object)v); }
    public ResultData put(String k, int v) { return put(k, (Object)v); }
    public ResultData put(String k, long v) { return put(k, (Object)v); }
    public ResultData put(String k, double v) { return put(k, (Object)v); }
}

final class NativeCall {
    private final JSONObject args;
    private final BiConsumer<JSONObject,String> done;
    NativeCall(JSONObject args, BiConsumer<JSONObject,String> done) {
        this.args = args;
        this.done = done;
    }
    String getString(String key, String fallback) { return args.optString(key, fallback); }
    String getString(String key) { return getString(key, null); }
    boolean getBoolean(String key, boolean fallback) { return args.optBoolean(key, fallback); }
    JSONArray getArray(String key) { return args.optJSONArray(key); }
    JSONObject getData() { return args; }
    void resolve() { resolve(new JSONObject()); }
    void resolve(JSONObject result) { done.accept(result, null); }
    void reject(String error) { done.accept(null, error); }
    void reject(String error, String code) { reject(error); }
}
