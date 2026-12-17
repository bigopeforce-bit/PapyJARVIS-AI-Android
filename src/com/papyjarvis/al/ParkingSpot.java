package com.papyjarvis.al;

import android.content.Context;
import android.content.Intent;
import android.location.Location;
import android.location.LocationManager;
import android.net.Uri;

import java.util.Locale;

/** Save/recall parking location. */
public final class ParkingSpot {
    private static final String PREF = "papy_parking";
    private ParkingSpot() {}

    public static String handleCommand(Context ctx, String cmd) {
        if (ctx == null || cmd == null) return null;
        String c = cmd.trim().toLowerCase(Locale.ROOT);
        try {
            if (c.equals("remember where i parked") || c.equals("save parking spot") || c.equals("save my parking") || c.equals("i parked here")) {
                Location best = bestLocation(ctx);
                if (best == null) return "I couldn't get your location, Sir. Turn on location and try again.";
                ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit()
                        .putLong("lat", Double.doubleToRawLongBits(best.getLatitude()))
                        .putLong("lon", Double.doubleToRawLongBits(best.getLongitude()))
                        .putLong("ts", System.currentTimeMillis()).apply();
                return "Parking spot saved (" + String.format(Locale.US, "%.5f, %.5f", best.getLatitude(), best.getLongitude()) + "), Sir.";
            }
            if (c.equals("where is my car") || c.equals("where's my car") || c.equals("wheres my car") || c.equals("find my car") || c.equals("where did i park")) {
                android.content.SharedPreferences sp = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE);
                if (!sp.contains("lat")) return "No parking spot saved, Sir. Say 'remember where I parked'.";
                double lat = Double.longBitsToDouble(sp.getLong("lat", 0));
                double lon = Double.longBitsToDouble(sp.getLong("lon", 0));
                Location here = bestLocation(ctx);
                String dist = "";
                if (here != null) {
                    float[] d = new float[1];
                    Location.distanceBetween(here.getLatitude(), here.getLongitude(), lat, lon, d);
                    dist = " You're about " + Math.round(d[0]) + "m away.";
                }
                return "Your car is at " + String.format(Locale.US, "%.5f, %.5f", lat, lon) + "." + dist + " Say 'navigate to my car' to open Maps.";
            }
            if (c.equals("navigate to my car") || c.equals("directions to my car") || c.equals("take me to my car")) {
                android.content.SharedPreferences sp = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE);
                if (!sp.contains("lat")) return "No parking spot saved, Sir.";
                double lat = Double.longBitsToDouble(sp.getLong("lat", 0));
                double lon = Double.longBitsToDouble(sp.getLong("lon", 0));
                Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse("geo:" + lat + "," + lon + "?q=" + lat + "," + lon + "(My+Car)"));
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                ctx.startActivity(i);
                return "Opening Maps to your car, Sir.";
            }
        } catch (Throwable t) {
            return "Parking command failed: " + t.getMessage();
        }
        return null;
    }

    private static Location bestLocation(Context ctx) {
        try {
            if (ctx.checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION) != android.content.pm.PackageManager.PERMISSION_GRANTED
                    && ctx.checkSelfPermission(android.Manifest.permission.ACCESS_COARSE_LOCATION) != android.content.pm.PackageManager.PERMISSION_GRANTED) return null;
            LocationManager lm = (LocationManager) ctx.getSystemService(Context.LOCATION_SERVICE);
            if (lm == null) return null;
            Location best = null;
            for (String p : lm.getProviders(true)) {
                try { Location l = lm.getLastKnownLocation(p); if (l != null && (best == null || l.getTime() > best.getTime())) best = l; } catch (Throwable ignored) {}
            }
            return best;
        } catch (Throwable t) { return null; }
    }
}
