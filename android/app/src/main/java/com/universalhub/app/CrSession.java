package com.universalhub.app;

import android.annotation.SuppressLint;
import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.CookieManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * A hidden browser tab on crunchyroll.com. The hub's UI asks it to run fetch()
 * requests there, so they go out exactly like the website's own requests
 * (same cookies, same browser). All the Crunchyroll logic lives in the UI's
 * JavaScript, so it can be fixed with an over-the-air UI update.
 */
public class CrSession {

    public interface Reply {
        void deliver(int id, int status, String body);
    }

    private final WebView web;
    private final Reply reply;
    private boolean ready;
    private final List<String> queue = new ArrayList<>();

    @SuppressLint("SetJavaScriptEnabled")
    static void setupWebView(WebView w) {
        WebSettings s = w.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        // Look like normal Chrome, not an embedded app view
        s.setUserAgentString(s.getUserAgentString().replace("; wv", "").replace("Version/4.0 ", ""));
        CookieManager.getInstance().setAcceptCookie(true);
    }

    public static boolean isLoggedIn() {
        String c = CookieManager.getInstance().getCookie(CrLoginActivity.HOME);
        return c != null && c.contains("etp_rt=");
    }

    public static void logout() {
        CookieManager cm = CookieManager.getInstance();
        String c = cm.getCookie(CrLoginActivity.HOME);
        if (c != null) {
            for (String part : c.split(";")) {
                String name = part.split("=", 2)[0].trim();
                cm.setCookie(".crunchyroll.com", name + "=; Max-Age=0; Path=/");
                cm.setCookie(CrLoginActivity.HOME, name + "=; Max-Age=0; Path=/");
            }
        }
        cm.flush();
    }

    /** host: a view to attach the invisible WebView to (it needs a window to run reliably). */
    public CrSession(Context ctx, ViewGroup host, Reply reply) {
        this.reply = reply;
        web = new WebView(ctx);
        setupWebView(web);
        web.setAlpha(0f);
        web.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        host.addView(web, new ViewGroup.LayoutParams(1, 1));
        web.addJavascriptInterface(new Object() {
            @JavascriptInterface
            public void reply(int id, int status, String body) {
                CrSession.this.reply.deliver(id, status, body);
            }
        }, "CrBridge");
        web.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageFinished(WebView view, String url) {
                ready = true;
                for (String js : queue) web.evaluateJavascript(js, null);
                queue.clear();
            }
        });
        reload();
    }

    /** Reloads the hidden tab (e.g. after logging in). Main thread only. */
    public void reload() {
        ready = false;
        web.loadUrl(CrLoginActivity.HOME + "/robots.txt");
    }

    /** Runs fetch(url, options) on crunchyroll.com. Main thread only. */
    public void fetch(int id, String url, String optionsJson) {
        if (!url.startsWith(CrLoginActivity.HOME + "/") && !url.startsWith("/")) {
            reply.deliver(id, 0, "Only crunchyroll.com requests are allowed");
            return;
        }
        String opts;
        try {
            opts = optionsJson.isEmpty() ? "{}" : new JSONObject(optionsJson).toString();   // must be plain JSON
        } catch (Exception e) {
            reply.deliver(id, 0, "Bad request options");
            return;
        }
        String js = "(async()=>{try{const o=" + opts + ";"
                + "o.credentials='include';"
                + "const r=await fetch(" + JSONObject.quote(url) + ",o);"
                + "CrBridge.reply(" + id + ",r.status,await r.text());"
                + "}catch(e){CrBridge.reply(" + id + ",0,String(e));}})()";
        if (ready) web.evaluateJavascript(js, null);
        else queue.add(js);
    }

    public void destroy() {
        web.destroy();
    }
}
