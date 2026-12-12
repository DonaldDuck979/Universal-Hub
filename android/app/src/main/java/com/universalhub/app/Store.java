package com.universalhub.app;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

/** Saved settings: which TV, dock, app order, hidden apps, icon cache. */
public class Store {
    private final SharedPreferences prefs;
    private final File iconDir;

    public Store(Context ctx) {
        Context app = ctx.getApplicationContext();
        prefs = app.getSharedPreferences("hub", Context.MODE_PRIVATE);
        iconDir = new File(app.getFilesDir(), "icons");
    }

    // ---- device
    public String ip() { return prefs.getString("roku_ip", null); }
    public String serial() { return prefs.getString("roku_serial", null); }
    public String name() { return prefs.getString("roku_name", null); }

    public void setDevice(String ip, String serial, String name) {
        prefs.edit().putString("roku_ip", ip).putString("roku_serial", serial)
                .putString("roku_name", name).apply();
    }

    public void setIp(String ip) { prefs.edit().putString("roku_ip", ip).apply(); }

    // ---- layout
    public List<String> list(String key) {
        List<String> out = new ArrayList<>();
        try {
            JSONArray arr = new JSONArray(prefs.getString(key, "[]"));
            for (int i = 0; i < arr.length(); i++) out.add(arr.getString(i));
        } catch (Exception ignored) {
        }
        return out;
    }

    public JSONArray json(String key) {
        try {
            return new JSONArray(prefs.getString(key, "[]"));
        } catch (Exception e) {
            return new JSONArray();
        }
    }

    public void putList(String key, JSONArray value) {
        prefs.edit().putString(key, value.toString()).apply();
    }

    /** Last app list from the TV, so widgets know app names without asking the TV. */
    public void setAppsCache(JSONArray apps) { prefs.edit().putString("apps_cache", apps.toString()).apply(); }

    public JSONArray appsCache() { return json("apps_cache"); }

    public String appName(String id) {
        JSONArray apps = appsCache();
        for (int i = 0; i < apps.length(); i++) {
            if (id.equals(apps.optJSONObject(i).optString("id"))) return apps.optJSONObject(i).optString("name");
        }
        return id;
    }

    // ---- earbuds prompt
    public boolean budsPrompt() { return prefs.getBoolean("buds_prompt", false); }

    public void setBudsPrompt(boolean on) { prefs.edit().putBoolean("buds_prompt", on).apply(); }

    public long budsLastPrompt() { return prefs.getLong("buds_last", 0); }

    public void setBudsLastPrompt(long t) { prefs.edit().putLong("buds_last", t).apply(); }

    // ---- phone options
    public boolean volumeKeys() { return prefs.getBoolean("volume_keys", true); }

    public void setVolumeKeys(boolean on) { prefs.edit().putBoolean("volume_keys", on).apply(); }

    // ---- data files for UI features (key -> files/data/<key>.json)
    private File dataFile(String key) {
        return new File(new File(iconDir.getParentFile(), "data"), key.replaceAll("[^A-Za-z0-9_-]", "_") + ".json");
    }

    public String loadData(String key) {
        File f = dataFile(key);
        if (!f.isFile()) return null;
        try {
            return new String(Files.readAllBytes(f.toPath()), java.nio.charset.StandardCharsets.UTF_8);
        } catch (IOException e) {
            return null;
        }
    }

    public synchronized boolean saveData(String key, String value) {
        File f = dataFile(key);
        f.getParentFile().mkdirs();
        File tmp = new File(f.getPath() + ".tmp");
        try (FileOutputStream out = new FileOutputStream(tmp)) {
            out.write(value.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        } catch (IOException e) {
            return false;
        }
        return tmp.renameTo(f);
    }

    // ---- icon cache
    private File iconFile(String appId) {
        String safe = appId.replaceAll("[^A-Za-z0-9._-]", "_");
        String s = serial() == null ? "roku" : serial();
        return new File(iconDir, s + "_" + safe + ".img");
    }

    public byte[] cachedIcon(String appId) {
        File f = iconFile(appId);
        if (!f.isFile()) return null;
        try {
            return Files.readAllBytes(f.toPath());
        } catch (IOException e) {
            return null;
        }
    }

    public void cacheIcon(String appId, byte[] data) {
        iconDir.mkdirs();
        try (FileOutputStream out = new FileOutputStream(iconFile(appId))) {
            out.write(data);
        } catch (IOException ignored) {
        }
    }
}
