package com.papyjarvis.al;

import android.content.Context;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashSet;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONObject;

public final class WebTools {

    public static String fetchWeather(String city) {
        try {
            String q = (city == null || city.trim().isEmpty()) ? "" : URLEncoder.encode(city.trim(), "UTF-8");
            String url = "https://wttr.in/" + q + "?format=j1";
            String raw = httpGet(url);
            if (raw == null) return "Could not reach weather service, Sir.";
            JSONObject root = new JSONObject(raw);
            JSONObject cur = root.getJSONArray("current_condition").getJSONObject(0);
            String tempC = cur.optString("temp_C", "?");
            String feels = cur.optString("FeelsLikeC", "?");
            String humidity = cur.optString("humidity", "?");
            String desc = cur.getJSONArray("weatherDesc").getJSONObject(0).optString("value", "");
            String area = "";
            JSONArray areas = root.optJSONArray("nearest_area");
            if (areas != null && areas.length() > 0) {
                area = areas.getJSONObject(0).getJSONArray("areaName").getJSONObject(0).optString("value", "");
            }
            return (area.isEmpty() ? "Current weather" : "Weather in " + area) + ": " +
                tempC + "°C (feels like " + feels + "°C), " + desc + ", humidity " + humidity + "%.";
        } catch (Throwable t) {
            return "Weather lookup failed: " + t.getMessage();
        }
    }

    public static String googleGroundedSearch(Context ctx, String query) {
        String apiKey = PapyJarvisPrefs.getApiKey(ctx);
        if (!apiKey.isEmpty() && query != null && !query.trim().isEmpty()) {
            try {
                String callName = PapyJarvisPrefs.getCallName(ctx);
                JSONObject payload = new JSONObject()
                    .put("systemInstruction", new JSONObject().put("parts", new JSONArray().put(
                        new JSONObject().put("text", "You are PapyJARVIS-Al-Android Address the user as '" + callName + "'. Use Google Search grounding to give a concise, accurate, up-to-date real-time answer in the user's language (no markdown symbols).")
                    )))
                    .put("contents", new JSONArray().put(new JSONObject().put("role", "user").put("parts",
                        new JSONArray().put(new JSONObject().put("text", query.trim())))))
                    .put("tools", new JSONArray().put(new JSONObject().put("google_search", new JSONObject())))
                    .put("generationConfig", new JSONObject().put("temperature", 0.3));

                Set<String> ladder = new LinkedHashSet<>();
                ladder.add(PapyJarvisPrefs.getModel(ctx));
                ladder.add("gemini-3.5-flash");
                ladder.add("gemini-2.5-flash-lite");

                for (String m : ladder) {
                    String endpoint = "https://generativelanguage.googleapis.com/v1beta/models/" + m + ":generateContent?key=" + apiKey;
                    HttpURLConnection conn = (HttpURLConnection) new URL(endpoint).openConnection();
                    conn.setRequestMethod("POST");
                    conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
                    conn.setConnectTimeout(10000);
                    conn.setReadTimeout(20000);
                    conn.setDoOutput(true);
                    try (OutputStream os = conn.getOutputStream()) {
                        os.write(payload.toString().getBytes(StandardCharsets.UTF_8));
                    }
                    int code = conn.getResponseCode();
                    if (code >= 200 && code < 300) {
                        BufferedReader br = new BufferedReader(new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8));
                        StringBuilder sb = new StringBuilder();
                        String line;
                        while ((line = br.readLine()) != null) sb.append(line);
                        br.close();
                        String ans = new JSONObject(sb.toString())
                            .getJSONArray("candidates").getJSONObject(0)
                            .getJSONObject("content").getJSONArray("parts")
                            .getJSONObject(0).getString("text").trim();
                        if (!ans.isEmpty()) return ans;
                    }
                    if (code != 503 && code != 429) break;
                }
            } catch (Throwable ignored) {}
        }
        return webSearch(query);
    }

    public static String webSearch(String query) {
        try {
            String q = URLEncoder.encode(query == null ? "" : query.trim(), "UTF-8");
            String raw = httpGet("https://api.duckduckgo.com/?q=" + q + "&format=json&no_html=1&skip_disambig=1");
            if (raw != null) {
                JSONObject root = new JSONObject(raw);
                String abs = root.optString("AbstractText", "").trim();
                if (!abs.isEmpty()) return abs;
                String ans = root.optString("Answer", "").trim();
                if (!ans.isEmpty()) return ans;
                JSONArray rel = root.optJSONArray("RelatedTopics");
                if (rel != null && rel.length() > 0) {
                    StringBuilder sb = new StringBuilder();
                    for (int i = 0; i < Math.min(3, rel.length()); i++) {
                        String t = rel.getJSONObject(i).optString("Text", "").trim();
                        if (!t.isEmpty()) sb.append("• ").append(t).append("\n");
                    }
                    if (sb.length() > 0) return sb.toString().trim();
                }
            }
            // Fallback: DuckDuckGo HTML snippet
            String html = httpGet("https://html.duckduckgo.com/html/?q=" + q);
            if (html != null) {
                java.util.regex.Matcher m = java.util.regex.Pattern.compile("class=\"result__snippet\"[^>]*>(.*?)</a>", java.util.regex.Pattern.DOTALL).matcher(html);
                StringBuilder snips = new StringBuilder();
                int count = 0;
                while (m.find() && count < 3) {
                    String clean = m.group(1).replaceAll("<[^>]+>", "").replaceAll("&amp;", "&").replaceAll("&quot;", "\"").replaceAll("\\s+", " ").trim();
                    if (!clean.isEmpty()) {
                        snips.append("• ").append(clean).append("\n");
                        count++;
                    }
                }
                if (snips.length() > 0) return snips.toString().trim();
            }
            return "Could not find live results for: " + query;
        } catch (Throwable t) {
            return "Web search failed: " + t.getMessage();
        }
    }

    private static String httpGet(String urlStr) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(urlStr).openConnection();
        conn.setRequestMethod("GET");
        conn.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 15) PapyJARVIS-Al-Android/5.0");
        conn.setConnectTimeout(8000);
        conn.setReadTimeout(10000);
        if (conn.getResponseCode() < 200 || conn.getResponseCode() >= 300) return null;
        BufferedReader br = new BufferedReader(new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8));
        StringBuilder sb = new StringBuilder();
        String line;
        while ((line = br.readLine()) != null) sb.append(line);
        br.close();
        return sb.toString();
    }
}
