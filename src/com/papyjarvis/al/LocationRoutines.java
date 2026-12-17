package com.papyjarvis.al;

import android.Manifest;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.location.Location;
import android.location.LocationManager;
import android.os.Build;

import java.util.List;
import java.util.Locale;

public final class LocationRoutines {

    private static final String PREF = "papy_location";
    private static final String KEY_HOME_LAT = "home_lat";
    private static final String KEY_HOME_LON = "home_lon";
    private static final String KEY_RADIUS = "radius_m";
    private static final String KEY_ON_ARRIVE = "on_arrive";
    private static final String KEY_ON_LEAVE = "on_leave";
    private static final String KEY_ENABLED = "enabled";
    private static final String KEY_LAST_STATE = "last_state"; // "home", "away", "unknown"

    private LocationRoutines() {}

    public static void configureHome(Context ctx, double lat, double lon, int radiusMeters,
                                     String onArriveCommand, String onLeaveCommand) {
        try {
            SharedPreferences sp = prefs(ctx);
            sp.edit()
                    .putLong(KEY_HOME_LAT, Double.doubleToRawLongBits(lat))
                    .putLong(KEY_HOME_LON, Double.doubleToRawLongBits(lon))
                    .putInt(KEY_RADIUS, Math.max(20, radiusMeters))
                    .putString(KEY_ON_ARRIVE, safe(onArriveCommand))
                    .putString(KEY_ON_LEAVE, safe(onLeaveCommand))
                    .putBoolean(KEY_ENABLED, true)
                    .putString(KEY_LAST_STATE, "unknown")
                    .apply();
        } catch (Throwable ignored) {}
    }

    public static boolean isConfigured(Context ctx) {
        try {
            SharedPreferences sp = prefs(ctx);
            return sp.contains(KEY_HOME_LAT) && sp.contains(KEY_HOME_LON);
        } catch (Throwable t) {
            return false;
        }
    }

    public static String getSummary(Context ctx) {
        try {
            if (!isConfigured(ctx)) return "Home routine: not configured.";
            SharedPreferences sp = prefs(ctx);
            double lat = Double.longBitsToDouble(sp.getLong(KEY_HOME_LAT, 0));
            double lon = Double.longBitsToDouble(sp.getLong(KEY_HOME_LON, 0));
            int r = sp.getInt(KEY_RADIUS, 100);
            boolean enabled = sp.getBoolean(KEY_ENABLED, true);
            String state = safe(sp.getString(KEY_LAST_STATE, "unknown"));
            String arrive = safe(sp.getString(KEY_ON_ARRIVE, ""));
            String leave = safe(sp.getString(KEY_ON_LEAVE, ""));
            return "Home routine: " + (enabled ? "on" : "off")
                    + " @ " + String.format(Locale.US, "%.5f,%.5f", lat, lon)
                    + " r=" + r + "m state=" + state
                    + " arrive=[" + (arrive.isEmpty() ? "none" : arrive) + "]"
                    + " leave=[" + (leave.isEmpty() ? "none" : leave) + "]";
        } catch (Throwable t) {
            return "Home routine: unavailable.";
        }
    }

    /**
     * Checks last known location against home. Returns null if nothing changed or cannot check.
     * On transition, runs the configured command and also fires pending location reminders.
     */
    public static String check(Context ctx) {
        try {
            if (ctx == null || !isConfigured(ctx)) return null;
            SharedPreferences sp = prefs(ctx);
            if (!sp.getBoolean(KEY_ENABLED, true)) return null;
            if (!hasLocationPermission(ctx)) return null;

            Location best = getLastKnownLocation(ctx);
            if (best == null) return null;

            double homeLat = Double.longBitsToDouble(sp.getLong(KEY_HOME_LAT, 0));
            double homeLon = Double.longBitsToDouble(sp.getLong(KEY_HOME_LON, 0));
            int radius = sp.getInt(KEY_RADIUS, 100);
            float[] dist = new float[1];
            Location.distanceBetween(best.getLatitude(), best.getLongitude(), homeLat, homeLon, dist);
            boolean atHome = dist[0] <= (float) radius;

            String prev = safe(sp.getString(KEY_LAST_STATE, "unknown"));
            String now = atHome ? "home" : "away";
            if (now.equals(prev)) return null;

            sp.edit().putString(KEY_LAST_STATE, now).apply();

            // fire location reminders
            String reminderMsg = consumeLocationReminder(ctx, atHome ? "arrive" : "leave");

            // trusted place unlock rules
            try {
                android.content.SharedPreferences lp = ctx.getSharedPreferences("papy_applock", Context.MODE_PRIVATE);
                if (lp.getBoolean("trusted_home", false)) {
                    if (atHome) { AppLock.markUnlocked(); }
                    else { AppLock.markLocked(); }
                }
            } catch (Throwable ignored) {}

            String cmd = atHome ? safe(sp.getString(KEY_ON_ARRIVE, "")) : safe(sp.getString(KEY_ON_LEAVE, ""));
            String label = atHome ? "Arrived home" : "Left home";
            StringBuilder sb = new StringBuilder();
            sb.append(label).append(" (").append(Math.round(dist[0])).append("m from home).");
            if (reminderMsg != null && !reminderMsg.isEmpty()) sb.append(" Reminder: ").append(reminderMsg);
            if (!cmd.isEmpty()) {
                RootShell.ExecResult res = RootShell.exec(cmd, 20000);
                String out = res == null ? "" : res.combined();
                if (out.length() > 300) out = out.substring(0, 300) + "...";
                sb.append(" Ran: ").append(cmd);
                if (!out.isEmpty()) sb.append("\n").append(out);
            } else if (reminderMsg == null || reminderMsg.isEmpty()) {
                sb.append(" No routine command configured.");
            }
            return sb.toString();
        } catch (Throwable t) {
            return null;
        }
    }

    public static String addLocationReminder(Context ctx, String when, String message) {
        // when: "arrive" or "leave"
        try {
            SharedPreferences sp = prefs(ctx);
            String key = "arrive".equals(when) ? "remind_arrive" : "remind_leave";
            String old = safe(sp.getString(key, ""));
            String next = old.isEmpty() ? message : (old + " | " + message);
            sp.edit().putString(key, next).apply();
            return "I'll remind you when you " + ("arrive".equals(when) ? "get home" : "leave home") + ": " + message;
        } catch (Throwable t) { return "Couldn't save location reminder."; }
    }

    private static String consumeLocationReminder(Context ctx, String when) {
        try {
            SharedPreferences sp = prefs(ctx);
            String key = "arrive".equals(when) ? "remind_arrive" : "remind_leave";
            String msg = safe(sp.getString(key, ""));
            if (msg.isEmpty()) return null;
            sp.edit().remove(key).apply();
            return msg;
        } catch (Throwable t) { return null; }
    }

    /**
     * Handles home-routine commands. Returns null if not a location-routine command.
     */
    public static String handleCommand(Context ctx, String cmd) {
        if (cmd == null) return null;
        String c = cmd.trim();
        if (c.isEmpty()) return null;
        String lc = c.toLowerCase(Locale.US);

        if (lc.equals("home routine") || lc.equals("home status") || lc.equals("where is home")) {
            return getSummary(ctx);
        }

        if (lc.equals("home routine on") || lc.equals("enable home routine")) {
            if (!isConfigured(ctx)) return "Home location not set. Say: set home here.";
            prefs(ctx).edit().putBoolean(KEY_ENABLED, true).apply();
            return "Home routine enabled.";
        }
        if (lc.equals("home routine off") || lc.equals("disable home routine")) {
            prefs(ctx).edit().putBoolean(KEY_ENABLED, false).apply();
            return "Home routine disabled.";
        }

        // "set home here"
        if (lc.equals("set home here") || lc.equals("set home location here") || lc.equals("save home here")) {
            if (!hasLocationPermission(ctx)) {
                return "Location permission not granted. Grant location permission first.";
            }
            Location best = getLastKnownLocation(ctx);
            if (best == null) return "Couldn't get current location. Try again when GPS/network location is available.";
            SharedPreferences sp = prefs(ctx);
            int radius = sp.getInt(KEY_RADIUS, 100);
            String arrive = sp.getString(KEY_ON_ARRIVE, "");
            String leave = sp.getString(KEY_ON_LEAVE, "");
            configureHome(ctx, best.getLatitude(), best.getLongitude(), radius, arrive, leave);
            return "Home set to " + String.format(Locale.US, "%.5f,%.5f", best.getLatitude(), best.getLongitude())
                    + " (radius " + radius + "m).";
        }

        // "set home location to <lat> <lon>" or "set home to <lat>,<lon>"
        java.util.regex.Matcher m = java.util.regex.Pattern.compile(
                "(?i)set\\s+home(?:\\s+location)?\\s+to\\s+(-?\\d+(?:\\.\\d+)?)\\s*[, ]\\s*(-?\\d+(?:\\.\\d+)?)").matcher(c);
        if (m.find()) {
            try {
                double lat = Double.parseDouble(m.group(1));
                double lon = Double.parseDouble(m.group(2));
                SharedPreferences sp = prefs(ctx);
                int radius = sp.getInt(KEY_RADIUS, 100);
                String arrive = sp.getString(KEY_ON_ARRIVE, "");
                String leave = sp.getString(KEY_ON_LEAVE, "");
                configureHome(ctx, lat, lon, radius, arrive, leave);
                return "Home set to " + String.format(Locale.US, "%.5f,%.5f", lat, lon) + " (radius " + radius + "m).";
            } catch (Throwable t) {
                return "Couldn't parse home coordinates.";
            }
        }

        // "set home radius 150"
        java.util.regex.Matcher mr = java.util.regex.Pattern.compile("(?i)set\\s+home\\s+radius\\s+(\\d+)").matcher(c);
        if (mr.find()) {
            if (!isConfigured(ctx)) return "Home not set yet. Say: set home here.";
            int r = Integer.parseInt(mr.group(1));
            prefs(ctx).edit().putInt(KEY_RADIUS, Math.max(20, r)).apply();
            return "Home radius set to " + Math.max(20, r) + "m.";
        }

        // "set home arrive command <cmd>" / "set home leave command <cmd>"
        java.util.regex.Matcher ma = java.util.regex.Pattern.compile("(?i)set\\s+home\\s+(arrive|leave)\\s+command\\s+(.+)").matcher(c);
        if (ma.find()) {
            if (!isConfigured(ctx)) return "Home not set yet. Say: set home here.";
            String which = ma.group(1).toLowerCase(Locale.US);
            String value = ma.group(2).trim();
            if ("arrive".equals(which)) prefs(ctx).edit().putString(KEY_ON_ARRIVE, value).apply();
            else prefs(ctx).edit().putString(KEY_ON_LEAVE, value).apply();
            return "Home " + which + " command saved.";
        }

        // location reminders
        java.util.regex.Matcher rma2 = java.util.regex.Pattern.compile("(?i)^remind me when i (?:get|arrive) home(?: to|,)?\\s+(.+)$").matcher(c);
        if (rma2.find()) {
            if (!isConfigured(ctx)) return "Home not set yet. Say: set home here.";
            return addLocationReminder(ctx, "arrive", rma2.group(1).trim());
        }
        java.util.regex.Matcher rma = java.util.regex.Pattern.compile("(?i)^when i (?:get|arrive) home(?:,| to| remind me to)?\\s+(.+)$").matcher(c);
        if (rma.find()) {
            if (!isConfigured(ctx)) return "Home not set yet. Say: set home here.";
            return addLocationReminder(ctx, "arrive", rma.group(1).trim());
        }
        java.util.regex.Matcher rml2 = java.util.regex.Pattern.compile("(?i)^remind me when i leave home(?: to|,)?\\s+(.+)$").matcher(c);
        if (rml2.find()) {
            if (!isConfigured(ctx)) return "Home not set yet. Say: set home here.";
            return addLocationReminder(ctx, "leave", rml2.group(1).trim());
        }
        java.util.regex.Matcher rml = java.util.regex.Pattern.compile("(?i)^when i leave home(?:,| to| remind me to)?\\s+(.+)$").matcher(c);
        if (rml.find()) {
            if (!isConfigured(ctx)) return "Home not set yet. Say: set home here.";
            return addLocationReminder(ctx, "leave", rml.group(1).trim());
        }

        return null;
    }

    private static Location getLastKnownLocation(Context ctx) {
        try {
            Object svc = ctx.getSystemService(Context.LOCATION_SERVICE);
            if (!(svc instanceof LocationManager)) return null;
            LocationManager lm = (LocationManager) svc;
            Location best = null;
            List<String> providers = null;
            try { providers = lm.getProviders(true); } catch (Throwable ignored) {}
            if (providers != null) {
                for (String p : providers) {
                    try {
                        Location l = lm.getLastKnownLocation(p);
                        if (l == null) continue;
                        if (best == null || l.getTime() > best.getTime()) best = l;
                    } catch (SecurityException se) {
                        return null;
                    } catch (Throwable ignored) {}
                }
            }
            if (best == null) {
                try { best = lm.getLastKnownLocation(LocationManager.PASSIVE_PROVIDER); } catch (Throwable ignored) {}
            }
            return best;
        } catch (Throwable t) {
            return null;
        }
    }

    private static boolean hasLocationPermission(Context ctx) {
        try {
            if (ctx == null) return false;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                boolean fine = ctx.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED;
                boolean coarse = ctx.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED;
                return fine || coarse;
            }
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    private static SharedPreferences prefs(Context ctx) {
        return ctx.getApplicationContext().getSharedPreferences(PREF, Context.MODE_PRIVATE);
    }

    private static String safe(String s) { return s == null ? "" : s.trim(); }
}
