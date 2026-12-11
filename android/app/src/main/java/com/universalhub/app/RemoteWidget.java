package com.universalhub.app;

import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.Context;
import android.widget.RemoteViews;

/** Home-screen remote bar: back, rewind, play/pause, fast-forward, volume. */
public class RemoteWidget extends AppWidgetProvider {

    @Override
    public void onUpdate(Context ctx, AppWidgetManager mgr, int[] ids) {
        update(ctx, mgr, ids);
    }

    static void update(Context ctx, AppWidgetManager mgr, int[] ids) {
        RemoteViews v = new RemoteViews(ctx.getPackageName(), R.layout.widget_remote);
        v.setOnClickPendingIntent(R.id.w_back, Widgets.keyIntent(ctx, "Back"));
        v.setOnClickPendingIntent(R.id.w_rev, Widgets.keyIntent(ctx, "Rev"));
        v.setOnClickPendingIntent(R.id.w_play, Widgets.keyIntent(ctx, "Play"));
        v.setOnClickPendingIntent(R.id.w_fwd, Widgets.keyIntent(ctx, "Fwd"));
        v.setOnClickPendingIntent(R.id.w_vol_down, Widgets.keyIntent(ctx, "VolumeDown"));
        v.setOnClickPendingIntent(R.id.w_vol_up, Widgets.keyIntent(ctx, "VolumeUp"));
        v.setOnClickPendingIntent(R.id.w_open, Widgets.openApp(ctx));
        mgr.updateAppWidget(ids, v);
    }
}
