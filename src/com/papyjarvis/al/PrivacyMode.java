package com.papyjarvis.al;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.Locale;

/** Privacy mode: pause action/journal logging and memory learning; wipe recent log. */
public final class PrivacyMode {
    private static final String PREF = "papy_privacy_mode";
    private PrivacyMode() {}

    public static boolean isEnabled(Context ctx) {
        if (ctx == null) return false;
        try { return ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).getBoolean("enabled", false); }
        catch (Throwable t) { return false; }
    }

    public static String handleCommand(Context ctx, String cmd) {
        if (ctx == null || cmd == null) return null;
        String c = cmd.trim().toLowerCase(Locale.ROOT);
        try {
            SharedPreferences sp = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE);
            if (c.equals("privacy mode on") || c.equals("enable privacy mode") || c.equals("pause logging")) {
                sp.edit().putBoolean("enabled", true).apply();
                return "Privacy mode on, Sir. I'll pause action logging and memory learning.";
            }
            if (c.equals("privacy mode off") || c.equals("disable privacy mode") || c.equals("resume logging")) {
                sp.edit().putBoolean("enabled", false).apply();
                return "Privacy mode off, Sir.";
            }
            if (c.equals("privacy mode status")) {
                return "Privacy mode is " + (isEnabled(ctx) ? "on" : "off") + ", Sir.";
            }
            if (c.equals("wipe last hour") || c.equals("clear last hour") || c.equals("delete last hour")) {
                // best-effort: clear action log entirely (simple/ safe)
                PapyJarvisPrefs.clearActionLog(ctx);
                return "Recent action log cleared, Sir.";
            }
            if (c.equals("wipe logs") || c.equals("clear logs")) {
                PapyJarvisPrefs.clearActionLog(ctx);
                return "Action logs cleared, Sir.";
            }
        } catch (Throwable t) {
            return "Privacy command failed: " + t.getMessage();
        }
        return null;
    }
}
