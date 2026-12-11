package com.universalhub.app;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.VibrationEffect;
import android.os.Vibrator;

/** Handles taps on widget buttons: sends a key or opens an app on the TV. */
public class WidgetActionReceiver extends BroadcastReceiver {
    static final String ACTION_KEY = "com.universalhub.app.KEY";
    static final String ACTION_LAUNCH = "com.universalhub.app.LAUNCH";
    static final String EXTRA = "value";

    @Override
    public void onReceive(Context ctx, Intent intent) {
        String value = intent.getStringExtra(EXTRA);
        if (value == null) return;
        buzz(ctx);
        PendingResult pending = goAsync();
        Hub hub = new Hub(ctx);
        new Thread(() -> {
            try {
                if (ACTION_LAUNCH.equals(intent.getAction())) hub.launch(value);
                else hub.key(value);
            } catch (Exception e) {
                Shortcuts.toast(ctx, e.getMessage());
            } finally {
                pending.finish();
            }
        }).start();
    }

    private static void buzz(Context ctx) {
        try {
            Vibrator v = ctx.getSystemService(Vibrator.class);
            if (v != null) v.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK));
        } catch (Exception ignored) {
        }
    }
}
