package com.universalhub.app;

import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.Context;
import android.view.View;
import android.widget.RemoteViews;

import java.util.List;

/** Home-screen dock: the apps pinned in the hub, one tap opens them on the TV. */
public class DockWidget extends AppWidgetProvider {

    private static final int[] SLOTS = {R.id.dock_1, R.id.dock_2, R.id.dock_3, R.id.dock_4};

    @Override
    public void onUpdate(Context ctx, AppWidgetManager mgr, int[] ids) {
        PendingResult pending = goAsync();
        new Thread(() -> {
            try {
                update(ctx, mgr, ids);
            } finally {
                pending.finish();
            }
        }).start();
    }

    /** May download icons: call off the main thread. */
    static void update(Context ctx, AppWidgetManager mgr, int[] ids) {
        Hub hub = new Hub(ctx);
        List<String> dock = hub.store.list("dock");
        RemoteViews v = new RemoteViews(ctx.getPackageName(), R.layout.widget_dock);

        v.setViewVisibility(R.id.dock_empty, dock.isEmpty() ? View.VISIBLE : View.GONE);
        v.setOnClickPendingIntent(R.id.dock_empty, Widgets.openApp(ctx));

        for (int i = 0; i < SLOTS.length; i++) {
            if (i < dock.size()) {
                String id = dock.get(i);
                String name = hub.store.appName(id);
                v.setViewVisibility(SLOTS[i], View.VISIBLE);
                v.setImageViewBitmap(SLOTS[i], Icons.square(hub.icon(id), name, 144, 0.08f, true));
                v.setContentDescription(SLOTS[i], name + " on TV");
                v.setOnClickPendingIntent(SLOTS[i], Widgets.launchIntent(ctx, id));
            } else {
                v.setViewVisibility(SLOTS[i], dock.isEmpty() ? View.GONE : View.INVISIBLE);
            }
        }
        mgr.updateAppWidget(ids, v);
    }
}
