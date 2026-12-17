package com.papyjarvis.al;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Simple weather-triggered reminder rule (checked periodically). */
public final class WeatherTrigger {
    private static final String PREF = "papy_weather_trigger";

    private WeatherTrigger() {}

    public static String handleCommand(Context ctx, String cmd) {
        if (ctx == null || cmd == null) return null;
        String c = cmd.trim();
        String lc = c.toLowerCase(Locale.ROOT);
        try {
            Matcher m = Pattern.compile("^if it rains[, ]+(?:remind me to|say) (.+)$", Pattern.CASE_INSENSITIVE).matcher(c);
            if (m.find()) {
                String msg = m.group(1).trim();
                ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit()
                        .putString("rain_msg", msg).putBoolean("rain_enabled", true).putString("rain_last", "").apply();
                return "Weather rule set, Sir. If rain is detected, I'll remind you: " + msg;
            }
            if (lc.equals("clear weather rules") || lc.equals("remove weather rules")) {
                ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().clear().apply();
                return "Weather rules cleared, Sir.";
            }
            if (lc.equals("list weather rules") || lc.equals("show weather rules")) {
                SharedPreferences sp = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE);
                if (!sp.getBoolean("rain_enabled", false)) return "No weather rules set, Sir.";
                return "Weather rule: if rain -> remind '" + sp.getString("rain_msg", "") + "'.";
            }
        } catch (Throwable t) {
            return "Weather rule failed: " + t.getMessage();
        }
        return null;
    }

    /** Called periodically; returns reminder string or null. */
    public static String check(Context ctx) {
        if (ctx == null) return null;
        try {
            SharedPreferences sp = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE);
            if (!sp.getBoolean("rain_enabled", false)) return null;
            String msg = sp.getString("rain_msg", "");
            if (msg.isEmpty()) return null;
            // throttle: once per 6 hours
            long last = sp.getLong("rain_last_ms", 0);
            if (System.currentTimeMillis() - last < 6L * 60 * 60 * 1000) return null;
            // best effort: ask WebTools for weather and look for rain keywords
            String w = null;
            try { w = WebTools.fetchWeather("my area"); } catch (Throwable ignored) {}
            if (w == null) return null;
            String wl = w.toLowerCase(Locale.ROOT);
            if (wl.contains("rain") || wl.contains("shower") || wl.contains("drizzle") || wl.contains("thunderstorm")) {
                sp.edit().putLong("rain_last_ms", System.currentTimeMillis()).apply();
                return "Weather alert, Sir: " + msg + " (forecast: " + trim(w, 120) + ")";
            }
        } catch (Throwable ignored) {}
        return null;
    }

    private static String trim(String s, int max) { return s == null ? "" : (s.length() > max ? s.substring(0, max) + "..." : s); }
}
