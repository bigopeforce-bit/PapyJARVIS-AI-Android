package com.papyjarvis.al;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

/** OCR/text extraction from a screenshot or image file (uses free vision endpoint). */
public final class OcrBridge {
    private OcrBridge() {}


    public static String extractFromBitmap(android.graphics.Bitmap bmp, Context ctx) {
        if (bmp == null) return "No image, Sir.";
        try {
            String b64 = encode(bmp);
            return extractFromBase64Jpeg(b64, ctx);
        } catch (Throwable t) {
            return "OCR failed: " + t.getMessage();
        }
    }

    public static String extractFromBase64JpegPublic(String b64, Context ctx) { return extractFromBase64Jpeg(b64, ctx); }
    public static String handleCommand(Context ctx, String cmd) {
        if (ctx == null || cmd == null) return null;
        String c = cmd.trim().toLowerCase(Locale.ROOT);
        try {
            if (c.equals("read text from screen") || c.equals("ocr screen") || c.equals("read screen text from image")) {
                String b64 = ScreenVision.captureScreenshotBase64(ctx);
                if (b64 == null) return "Couldn't capture screen for OCR, Sir.";
                return "OCR:\n" + extractFromBase64Jpeg(b64, ctx);
            }
            if (c.startsWith("read text from image ") || c.startsWith("ocr image ")) {
                String path = cmd.trim().substring(cmd.toLowerCase(Locale.ROOT).startsWith("read text from image ") ? "read text from image ".length() : "ocr image ".length()).trim();
                if (path.isEmpty()) return "Give me an image path, Sir.";
                File f = new File(path);
                if (!f.exists()) return "Image not found: " + path;
                Bitmap bmp = BitmapFactory.decodeFile(f.getAbsolutePath());
                if (bmp == null) return "Couldn't read that image, Sir.";
                String b64 = encode(bmp);
                bmp.recycle();
                return "OCR:\n" + extractFromBase64Jpeg(b64, ctx);
            }
            if (c.equals("ocr screenshot") || c.equals("read text from screenshot")) {
                String b64 = ScreenVision.captureScreenshotBase64(ctx);
                if (b64 == null) return "Couldn't capture screenshot for OCR, Sir.";
                return "OCR:\n" + extractFromBase64Jpeg(b64, ctx);
            }
            if (c.equals("ocr camera") || c.equals("read text from camera") || c.equals("read text from photo") || c.equals("ocr photo")) {
                // signal: handled by MainActivity camera flow; return marker for UI
                return "OPEN_CAMERA_OCR";
            }
        } catch (Throwable t) {
            return "OCR failed: " + t.getMessage();
        }
        return null;
    }

    private static String extractFromBase64Jpeg(String b64, Context ctx) {
        HttpURLConnection conn = null;
        try {
            String ep = CameraVision.DEFAULT_ENDPOINT;
            JSONObject imageUrl = new JSONObject();
            imageUrl.put("url", "data:image/jpeg;base64," + b64);
            JSONObject imagePart = new JSONObject(); imagePart.put("type", "image_url"); imagePart.put("image_url", imageUrl);
            JSONObject textPart = new JSONObject(); textPart.put("type", "text");
            textPart.put("text", "Extract and return all visible text from this image. Return only the extracted text, preserving line breaks. If no text, say 'No text found'.");
            JSONArray content = new JSONArray(); content.put(textPart); content.put(imagePart);
            JSONObject msg = new JSONObject(); msg.put("role", "user"); msg.put("content", content);
            JSONArray messages = new JSONArray(); messages.put(msg);
            JSONObject payload = new JSONObject();
            payload.put("model", "kilo-auto/free");
            payload.put("messages", messages);
            payload.put("max_tokens", 600);

            conn = (HttpURLConnection) new URL(ep).openConnection();
            conn.setRequestMethod("POST");
            conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
            conn.setRequestProperty("Accept", "application/json");
            conn.setConnectTimeout(15000);
            conn.setReadTimeout(45000);
            conn.setDoOutput(true);
            byte[] body = payload.toString().getBytes(StandardCharsets.UTF_8);
            conn.setFixedLengthStreamingMode(body.length);
            try (OutputStream os = conn.getOutputStream()) { os.write(body); }
            int code = conn.getResponseCode();
            String resp = readBody(conn, code);
            if (code < 200 || code >= 300) return "OCR unavailable (HTTP " + code + ").";
            JSONObject root = new JSONObject(resp);
            JSONArray choices = root.optJSONArray("choices");
            if (choices == null || choices.length() == 0) return "No OCR result.";
            JSONObject message = choices.getJSONObject(0).optJSONObject("message");
            if (message == null) return "No OCR result.";
            Object c = message.opt("content");
            if (c instanceof String) return ((String) c).trim();
            if (c instanceof JSONArray) {
                StringBuilder sb = new StringBuilder();
                JSONArray arr = (JSONArray) c;
                for (int i = 0; i < arr.length(); i++) {
                    Object it = arr.opt(i);
                    if (it instanceof JSONObject) {
                        String t = ((JSONObject) it).optString("text", "");
                        if (!t.isEmpty()) { if (sb.length() > 0) sb.append('\n'); sb.append(t); }
                    }
                }
                return sb.toString().trim();
            }
            return String.valueOf(c);
        } catch (Throwable t) {
            return "OCR failed: " + t.getMessage();
        } finally {
            try { if (conn != null) conn.disconnect(); } catch (Throwable ignored) {}
        }
    }

    private static String encode(Bitmap bmp) {
        Bitmap scaled = bmp;
        int max = 1280;
        if (bmp.getWidth() > max) {
            int h = (int) (bmp.getHeight() * (max / (float) bmp.getWidth()));
            scaled = Bitmap.createScaledBitmap(bmp, max, h, true);
        }
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        scaled.compress(Bitmap.CompressFormat.JPEG, 80, baos);
        if (scaled != bmp) try { scaled.recycle(); } catch (Throwable ignored) {}
        return Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP);
    }

    private static String readBody(HttpURLConnection conn, int code) throws Exception {
        BufferedReader br = new BufferedReader(new InputStreamReader(
                (code >= 200 && code < 300) ? conn.getInputStream() : conn.getErrorStream(), StandardCharsets.UTF_8));
        StringBuilder sb = new StringBuilder(); String line;
        while ((line = br.readLine()) != null) { sb.append(line); if (sb.length() > 20000) break; }
        br.close();
        return sb.toString();
    }
}
