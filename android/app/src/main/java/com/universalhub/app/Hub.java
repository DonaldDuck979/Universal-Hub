package com.universalhub.app;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The same API the PC hub (hub.py) offers, answered directly on the phone.
 * The web UI calls this through the HubNative bridge in MainActivity.
 */
public class Hub {

    public static class Response {
        public final int status;
        public final String body;

        Response(int status, String body) {
            this.status = status;
            this.body = body;
        }
    }

    interface RokuCall<T> {
        T run(Roku r) throws Roku.RokuException;
    }

    private final Context ctx;
    public final Store store;

    public Hub(Context ctx) {
        this.ctx = ctx.getApplicationContext();
        this.store = new Store(ctx);
    }

    // ---------------------------------------------------------------- helpers
    private Roku current() throws Roku.RokuException {
        String ip = store.ip();
        if (ip == null) throw new Roku.RokuException("No TV selected yet. Open settings and pick your Roku.", false);
        return new Roku(ip);
    }

    /** Runs a TV command. If the TV got a new IP address, finds it again and retries once. */
    public <T> T call(RokuCall<T> fn) throws Roku.RokuException {
        try {
            return fn.run(current());
        } catch (Roku.RokuException e) {
            String serial = store.serial();
            if (!e.unreachable || serial == null || serial.isEmpty()) throw e;
            for (JSONObject dev : Roku.discover(ctx, 2500)) {
                if (serial.equals(dev.optString("serial"))) {
                    String ip = dev.optString("ip");
                    store.setIp(ip);
                    return fn.run(new Roku(ip));
                }
            }
            throw e;
        }
    }

    public void key(String key) throws Roku.RokuException {
        call(r -> { r.keypress(key); return null; });
    }

    public void launch(String appId) throws Roku.RokuException {
        call(r -> { r.launch(appId); return null; });
    }

    /** Icon bytes from cache, or fetched from the TV. Null if the app has none. */
    public byte[] icon(String appId) {
        byte[] cached = store.cachedIcon(appId);
        if (cached != null) return cached;
        try {
            byte[] data = call(r -> r.icon(appId));
            if (data != null && data.length > 0) {
                store.cacheIcon(appId, data);
                return data;
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    private JSONArray sortedApps(JSONArray apps) {
        List<String> order = store.list("order");
        Map<String, Integer> pos = new HashMap<>();
        for (int i = 0; i < order.size(); i++) pos.put(order.get(i), i);
        List<JSONObject> list = new ArrayList<>();
        for (int i = 0; i < apps.length(); i++) list.add(apps.optJSONObject(i));
        // stable sort; TV inputs (HDMI) go after channels unless reordered
        list.sort((a, b) -> Integer.compare(rank(a, pos), rank(b, pos)));
        JSONArray out = new JSONArray();
        for (JSONObject o : list) out.put(o);
        return out;
    }

    private static int rank(JSONObject app, Map<String, Integer> pos) {
        Integer p = pos.get(app.optString("id"));
        if (p != null) return p;
        return 10_000 + ("tvin".equals(app.optString("type")) ? 500 : 0);
    }

    private static Response ok(JSONObject o) {
        return new Response(200, o.toString());
    }

    private static Response err(int status, String message) {
        try {
            return new Response(status, new JSONObject().put("error", message).toString());
        } catch (JSONException e) {
            return new Response(status, "{}");
        }
    }

    private static JSONArray cleanList(Object v, int max) {
        JSONArray out = new JSONArray();
        if (v instanceof JSONArray) {
            JSONArray arr = (JSONArray) v;
            for (int i = 0; i < arr.length() && i < max; i++) out.put(String.valueOf(arr.opt(i)));
        }
        return out;
    }

    private static boolean looksLikeIp(String ip) {
        String[] parts = ip.split("\\.");
        if (parts.length != 4) return false;
        for (String p : parts) {
            if (p.isEmpty() || p.length() > 3 || !p.chars().allMatch(Character::isDigit)) return false;
            if (Integer.parseInt(p) > 255) return false;
        }
        return true;
    }

    // ---------------------------------------------------------------- API
    /** path is everything after /api/, e.g. "key/Play". */
    public Response handle(String method, String path, String body) {
        try {
            return "GET".equals(method) ? get(path) : post(path, body);
        } catch (Roku.RokuException e) {
            return err(502, e.getMessage());
        } catch (IllegalArgumentException | JSONException e) {
            return err(400, e.getMessage());
        } catch (Exception e) {
            return err(500, "Something went wrong in the app.");
        }
    }

    private Response get(String route) throws Exception {
        switch (route) {
            case "state": {
                JSONObject device = null;
                String error = null;
                if (store.ip() != null) {
                    try {
                        device = call(Roku::deviceInfo);
                    } catch (Roku.RokuException e) {
                        error = e.getMessage();
                    }
                }
                return ok(new JSONObject()
                        .put("configured", store.ip() != null)
                        .put("device", device == null ? JSONObject.NULL : device)
                        .put("device_name", store.name() == null ? JSONObject.NULL : store.name())
                        .put("error", error == null ? JSONObject.NULL : error)
                        .put("dock", store.json("dock"))
                        .put("order", store.json("order"))
                        .put("hidden", store.json("hidden")));
            }
            case "discover": {
                return ok(new JSONObject().put("devices", new JSONArray(Roku.discover(ctx, 3000))));
            }
            case "apps": {
                JSONArray apps = call(Roku::apps);
                store.setAppsCache(apps);
                return ok(new JSONObject().put("apps", sortedApps(apps)));
            }
            case "active": {
                JSONObject active = call(Roku::activeApp);
                return ok(new JSONObject().put("active", active == null ? JSONObject.NULL : active));
            }
            default:
                return err(404, "Not found");
        }
    }

    private Response post(String route, String body) throws Exception {
        int slash = route.indexOf('/');
        String action = slash < 0 ? route : route.substring(0, slash);
        String arg = slash < 0 ? "" : java.net.URLDecoder.decode(route.substring(slash + 1), "UTF-8");
        JSONObject json = body == null || body.isEmpty() ? new JSONObject() : new JSONObject(body);

        switch (action) {
            case "key":
                call(r -> { r.keypress(arg); return null; });
                break;
            case "keydown":
                call(r -> { r.keydown(arg); return null; });
                break;
            case "keyup":
                call(r -> { r.keyup(arg); return null; });
                break;
            case "launch":
                if (arg.isEmpty()) throw new IllegalArgumentException("Missing app id");
                call(r -> { r.launch(arg); return null; });
                break;
            case "text": {
                String text = json.optString("text", "");
                call(r -> { r.typeText(text); return null; });
                break;
            }
            case "device": {
                String ip = json.optString("ip", "").trim();
                if (!looksLikeIp(ip)) {
                    throw new IllegalArgumentException("That doesn't look like an IP address (example: 192.168.1.42).");
                }
                JSONObject info = new Roku(ip).deviceInfo();
                store.setDevice(ip, info.optString("serial"), info.optString("name"));
                Widgets.refreshAll(ctx);
                return ok(new JSONObject().put("device", info));
            }
            case "roku": {   // pass-through: {"method": "GET", "path": "/query/media-player"}
                String m = json.optString("method", "GET");
                String path = json.optString("path", "");
                String text = call(r -> r.raw(m, path));
                return ok(new JSONObject().put("body", text));
            }
            case "layout": {
                if (json.has("dock")) {
                    JSONArray dock = cleanList(json.get("dock"), 4);
                    store.putList("dock", dock);
                }
                if (json.has("order")) store.putList("order", cleanList(json.get("order"), 500));
                if (json.has("hidden")) store.putList("hidden", cleanList(json.get("hidden"), 500));
                Widgets.refreshAll(ctx);
                break;
            }
            default:
                return err(404, "Not found");
        }
        return ok(new JSONObject().put("ok", true));
    }
}
