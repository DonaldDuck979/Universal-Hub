package com.universalhub.app;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.bluetooth.BluetoothClass;
import android.bluetooth.BluetoothDevice;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;

import org.json.JSONObject;

/**
 * When earbuds/headphones connect to the phone and the TV is on, offer to
 * send the TV's sound to them: one tap opens Roku's app, where you tap the
 * headphone icon (Private Listening).
 */
public class BudsReceiver extends BroadcastReceiver {

    static final String ROKU_APP = "com.roku.remote";
    private static final String CHANNEL = "buds";
    private static final int NOTIFICATION_ID = 41;
    private static final long QUIET_MS = 10 * 60_000;   // don't ask again for 10 minutes

    @Override
    public void onReceive(Context ctx, Intent intent) {
        if (!BluetoothDevice.ACTION_ACL_CONNECTED.equals(intent.getAction())) return;
        Store store = new Store(ctx);
        if (!store.budsPrompt() || !isAudioDevice(intent)) return;
        if (System.currentTimeMillis() - store.budsLastPrompt() < QUIET_MS) return;

        PendingResult pending = goAsync();
        new Thread(() -> {
            try {
                // Give the buds a moment to finish connecting, then check the TV
                Thread.sleep(1500);
                if (tvIsOn(ctx)) {
                    store.setBudsLastPrompt(System.currentTimeMillis());
                    show(ctx);
                }
            } catch (Exception ignored) {
            } finally {
                pending.finish();
            }
        }).start();
    }

    @SuppressWarnings("deprecation")
    private static boolean isAudioDevice(Intent intent) {
        try {
            BluetoothDevice d = Build.VERSION.SDK_INT >= 33
                    ? intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice.class)
                    : intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE);
            if (d == null || d.getBluetoothClass() == null) return true;   // can't tell: assume yes
            return d.getBluetoothClass().getMajorDeviceClass() == BluetoothClass.Device.Major.AUDIO_VIDEO;
        } catch (SecurityException e) {
            return false;
        }
    }

    static boolean tvIsOn(Context ctx) {
        try {
            Hub hub = new Hub(ctx);
            if (hub.store.ip() == null) return false;
            JSONObject info = hub.call(Roku::deviceInfo);
            return "PowerOn".equalsIgnoreCase(info.optString("power", "PowerOn"));
        } catch (Exception e) {
            return false;
        }
    }

    /** Shows the "Listen on your earbuds?" notification. */
    static void show(Context ctx) {
        NotificationManager nm = ctx.getSystemService(NotificationManager.class);
        if (nm == null) return;
        if (Build.VERSION.SDK_INT >= 33
                && ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            return;
        }
        nm.createNotificationChannel(new NotificationChannel(CHANNEL, "TV sound to earbuds",
                NotificationManager.IMPORTANCE_HIGH));

        Intent open = ctx.getPackageManager().getLaunchIntentForPackage(ROKU_APP);
        boolean installed = open != null;
        if (!installed) open = new Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=" + ROKU_APP));
        open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        PendingIntent tap = PendingIntent.getActivity(ctx, 0, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Notification n = new Notification.Builder(ctx, CHANNEL)
                .setSmallIcon(R.drawable.ic_launcher_monochrome)
                .setContentTitle("Listen to the TV on your earbuds?")
                .setContentText(installed
                        ? "Tap to open Roku, then tap the 🎧 headphone icon."
                        : "Tap to install Roku's app, which sends TV sound to your earbuds.")
                .setContentIntent(tap)
                .setAutoCancel(true)
                .setTimeoutAfter(5 * 60_000)
                .setCategory(Notification.CATEGORY_RECOMMENDATION)
                .build();
        nm.notify(NOTIFICATION_ID, n);
    }
}
