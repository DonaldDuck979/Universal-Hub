package com.universalhub.app;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.ShortcutManager;
import android.graphics.Insets;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowInsets;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.window.OnBackInvokedDispatcher;

import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Shows the hub's phone UI (the same one the PC version serves) in a WebView,
 * and answers its requests directly by talking to the Roku. No PC needed.
 */
public class MainActivity extends Activity {

    private static final String HOST = "hub.local";
    private static final int BG = 0xFF0B0D17;

    private WebView web;
    private Hub hub;
    private Updater updater;
    private CrSession cr;
    private static final int REQ_CR_LOGIN = 7;
    private static final int REQ_BUDS_PERMS = 9;
    private volatile boolean uiReady;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService pool = Executors.newFixedThreadPool(4);

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        hub = new Hub(this);
        updater = new Updater(this);

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(BG);
        web = new WebView(this);
        web.setBackgroundColor(BG);
        root.addView(web, new FrameLayout.LayoutParams(-1, -1));
        // Draw edge to edge on every Android version, then pad for the system bars ourselves.
        if (Build.VERSION.SDK_INT >= 30) {
            getWindow().setDecorFitsSystemWindows(false);
        } else {
            root.setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                    | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        }
        setContentView(root);
        applyInsets(root);
        cr = new CrSession(this, root, (id, status, body) -> {
            String js = "window.__crReply && __crReply(" + id + "," + status + "," + JSONObject.quote(body) + ")";
            main.post(() -> web.evaluateJavascript(js, null));
        });

        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setTextZoom(100);

        web.setWebChromeClient(new WebChromeClient());   // enables confirm() dialogs
        web.setWebViewClient(new HubClient());
        web.addJavascriptInterface(new Bridge(), "HubNative");
        loadUi();
        checkForUpdates(false);

        if (Build.VERSION.SDK_INT >= 33) {
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                    OnBackInvokedDispatcher.PRIORITY_DEFAULT, this::handleBack);
        }
    }

    /**
     * Loads the UI. If a downloaded UI update doesn't start within 10 seconds
     * (a bug slipped through), it's thrown away and the built-in UI is used instead.
     */
    private void loadUi() {
        uiReady = false;
        web.loadUrl("https://" + HOST + "/index.html");
        if (updater.usingDownloadedWeb()) {
            main.postDelayed(() -> {
                if (!uiReady && updater.usingDownloadedWeb()) {
                    updater.rejectDownloadedWeb();
                    loadUi();
                }
            }, 10_000);
        }
    }

    /** Checks GitHub for a new version. Quiet unless something was found or the user asked. */
    private void checkForUpdates(boolean userAsked) {
        if (!Updater.enabled()) {
            if (userAsked) notifyUi("update-error", "Updates aren't set up in this build.");
            return;
        }
        pool.execute(() -> {
            Updater.Result r = updater.check();
            if (r.webUpdated) notifyUi("web-ready", "");
            if (r.appUpdateName != null) notifyUi("app-update", r.appUpdateName);
            if (userAsked && r.error != null) notifyUi("update-error", r.error);
            if (userAsked && r.error == null && !r.webUpdated && r.appUpdateName == null) {
                notifyUi("up-to-date", "");
            }
        });
    }

    private void notifyUi(String type, String data) {
        String js = "window.hubNotify && hubNotify(" + JSONObject.quote(type) + "," + JSONObject.quote(data) + ")";
        main.post(() -> web.evaluateJavascript(js, null));
    }

    /** Keep the UI out from under the status bar, nav bar and keyboard. */
    private void applyInsets(View root) {
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            if (Build.VERSION.SDK_INT >= 30) {
                Insets bars = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                Insets ime = insets.getInsets(WindowInsets.Type.ime());
                v.setPadding(bars.left, bars.top, bars.right, Math.max(bars.bottom, ime.bottom));
            } else {
                v.setPadding(insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(),
                        insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
            }
            return insets;
        });
    }

    private void handleBack() {
        web.evaluateJavascript("window.hubBack ? hubBack() : false", result -> {
            if (!"true".equals(result)) finish();
        });
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        handleBack();   // Android 12 and older
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (web != null) web.evaluateJavascript("window.hubResume && hubResume()", null);
        if (updater != null && System.currentTimeMillis() - updater.lastCheck() > 30 * 60_000) {
            checkForUpdates(false);
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_CR_LOGIN) {
            cr.reload();
            notifyUi("cr-login", CrSession.isLoggedIn() ? "ok" : "cancelled");
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(requestCode, permissions, results);
        if (requestCode == REQ_BUDS_PERMS) {
            boolean ok = budsPermissionsGranted();
            hub.store.setBudsPrompt(ok);
            notifyUi("buds", ok ? "on" : "denied");
        }
    }

    private String[] budsPermissions() {
        java.util.List<String> p = new java.util.ArrayList<>();
        if (Build.VERSION.SDK_INT >= 31) p.add(android.Manifest.permission.BLUETOOTH_CONNECT);
        if (Build.VERSION.SDK_INT >= 33) p.add(android.Manifest.permission.POST_NOTIFICATIONS);
        return p.toArray(new String[0]);
    }

    private boolean budsPermissionsGranted() {
        for (String perm : budsPermissions()) {
            if (checkSelfPermission(perm) != android.content.pm.PackageManager.PERMISSION_GRANTED) return false;
        }
        return true;
    }

    @Override
    protected void onDestroy() {
        if (cr != null) cr.destroy();
        pool.shutdown();
        if (web != null) web.destroy();
        super.onDestroy();
    }

    // ---- phone volume buttons control the TV while the app is open
    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        int code = event.getKeyCode();
        if (hub.store.volumeKeys()
                && (code == KeyEvent.KEYCODE_VOLUME_UP || code == KeyEvent.KEYCODE_VOLUME_DOWN)) {
            if (event.getAction() == KeyEvent.ACTION_DOWN) {   // repeats while held
                String key = code == KeyEvent.KEYCODE_VOLUME_UP ? "VolumeUp" : "VolumeDown";
                pool.execute(() -> {
                    try {
                        hub.key(key);
                    } catch (Exception ignored) {
                    }
                });
            }
            return true;
        }
        return super.dispatchKeyEvent(event);
    }

    // ---------------------------------------------------------------- web content
    private class HubClient extends WebViewClient {
        @Override
        public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest req) {
            Uri url = req.getUrl();
            if (!HOST.equals(url.getHost())) return null;
            String path = url.getPath() == null ? "/" : url.getPath();

            if (path.startsWith("/api/icon/")) {
                byte[] data = hub.icon(Uri.decode(path.substring("/api/icon/".length())));
                if (data == null) return response("image/png", 404, new byte[0], "no-store");
                return response(Icons.mimeType(data), 200, data, "max-age=86400");
            }
            if (path.equals("/") || path.isEmpty()) path = "/index.html";
            if (path.contains("..")) return response("text/plain", 404, new byte[0], "no-store");
            try {
                InputStream in;
                if (updater.usingDownloadedWeb()) {
                    File f = new File(updater.webDir(), path.substring(1));
                    in = new FileInputStream(f);
                } else {
                    in = getAssets().open("web" + path);
                }
                return new WebResourceResponse(mime(path), "utf-8", in);
            } catch (IOException e) {
                return response("text/plain", 404, new byte[0], "no-store");
            }
        }

        @Override
        public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest req) {
            if (HOST.equals(req.getUrl().getHost())) return false;
            try {
                startActivity(new Intent(Intent.ACTION_VIEW, req.getUrl()));
            } catch (Exception ignored) {
            }
            return true;
        }
    }

    private static WebResourceResponse response(String type, int status, byte[] body, String cache) {
        Map<String, String> headers = new HashMap<>();
        headers.put("Cache-Control", cache);
        return new WebResourceResponse(type, null, status, status == 200 ? "OK" : "Not Found",
                headers, new ByteArrayInputStream(body));
    }

    private static String mime(String path) {
        if (path.endsWith(".html")) return "text/html";
        if (path.endsWith(".css")) return "text/css";
        if (path.endsWith(".js")) return "text/javascript";
        if (path.endsWith(".png")) return "image/png";
        if (path.endsWith(".svg")) return "image/svg+xml";
        if (path.endsWith(".json")) return "application/json";
        return "application/octet-stream";
    }

    // ---------------------------------------------------------------- JS bridge
    private class Bridge {
        @JavascriptInterface
        public void request(final int id, final String method, final String path, final String body) {
            pool.execute(() -> {
                Hub.Response r = hub.handle(method, path, body);
                String js = "window.__hubReply(" + id + "," + r.status + "," + JSONObject.quote(r.body) + ")";
                web.post(() -> web.evaluateJavascript(js, null));
            });
        }

        @JavascriptInterface
        public boolean canPinShortcuts() {
            ShortcutManager sm = getSystemService(ShortcutManager.class);
            return sm != null && sm.isRequestPinShortcutSupported();
        }

        @JavascriptInterface
        public void pinShortcut(String appId, String name) {
            pool.execute(() -> Shortcuts.pin(MainActivity.this, hub, appId, name));
        }

        /** The UI calls this once it started fine. */
        @JavascriptInterface
        public void ready() {
            uiReady = true;
        }

        @JavascriptInterface
        public String versions() {
            try {
                return new JSONObject()
                        .put("app", updater.appVersionName())
                        .put("web", updater.webVersion())
                        .put("updates", Updater.enabled())
                        .toString();
            } catch (Exception e) {
                return "{}";
            }
        }

        @JavascriptInterface
        public void checkUpdates() {
            checkForUpdates(true);
        }

        @JavascriptInterface
        public void reload() {
            main.post(MainActivity.this::loadUi);
        }

        @JavascriptInterface
        public void installAppUpdate() {
            if (!getPackageManager().canRequestPackageInstalls()) {
                // One-time Android permission: "Allow from this source"
                main.post(() -> {
                    notifyUi("update-error", "Allow Universal Hub to install updates, then tap Install again.");
                    startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                            Uri.parse("package:" + getPackageName())));
                });
                return;
            }
            pool.execute(() -> {
                try {
                    updater.installApp();
                } catch (Exception e) {
                    notifyUi("update-error", "Couldn't download the update. Try again in a moment.");
                }
            });
        }

        // ---- Crunchyroll (logic lives in the UI's anime.js)
        @JavascriptInterface
        public boolean crLoggedIn() {
            return CrSession.isLoggedIn();
        }

        @JavascriptInterface
        public void crLogin() {
            main.post(() -> startActivityForResult(new Intent(MainActivity.this, CrLoginActivity.class), REQ_CR_LOGIN));
        }

        @JavascriptInterface
        public void crLogout() {
            main.post(() -> {
                CrSession.logout();
                cr.reload();
            });
        }

        @JavascriptInterface
        public void crFetch(int id, String url, String optionsJson) {
            main.post(() -> cr.fetch(id, url, optionsJson == null ? "" : optionsJson));
        }

        // ---- earbuds -> TV sound prompt
        @JavascriptInterface
        public boolean getBudsPrompt() {
            return hub.store.budsPrompt() && budsPermissionsGranted();
        }

        @JavascriptInterface
        public void setBudsPrompt(boolean on) {
            if (!on) {
                hub.store.setBudsPrompt(false);
                return;
            }
            if (budsPermissionsGranted()) {
                hub.store.setBudsPrompt(true);
                notifyUi("buds", "on");
            } else {
                main.post(() -> requestPermissions(budsPermissions(), REQ_BUDS_PERMS));
            }
        }

        @JavascriptInterface
        public void testBudsPrompt() {
            pool.execute(() -> {
                if (!budsPermissionsGranted()) {
                    notifyUi("buds", "denied");
                } else if (BudsReceiver.tvIsOn(MainActivity.this)) {
                    BudsReceiver.show(MainActivity.this);
                } else {
                    notifyUi("buds", "tv-off");
                }
            });
        }

        // ---- small saved data files for UI features (e.g. the anime log)
        @JavascriptInterface
        public String loadData(String key) {
            return hub.store.loadData(key);
        }

        @JavascriptInterface
        public boolean saveData(String key, String value) {
            return hub.store.saveData(key, value);
        }

        @JavascriptInterface
        public boolean getVolumeKeys() {
            return hub.store.volumeKeys();
        }

        @JavascriptInterface
        public void setVolumeKeys(boolean on) {
            hub.store.setVolumeKeys(on);
        }
    }
}
