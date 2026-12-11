package com.universalhub.app;

import android.app.Activity;
import android.os.Bundle;

/** Invisible screen behind home-screen shortcuts: opens the app on the TV, then disappears. */
public class LaunchOnTvActivity extends Activity {
    static final String EXTRA_APP_ID = "app_id";
    static final String EXTRA_NAME = "name";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        String appId = getIntent().getStringExtra(EXTRA_APP_ID);
        String name = getIntent().getStringExtra(EXTRA_NAME);
        if (appId != null) {
            Shortcuts.toast(this, "Opening " + (name == null ? "app" : name) + " on TV");
            Hub hub = new Hub(this);
            new Thread(() -> {
                try {
                    hub.launch(appId);
                } catch (Exception e) {
                    Shortcuts.toast(this, e.getMessage());
                }
            }).start();
        }
        finish();
        overridePendingTransition(0, 0);
    }
}
