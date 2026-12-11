package com.universalhub.app;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;

/** Shared helpers for the home-screen widgets. */
public final class Widgets {
    private Widgets() {}

    static PendingIntent keyIntent(Context ctx, String key) {
        return broadcast(ctx, WidgetActionReceiver.ACTION_KEY, key);
    }

    static PendingIntent launchIntent(Context ctx, String appId) {
        return broadcast(ctx, WidgetActionReceiver.ACTION_LAUNCH, appId);
    }

    private static PendingIntent broadcast(Context ctx, String action, String value) {
        Intent i = new Intent(ctx, WidgetActionReceiver.class)
                .setAction(action)
                .setData(Uri.parse("hub://" + action + "/" + Uri.encode(value)))   // keeps each button distinct
                .putExtra(WidgetActionReceiver.EXTRA, value);
        return PendingIntent.getBroadcast(ctx, 0, i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    static PendingIntent openApp(Context ctx) {
        Intent i = new Intent(ctx, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        return PendingIntent.getActivity(ctx, 0, i, PendingIntent.FLAG_IMMUTABLE);
    }

    /** Redraw every widget, e.g. after the dock changed. */
    public static void refreshAll(Context ctx) {
        AppWidgetManager mgr = AppWidgetManager.getInstance(ctx);
        int[] dock = mgr.getAppWidgetIds(new ComponentName(ctx, DockWidget.class));
        if (dock.length > 0) DockWidget.update(ctx, mgr, dock);
        int[] remote = mgr.getAppWidgetIds(new ComponentName(ctx, RemoteWidget.class));
        if (remote.length > 0) RemoteWidget.update(ctx, mgr, remote);
    }
}
