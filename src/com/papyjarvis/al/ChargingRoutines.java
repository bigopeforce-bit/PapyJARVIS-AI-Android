package com.papyjarvis.al;

import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.os.BatteryManager;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Charging/battery state routines. */
public final class ChargingRoutines {
    private static final String PREF = "papy_charging";

    private ChargingRoutines() {}

    public static String handleCommand(Context ctx, String cmd) {
        if (ctx == null || cmd == null) return null;
        String c = cmd.trim();
        String lc = c.toLowerCase(Locale.ROOT);
        try {
            Matcher onPlug = Pattern.compile("^(?:when|if) (?:charging|plugged in|charger connected)[, ]+(?:run|do|say|announce|remind me to) (.+)$", Pattern.CASE_INSENSITIVE).matcher(c);
            if (onPlug.find()) {
                ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putString("on_plug", onPlug.group(1).trim()).putBoolean("on_plug_enabled", true).apply();
                return "Charging routine saved, Sir. When plugged in I'll: " + onPlug.group(1).trim();
            }
            Matcher onFull = Pattern.compile("^(?:when|if) (?:battery full|fully charged|battery is full)[, ]+(?:run|do|say|announce|remind me to) (.+)$", Pattern.CASE_INSENSITIVE).matcher(c);
            if (onFull.find()) {
                ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putString("on_full", onFull.group(1).trim()).putBoolean("on_full_enabled", true).apply();
                return "Battery-full routine saved, Sir.";
            }
            if (lc.equals("clear charging routines") || lc.equals("clear battery routines")) {
                ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().clear().apply();
                return "Charging/battery routines cleared, Sir.";
            }
            if (lc.equals("show charging routines") || lc.equals("show battery routines")) {
                SharedPreferences sp = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE);
                StringBuilder sb = new StringBuilder("Charging routines:\n");
                if (sp.getBoolean("on_plug_enabled", false)) sb.append("- on plug: ").append(sp.getString("on_plug", "")).append('\n');
                if (sp.getBoolean("on_full_enabled", false)) sb.append("- on full: ").append(sp.getString("on_full", "")).append('\n');
                if (sb.toString().equals("Charging routines:\n")) return "No charging routines set, Sir.";
                return sb.toString().trim();
            }
            if (lc.equals("nightly charging profile on") || lc.equals("enable nightly charging profile")) {
                ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putBoolean("night_profile", true).apply();
                return "Nightly charging profile enabled, Sir. I'll go quiet when charging at night.";
            }
            if (lc.equals("nightly charging profile off") || lc.equals("disable nightly charging profile")) {
                ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putBoolean("night_profile", false).apply();
                return "Nightly charging profile disabled, Sir.";
            }
        } catch (Throwable t) {
            return "Charging routine failed: " + t.getMessage();
        }
        return null;
    }

    /** Returns a message/action to run, or null. */
    public static String check(Context ctx) {
        if (ctx == null) return null;
        try {
            SharedPreferences sp = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE);
            IntentFilter f = new IntentFilter(Intent.ACTION_BATTERY_CHANGED);
            Intent b = ctx.registerReceiver(null, f);
            if (b == null) return null;
            int status = b.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
            boolean charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL;
            boolean full = status == BatteryManager.BATTERY_STATUS_FULL;
            int level = b.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
            int scale = b.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
            int pct = scale > 0 ? (level * 100 / scale) : level;
            if (pct >= 100) full = true;

            boolean wasCharging = sp.getBoolean("was_charging", false);
            boolean wasFull = sp.getBoolean("was_full", false);
            String result = null;

            if (charging && !wasCharging && sp.getBoolean("on_plug_enabled", false)) {
                String action = sp.getString("on_plug", "");
                if (action != null && !action.isEmpty()) result = "RUN:" + action;
            }
            if (full && !wasFull && sp.getBoolean("on_full_enabled", false)) {
                String action = sp.getString("on_full", "");
                if (action != null && !action.isEmpty()) result = "RUN:" + action;
            }
            // nightly charging profile
            if (charging && !wasCharging && sp.getBoolean("night_profile", false)) {
                int hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY);
                if (hour >= 22 || hour < 6) {
                    RootShell.exec("settings put global zen_mode 1 2>/dev/null", 2000);
                    RootShell.exec("cmd media_session volume --stream 3 --set 0 2>/dev/null", 2000);
                    if (result == null) result = "Nightly charging profile applied, Sir.";
                }
            }

            sp.edit().putBoolean("was_charging", charging).putBoolean("was_full", full).apply();
            return result;
        } catch (Throwable t) { return null; }
    }
}
