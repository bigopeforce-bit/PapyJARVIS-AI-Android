package com.papyjarvis.al;

import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.BatteryManager;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;

/** Quick device diagnostics by voice. */
public final class Diagnostics {
    private Diagnostics() {}

    public static String handleCommand(Context ctx, String cmd) {
        if (ctx == null || cmd == null) return null;
        String c = cmd.trim().toLowerCase(Locale.ROOT);
        try {
            if (c.equals("battery status") || c.equals("battery health") || c.equals("check battery")
                    || c.equals("how is my battery") || c.equals("battery level")) {
                return battery(ctx);
            }
            if (c.equals("free storage") || c.equals("storage") || c.equals("check storage")
                    || c.equals("how much storage") || c.equals("storage space")) {
                RootShell.ExecResult r = RootShell.exec("df -h /data 2>/dev/null | tail -n 1; echo ---; df -h /sdcard 2>/dev/null | tail -n 1", 5000);
                String out = (r.stdout + "\n" + r.stderr).trim();
                if (out.isEmpty()) return "Storage info unavailable, Sir.";
                return "Storage:\n" + out.replace("---", "").trim();
            }
            if (c.equals("list running apps") || c.equals("running apps") || c.equals("what apps are running")) {
                RootShell.ExecResult r = RootShell.exec("ps -A -o NAME 2>/dev/null | tail -n +2 | head -n 40", 5000);
                String out = r.stdout == null ? "" : r.stdout.trim();
                if (out.isEmpty()) return "No running app list available, Sir.";
                LinkedHashSet<String> names = new LinkedHashSet<String>();
                for (String line : out.split("\\n")) {
                    String n = line.trim();
                    if (n.isEmpty()) continue;
                    int slash = n.lastIndexOf('/');
                    if (slash >= 0 && slash + 1 < n.length()) n = n.substring(slash + 1);
                    names.add(n);
                    if (names.size() >= 25) break;
                }
                return "Running processes (sample): " + join(names);
            }
            if (c.equals("check wifi") || c.equals("wifi status") || c.equals("check wi-fi")) {
                RootShell.ExecResult r = RootShell.exec("dumpsys wifi 2>/dev/null | grep -m1 -E 'Wi-Fi is|mWifiInfo|SSID' | head -n 3", 5000);
                String out = (r.stdout + "\n" + r.stderr).trim();
                return out.isEmpty() ? "Wi-Fi status unavailable, Sir." : "Wi-Fi: " + out;
            }
            if (c.equals("check bluetooth") || c.equals("bluetooth status")) {
                RootShell.ExecResult r = RootShell.exec("dumpsys bluetooth_manager 2>/dev/null | grep -m1 -E 'enabled|state' | head -n 3", 5000);
                String out = (r.stdout + "\n" + r.stderr).trim();
                return out.isEmpty() ? "Bluetooth status unavailable, Sir." : "Bluetooth: " + out;
            }
        } catch (Throwable t) {
            return "Diagnostics failed: " + t.getMessage();
        }
        return null;
    }

    private static String battery(Context ctx) {
        try {
            BatteryManager bm = (BatteryManager) ctx.getSystemService(Context.BATTERY_SERVICE);
            if (bm != null) {
                int level = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY);
                int status = -1;
                try {
                    IntentFilter f = new IntentFilter(Intent.ACTION_BATTERY_CHANGED);
                    Intent b = ctx.registerReceiver(null, f);
                    if (b != null) status = b.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
                } catch (Throwable ignored) {}
                String st = status == BatteryManager.BATTERY_STATUS_CHARGING ? "charging"
                        : status == BatteryManager.BATTERY_STATUS_FULL ? "full"
                        : status == BatteryManager.BATTERY_STATUS_DISCHARGING ? "discharging" : "unknown";
                if (level >= 0) return "Battery: " + level + "%, " + st + ".";
            }
        } catch (Throwable ignored) {}
        RootShell.ExecResult r = RootShell.exec("dumpsys battery | grep -E 'level|status|health'", 4000);
        String out = (r.stdout + "").trim();
        return out.isEmpty() ? "Battery info unavailable, Sir." : "Battery:\n" + out;
    }

    private static String join(LinkedHashSet<String> s) {
        StringBuilder sb = new StringBuilder();
        for (String v : s) { if (sb.length() > 0) sb.append(", "); sb.append(v); }
        return sb.toString();
    }
}
