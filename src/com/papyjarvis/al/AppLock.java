package com.papyjarvis.al;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

import java.util.Locale;

public final class AppLock {

    public static final String PREFS_NAME = "papy_applock";
    public static final String KEY_ENABLED = "enabled";
    public static final String EXTRA_APP_LOCK = "app_lock";
    public static final String TOKEN_HIDE_PAPY = "HIDE_PAPY";

    private static volatile boolean unlocked = false;

    private AppLock() {}

    private static SharedPreferences prefs(Context ctx) {
        return ctx.getApplicationContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    public static boolean isEnabled(Context ctx) {
        if (ctx == null) return false;
        try {
            return prefs(ctx).getBoolean(KEY_ENABLED, false);
        } catch (Throwable t) {
            return false;
        }
    }

    public static void setEnabled(Context ctx, boolean v) {
        if (ctx == null) return;
        try {
            prefs(ctx).edit().putBoolean(KEY_ENABLED, v).apply();
            if (!v) {
                // If lock is disabled, don't keep app in locked state.
                unlocked = true;
            } else {
                unlocked = false;
            }
        } catch (Throwable ignored) {}
    }

    public static boolean isUnlocked() {
        return unlocked;
    }

    public static void markUnlocked() {
        unlocked = true;
    }

    public static void markLocked() {
        unlocked = false;
    }

    /**
     * Returns an Intent to SecureConfirmActivity for app-lock unlock flow.
     * SecureConfirmActivity (integrator-updated) should forward to app unlock
     * when extra "app_lock" is true.
     */
    public static Intent unlockIntent(Context ctx) {
        Intent i = new Intent(ctx, SecureConfirmActivity.class);
        i.putExtra(EXTRA_APP_LOCK, true);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        return i;
    }

    /**
     * Handles app-lock related voice/text commands.
     * Returns:
     * - "HIDE_PAPY" token for "hide papy" (integrator hides orb)
     * - readable string for handled commands
     * - null if not an app-lock command
     */
    public static String handleCommand(Context ctx, String cmd) {
        if (ctx == null || cmd == null) return null;
        String c = cmd.trim().toLowerCase(Locale.ROOT);
        if (c.isEmpty()) return null;
        try {
            if (c.equals("hide papy") || c.equals("hide papyjarvis") || c.equals("hide jarvis")
                    || c.equals("hide orb") || c.equals("hide the orb")) {
                markLocked();
                return TOKEN_HIDE_PAPY;
            }

            if (c.equals("app lock on") || c.equals("enable app lock") || c.equals("turn app lock on")
                    || c.equals("lock the app")) {
                setEnabled(ctx, true);
                return "App lock enabled, Sir. The app is now locked.";
            }

            if (c.equals("app lock off") || c.equals("disable app lock") || c.equals("turn app lock off")) {
                setEnabled(ctx, false);
                return "App lock disabled, Sir.";
            }

            if (c.equals("lock app") || c.equals("lock papy") || c.equals("lock papyjarvis")) {
                if (!isEnabled(ctx)) {
                    setEnabled(ctx, true);
                } else {
                    markLocked();
                }
                return "PapyJARVIS is locked, Sir.";
            }

            if (c.equals("unlock app") || c.equals("unlock papy") || c.equals("unlock papyjarvis")) {
                if (!isEnabled(ctx)) {
                    return "App lock is not enabled, Sir.";
                }
                // Caller/integrator should start unlockIntent(ctx) to perform secure unlock.
                return "Please confirm your identity to unlock PapyJARVIS, Sir.";
            }

            if (c.equals("trust home for unlock") || c.equals("trusted place on") || c.equals("enable trusted home unlock")) {
                prefs(ctx).edit().putBoolean("trusted_home", true).apply();
                return "Trusted home unlock enabled, Sir. I'll stay unlocked at home and lock when you leave.";
            }
            if (c.equals("trusted place off") || c.equals("disable trusted home unlock")) {
                prefs(ctx).edit().putBoolean("trusted_home", false).apply();
                return "Trusted home unlock disabled, Sir.";
            }

            return null;
        } catch (Throwable t) {
            return null;
        }
    }

    /**
     * Convenience: whether the app should be considered locked right now.
     */
    public static boolean isLockedNow(Context ctx) {
        try {
            return isEnabled(ctx) && !isUnlocked();
        } catch (Throwable t) {
            return false;
        }
    }
}
