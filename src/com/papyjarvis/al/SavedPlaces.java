package com.papyjarvis.al;

import android.Manifest;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.location.Location;
import android.location.LocationManager;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Named saved places (work, gym, ...) with arrival/departure rules. */
public final class SavedPlaces {
    private static final String PREF = "papy_saved_places";
    private static final int DEFAULT_RADIUS = 150;
    private SavedPlaces() {}

    public static String handleCommand(Context ctx, String cmd) {
        if (ctx == null || cmd == null) return null;
        String c = cmd.trim();
        String lc = c.toLowerCase(Locale.ROOT);
        try {
            // "save work", "remember gym", "save place work"
            java.util.regex.Matcher save = java.util.regex.Pattern.compile(
                    "(?i)^(?:save|remember|set)\\s+(?:place\\s+)?([a-z0-9 _-]{2,30})\\s+here$").matcher(c);
            if (save.find()) {
                String name = norm(save.group(1));
                Location best = bestLocation(ctx);
                if (best == null) return "I couldn't get your location, Sir. Try again when GPS is available.";
                putPlace(ctx, name, best.getLatitude(), best.getLongitude(), DEFAULT_RADIUS);
                return "Saved '" + name + "' at " + fmt(best.getLatitude(), best.getLongitude()) + ", Sir.";
            }
            // "save work to 12.34 56.78"
            java.util.regex.Matcher saveCoord = java.util.regex.Pattern.compile(
                    "(?i)^(?:save|remember|set)\\s+(?:place\\s+)?([a-z0-9 _-]{2,30})\\s+to\\s+(-?\\d+(?:\\.\\d+)?)\\s*[, ]\\s*(-?\\d+(?:\\.\\d+)?)$").matcher(c);
            if (saveCoord.find()) {
                String name = norm(saveCoord.group(1));
                double lat = Double.parseDouble(saveCoord.group(2));
                double lon = Double.parseDouble(saveCoord.group(3));
                putPlace(ctx, name, lat, lon, DEFAULT_RADIUS);
                return "Saved '" + name + "' at " + fmt(lat, lon) + ", Sir.";
            }
            // "set work radius 200"
            java.util.regex.Matcher rad = java.util.regex.Pattern.compile(
                    "(?i)^set\\s+([a-z0-9 _-]{2,30})\\s+radius\\s+(\\d+)$").matcher(c);
            if (rad.find()) {
                String name = norm(rad.group(1));
                if (!has(ctx, name)) return "No place named '" + name + "', Sir.";
                SharedPreferences sp = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE);
                sp.edit().putInt("r_" + name, Math.max(20, Integer.parseInt(rad.group(2)))).apply();
                return "'" + name + "' radius set to " + Math.max(20, Integer.parseInt(rad.group(2))) + "m, Sir.";
            }
            // "when I arrive at work, silence phone" / "on arriving at gym run ..."
            java.util.regex.Matcher arr = java.util.regex.Pattern.compile(
                    "(?i)^(?:when i (?:arrive|get) at|on arriving at|at) ([a-z0-9 _-]{2,30})\\s*,?\\s*(?:run|do|then)?\\s*(.+)$").matcher(c);
            if (arr.find()) {
                String name = norm(arr.group(1));
                if (!has(ctx, name)) return "I don't know '" + name + "'. Save it first: 'save " + name + " here'.";
                String action = arr.group(2).trim();
                ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putString("arrive_" + name, action).apply();
                return "When you arrive at " + name + ", I'll: " + action + ", Sir.";
            }
            // "when I leave work, ..."
            java.util.regex.Matcher lea = java.util.regex.Pattern.compile(
                    "(?i)^when i leave ([a-z0-9 _-]{2,30})\\s*,?\\s*(?:run|do|then)?\\s*(.+)$").matcher(c);
            if (lea.find()) {
                String name = norm(lea.group(1));
                if (!has(ctx, name)) return "I don't know '" + name + "'. Save it first.";
                String action = lea.group(2).trim();
                ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putString("leave_" + name, action).apply();
                return "When you leave " + name + ", I'll: " + action + ", Sir.";
            }
            // "how far to work" / "distance to gym" / "eta to work"
            java.util.regex.Matcher dist = java.util.regex.Pattern.compile(
                    "(?i)^(?:how far (?:is it )?to|distance to|eta to|navigate to|directions to) ([a-z0-9 _-]{2,30})$").matcher(c);
            if (dist.find()) {
                String name = norm(dist.group(1));
                double[] ll = getPlace(ctx, name);
                if (ll == null) return "I don't know '" + name + "'. Save it first.";
                Location here = bestLocation(ctx);
                if (here == null) return "I couldn't get your current location, Sir.";
                float[] d = new float[1];
                Location.distanceBetween(here.getLatitude(), here.getLongitude(), ll[0], ll[1], d);
                StringBuilder sb = new StringBuilder();
                sb.append(name).append(" is about ").append(Math.round(d[0])).append("m away");
                if (here.hasSpeed() && here.getSpeed() > 1f) {
                    long mins = Math.round(d[0] / (here.getSpeed() * 60f));
                    sb.append(" (~").append(mins).append(" min at current speed)");
                }
                sb.append(". At ").append(fmt(ll[0], ll[1])).append(".");
                if (lc.startsWith("navigate") || lc.startsWith("directions")) {
                    android.content.Intent i = new android.content.Intent(android.content.Intent.ACTION_VIEW,
                            android.net.Uri.parse("geo:" + ll[0] + "," + ll[1] + "?q=" + ll[0] + "," + ll[1] + "(" + name + ")"));
                    i.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
                    try { ctx.startActivity(i); sb.append(" Opening Maps."); } catch (Throwable ignored) {}
                }
                return sb.toString();
            }
            // "list places" / "show places"
            if (lc.equals("list places") || lc.equals("show places") || lc.equals("saved places")) {
                List<String> names = names(ctx);
                if (names.isEmpty()) return "No saved places yet, Sir. Say 'save work here'.";
                StringBuilder sb = new StringBuilder("Saved places:\n");
                for (String n : names) {
                    double[] ll = getPlace(ctx, n);
                    sb.append("- ").append(n).append(" @ ").append(fmt(ll[0], ll[1]));
                    String a = safe(ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).getString("arrive_" + n, ""));
                    if (!a.isEmpty()) sb.append(" [on arrival: ").append(a).append("]");
                    sb.append('\n');
                }
                return sb.toString().trim();
            }
            if (lc.equals("clear places") || lc.equals("delete all places")) {
                ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().clear().apply();
                return "Saved places cleared, Sir.";
            }
        } catch (Throwable t) {
            return "Saved places failed: " + t.getMessage();
        }
        return null;
    }

    /** Returns "PLACE:name:ARRIVE|LEAVE:action" strings to run via processCommand. */
    public static List<String> check(Context ctx) {
        List<String> out = new ArrayList<String>();
        try {
            Location here = bestLocation(ctx);
            if (here == null) return out;
            for (String name : names(ctx)) {
                double[] ll = getPlace(ctx, name);
                if (ll == null) continue;
                int radius = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).getInt("r_" + name, DEFAULT_RADIUS);
                float[] d = new float[1];
                Location.distanceBetween(here.getLatitude(), here.getLongitude(), ll[0], ll[1], d);
                boolean inside = d[0] <= (float) radius;
                SharedPreferences sp = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE);
                String key = "state_" + name;
                String prev = safe(sp.getString(key, "unknown"));
                String now = inside ? "in" : "out";
                if (now.equals(prev)) continue;
                sp.edit().putString(key, now).apply();
                String action = safe(sp.getString((inside ? "arrive_" : "leave_") + name, ""));
                if (!action.isEmpty()) out.add("RUN:" + action);
                else out.add((inside ? "Arrived at " : "Left ") + name + ".");
            }
        } catch (Throwable ignored) {}
        return out;
    }

    private static void putPlace(Context ctx, String name, double lat, double lon, int radius) {
        SharedPreferences sp = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE);
        sp.edit().putLong("lat_" + name, Double.doubleToRawLongBits(lat))
                .putLong("lon_" + name, Double.doubleToRawLongBits(lon))
                .putInt("r_" + name, radius).apply();
        String cur = safe(sp.getString("names", ""));
        if (("," + cur + ",").contains("," + name + ",")) return;
        sp.edit().putString("names", cur.isEmpty() ? name : cur + "," + name).apply();
    }
    private static double[] getPlace(Context ctx, String name) {
        SharedPreferences sp = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE);
        if (!sp.contains("lat_" + name) || !sp.contains("lon_" + name)) return null;
        return new double[]{ Double.longBitsToDouble(sp.getLong("lat_" + name, 0)), Double.longBitsToDouble(sp.getLong("lon_" + name, 0)) };
    }
    private static boolean has(Context ctx, String name) { return getPlace(ctx, name) != null; }
    private static List<String> names(Context ctx) {
        List<String> out = new ArrayList<String>();
        String cur = safe(ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).getString("names", ""));
        for (String n : cur.split(",")) if (!n.trim().isEmpty()) out.add(n.trim());
        return out;
    }
    private static Location bestLocation(Context ctx) {
        try {
            if (ctx.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED
                    && ctx.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) return null;
            LocationManager lm = (LocationManager) ctx.getSystemService(Context.LOCATION_SERVICE);
            if (lm == null) return null;
            Location best = null;
            for (String p : lm.getProviders(true)) {
                try { Location l = lm.getLastKnownLocation(p); if (l != null && (best == null || l.getTime() > best.getTime())) best = l; } catch (Throwable ignored) {}
            }
            return best;
        } catch (Throwable t) { return null; }
    }
    private static String norm(String s) { return s == null ? "" : s.trim().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9 _-]", "").replaceAll("\\s+", "_").trim(); }
    private static String fmt(double a, double b) { return String.format(Locale.US, "%.5f, %.5f", a, b); }
    private static String safe(String s) { return s == null ? "" : s.trim(); }
}
