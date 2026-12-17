package com.papyjarvis.al;

import android.bluetooth.BluetoothAdapter;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;

/** Runs user-configured routines when Wi-Fi or Bluetooth connects/turns on. */
public class ConnectivityTriggerReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context ctx, Intent intent) {
        if (intent == null || intent.getAction() == null || ctx == null) return;
        String action = intent.getAction();
        RootShell.init(ctx);
        try {
            if (ConnectivityManager.CONNECTIVITY_ACTION.equals(action)) {
                if (!PapyJarvisPrefs.isWifiRoutineEnabled(ctx)) return;
                ConnectivityManager cm = (ConnectivityManager) ctx.getSystemService(Context.CONNECTIVITY_SERVICE);
                NetworkInfo ni = cm == null ? null : cm.getActiveNetworkInfo();
                if (ni == null || !ni.isConnected() || ni.getType() != ConnectivityManager.TYPE_WIFI) return;
                String routine = PapyJarvisPrefs.getRoutineWifi(ctx);
                if (routine == null || routine.trim().isEmpty()) return;
                String out = RootShell.tryOfflineCommand(ctx, routine);
                if (out == null) out = "Wi-Fi connected. Routine queued: " + routine;
                PapyJarvisPrefs.appendActionLog(ctx, "TRIGGER(WIFI): " + out);
                notify(ctx, "Wi-Fi routine", out);
            } else if (BluetoothAdapter.ACTION_STATE_CHANGED.equals(action)) {
                if (!PapyJarvisPrefs.isBtRoutineEnabled(ctx)) return;
                int state = intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR);
                if (state != BluetoothAdapter.STATE_ON) return;
                String routine = PapyJarvisPrefs.getRoutineBt(ctx);
                if (routine == null || routine.trim().isEmpty()) routine = "bluetooth status";
                String out = RootShell.tryOfflineCommand(ctx, routine);
                if (out == null) out = "Bluetooth on. Routine: " + routine;
                PapyJarvisPrefs.appendActionLog(ctx, "TRIGGER(BT): " + out);
                notify(ctx, "Bluetooth routine", out);
            }
        } catch (Throwable t) {
            PapyJarvisPrefs.appendActionLog(ctx, "TRIGGER error: " + t.getMessage());
        }
    }

    private static void notify(Context ctx, String title, String text) {
        try {
            android.app.NotificationManager nm = (android.app.NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) return;
            String ch = "papyjarvis_core_channel";
            android.app.Notification.Builder b;
            if (android.os.Build.VERSION.SDK_INT >= 26) {
                b = new android.app.Notification.Builder(ctx, ch);
            } else {
                b = new android.app.Notification.Builder(ctx);
            }
            android.app.Notification n = b.setContentTitle(title).setContentText(text)
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setAutoCancel(true).build();
            nm.notify(2201, n);
        } catch (Throwable ignored) {}
    }
}
