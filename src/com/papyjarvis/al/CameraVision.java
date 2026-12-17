package com.papyjarvis.al;

import android.content.Context;
import android.graphics.Bitmap;
import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

public final class CameraVision {

    public static final String DEFAULT_ENDPOINT = "https://api.kilo.ai/api/openrouter/v1/chat/completions";
    private static final String DEFAULT_MODEL = "kilo-auto/free";
    private static final int MAX_DIM = 1280;
    private static final int JPEG_QUALITY = 80;

    private static volatile String endpointOverride = null;
    private static volatile String modelOverride = null;
    private static volatile String apiKeyOverride = null;

    private CameraVision() {}

    public static void setEndpoint(String endpoint) {
        endpointOverride = (endpoint == null || endpoint.trim().isEmpty()) ? null : endpoint.trim();
    }

    public static void setModel(String model) {
        modelOverride = (model == null || model.trim().isEmpty()) ? null : model.trim();
    }

    public static void setApiKey(String apiKey) {
        apiKeyOverride = (apiKey == null) ? null : apiKey.trim();
    }

    public static boolean isVisionAvailable(Context ctx) {
        String key = resolveApiKey(ctx);
        String ep = resolveEndpoint();
        // Kilo Auto Free needs no key; custom endpoints still require one.
        return ep != null && !ep.isEmpty() && (key != null || DEFAULT_ENDPOINT.equals(ep));
    }

    public static String describeBitmap(android.graphics.Bitmap bmp, Context ctx) {
        if (bmp == null) return "Vision unavailable: no image.";
        String ep = resolveEndpoint();
        String key = resolveApiKey(ctx);
        if (ep == null || ep.isEmpty()) return "Vision unavailable: no endpoint configured.";
        if ((key == null || key.isEmpty()) && !DEFAULT_ENDPOINT.equals(ep)) return "Vision unavailable: no API key configured.";
        HttpURLConnection conn = null;
        try {
            Bitmap scaled = scaleDown(bmp, MAX_DIM);
            String b64 = encodeJpegBase64(scaled, JPEG_QUALITY);
            if (scaled != bmp && !scaled.isRecycled()) {
                try { scaled.recycle(); } catch (Throwable ignored) {}
            }
            if (b64 == null || b64.isEmpty()) return "Vision unavailable: failed to encode image.";

            JSONObject imageUrl = new JSONObject();
            imageUrl.put("url", "data:image/jpeg;base64," + b64);

            JSONObject imagePart = new JSONObject();
            imagePart.put("type", "image_url");
            imagePart.put("image_url", imageUrl);

            JSONObject textPart = new JSONObject();
            textPart.put("type", "text");
            textPart.put("text", "Describe this image for a voice assistant, and transcribe any visible text.");

            JSONArray content = new JSONArray();
            content.put(textPart);
            content.put(imagePart);

            JSONObject msg = new JSONObject();
            msg.put("role", "user");
            msg.put("content", content);

            JSONArray messages = new JSONArray();
            messages.put(msg);

            JSONObject payload = new JSONObject();
            payload.put("model", resolveModel());
            payload.put("messages", messages);
            payload.put("max_tokens", 400);

            conn = (HttpURLConnection) new URL(ep).openConnection();
            conn.setRequestMethod("POST");
            conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
            conn.setRequestProperty("Accept", "application/json");
            if (key != null && !key.isEmpty()) conn.setRequestProperty("Authorization", "Bearer " + key);
            conn.setConnectTimeout(15000);
            conn.setReadTimeout(45000);
            conn.setDoOutput(true);
            byte[] body = payload.toString().getBytes(StandardCharsets.UTF_8);
            conn.setFixedLengthStreamingMode(body.length);
            try (OutputStream os = conn.getOutputStream()) {
                os.write(body);
            }

            int code = conn.getResponseCode();
            String resp = readBody(conn, code);
            if (code < 200 || code >= 300) {
                return "Vision unavailable: HTTP " + code + " " + trimForMsg(resp);
            }
            JSONObject root = new JSONObject(resp);
            JSONArray choices = root.optJSONArray("choices");
            if (choices == null || choices.length() == 0) {
                return "Vision unavailable: no choices in response.";
            }
            JSONObject first = choices.getJSONObject(0);
            JSONObject message = first.optJSONObject("message");
            if (message == null) return "Vision unavailable: empty message.";
            String contentText = extractContent(message.opt("content"));
            if (contentText == null || contentText.trim().isEmpty()) {
                return "Vision unavailable: empty response.";
            }
            return contentText.trim();
        } catch (Throwable t) {
            return "Vision unavailable: " + safeMsg(t);
        } finally {
            if (conn != null) {
                try { conn.disconnect(); } catch (Throwable ignored) {}
            }
        }
    }

    private static String resolveEndpoint() {
        if (endpointOverride != null && !endpointOverride.isEmpty()) return endpointOverride;
        return DEFAULT_ENDPOINT;
    }

    private static String resolveModel() {
        if (modelOverride != null && !modelOverride.isEmpty()) return modelOverride;
        return DEFAULT_MODEL;
    }

    private static String resolveApiKey(Context ctx) {
        if (apiKeyOverride != null && !apiKeyOverride.isEmpty()) return apiKeyOverride;
        try {
            if (ctx != null) {
                // Try common prefs used by this app; fall back gracefully.
                String k = PapyJarvisPrefs.getApiKey(ctx);
                if (k != null && !k.trim().isEmpty()) return k.trim();
            }
        } catch (Throwable ignored) {}
        try {
            if (ctx != null) {
                android.content.SharedPreferences p = ctx.getApplicationContext()
                        .getSharedPreferences("papyjarvis_config", Context.MODE_PRIVATE);
                String k = p.getString("api_key", "");
                if (k != null && !k.trim().isEmpty()) return k.trim();
                String k2 = p.getString("kilo_api_key", "");
                if (k2 != null && !k2.trim().isEmpty()) return k2.trim();
            }
        } catch (Throwable ignored) {}
        return "";
    }

    private static Bitmap scaleDown(Bitmap src, int maxDim) {
        try {
            int w = src.getWidth();
            int h = src.getHeight();
            if (w <= 0 || h <= 0) return src;
            int max = Math.max(w, h);
            if (max <= maxDim) return src;
            float scale = (float) maxDim / (float) max;
            int nw = Math.max(1, Math.round(w * scale));
            int nh = Math.max(1, Math.round(h * scale));
            return Bitmap.createScaledBitmap(src, nw, nh, true);
        } catch (Throwable t) {
            return src;
        }
    }

    private static String encodeJpegBase64(Bitmap bmp, int quality) {
        try {
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            boolean ok = bmp.compress(Bitmap.CompressFormat.JPEG, quality, baos);
            if (!ok) return null;
            byte[] bytes = baos.toByteArray();
            if (bytes == null || bytes.length == 0) return null;
            return Base64.encodeToString(bytes, Base64.NO_WRAP);
        } catch (Throwable t) {
            return null;
        }
    }

    private static String readBody(HttpURLConnection conn, int code) {
        BufferedReader br = null;
        try {
            java.io.InputStream is = (code >= 200 && code < 300) ? conn.getInputStream() : conn.getErrorStream();
            if (is == null) return "";
            br = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = br.readLine()) != null) {
                sb.append(line);
                if (sb.length() > 8000) break;
            }
            return sb.toString();
        } catch (Throwable t) {
            return "";
        } finally {
            try { if (br != null) br.close(); } catch (Throwable ignored) {}
        }
    }

    private static String extractContent(Object content) {
        if (content == null) return null;
        if (content instanceof String) return (String) content;
        if (content instanceof JSONArray) {
            JSONArray arr = (JSONArray) content;
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < arr.length(); i++) {
                JSONObject part = arr.optJSONObject(i);
                if (part == null) continue;
                String type = part.optString("type", "");
                if ("text".equals(type)) {
                    String t = part.optString("text", "");
                    if (!t.isEmpty()) {
                        if (sb.length() > 0) sb.append("\n");
                        sb.append(t);
                    }
                }
            }
            return sb.toString();
        }
        return String.valueOf(content);
    }

    private static String trimForMsg(String s) {
        if (s == null) return "";
        String t = s.replaceAll("\\s+", " ").trim();
        if (t.length() > 240) return t.substring(0, 240) + "...";
        return t;
    }

    private static String safeMsg(Throwable t) {
        if (t == null) return "unknown error";
        String m = t.getMessage();
        if (m == null || m.trim().isEmpty()) return t.getClass().getSimpleName();
        return t.getClass().getSimpleName() + ": " + m;
    }
}
