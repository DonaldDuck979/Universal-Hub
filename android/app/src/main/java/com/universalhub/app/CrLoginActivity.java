package com.universalhub.app;

import android.app.Activity;
import android.graphics.Insets;
import android.os.Build;
import android.os.Bundle;
import android.view.WindowInsets;
import android.webkit.CookieManager;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;

/**
 * Shows Crunchyroll's own login page. The app never sees your password:
 * once you're signed in, Crunchyroll's session cookie is kept (like in a browser)
 * and this screen closes by itself.
 */
public class CrLoginActivity extends Activity {

    static final String HOME = "https://www.crunchyroll.com";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0xFF000000);
        WebView web = new WebView(this);
        root.addView(web, new FrameLayout.LayoutParams(-1, -1));
        if (Build.VERSION.SDK_INT >= 30) {
            getWindow().setDecorFitsSystemWindows(false);
            root.setOnApplyWindowInsetsListener((v, insets) -> {
                Insets i = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.ime());
                v.setPadding(i.left, i.top, i.right, i.bottom);
                return insets;
            });
        }
        setContentView(root);

        CrSession.setupWebView(web);
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, true);   // login runs on sso.crunchyroll.com
        web.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageFinished(WebView view, String url) {
                if (CrSession.isLoggedIn() && url != null && !url.contains("login")) {
                    CookieManager.getInstance().flush();
                    setResult(RESULT_OK);
                    finish();
                }
            }
        });
        web.loadUrl(HOME + "/login");
    }
}
