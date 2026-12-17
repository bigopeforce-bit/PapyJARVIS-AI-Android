package com.papyjarvis.al;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Simple weather-triggered reminder rule (checked periodically). */
public final class WeatherTrigger {
    private static final String PREF = "papy_weather_trigger";

    public static boolean isRainingNow(Context ctx) {
        if (ctx == null) return false;
        try {
            android.location.Location best = null;
            try {
                android.location.LocationManager lm = (android.location.LocationManager) ctx.getSystemService(Context.LOCATION_SERVICE);
                if (lm != null && (ctx.checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION) == android.content.pm.PackageManager.PERMISSION_GRANTED || ctx.checkSelfPermission(android.Manifest.permission.ACCESS_COARSE_LOCATION) == android.content.pm.PackageManager.PERMISSION_GRANTED)) {
                    for (String p : lm.getProviders(true)) { try { android.location.Location l = lm.getLastKnownLocation(p); if (l != null && (best==null || l.getTime()>best.getTime())) best=l; } catch (Throwable ignored) {} }
                }
            } catch (Throwable ignored) {}
            if (best == null) return false;
            String url = "https://api.open-meteo.com/v1/forecast?latitude=" + best.getLatitude() + "&longitude=" + best.getLongitude() + "&current=precipitation,rain&timezone=auto";
            String json = httpGet(url);
            if (json == null) return false;
            String j = json.toLowerCase(java.util.Locale.ROOT);
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("\"rain\"\\s*:\\s*([0-9]+(?:\\.[0-9]+)?)").matcher(j);
            if (m.find() && Double.parseDouble(m.group(1)) > 0.05) return true;
            m = java.util.regex.Pattern.compile("\"precipitation\"\\s*:\\s*([0-9]+(?:\\.[0-9]+)?)").matcher(j);
            if (m.find() && Double.parseDouble(m.group(1)) > 0.05) return true;
            return false;
        } catch (Throwable t) { return false; }
    }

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
                        .putString("rain_msg", msg).putBoolean("rain_enabled", true).apply();
                return "Weather rule set, Sir. If rain is detected, I'll remind you: " + msg;
            }
            Matcher t = Pattern.compile("^if (?:temperature|temp)\\s*(?:drops? )?(?:below|under|is below)\\s*(-?\\d+)\\s*(?:c|°c|celsius)?[, ]+(?:remind me to|say) (.+)$", Pattern.CASE_INSENSITIVE).matcher(c);
            if (t.find()) {
                int threshold = Integer.parseInt(t.group(1));
                String msg = t.group(2).trim();
                ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit()
                        .putBoolean("temp_enabled", true).putInt("temp_below", threshold).putString("temp_msg", msg).apply();
                return "Weather rule set, Sir. If temperature drops below " + threshold + "°C, I'll remind you: " + msg;
            }
            Matcher tb = Pattern.compile("^if (?:temperature|temp)\\s*(?:rises? )?(?:above|over|is above)\\s*(-?\\d+)\\s*(?:c|°c|celsius)?[, ]+(?:remind me to|say) (.+)$", Pattern.CASE_INSENSITIVE).matcher(c);
            if (tb.find()) {
                int threshold = Integer.parseInt(tb.group(1));
                String msg = tb.group(2).trim();
                ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit()
                        .putBoolean("temp_above_enabled", true).putInt("temp_above", threshold).putString("temp_above_msg", msg).apply();
                return "Weather rule set, Sir. If temperature rises above " + threshold + "°C, I'll remind you: " + msg;
            }
            // device trigger: battery below X
            Matcher b = Pattern.compile("^(?:when|if) battery (?:drops? )?(?:below|under|is below)\\s*(\\d+)\\s*%?[, ]+(?:remind me to|say|announce) (.+)$", Pattern.CASE_INSENSITIVE).matcher(c);
            if (b.find()) {
                int threshold = Integer.parseInt(b.group(1));
                String msg = b.group(2).trim();
                ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit()
                        .putBoolean("batt_enabled", true).putInt("batt_below", threshold).putString("batt_msg", msg).apply();
                return "Device rule set, Sir. If battery drops below " + threshold + "%, I'll remind you: " + msg;
            }
            if (lc.equals("clear weather rules") || lc.equals("remove weather rules") || lc.equals("clear device rules")) {
                ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().clear().apply();
                return "Weather/device rules cleared, Sir.";
            }
            if (lc.equals("list weather rules") || lc.equals("show weather rules") || lc.equals("list device rules")) {
                SharedPreferences sp = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE);
                StringBuilder sb = new StringBuilder();
                if (sp.getBoolean("rain_enabled", false)) sb.append("- if rain -> ").append(sp.getString("rain_msg", "")).append('\n');
                if (sp.getBoolean("temp_enabled", false)) sb.append("- if temp below ").append(sp.getInt("temp_below", 15)).append("C -> ").append(sp.getString("temp_msg", "")).append('\n');
                if (sp.getBoolean("temp_above_enabled", false)) sb.append("- if temp above ").append(sp.getInt("temp_above", 30)).append("C -> ").append(sp.getString("temp_above_msg", "")).append('\n');
                if (sp.getBoolean("batt_enabled", false)) sb.append("- if battery below ").append(sp.getInt("batt_below", 20)).append("% -> ").append(sp.getString("batt_msg", "")).append('\n');
                if (sb.length() == 0) return "No weather/device rules set, Sir.";
                return "Rules:\n" + sb.toString().trim();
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
            // battery device trigger (no network needed)
            if (sp.getBoolean("batt_enabled", false)) {
                long blast = sp.getLong("batt_last_ms", 0);
                if (System.currentTimeMillis() - blast > 2L * 60 * 60 * 1000) {
                    try {
                        android.os.BatteryManager bm = (android.os.BatteryManager) ctx.getSystemService(Context.BATTERY_SERVICE);
                        int level = bm != null ? bm.getIntProperty(android.os.BatteryManager.BATTERY_PROPERTY_CAPACITY) : -1;
                        int th = sp.getInt("batt_below", 20);
                        if (level >= 0 && level <= th) {
                            sp.edit().putLong("batt_last_ms", System.currentTimeMillis()).apply();
                            return "Device alert, Sir: " + sp.getString("batt_msg", "Battery is low") + " (battery " + level + "%).";
                        }
                    } catch (Throwable ignored) {}
                }
            }

            boolean needWeather = sp.getBoolean("rain_enabled", false) || sp.getBoolean("temp_enabled", false) || sp.getBoolean("temp_above_enabled", false);
            if (!needWeather) return null;
            long last = sp.getLong("weather_last_ms", 0);
            if (System.currentTimeMillis() - last < 6L * 60 * 60 * 1000) return null;
            String w = null;
            try { w = WebTools.fetchWeather("my area"); } catch (Throwable ignored) {}
            if (w == null) return null;
            String wl = w.toLowerCase(Locale.ROOT);
            if (sp.getBoolean("rain_enabled", false)) {
                if (wl.contains("rain") || wl.contains("shower") || wl.contains("drizzle") || wl.contains("thunderstorm")) {
                    sp.edit().putLong("weather_last_ms", System.currentTimeMillis()).apply();
                    return "Weather alert, Sir: " + sp.getString("rain_msg", "") + " (forecast: " + trim(w, 120) + ")";
                }
            }
            Integer tempC = parseTempC(w);
            if (tempC != null) {
                if (sp.getBoolean("temp_enabled", false) && tempC <= sp.getInt("temp_below", 15)) {
                    sp.edit().putLong("weather_last_ms", System.currentTimeMillis()).apply();
                    return "Weather alert, Sir: " + sp.getString("temp_msg", "") + " (temp " + tempC + "°C).";
                }
                if (sp.getBoolean("temp_above_enabled", false) && tempC >= sp.getInt("temp_above", 30)) {
                    sp.edit().putLong("weather_last_ms", System.currentTimeMillis()).apply();
                    return "Weather alert, Sir: " + sp.getString("temp_above_msg", "") + " (temp " + tempC + "°C).";
                }
            }
        } catch (Throwable ignored) {}
        return null;
    }

    private static Integer parseTempC(String weather) {
        if (weather == null) return null;
        try {
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("(-?\\d+)\\s*°C").matcher(weather);
            if (m.find()) return Integer.parseInt(m.group(1));
        } catch (Throwable ignored) {}
        return null;
    }

    private static String trim(String s, int max) { return s == null ? "" : (s.length() > max ? s.substring(0, max) + "..." : s); }

    private static String httpGet(String urlStr) {
        try {
            java.net.HttpURLConnection c = (java.net.HttpURLConnection) new java.net.URL(urlStr).openConnection();
            c.setConnectTimeout(6000); c.setReadTimeout(6000); c.setRequestMethod("GET");
            java.io.InputStream is = c.getResponseCode() < 400 ? c.getInputStream() : c.getErrorStream();
            if (is == null) return null;
            java.io.BufferedReader br = new java.io.BufferedReader(new java.io.InputStreamReader(is));
            StringBuilder sb = new StringBuilder(); String line; while ((line = br.readLine()) != null) sb.append(line);
            br.close(); c.disconnect(); return sb.toString();
        } catch (Throwable t) { return null; }
    }
}
