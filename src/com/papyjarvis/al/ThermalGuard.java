package com.papyjarvis.al;

import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.BatteryManager;

import java.util.Locale;

/** Battery health/thermal/high-drain guard. */
public final class ThermalGuard {
    private static final String PREF = "papy_thermal";

    private ThermalGuard() {}

    public static String handleCommand(Context ctx, String cmd) {
        if (ctx == null || cmd == null) return null;
        String c = cmd.trim().toLowerCase(Locale.ROOT);
        try {
            if (c.equals("battery health") || c.equals("thermal status") || c.equals("battery guard status")) {
                return status(ctx);
            }
            if (c.equals("enable thermal guard") || c.equals("thermal guard on")) {
                ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putBoolean("enabled", true).apply();
                return "Thermal/battery guard enabled, Sir.";
            }
            if (c.equals("disable thermal guard") || c.equals("thermal guard off")) {
                ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putBoolean("enabled", false).apply();
                return "Thermal/battery guard disabled, Sir.";
            }
            if (c.equals("fix battery drain") || c.equals("optimize battery now")) {
                // suggestive/safe actions
                RootShell.exec("cmd settings put global low_power 1 2>/dev/null", 3000);
                RootShell.exec("settings put system screen_brightness 60 2>/dev/null", 2000);
                return "I turned on battery saver and lowered brightness, Sir. Say 'open battery settings' for more.";
            }
        } catch (Throwable t) {
            return "Battery guard failed: " + t.getMessage();
        }
        return null;
    }

    public static String status(Context ctx) {
        try {
            Intent b = ctx.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            if (b == null) return "Battery status unavailable, Sir.";
            int level = b.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
            int scale = b.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
            int pct = scale > 0 ? level * 100 / scale : level;
            int temp = b.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -1); // tenths C
            double c = temp > 0 ? (temp / 10.0) : -1;
            int health = b.getIntExtra(BatteryManager.EXTRA_HEALTH, BatteryManager.BATTERY_HEALTH_UNKNOWN);
            String h = healthName(health);
            return "Battery " + pct + "%, temp " + (c >= 0 ? String.format(Locale.US, "%.1f°C", c) : "unknown") + ", health " + h + ".";
        } catch (Throwable t) {
            return "Battery status unavailable: " + t.getMessage();
        }
    }

    /** Returns alert or null. */
    public static String check(Context ctx) {
        if (ctx == null) return null;
        try {
            android.content.SharedPreferences sp = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE);
            if (!sp.getBoolean("enabled", true)) return null;
            Intent b = ctx.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            if (b == null) return null;
            int level = b.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
            int scale = b.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
            int pct = scale > 0 ? level * 100 / scale : level;
            int temp = b.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -1);
            double c = temp > 0 ? (temp / 10.0) : -1;
            int status = b.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
            boolean charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL;

            long now = System.currentTimeMillis();
            long lastPctTs = sp.getLong("last_pct_ts", 0);
            int lastPct = sp.getInt("last_pct", pct);
            // drain sampling
            if (lastPctTs == 0) {
                sp.edit().putLong("last_pct_ts", now).putInt("last_pct", pct).apply();
                return null;
            }
            String alert = null;
            // overheat
            boolean hotWas = sp.getBoolean("hot_fired", false);
            if (c >= 42.0 && !hotWas) {
                sp.edit().putBoolean("hot_fired", true).apply();
                alert = "Phone is hot (" + String.format(Locale.US, "%.1f°C", c) + "), Sir. I suggest dimming screen, enabling battery saver, or closing heavy apps. Say 'optimize battery now'.";
            } else if (c > 0 && c < 39.0 && hotWas) {
                sp.edit().putBoolean("hot_fired", false).apply();
            }

            // high drain: dropped >= 8% in 15 min while not charging
            long dt = now - lastPctTs;
            if (dt >= 15 * 60_000L) {
                int drop = lastPct - pct;
                boolean drainWas = sp.getBoolean("drain_fired", false);
                if (!charging && drop >= 8 && !drainWas) {
                    sp.edit().putBoolean("drain_fired", true).putLong("last_pct_ts", now).putInt("last_pct", pct).apply();
                    String msg = "Battery drained " + drop + "% in 15 minutes (" + pct + "% left), Sir. Say 'optimize battery now' or 'open battery settings'.";
                    return alert == null ? msg : alert + " " + msg;
                }
                if (drop < 4 || charging) sp.edit().putBoolean("drain_fired", false).apply();
                sp.edit().putLong("last_pct_ts", now).putInt("last_pct", pct).apply();
            }
            return alert;
        } catch (Throwable t) { return null; }
    }

    private static String healthName(int h) {
        switch (h) {
            case BatteryManager.BATTERY_HEALTH_GOOD: return "good";
            case BatteryManager.BATTERY_HEALTH_OVERHEAT: return "overheat";
            case BatteryManager.BATTERY_HEALTH_DEAD: return "dead";
            case BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE: return "over-voltage";
            case BatteryManager.BATTERY_HEALTH_COLD: return "cold";
            default: return "unknown";
        }
    }
}
