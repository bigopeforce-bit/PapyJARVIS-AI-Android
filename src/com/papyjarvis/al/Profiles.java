package com.papyjarvis.al;

import android.content.Context;

import java.util.Locale;

/** Quick profiles bundling common device settings. */
public final class Profiles {
    private Profiles() {}

    public static String handleCommand(Context ctx, String cmd) {
        if (ctx == null || cmd == null) return null;
        String c = cmd.trim().toLowerCase(Locale.ROOT);
        String name = null;
        if (c.equals("home profile") || c.equals("profile home") || c.equals("switch to home profile")) name = "home";
        else if (c.equals("work profile") || c.equals("profile work") || c.equals("switch to work profile")) name = "work";
        else if (c.equals("night profile") || c.equals("profile night") || c.equals("switch to night profile")) name = "night";
        else if (c.equals("car profile") || c.equals("profile car") || c.equals("switch to car profile")) name = "car";
        else if (c.equals("outside profile") || c.equals("profile outside")) name = "outside";
        if (name == null) return null;
        try {
            apply(ctx, name);
            PapyJarvisPrefs.appendActionLog(ctx, "PROFILE: " + name);
            return "Profile '" + name + "' applied, Sir.";
        } catch (Throwable t) {
            return "Profile failed: " + t.getMessage();
        }
    }

    private static void apply(Context ctx, String name) {
        if (name.equals("home")) {
            RootShell.exec("settings put global zen_mode 0", 2000);
            RootShell.exec("cmd media_session volume --stream 3 --set 8", 2000);
            RootShell.exec("svc wifi enable", 4000);
        } else if (name.equals("work")) {
            RootShell.exec("settings put global zen_mode 1", 2000);
            RootShell.exec("cmd media_session volume --stream 3 --set 2", 2000);
            RootShell.exec("svc wifi enable", 4000);
        } else if (name.equals("night")) {
            RootShell.exec("settings put global zen_mode 1", 2000);
            RootShell.exec("cmd media_session volume --stream 3 --set 0", 2000);
            RootShell.exec("settings put system screen_brightness 20", 2000);
        } else if (name.equals("car")) {
            RootShell.exec("settings put global zen_mode 1", 2000);
            RootShell.exec("cmd media_session volume --stream 3 --set 10", 2000);
            RootShell.exec("svc bluetooth enable", 4000);
            ctx.getSharedPreferences("papy_modes", Context.MODE_PRIVATE).edit().putBoolean("driving", true).apply();
        } else if (name.equals("outside")) {
            RootShell.exec("settings put global zen_mode 0", 2000);
            RootShell.exec("cmd media_session volume --stream 3 --set 12", 2000);
            RootShell.exec("settings put system screen_brightness 255", 2000);
        }
    }
}
