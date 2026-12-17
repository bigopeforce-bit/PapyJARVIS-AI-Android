package com.papyjarvis.al;

import android.content.Context;

import java.util.Locale;

/** Small device actions: scroll, back/home/recents, battery low-battery watch. */
public final class DeviceActions {
    private static final String PREF = "papy_device_actions";

    private DeviceActions() {}

    public static String handleCommand(Context ctx, String cmd) {
        if (ctx == null || cmd == null) return null;
        String c = cmd.trim().toLowerCase(Locale.ROOT);
        try {
            if (c.equals("scroll down")) { RootShell.exec("input swipe 540 1600 540 600 300", 3000); return "Scrolled down, Sir."; }
            if (c.equals("scroll up")) { RootShell.exec("input swipe 540 600 540 1600 300", 3000); return "Scrolled up, Sir."; }
            if (c.equals("go back") || c.equals("press back")) { RootShell.exec("input keyevent 4", 2000); return "Back, Sir."; }
            if (c.equals("go home") || c.equals("press home")) { RootShell.exec("input keyevent 3", 2000); return "Home, Sir."; }
            if (c.equals("open recents") || c.equals("recent apps")) { RootShell.exec("input keyevent 187", 2000); return "Recents, Sir."; }
            if (c.equals("lock screen")) { RootShell.exec("input keyevent 223", 2000); return "Locking, Sir."; }
            if (c.startsWith("type ")) {
                String text = cmd.trim().substring(5);
                if (text.isEmpty()) return "What should I type, Sir?";
                ScreenVision.typeTextUnicode(ctx, text);
                return "Typed, Sir.";
            }
            if (c.equals("enable low battery alert") || c.equals("watch battery")) {
                ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putBoolean("battery_watch", true).apply();
                return "Low battery alerts enabled, Sir.";
            }
            if (c.equals("disable low battery alert")) {
                ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putBoolean("battery_watch", false).apply();
                return "Low battery alerts disabled, Sir.";
            }
            if (c.equals("enable auto driving mode") || c.equals("driving mode auto on")) {
                ctx.getSharedPreferences("papy_modes", Context.MODE_PRIVATE).edit().putBoolean("driving_auto", true).apply();
                return "Auto driving mode enabled, Sir. I'll switch on when you're moving fast.";
            }
            if (c.equals("disable auto driving mode") || c.equals("driving mode auto off")) {
                ctx.getSharedPreferences("papy_modes", Context.MODE_PRIVATE).edit().putBoolean("driving_auto", false).apply();
                return "Auto driving mode disabled, Sir.";
            }
        } catch (Throwable t) {
            return "Action failed: " + t.getMessage();
        }
        return null;
    }

    /** Returns alert message when battery crosses below 20% (once). */
    public static String checkBattery(Context ctx) {
        if (ctx == null) return null;
        try {
            android.content.SharedPreferences sp = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE);
            if (!sp.getBoolean("battery_watch", true)) return null; // on by default
            android.os.BatteryManager bm = (android.os.BatteryManager) ctx.getSystemService(Context.BATTERY_SERVICE);
            if (bm == null) return null;
            int level = bm.getIntProperty(android.os.BatteryManager.BATTERY_PROPERTY_CAPACITY);
            if (level < 0) return null;
            boolean wasLow = sp.getBoolean("battery_low_fired", false);
            if (level <= 20 && !wasLow) {
                sp.edit().putBoolean("battery_low_fired", true).apply();
                return "Battery is low at " + level + "%, Sir.";
            }
            if (level >= 25 && wasLow) {
                sp.edit().putBoolean("battery_low_fired", false).apply();
            }
        } catch (Throwable ignored) {}
        return null;
    }
}
