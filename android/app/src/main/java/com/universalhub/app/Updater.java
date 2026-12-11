package com.universalhub.app;

import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInstaller;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Over-the-air updates from the GitHub repo's latest release.
 *
 * - UI updates (the web files) download in the background and apply on reload. No reinstall.
 * - App updates (Java changes: widgets, tiles...) download the new APK and open Android's installer.
 *
 * update.json (made by the GitHub build) looks like:
 * { "app": {"versionCode": 3, "versionName": "1.3", "url": "..."},
 *   "web": {"version": 7, "url": "...", "sha256": "...", "requiresApp": 3} }
 */
public class Updater {

    public static class Result {
        public boolean webUpdated;
        public String appUpdateName;   // non-null when a newer APK exists
        public String error;
    }

    private final Context ctx;
    private final SharedPreferences prefs;
    private final File webDir;

    public Updater(Context ctx) {
        this.ctx = ctx.getApplicationContext();
        this.prefs = this.ctx.getSharedPreferences("updates", Context.MODE_PRIVATE);
        this.webDir = new File(this.ctx.getFilesDir(), "web");
    }

    public static boolean enabled() {
        return !BuildConfig.UPDATE_URL.isEmpty();
    }

    public int appVersion() {
        return BuildConfig.VERSION_CODE;
    }

    public String appVersionName() {
        return BuildConfig.VERSION_NAME;
    }

    /** True when a downloaded UI newer than the one built into the app is installed. */
    public boolean usingDownloadedWeb() {
        return prefs.getInt("web_version", 0) > BuildConfig.WEB_VERSION
                && new File(webDir, "index.html").isFile();
    }

    public int webVersion() {
        return usingDownloadedWeb() ? prefs.getInt("web_version", 0) : BuildConfig.WEB_VERSION;
    }

    public File webDir() {
        return webDir;
    }

    /** A downloaded UI failed to start: throw it away and never try that version again. */
    public void rejectDownloadedWeb() {
        prefs.edit().putInt("web_bad", prefs.getInt("web_version", 0)).putInt("web_version", 0).apply();
        deleteTree(webDir);
    }

    public long lastCheck() {
        return prefs.getLong("last_check", 0);
    }

    // ---------------------------------------------------------------- checking
    /** Network work: call off the main thread. */
    public Result check() {
        Result r = new Result();
        if (!enabled()) {
            r.error = "Updates aren't set up in this build.";
            return r;
        }
        try {
            JSONObject info = new JSONObject(new String(download(BuildConfig.UPDATE_URL), "UTF-8"));
            prefs.edit().putLong("last_check", System.currentTimeMillis()).apply();

            JSONObject app = info.optJSONObject("app");
            if (app != null && app.optInt("versionCode") > appVersion()) {
                r.appUpdateName = app.optString("versionName");
                prefs.edit().putString("apk_url", app.optString("url")).apply();
            }

            JSONObject web = info.optJSONObject("web");
            if (web != null) {
                int v = web.optInt("version");
                boolean newer = v > webVersion() && v != prefs.getInt("web_bad", -1);
                boolean compatible = appVersion() >= web.optInt("requiresApp", 0);
                if (newer && compatible) {
                    installWeb(download(web.optString("url")), web.optString("sha256"), v);
                    r.webUpdated = true;
                }
            }
        } catch (Exception e) {
            r.error = "Couldn't check for updates. Are you online?";
        }
        return r;
    }

    private void installWeb(byte[] zip, String sha256, int version) throws Exception {
        if (!sha256.isEmpty() && !sha256.equalsIgnoreCase(hex(MessageDigest.getInstance("SHA-256").digest(zip)))) {
            throw new IOException("Download was corrupted");
        }
        File fresh = new File(ctx.getFilesDir(), "web_new");
        deleteTree(fresh);
        fresh.mkdirs();
        String root = fresh.getCanonicalPath() + File.separator;
        try (ZipInputStream in = new ZipInputStream(new java.io.ByteArrayInputStream(zip))) {
            ZipEntry e;
            byte[] buf = new byte[8192];
            while ((e = in.getNextEntry()) != null) {
                File out = new File(fresh, e.getName());
                if (!out.getCanonicalPath().startsWith(root)) throw new IOException("Bad zip");
                if (e.isDirectory()) {
                    out.mkdirs();
                    continue;
                }
                out.getParentFile().mkdirs();
                try (OutputStream os = new FileOutputStream(out)) {
                    int n;
                    while ((n = in.read(buf)) > 0) os.write(buf, 0, n);
                }
            }
        }
        if (!new File(fresh, "index.html").isFile()) throw new IOException("Update is missing files");
        deleteTree(webDir);
        if (!fresh.renameTo(webDir)) throw new IOException("Couldn't install the update");
        prefs.edit().putInt("web_version", version).apply();
    }

    // ---------------------------------------------------------------- app (APK) update
    /** Downloads the new APK and hands it to Android's installer. Call off the main thread. */
    public void installApp() throws Exception {
        String url = prefs.getString("apk_url", null);
        if (url == null) throw new IOException("No app update found");
        byte[] apk = download(url);

        PackageInstaller installer = ctx.getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams params =
                new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        int id = installer.createSession(params);
        try (PackageInstaller.Session session = installer.openSession(id)) {
            try (OutputStream out = session.openWrite("UniversalHub.apk", 0, apk.length)) {
                out.write(apk);
                session.fsync(out);
            }
            Intent done = new Intent(ctx, InstallReceiver.class);
            PendingIntent pi = PendingIntent.getBroadcast(ctx, 0, done,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_MUTABLE);
            session.commit(pi.getIntentSender());
        }
    }

    // ---------------------------------------------------------------- helpers
    private static byte[] download(String url) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(10000);
        c.setReadTimeout(30000);
        c.setInstanceFollowRedirects(true);   // GitHub release links redirect to a download server
        c.setUseCaches(false);
        try {
            if (c.getResponseCode() != 200) throw new IOException("HTTP " + c.getResponseCode());
            try (InputStream in = c.getInputStream()) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buf = new byte[16384];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                return out.toByteArray();
            }
        } finally {
            c.disconnect();
        }
    }

    private static String hex(byte[] b) {
        StringBuilder sb = new StringBuilder();
        for (byte x : b) sb.append(String.format("%02x", x));
        return sb.toString();
    }

    private static void deleteTree(File f) {
        if (f.isDirectory()) {
            File[] kids = f.listFiles();
            if (kids != null) for (File k : kids) deleteTree(k);
        }
        f.delete();
    }
}
