package com.papyjarvis.al;

import android.bluetooth.BluetoothDevice;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Watches Bluetooth device connections and runs the configured per-device routine. */
public class BtConnectorReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context ctx, Intent intent) {
        if (intent == null || !BluetoothDevice.ACTION_ACL_CONNECTED.equals(intent.getAction())) return;
        BluetoothDevice d = intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE);
        if (d == null) return;
        String name = d.getName();
        if (name == null || name.trim().isEmpty()) return;
        RootShell.init(ctx);
        String out = BtDeviceRoutines.handleDeviceConnected(ctx, name);
        if (out != null) {
            PapyJarvisPrefs.appendActionLog(ctx, "BT CONNECT: " + name + " -> " + out);
            Intent i = new Intent(ctx, PapyJarvisService.class);
            i.setAction(PapyJarvisService.ACTION_SPEAK);
            i.putExtra(PapyJarvisService.EXTRA_TEXT, out);
            ctx.startForegroundService(i);
        }
    }
}
