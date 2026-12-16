package com.papyjarvis.al;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;
import android.media.MediaPlayer;
import android.util.Base64;
import android.util.Log;
import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.json.JSONArray;
import org.json.JSONObject;

public final class GeminiTts {

    private static final String TAG = "PapyJarvisTTS";
    private static final int SAMPLE_RATE = 24000;
    private static final String[] TTS_MODELS = {"gemini-3.8-flash-tts"};
    private static AudioTrack currentTrack;
    private static MediaPlayer currentPlayer;
    private static volatile long activeSessionId = 0;

    public static void prewarm(Context ctx, String text) {
        String eng = PapyJarvisPrefs.getVoiceEngine(ctx);
        if (PapyJarvisPrefs.VOICE_ENGINE_LOCAL.equals(eng)) return;
        if (PapyJarvisPrefs.VOICE_ENGINE_CLOUD.equals(eng)) {
            String apiKey = PapyJarvisPrefs.getApiKey(ctx);
            if (apiKey.isEmpty() || text == null || text.trim().isEmpty()) return;
            String voice = PapyJarvisPrefs.getTtsVoice(ctx);
            File cached = cacheFile(ctx, voice + ":" + text.trim());
            if (cached.exists() && cached.length() > 0) return;
            new Thread(() -> {
                try {
                    streamWithFallback(ctx, apiKey, voice, text.trim(), false, -1, null);
                } catch (Throwable ignored) {}
            }).start();
        }
    }

    public static void speakAsync(Context ctx, String text, Runnable onFallback) {
        String eng = PapyJarvisPrefs.getVoiceEngine(ctx);
        if (PapyJarvisPrefs.VOICE_ENGINE_LOCAL.equals(eng)) {
            if (onFallback != null) onFallback.run();
            return;
        }
        String cleanText = sanitizeForSpeech(text);
        if (cleanText.isEmpty()) return;

        final long mySession = ++activeSessionId;

        new Thread(() -> {
            AudioManager am = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
            AudioFocusRequest focusReq = requestFocus(am);
            try {
                // If Cloud (Gemini) mode selected, try Gemini TTS first
                if (PapyJarvisPrefs.VOICE_ENGINE_CLOUD.equals(eng)) {
                    String apiKey = PapyJarvisPrefs.getApiKey(ctx);
                    String voice = PapyJarvisPrefs.getTtsVoice(ctx);
                    if (!apiKey.isEmpty()) {
                        File cached = cacheFile(ctx, voice + ":" + cleanText);
                        if (cached.exists() && cached.length() > 0) {
                            playCachedPcm(cached, mySession);
                            return;
                        }
                        if (streamWithFallback(ctx, apiKey, voice, cleanText, true, mySession, cached)) {
                            return;
                        }
                    }
                }

                // Unlimited Free Neural/Google TTS (supports English en-GB & Bangla bn seamlessly)
                if (mySession == activeSessionId && playUnlimitedFreeTts(ctx, cleanText, mySession)) {
                    return;
                }

                // Final fallback: local offline Android TTS
                if (mySession == activeSessionId && onFallback != null) {
                    onFallback.run();
                }
            } catch (Throwable t) {
                Log.w(TAG, "TTS error: " + t.getMessage());
                if (mySession == activeSessionId && onFallback != null) onFallback.run();
            } finally {
                abandonFocus(am, focusReq);
            }
        }).start();
    }

    private static boolean playUnlimitedFreeTts(Context ctx, String text, long sessionId) {
        List<String> chunks = splitIntoChunks(text, 175);
        if (chunks.isEmpty()) return false;

        boolean playedAny = false;
        for (int i = 0; i < chunks.size(); i++) {
            if (sessionId != activeSessionId) return true;
            String chunk = chunks.get(i);
            String lang = containsBangla(chunk) ? "bn" : "en-GB";
            try {
                File mp3 = cacheFile(ctx, "free_" + lang + ":" + chunk);
                if (!mp3.exists() || mp3.length() == 0) {
                    if (!downloadFreeTtsMp3(chunk, lang, mp3)) {
                        if (!playedAny) return false;
                        continue;
                    }
                }
                if (sessionId != activeSessionId) return true;
                playMp3Blocking(ctx, mp3, sessionId);
                playedAny = true;
            } catch (Throwable t) {
                Log.w(TAG, "Free TTS chunk err: " + t.getMessage());
                if (!playedAny) return false;
            }
        }
        return playedAny;
    }

    private static boolean downloadFreeTtsMp3(String text, String lang, File out) throws Exception {
        String q = URLEncoder.encode(text, "UTF-8");
        String urlStr = "https://translate.google.com/translate_tts?ie=UTF-8&q=" + q + "&tl=" + lang + "&client=tw-ob";
        HttpURLConnection conn = (HttpURLConnection) new URL(urlStr).openConnection();
        conn.setRequestMethod("GET");
        conn.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 15) AppleWebKit/537.36");
        conn.setConnectTimeout(8000);
        conn.setReadTimeout(12000);
        if (conn.getResponseCode() < 200 || conn.getResponseCode() >= 300) return false;

        File dir = out.getParentFile();
        if (dir != null && !dir.exists()) dir.mkdirs();
        try (InputStream is = conn.getInputStream(); FileOutputStream fos = new FileOutputStream(out)) {
            byte[] buf = new byte[4096];
            int n;
            while ((n = is.read(buf)) > 0) fos.write(buf, 0, n);
        }
        return out.exists() && out.length() > 100;
    }

    private static void playMp3Blocking(Context ctx, File mp3, long sessionId) throws Exception {
        CountDownLatch latch = new CountDownLatch(1);
        MediaPlayer mp = new MediaPlayer();
        synchronized (GeminiTts.class) {
            stopMediaPlayerOnly();
            currentPlayer = mp;
        }
        mp.setAudioAttributes(new AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ASSISTANT)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build());
        mp.setDataSource(mp3.getAbsolutePath());
        mp.setOnCompletionListener(p -> latch.countDown());
        mp.setOnErrorListener((p, what, extra) -> { latch.countDown(); return true; });
        mp.prepare();
        try {
            float pitch = PapyJarvisPrefs.getFreeTtsPitch(ctx);
            if (Math.abs(pitch - 1.0f) > 0.02f) {
                mp.setPlaybackParams(mp.getPlaybackParams().setPitch(pitch).setSpeed(1.03f));
            }
        } catch (Throwable ignored) {}
        if (sessionId != activeSessionId) {
            mp.release();
            return;
        }
        mp.start();
        latch.await(25, TimeUnit.SECONDS);
        synchronized (GeminiTts.class) {
            if (currentPlayer == mp) currentPlayer = null;
        }
        try { mp.release(); } catch (Throwable ignored) {}
    }

    public static boolean containsBangla(String s) {
        if (s == null) return false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= '\u0980' && c <= '\u09FF') return true;
        }
        return false;
    }

    private static List<String> splitIntoChunks(String text, int maxLen) {
        List<String> out = new ArrayList<>();
        String[] sentences = text.split("(?<=[.!?।,])\\s+");
        StringBuilder cur = new StringBuilder();
        for (String s : sentences) {
            s = s.trim();
            if (s.isEmpty()) continue;
            if (cur.length() + s.length() + 1 <= maxLen) {
                if (cur.length() > 0) cur.append(" ");
                cur.append(s);
            } else {
                if (cur.length() > 0) {
                    out.add(cur.toString());
                    cur.setLength(0);
                }
                while (s.length() > maxLen) {
                    int sp = s.lastIndexOf(' ', maxLen);
                    if (sp < 40) sp = maxLen;
                    out.add(s.substring(0, sp).trim());
                    s = s.substring(sp).trim();
                }
                if (!s.isEmpty()) cur.append(s);
            }
        }
        if (cur.length() > 0) out.add(cur.toString());
        return out;
    }

    private static boolean streamWithFallback(Context ctx, String apiKey, String voice, String text, boolean playAudio, long sessionId, File cacheTarget) {
        for (String model : TTS_MODELS) {
            for (int attempt = 0; attempt < 2; attempt++) {
                if (playAudio && sessionId != activeSessionId) return true;
                try {
                    int status = streamAndPlay(model, apiKey, voice, text, playAudio, sessionId, cacheTarget);
                    if (status == 200) return true;
                    if (status == 503) {
                        Thread.sleep(500);
                        continue;
                    }
                    break;
                } catch (Throwable t) {
                    Log.w(TAG, "Model " + model + " failed: " + t.getMessage());
                }
            }
        }
        return false;
    }

    private static String sanitizeForSpeech(String raw) {
        if (raw == null) return "";
        String s = raw
            .replaceAll("```[\\s\\S]*?```", " ")
            .replaceAll("[`*_#>]", " ")
            .replaceAll("https?://\\S+", "link")
            .replaceAll("\\s+", " ")
            .trim();
        if (s.length() > 650) {
            int cut = s.lastIndexOf('.', 650);
            if (cut < 250) cut = 650;
            s = s.substring(0, cut).trim();
        }
        return s;
    }

    private static int streamAndPlay(String model, String apiKey, String voice, String text, boolean playAudio, long sessionId, File cacheTarget) throws Exception {
        JSONObject annotation = new JSONObject()
            .put("type", "speech_metadata")
            .put("style", "calm, refined British AI assistant, crisp, intelligent, and composed like PAPYJARVIS");

        JSONObject contentItem = new JSONObject()
            .put("type", "text")
            .put("text", text)
            .put("annotations", new JSONArray().put(annotation));

        JSONObject inputItem = new JSONObject()
            .put("type", "user_input")
            .put("content", new JSONArray().put(contentItem));

        JSONObject payload = new JSONObject()
            .put("model", model)
            .put("input", new JSONArray().put(inputItem))
            .put("response_format", new JSONObject().put("type", "audio"))
            .put("generation_config", new JSONObject().put("speech_config",
                new JSONArray().put(new JSONObject().put("voice", voice))))
            .put("stream", true);

        HttpURLConnection conn = (HttpURLConnection) new URL("https://generativelanguage.googleapis.com/v1beta/interactions").openConnection();
        conn.setRequestMethod("POST");
        conn.setRequestProperty("x-goog-api-key", apiKey);
        conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
        conn.setRequestProperty("Accept", "text/event-stream");
        conn.setConnectTimeout(10000);
        conn.setReadTimeout(45000);
        conn.setDoOutput(true);

        try (OutputStream os = conn.getOutputStream()) {
            os.write(payload.toString().getBytes(StandardCharsets.UTF_8));
        }

        int code = conn.getResponseCode();
        if (code < 200 || code >= 300) return code;

        AudioTrack track = playAudio ? createTrack() : null;
        if (track != null) {
            setCurrentTrack(track);
            track.play();
        }

        ByteArrayOutputStream cacheBuf = (cacheTarget != null && text.length() <= 160) ? new ByteArrayOutputStream() : null;
        long totalBytesWritten = 0;

        try (BufferedReader br = new BufferedReader(new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8), 16384)) {
            String line;
            while ((line = br.readLine()) != null) {
                if (playAudio && sessionId != activeSessionId) break;
                if (!line.startsWith("data:")) continue;
                String jsonStr = line.substring(5).trim();
                if (jsonStr.isEmpty() || "[DONE]".equals(jsonStr)) continue;
                try {
                    JSONObject ev = new JSONObject(jsonStr);
                    if (!"step.delta".equals(ev.optString("event_type"))) continue;
                    JSONObject delta = ev.optJSONObject("delta");
                    if (delta == null || !"audio".equals(delta.optString("type"))) continue;
                    String b64 = delta.optString("data", "");
                    if (b64.isEmpty()) continue;
                    byte[] pcm = Base64.decode(b64, Base64.DEFAULT);
                    if (pcm.length > 0) {
                        if (track != null) {
                            int written = track.write(pcm, 0, pcm.length, AudioTrack.WRITE_BLOCKING);
                            if (written > 0) totalBytesWritten += written;
                        }
                        if (cacheBuf != null) cacheBuf.write(pcm);
                    }
                } catch (Throwable ignored) {}
            }
            if (track != null && totalBytesWritten > 0 && sessionId == activeSessionId) {
                waitForDrain(track, totalBytesWritten, sessionId);
            }
        } finally {
            if (track != null) {
                try {
                    track.stop();
                    track.release();
                } catch (Throwable ignored) {}
                clearCurrentTrackIf(track);
            }
        }

        boolean gotAudio = totalBytesWritten > 0 || (cacheBuf != null && cacheBuf.size() > 0);
        if (gotAudio && cacheBuf != null && cacheBuf.size() > 0 && (!playAudio || sessionId == activeSessionId)) {
            try {
                File dir = cacheTarget.getParentFile();
                if (dir != null && !dir.exists()) dir.mkdirs();
                try (FileOutputStream fos = new FileOutputStream(cacheTarget)) {
                    cacheBuf.writeTo(fos);
                }
            } catch (Throwable ignored) {}
        }
        return gotAudio ? 200 : 500;
    }

    private static void waitForDrain(AudioTrack track, long totalBytes, long sessionId) {
        long totalFrames = totalBytes / 2;
        long deadline = System.currentTimeMillis() + 15000;
        while (sessionId == activeSessionId && System.currentTimeMillis() < deadline) {
            try {
                if (track.getPlaybackHeadPosition() >= totalFrames) break;
                Thread.sleep(60);
            } catch (Throwable t) {
                break;
            }
        }
    }

    private static void playCachedPcm(File cached, long sessionId) throws Exception {
        AudioTrack track = createTrack();
        setCurrentTrack(track);
        track.play();
        byte[] buf = new byte[8192];
        long totalBytes = 0;
        try (FileInputStream fis = new FileInputStream(cached)) {
            int n;
            while ((n = fis.read(buf)) > 0) {
                if (sessionId != activeSessionId) break;
                int w = track.write(buf, 0, n, AudioTrack.WRITE_BLOCKING);
                if (w > 0) totalBytes += w;
            }
            if (totalBytes > 0 && sessionId == activeSessionId) {
                waitForDrain(track, totalBytes, sessionId);
            }
        } finally {
            try {
                track.stop();
                track.release();
            } catch (Throwable ignored) {}
            clearCurrentTrackIf(track);
        }
    }

    private static AudioFocusRequest requestFocus(AudioManager am) {
        if (am == null) return null;
        try {
            AudioFocusRequest req = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                .setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANT)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build())
                .build();
            am.requestAudioFocus(req);
            return req;
        } catch (Throwable t) {
            return null;
        }
    }

    private static void abandonFocus(AudioManager am, AudioFocusRequest req) {
        if (am != null && req != null) {
            try { am.abandonAudioFocusRequest(req); } catch (Throwable ignored) {}
        }
    }

    private static AudioTrack createTrack() {
        int minBuf = AudioTrack.getMinBufferSize(SAMPLE_RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT);
        return new AudioTrack.Builder()
            .setAudioAttributes(new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANT)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build())
            .setAudioFormat(new AudioFormat.Builder()
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setSampleRate(SAMPLE_RATE)
                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                .build())
            .setBufferSizeInBytes(Math.max(minBuf * 4, 32768))
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build();
    }

    private static synchronized void setCurrentTrack(AudioTrack track) {
        if (currentTrack != null) {
            try {
                currentTrack.pause();
                currentTrack.flush();
            } catch (Throwable ignored) {}
        }
        currentTrack = track;
    }

    private static synchronized void clearCurrentTrackIf(AudioTrack track) {
        if (currentTrack == track) currentTrack = null;
    }

    private static synchronized void stopMediaPlayerOnly() {
        if (currentPlayer != null) {
            try {
                if (currentPlayer.isPlaying()) currentPlayer.stop();
                currentPlayer.release();
            } catch (Throwable ignored) {}
            currentPlayer = null;
        }
    }

    public static synchronized boolean isSpeaking() {
        return currentTrack != null || currentPlayer != null;
    }

    public static synchronized void stop() {
        activeSessionId++;
        if (currentTrack != null) {
            try {
                currentTrack.pause();
                currentTrack.flush();
            } catch (Throwable ignored) {}
            currentTrack = null;
        }
        stopMediaPlayerOnly();
    }

    public static void clearCache(Context ctx) {
        File dir = new File(ctx.getCacheDir(), "tts_cache");
        File[] files = dir.listFiles();
        if (files != null) {
            for (File f : files) f.delete();
        }
    }

    private static File cacheFile(Context ctx, String text) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] hash = md.digest(text.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder();
            for (int i = 0; i < 8; i++) hex.append(String.format("%02x", hash[i]));
            return new File(new File(ctx.getCacheDir(), "tts_cache"), hex.toString() + ".pcm");
        } catch (Throwable t) {
            return new File(ctx.getCacheDir(), "tts_tmp.pcm");
        }
    }
}
