package com.papyjarvis.al;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class SmartHomeBridge {

    private static final String PREF = "papy_smarthome";
    private static final String KEY_URL = "ha_url";
    private static final String KEY_TOKEN = "ha_token";

    private SmartHomeBridge() {}

    public static void configure(Context ctx, String url, String token) {
        try {
            SharedPreferences sp = prefs(ctx);
            SharedPreferences.Editor ed = sp.edit();
            ed.putString(KEY_URL, url == null ? "" : normalizeBaseUrl(url));
            ed.putString(KEY_TOKEN, token == null ? "" : token.trim());
            ed.apply();
        } catch (Throwable ignored) {}
    }

    public static boolean isConfigured(Context ctx) {
        try {
            SharedPreferences sp = prefs(ctx);
            String url = sp.getString(KEY_URL, "");
            String token = sp.getString(KEY_TOKEN, "");
            return url != null && !url.trim().isEmpty() && token != null && !token.trim().isEmpty();
        } catch (Throwable t) {
            return false;
        }
    }

    public static String callService(Context ctx, String domain, String service, String entityId) {
        if (!isConfigured(ctx)) return "Home Assistant not configured.";
        String base = getBaseUrl(ctx);
        String token = getToken(ctx);
        HttpURLConnection conn = null;
        try {
            String d = safe(domain);
            String s = safe(service);
            String e = safe(entityId);
            if (d.isEmpty() || s.isEmpty()) return "Home Assistant error: missing domain/service.";
            URL url = new URL(base + "/api/services/" + d + "/" + s);
            conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("POST");
            conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
            conn.setRequestProperty("Accept", "application/json");
            conn.setRequestProperty("Authorization", "Bearer " + token);
            conn.setConnectTimeout(8000);
            conn.setReadTimeout(15000);
            conn.setDoOutput(true);
            JSONObject body = new JSONObject();
            if (!e.isEmpty()) body.put("entity_id", e);
            byte[] bytes = body.toString().getBytes(StandardCharsets.UTF_8);
            conn.setFixedLengthStreamingMode(bytes.length);
            try (OutputStream os = conn.getOutputStream()) { os.write(bytes); }
            int code = conn.getResponseCode();
            String resp = readBody(conn, code);
            if (code >= 200 && code < 300) {
                String label = !e.isEmpty() ? (d + "." + s + " -> " + e) : (d + "." + s);
                return "Home Assistant OK: " + label + ".";
            }
            return "Home Assistant error: HTTP " + code + " " + trim(resp);
        } catch (Throwable t) {
            return "Home Assistant error: " + safeMsg(t);
        } finally {
            if (conn != null) try { conn.disconnect(); } catch (Throwable ignored) {}
        }
    }

    /**
     * Parses English smart-home commands. Returns null if not a smart-home command.
     */
    public static String handleCommand(Context ctx, String command) {
        if (command == null) return null;
        String c = command.trim();
        if (c.isEmpty()) return null;
        String lc = c.toLowerCase(Locale.US);

        // Configuration command: "configure home assistant url http://... token abc"
        Matcher cfg = Pattern.compile("(?i)\\b(?:configure|setup|set up)\\s+home\\s*assistant\\b.*?\\burl\\s+(\\S+)(?:\\s+token\\s+(\\S+))?").matcher(c);
        if (cfg.find()) {
            String url = cfg.group(1);
            String token = cfg.group(2) != null ? cfg.group(2) : getToken(ctx);
            configure(ctx, url, token);
            return "Home Assistant configured: " + normalizeBaseUrl(url) + (cfg.group(2) != null ? " (token saved)." : " (token unchanged).");
        }
        Matcher cfg2 = Pattern.compile("(?i)\\bhome\\s*assistant\\s+token\\s+(\\S+)").matcher(c);
        if (cfg2.find()) {
            configure(ctx, getBaseUrl(ctx), cfg2.group(1));
            return "Home Assistant token saved.";
        }

        boolean mentionsHa = lc.contains("home assistant") || lc.contains("smart home") || lc.contains("ha ");
        boolean isLight = lc.contains("light") || lc.contains("lamp");
        boolean isThermostat = lc.contains("thermostat") || lc.contains("temperature") || lc.contains("ac ") || lc.contains("heater");
        boolean isSwitch = lc.contains("switch") || lc.contains("plug") || lc.contains("fan");
        boolean isStatus = lc.contains("status") || lc.contains("state");

        // Status check
        if (mentionsHa && (isStatus || lc.equals("home assistant") || lc.equals("ha status"))) {
            if (!isConfigured(ctx)) return "Home Assistant not configured. Say: configure home assistant url http://HOST:8123 token YOUR_TOKEN.";
            return getStatus(ctx);
        }

        // Lights on/off
        if (isLight && (lc.contains("turn on") || lc.contains("switch on") || lc.startsWith("lights on"))) {
            String entity = resolveEntity(ctx, "light", extractRoom(lc, "light", "lights", "lamp"));
            return callService(ctx, "light", "turn_on", entity);
        }
        if (isLight && (lc.contains("turn off") || lc.contains("switch off") || lc.startsWith("lights off"))) {
            String entity = resolveEntity(ctx, "light", extractRoom(lc, "light", "lights", "lamp"));
            return callService(ctx, "light", "turn_off", entity);
        }

        // Switch/fan/plug
        if (isSwitch && (lc.contains("turn on") || lc.contains("switch on"))) {
            String domain = lc.contains("fan") ? "fan" : "switch";
            String entity = resolveEntity(ctx, domain, extractRoom(lc, "switch", "plug", "fan"));
            return callService(ctx, domain, "turn_on", entity);
        }
        if (isSwitch && (lc.contains("turn off") || lc.contains("switch off"))) {
            String domain = lc.contains("fan") ? "fan" : "switch";
            String entity = resolveEntity(ctx, domain, extractRoom(lc, "switch", "plug", "fan"));
            return callService(ctx, domain, "turn_off", entity);
        }

        // Thermostat / temperature
        if (isThermostat && (lc.contains("set") || lc.contains("change") || lc.contains("make"))) {
            Integer temp = parseInt(lc);
            if (temp == null) return "Home Assistant: what temperature should I set?";
            String entity = resolveEntity(ctx, "climate", extractRoom(lc, "thermostat", "temperature", "ac", "heater"));
            return setTemperature(ctx, entity, temp);
        }
        if (isThermostat && (lc.contains("turn on") || lc.contains("turn off"))) {
            String entity = resolveEntity(ctx, "climate", extractRoom(lc, "thermostat", "temperature", "ac", "heater"));
            String svc = lc.contains("turn on") ? "turn_on" : "turn_off";
            return callService(ctx, "climate", svc, entity);
        }

        // Generic "turn on/off <entity>" when HA mentioned
        if (mentionsHa && (lc.contains("turn on") || lc.contains("turn off"))) {
            String svc = lc.contains("turn on") ? "turn_on" : "turn_off";
            String entity = guessEntityFromText(lc);
            String domain = entity.contains(".") ? entity.substring(0, entity.indexOf('.')) : "homeassistant";
            return callService(ctx, domain, svc, entity);
        }

        // If it clearly mentions HA but we didn't understand, give help
        if (mentionsHa) {
            return "Home Assistant: try 'turn on the living room lights', 'lights off', 'set thermostat to 22', or 'home assistant status'.";
        }
        return null;
    }

    private static String setTemperature(Context ctx, String entity, int temp) {
        if (!isConfigured(ctx)) return "Home Assistant not configured.";
        String base = getBaseUrl(ctx);
        String token = getToken(ctx);
        HttpURLConnection conn = null;
        try {
            URL url = new URL(base + "/api/services/climate/set_temperature");
            conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("POST");
            conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
            conn.setRequestProperty("Accept", "application/json");
            conn.setRequestProperty("Authorization", "Bearer " + token);
            conn.setConnectTimeout(8000);
            conn.setReadTimeout(15000);
            conn.setDoOutput(true);
            JSONObject body = new JSONObject();
            body.put("entity_id", entity);
            body.put("temperature", temp);
            byte[] bytes = body.toString().getBytes(StandardCharsets.UTF_8);
            conn.setFixedLengthStreamingMode(bytes.length);
            try (OutputStream os = conn.getOutputStream()) { os.write(bytes); }
            int code = conn.getResponseCode();
            String resp = readBody(conn, code);
            if (code >= 200 && code < 300) return "Home Assistant OK: set " + entity + " to " + temp + "°.";
            return "Home Assistant error: HTTP " + code + " " + trim(resp);
        } catch (Throwable t) {
            return "Home Assistant error: " + safeMsg(t);
        } finally {
            if (conn != null) try { conn.disconnect(); } catch (Throwable ignored) {}
        }
    }

    private static String getStatus(Context ctx) {
        String base = getBaseUrl(ctx);
        String token = getToken(ctx);
        HttpURLConnection conn = null;
        try {
            URL url = new URL(base + "/api/");
            conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("GET");
            conn.setRequestProperty("Accept", "application/json");
            conn.setRequestProperty("Authorization", "Bearer " + token);
            conn.setConnectTimeout(6000);
            conn.setReadTimeout(10000);
            int code = conn.getResponseCode();
            String resp = readBody(conn, code);
            if (code >= 200 && code < 300) {
                try {
                    JSONObject o = new JSONObject(resp);
                    String msg = o.optString("message", "API running");
                    return "Home Assistant status: " + msg + " (" + base + ").";
                } catch (Throwable ignored) {
                    return "Home Assistant status: online (" + base + ").";
                }
            }
            return "Home Assistant status: HTTP " + code + " " + trim(resp);
        } catch (Throwable t) {
            return "Home Assistant status error: " + safeMsg(t);
        } finally {
            if (conn != null) try { conn.disconnect(); } catch (Throwable ignored) {}
        }
    }

    private static SharedPreferences prefs(Context ctx) {
        return ctx.getApplicationContext().getSharedPreferences(PREF, Context.MODE_PRIVATE);
    }

    private static String getBaseUrl(Context ctx) {
        String u = prefs(ctx).getString(KEY_URL, "");
        return normalizeBaseUrl(u == null ? "" : u);
    }

    private static String getToken(Context ctx) {
        String t = prefs(ctx).getString(KEY_TOKEN, "");
        return t == null ? "" : t.trim();
    }

    private static String normalizeBaseUrl(String url) {
        String u = url == null ? "" : url.trim();
        while (u.endsWith("/")) u = u.substring(0, u.length() - 1);
        return u;
    }

    private static String resolveEntity(Context ctx, String domain, String room) {
        // Allow manual mapping stored as "entity.<domain>.<room>" or "entity.<room>"
        SharedPreferences sp = prefs(ctx);
        if (room != null && !room.isEmpty()) {
            String k1 = "entity." + domain + "." + room;
            String v1 = sp.getString(k1, "");
            if (v1 != null && !v1.trim().isEmpty()) return v1.trim();
            String k2 = "entity." + room;
            String v2 = sp.getString(k2, "");
            if (v2 != null && !v2.trim().isEmpty()) return v2.trim();
            String slug = room.replaceAll("[^a-z0-9_]+", "_").replaceAll("^_+|_+$", "");
            if (!slug.isEmpty()) return domain + "." + slug;
        }
        // defaults
        if ("light".equals(domain)) return "light.living_room";
        if ("climate".equals(domain)) return "climate.thermostat";
        if ("fan".equals(domain)) return "fan.living_room";
        if ("switch".equals(domain)) return "switch.living_room";
        return domain + ".default";
    }

    private static String extractRoom(String lc, String... removeWords) {
        String s = lc;
        s = s.replaceAll("(?i)\\b(turn on|turn off|switch on|switch off|the|please|set|to|degrees?|degree|home assistant|smart home)\\b", " ");
        for (String w : removeWords) {
            s = s.replaceAll("(?i)\\b" + Pattern.quote(w) + "\\b", " ");
        }
        s = s.replaceAll("[^a-z0-9 ]+", " ").replaceAll("\\s+", " ").trim();
        // keep last 1-3 words as room hint
        if (s.isEmpty()) return "";
        String[] parts = s.split(" ");
        if (parts.length <= 3) return s;
        return parts[parts.length - 2] + " " + parts[parts.length - 1];
    }

    private static String guessEntityFromText(String lc) {
        String s = lc.replaceAll("(?i)\\b(turn on|turn off|the|please|home assistant|smart home)\\b", " ")
                .replaceAll("[^a-z0-9_\\. ]+", " ").replaceAll("\\s+", " ").trim();
        if (s.contains(".")) return s.split(" ")[0];
        return "homeassistant." + s.replace(' ', '_');
    }

    private static Integer parseInt(String s) {
        try {
            Matcher m = Pattern.compile("(\\d{1,3})").matcher(s);
            if (m.find()) return Integer.parseInt(m.group(1));
        } catch (Throwable ignored) {}
        return null;
    }

    private static String readBody(HttpURLConnection conn, int code) {
        BufferedReader br = null;
        try {
            java.io.InputStream is = (code >= 200 && code < 300) ? conn.getInputStream() : conn.getErrorStream();
            if (is == null) return "";
            br = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = br.readLine()) != null) { sb.append(line); if (sb.length() > 4000) break; }
            return sb.toString();
        } catch (Throwable t) {
            return "";
        } finally {
            try { if (br != null) br.close(); } catch (Throwable ignored) {}
        }
    }

    private static String trim(String s) {
        if (s == null) return "";
        String t = s.replaceAll("\\s+", " ").trim();
        return t.length() > 200 ? t.substring(0, 200) + "..." : t;
    }

    private static String safe(String s) { return s == null ? "" : s.trim(); }

    private static String safeMsg(Throwable t) {
        if (t == null) return "unknown error";
        String m = t.getMessage();
        if (m == null || m.trim().isEmpty()) return t.getClass().getSimpleName();
        return t.getClass().getSimpleName() + ": " + m;
    }
}
