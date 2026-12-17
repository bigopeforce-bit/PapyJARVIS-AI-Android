package com.papyjarvis.al;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.Locale;

public final class BtDeviceRoutines {

    private static final String PREF = "papy_btroutine";
    private static final String KEY_DEVICE = "device_name";
    private static final String KEY_COMMAND = "command";
    private static final String KEY_ENABLED = "enabled";

    private BtDeviceRoutines() {}

    public static void configure(Context ctx, String deviceName, String command) {
        try {
            SharedPreferences sp = prefs(ctx);
            sp.edit()
                    .putString(KEY_DEVICE, safe(deviceName))
                    .putString(KEY_COMMAND, safe(command))
                    .putBoolean(KEY_ENABLED, true)
                    .apply();
        } catch (Throwable ignored) {}
    }

    public static boolean isConfigured(Context ctx) {
        try {
            SharedPreferences sp = prefs(ctx);
            String dev = sp.getString(KEY_DEVICE, "");
            String cmd = sp.getString(KEY_COMMAND, "");
            return dev != null && !dev.trim().isEmpty() && cmd != null && !cmd.trim().isEmpty();
        } catch (Throwable t) {
            return false;
        }
    }

    /**
     * Called when a BT device connects. Returns null unless the name matches the configured
     * device (case-insensitive contains). When matched, runs configured command via RootShell.exec
     * and returns a readable result.
     */
    public static String handleDeviceConnected(Context ctx, String deviceName) {
        try {
            if (ctx == null || !isConfigured(ctx)) return null;
            SharedPreferences sp = prefs(ctx);
            if (!sp.getBoolean(KEY_ENABLED, true)) return null;
            String configured = safe(sp.getString(KEY_DEVICE, ""));
            String incoming = safe(deviceName);
            if (configured.isEmpty() || incoming.isEmpty()) return null;
            if (!incoming.toLowerCase(Locale.US).contains(configured.toLowerCase(Locale.US))) return null;

            String cmd = safe(sp.getString(KEY_COMMAND, ""));
            if (cmd.isEmpty()) return "BT device matched (" + incoming + ") but no routine command configured.";
            RootShell.ExecResult res = RootShell.exec(cmd, 20000);
            String out = res == null ? "" : res.combined();
            if (out.length() > 400) out = out.substring(0, 400) + "...";
            return "BT routine triggered for '" + incoming + "'. Ran: " + cmd
                    + (out.isEmpty() ? "" : "\n" + out);
        } catch (Throwable t) {
            return null;
        }
    }

    /**
     * Handles car/BT routine configuration commands. Returns null if not a BT-routine command.
     */
    public static String handleCommand(Context ctx, String cmd) {
        if (cmd == null) return null;
        String c = cmd.trim();
        if (c.isEmpty()) return null;
        String lc = c.toLowerCase(Locale.US);

        if (lc.equals("car routine") || lc.equals("bt routine") || lc.equals("bluetooth routine")) {
            return getSummary(ctx);
        }

        if (lc.equals("clear car routine") || lc.equals("clear bt routine") || lc.equals("delete car routine")) {
            prefs(ctx).edit().clear().apply();
            return "Car/BT routine cleared.";
        }

        if (lc.equals("car routine on") || lc.equals("enable car routine")) {
            if (!isConfigured(ctx)) return "Car routine not configured. Say: set car routine <device> => <command>.";
            prefs(ctx).edit().putBoolean(KEY_ENABLED, true).apply();
            return "Car routine enabled.";
        }
        if (lc.equals("car routine off") || lc.equals("disable car routine")) {
            prefs(ctx).edit().putBoolean(KEY_ENABLED, false).apply();
            return "Car routine disabled.";
        }

        // "set car routine <device> => <command>" or "set car routine <device> = <command>"
        java.util.regex.Matcher m = java.util.regex.Pattern.compile(
                "(?i)^set\\s+(?:car|bt|bluetooth)\\s+routine\\s+(.+?)\\s*(?:=>|=|->)\\s*(.+)$").matcher(c);
        if (m.find()) {
            String device = m.group(1).trim();
            String command = m.group(2).trim();
            if (device.isEmpty() || command.isEmpty()) return "Usage: set car routine <device name> => <command>";
            configure(ctx, device, command);
            return "Car routine saved: when '" + device + "' connects, run: " + command;
        }

        // "car routine: <command>" (sets command for already-configured device)
        java.util.regex.Matcher m2 = java.util.regex.Pattern.compile("(?i)^(?:car|bt|bluetooth)\\s+routine\\s*:\\s*(.+)$").matcher(c);
        if (m2.find()) {
            String command = m2.group(1).trim();
            SharedPreferences sp = prefs(ctx);
            String device = safe(sp.getString(KEY_DEVICE, ""));
            if (device.isEmpty()) {
                return "No car device set yet. Say: set car routine <device name> => <command>.";
            }
            configure(ctx, device, command);
            return "Car routine command updated for '" + device + "': " + command;
        }

        // "set car device <name>"
        java.util.regex.Matcher m3 = java.util.regex.Pattern.compile("(?i)^set\\s+car\\s+device\\s+(.+)$").matcher(c);
        if (m3.find()) {
            String device = m3.group(1).trim();
            SharedPreferences sp = prefs(ctx);
            String command = safe(sp.getString(KEY_COMMAND, ""));
            sp.edit().putString(KEY_DEVICE, device).putBoolean(KEY_ENABLED, true).apply();
            if (command.isEmpty()) return "Car device saved as '" + device + "'. Now set command with: car routine: <command>.";
            return "Car device saved as '" + device + "' (command kept).";
        }

        return null;
    }

    private static String getSummary(Context ctx) {
        try {
            SharedPreferences sp = prefs(ctx);
            String dev = safe(sp.getString(KEY_DEVICE, ""));
            String cmd = safe(sp.getString(KEY_COMMAND, ""));
            boolean en = sp.getBoolean(KEY_ENABLED, true);
            if (dev.isEmpty() && cmd.isEmpty()) return "Car/BT routine: not configured.";
            return "Car/BT routine: " + (en ? "on" : "off") + " device=[" + dev + "] command=[" + cmd + "]";
        } catch (Throwable t) {
            return "Car/BT routine: unavailable.";
        }
    }

    private static SharedPreferences prefs(Context ctx) {
        return ctx.getApplicationContext().getSharedPreferences(PREF, Context.MODE_PRIVATE);
    }

    private static String safe(String s) { return s == null ? "" : s.trim(); }
}
