package com.universalhub.app;

import android.content.Context;
import android.content.Intent;
import android.content.pm.ShortcutInfo;
import android.content.pm.ShortcutManager;
import android.graphics.Bitmap;
import android.graphics.drawable.Icon;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;

/** One-tap home-screen icons like "Netflix on TV". */
public final class Shortcuts {
    private Shortcuts() {}

    /** Call off the main thread (it may download the app's icon). */
    public static void pin(Context ctx, Hub hub, String appId, String name) {
        ShortcutManager sm = ctx.getSystemService(ShortcutManager.class);
        if (sm == null || !sm.isRequestPinShortcutSupported()) {
            toast(ctx, "Your home screen doesn't support adding shortcuts.");
            return;
        }
        // Adaptive icons get masked by the launcher; keep the logo inside the safe zone.
        Bitmap bmp = Icons.square(hub.icon(appId), name, 216, 0.2f, false);

        Intent intent = new Intent(ctx, LaunchOnTvActivity.class)
                .setAction(Intent.ACTION_VIEW)
                .putExtra(LaunchOnTvActivity.EXTRA_APP_ID, appId)
                .putExtra(LaunchOnTvActivity.EXTRA_NAME, name);

        ShortcutInfo info = new ShortcutInfo.Builder(ctx, "tv-" + appId)
                .setShortLabel(name)
                .setLongLabel(name + " on TV")
                .setIcon(Icon.createWithAdaptiveBitmap(bmp))
                .setIntent(intent)
                .build();

        new Handler(Looper.getMainLooper()).post(() -> {
            try {
                sm.requestPinShortcut(info, null);
            } catch (Exception e) {
                toast(ctx, "Couldn't add the shortcut.");
            }
        });
    }

    static void toast(Context ctx, String msg) {
        Context app = ctx.getApplicationContext();
        new Handler(Looper.getMainLooper()).post(() -> Toast.makeText(app, msg, Toast.LENGTH_SHORT).show());
    }
}
