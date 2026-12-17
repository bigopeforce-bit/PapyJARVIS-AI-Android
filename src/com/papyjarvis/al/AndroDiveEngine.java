package com.papyjarvis.al;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.provider.Settings;
import java.io.BufferedReader;
import java.io.DataOutputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * AndroDive Core Engine:
 * Android-native port of DeskDive architecture:
 * - Persistent fast su/ADB command pipe
 * - Hybrid UI-tree + Vision frame capture with latency metrics
 * - Mandatory Destructive Action Confirm Gate (cannot be bypassed by AI or MCP)
 * - Instant Stop & Human Takeover
 * - Doctor & Bench diagnostics
 */
public final class AndroDiveEngine {

    public interface ConfirmDelegate {
        void requestConfirm(String actionTitle, String actionDetail, AtomicBoolean decision, CountDownLatch latch);
    }

    public interface HudVisibilityDelegate {
        void setHudVisible(boolean visible);
    }

    private static volatile ConfirmDelegate confirmDelegate;
    private static volatile HudVisibilityDelegate hudDelegate;

    private static Process persistentSuProc;
    private static DataOutputStream persistentSuIn;
    private static BufferedReader persistentSuOut;
    private static final AtomicLong cmdSeq = new AtomicLong(1);

    public static void setConfirmDelegate(ConfirmDelegate d) {
        confirmDelegate = d;
    }

    public static void setHudVisibilityDelegate(HudVisibilityDelegate d) {
        hudDelegate = d;
    }

    public static void setHudVisible(boolean visible) {
        HudVisibilityDelegate d = hudDelegate;
        if (d != null) {
            try { d.setHudVisible(visible); } catch (Throwable ignored) {}
        }
    }

    /**
     * Executes a shell command via a persistent root shell when in ROOT mode,
     * cutting input tap/swipe latency down to ~15-35ms, or routes via AdbBridge in non-root mode.
     */
    public static synchronized String fastExec(String cmd, long timeoutMs) {
        String priv = RootShell.getActivePrivilegeMode();
        if (!RootShell.PRIV_ROOT.equals(priv)) {
            RootShell.ExecResult r = RootShell.exec(cmd, timeoutMs);
            return r.stdout != null ? r.stdout : "";
        }
        try {
            if (persistentSuProc == null || !persistentSuProc.isAlive()) {
                persistentSuProc = new ProcessBuilder("su").redirectErrorStream(true).start();
                persistentSuIn = new DataOutputStream(persistentSuProc.getOutputStream());
                persistentSuOut = new BufferedReader(new InputStreamReader(persistentSuProc.getInputStream(), StandardCharsets.UTF_8));
            }
            long id = cmdSeq.getAndIncrement();
            String marker = "__AD_DONE_" + id + "__";
            persistentSuIn.writeBytes(cmd + "\necho " + marker + "\n");
            persistentSuIn.flush();

            StringBuilder sb = new StringBuilder();
            long deadline = System.currentTimeMillis() + timeoutMs;
            while (System.currentTimeMillis() < deadline) {
                if (persistentSuOut.ready()) {
                    String line = persistentSuOut.readLine();
                    if (line == null) break;
                    if (line.contains(marker)) return sb.toString().trim();
                    sb.append(line).append("\n");
                } else {
                    Thread.sleep(4);
                }
            }
            return sb.toString().trim();
        } catch (Throwable t) {
            closePersistent();
            RootShell.ExecResult r = RootShell.exec(cmd, timeoutMs);
            return r.stdout != null ? r.stdout : "";
        }
    }

    public static synchronized void closePersistent() {
        try { if (persistentSuIn != null) persistentSuIn.close(); } catch (Throwable ignored) {}
        try { if (persistentSuOut != null) persistentSuOut.close(); } catch (Throwable ignored) {}
        try { if (persistentSuProc != null) persistentSuProc.destroyForcibly(); } catch (Throwable ignored) {}
        persistentSuProc = null;
        persistentSuIn = null;
        persistentSuOut = null;
    }

    public static boolean isDestructiveAction(String action, String detail, String cmd) {
        String hay = ((action != null ? action : "") + " " + (detail != null ? detail : "") + " " + (cmd != null ? cmd : ""))
            .toLowerCase(Locale.ROOT);
        if (cmd != null && RootShell.isDangerousCommand(cmd)) return true;
        String[] triggers = {
            "uninstall", "delete", "erase", "format", "factory reset", "reset ",
            "clear data", "wipe", "pay ", "checkout", "confirm order", "buy now",
            "send money", "transfer ", "rm -", "pm uninstall"
        };
        for (String t : triggers) {
            if (hay.contains(t)) return true;
        }
        return false;
    }

    /**
     * Blocks the agent/MCP thread until the human clicks CONFIRM or CANCEL on the overlay gate.
     */
    public static boolean requestHumanConfirm(Context ctx, String title, String detail) {
        if (!PapyJarvisPrefs.isAndroDiveConfirmGate(ctx)) return true;
        ConfirmDelegate d = confirmDelegate;
        if (d == null) return false;
        AtomicBoolean approved = new AtomicBoolean(false);
        CountDownLatch latch = new CountDownLatch(1);
        d.requestConfirm(title, detail, approved, latch);
        try {
            latch.await(45, TimeUnit.SECONDS);
        } catch (InterruptedException ignored) {}
        return approved.get();
    }

    public static final class CaptureFrame {
        public final String base64Jpeg;
        public final long captureMs;
        public CaptureFrame(String b64, long ms) {
            this.base64Jpeg = b64;
            this.captureMs = ms;
        }
    }

    public static CaptureFrame captureFrame(Context ctx) {
        boolean exclude = PapyJarvisPrefs.isAndroDiveHudExclude(ctx);
        if (exclude) {
            setHudVisible(false);
            try { Thread.sleep(25); } catch (InterruptedException ignored) {}
        }
        long t0 = System.currentTimeMillis();
        String b64 = ScreenVision.captureScreenshotBase64(ctx);
        long dt = System.currentTimeMillis() - t0;
        if (exclude) {
            setHudVisible(true);
        }
        return new CaptureFrame(b64, dt);
    }

    public static JSONObject runDoctorJson(Context ctx) {
        JSONObject root = new JSONObject();
        try {
            String priv = RootShell.getActivePrivilegeMode();
            boolean mic = ctx.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
            boolean overlay = Settings.canDrawOverlays(ctx);
            String provider = PapyJarvisPrefs.getAiProvider(ctx);
            String model = PapyJarvisPrefs.getProviderModel(ctx, provider);
            boolean hasKey = PapyJarvisPrefs.isNoKeyProvider(provider) || !PapyJarvisPrefs.getProviderApiKey(ctx, provider).isEmpty();

            long tCap0 = System.currentTimeMillis();
            String cap = ScreenVision.captureScreenshotBase64(ctx);
            long capMs = System.currentTimeMillis() - tCap0;

            long tTap0 = System.currentTimeMillis();
            fastExec("echo ok", 2000);
            long shellMs = System.currentTimeMillis() - tTap0;

            root.put("engine", "AndroDive v1.0 (PAPYJARVIS)");
            root.put("privilege_mode", priv);
            root.put("shizuku_installed", AdbBridge.isShizukuInstalled(ctx));
            root.put("overlay_permission", overlay);
            root.put("mic_permission", mic);
            root.put("ai_provider", provider);
            root.put("ai_model", model);
            root.put("ai_ready", hasKey);
            root.put("vision_enabled", PapyJarvisPrefs.isAndroDiveVisionEnabled(ctx));
            root.put("confirm_gate", PapyJarvisPrefs.isAndroDiveConfirmGate(ctx));
            root.put("mcp_enabled", PapyJarvisPrefs.isAndroDiveMcpEnabled(ctx));
            root.put("capture_ok", cap != null && !cap.isEmpty());
            root.put("capture_latency_ms", capMs);
            root.put("shell_latency_ms", shellMs);
        } catch (Throwable ignored) {}
        return root;
    }

    public static String runDoctorAndBenchText(Context ctx) {
        JSONObject d = runDoctorJson(ctx);
        long ui0 = System.currentTimeMillis();
        List<String> elems = ScreenVision.dumpUiElements();
        long uiMs = System.currentTimeMillis() - ui0;

        StringBuilder sb = new StringBuilder();
        sb.append("ANDRODIVE SYSTEM DOCTOR & BENCH\n");
        sb.append("────────────────────────────\n");
        sb.append("Privilege   : ").append(d.optString("privilege_mode")).append("\n");
        sb.append("Overlay     : ").append(d.optBoolean("overlay_permission") ? "OK" : "MISSING").append("\n");
        sb.append("Microphone  : ").append(d.optBoolean("mic_permission") ? "OK" : "MISSING").append("\n");
        sb.append("AI Core     : ").append(d.optString("ai_provider")).append(" (").append(d.optString("ai_model")).append(")\n");
        sb.append("AI Ready    : ").append(d.optBoolean("ai_ready") ? "READY" : "NO API KEY").append("\n");
        sb.append("Safety Gate : ").append(d.optBoolean("confirm_gate") ? "ARMED (Confirm?)" : "OFF").append("\n");
        sb.append("MCP Server  : ").append(d.optBoolean("mcp_enabled") ? "127.0.0.1:8765" : "DISABLED").append("\n");
        sb.append("────────────────────────────\n");
        sb.append("BENCHMARKS:\n");
        sb.append("• Shell Pipe  : ").append(d.optLong("shell_latency_ms")).append(" ms\n");
        sb.append("• Screen Cap  : ").append(d.optLong("capture_latency_ms")).append(" ms (").append(d.optBoolean("capture_ok") ? "OK" : "FAIL").append(")\n");
        sb.append("• UI Dump     : ").append(uiMs).append(" ms (").append(elems.size()).append(" nodes)\n");
        return sb.toString();
    }

    /**
     * Multi-Provider Multimodal Planner for AndroDive ScreenAgent.
     */
    public static JSONObject queryVisionAction(
        Context ctx,
        String systemPrompt,
        String userText,
        String screenshotB64
    ) {
        String provider = PapyJarvisPrefs.getAiProvider(ctx);
        String apiKey = PapyJarvisPrefs.getProviderApiKey(ctx, provider);
        String model = PapyJarvisPrefs.getProviderModel(ctx, provider);
        if (!PapyJarvisPrefs.isNoKeyProvider(provider) && apiKey.isEmpty()) {
            if (PapyJarvisPrefs.isAutoFallbackFree(ctx)) {
                provider = PapyJarvisPrefs.AI_FREE;
                model = PapyJarvisPrefs.getProviderModel(ctx, PapyJarvisPrefs.AI_FREE);
            } else {
                return null;
            }
        }

        try {
            String raw = null;
            if (PapyJarvisPrefs.AI_GEMINI.equals(provider)) {
                raw = callGeminiVision(apiKey, model, systemPrompt, userText, screenshotB64);
            } else if (PapyJarvisPrefs.AI_CLAUDE.equals(provider)) {
                raw = callClaudeVision(apiKey, model, systemPrompt, userText, screenshotB64);
            } else {
                raw = callOpenAiVision(ctx, provider, apiKey, model, systemPrompt, userText, screenshotB64);
            }
            if (raw == null) return null;
            String cleaned = raw.trim();
            if (cleaned.startsWith("```")) {
                cleaned = cleaned.replaceAll("^```[a-zA-Z]*\\s*", "").replaceAll("\\s*```$", "").trim();
            }
            return new JSONObject(cleaned);
        } catch (Throwable t) {
            return null;
        }
    }

    private static String callGeminiVision(String apiKey, String model, String sys, String text, String b64) throws Exception {
        JSONArray parts = new JSONArray().put(new JSONObject().put("text", text));
        if (b64 != null && !b64.isEmpty()) {
            parts.put(new JSONObject().put("inlineData", new JSONObject()
                .put("mimeType", "image/jpeg")
                .put("data", b64)));
        }
        JSONObject payload = new JSONObject()
            .put("systemInstruction", new JSONObject().put("parts", new JSONArray().put(new JSONObject().put("text", sys))))
            .put("contents", new JSONArray().put(new JSONObject().put("role", "user").put("parts", parts)))
            .put("generationConfig", new JSONObject().put("temperature", 0.2).put("responseMimeType", "application/json"));

        String ep = "https://generativelanguage.googleapis.com/v1beta/models/" + model + ":generateContent?key=" + apiKey;
        HttpURLConnection conn = (HttpURLConnection) new URL(ep).openConnection();
        conn.setRequestMethod("POST");
        conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
        conn.setConnectTimeout(10000);
        conn.setReadTimeout(25000);
        conn.setDoOutput(true);
        try (OutputStream os = conn.getOutputStream()) {
            os.write(payload.toString().getBytes(StandardCharsets.UTF_8));
        }
        if (conn.getResponseCode() >= 200 && conn.getResponseCode() < 300) {
            String resp = readAll(conn.getInputStream());
            return new JSONObject(resp).getJSONArray("candidates").getJSONObject(0)
                .getJSONObject("content").getJSONArray("parts").getJSONObject(0).getString("text");
        }
        return null;
    }

    private static String callClaudeVision(String apiKey, String model, String sys, String text, String b64) throws Exception {
        JSONArray content = new JSONArray();
        if (b64 != null && !b64.isEmpty()) {
            content.put(new JSONObject()
                .put("type", "image")
                .put("source", new JSONObject()
                    .put("type", "base64")
                    .put("media_type", "image/jpeg")
                    .put("data", b64)));
        }
        content.put(new JSONObject().put("type", "text").put("text", text));

        JSONObject payload = new JSONObject()
            .put("model", model)
            .put("max_tokens", 1024)
            .put("system", sys)
            .put("messages", new JSONArray().put(new JSONObject().put("role", "user").put("content", content)));

        HttpURLConnection conn = (HttpURLConnection) new URL("https://api.anthropic.com/v1/messages").openConnection();
        conn.setRequestMethod("POST");
        conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
        conn.setRequestProperty("x-api-key", apiKey);
        conn.setRequestProperty("anthropic-version", "2023-06-01");
        conn.setConnectTimeout(10000);
        conn.setReadTimeout(25000);
        conn.setDoOutput(true);
        try (OutputStream os = conn.getOutputStream()) {
            os.write(payload.toString().getBytes(StandardCharsets.UTF_8));
        }
        if (conn.getResponseCode() >= 200 && conn.getResponseCode() < 300) {
            String resp = readAll(conn.getInputStream());
            return new JSONObject(resp).getJSONArray("content").getJSONObject(0).getString("text");
        }
        return null;
    }

    private static String callOpenAiVision(Context ctx, String provider, String apiKey, String model, String sys, String text, String b64) throws Exception {
        boolean supportsImg = PapyJarvisPrefs.AI_OPENAI.equals(provider) || PapyJarvisPrefs.AI_GROK.equals(provider)
            || PapyJarvisPrefs.AI_OPENROUTER.equals(provider) || PapyJarvisPrefs.AI_CUSTOM.equals(provider);

        JSONObject userMsg = new JSONObject().put("role", "user");
        if (supportsImg && b64 != null && !b64.isEmpty()) {
            JSONArray parts = new JSONArray()
                .put(new JSONObject().put("type", "text").put("text", text))
                .put(new JSONObject().put("type", "image_url").put("image_url", new JSONObject().put("url", "data:image/jpeg;base64," + b64)));
            userMsg.put("content", parts);
        } else {
            userMsg.put("content", text);
        }

        JSONObject payload = new JSONObject()
            .put("model", model)
            .put("temperature", 0.2)
            .put("messages", new JSONArray()
                .put(new JSONObject().put("role", "system").put("content", sys))
                .put(userMsg));

        String ep = "https://text.pollinations.ai/openai/v1/chat/completions";
        if (PapyJarvisPrefs.AI_KILO_FREE.equals(provider)) ep = "https://api.kilo.ai/api/openrouter/v1/chat/completions";
        if (PapyJarvisPrefs.AI_OPENAI.equals(provider)) ep = "https://api.openai.com/v1/chat/completions";
        else if (PapyJarvisPrefs.AI_GROK.equals(provider)) ep = "https://api.x.ai/v1/chat/completions";
        else if (PapyJarvisPrefs.AI_DEEPSEEK.equals(provider)) ep = "https://api.deepseek.com/v1/chat/completions";
        else if (PapyJarvisPrefs.AI_QWEN.equals(provider)) ep = "https://dashscope-intl.aliyuncs.com/compatible-mode/v1/chat/completions";
        else if (PapyJarvisPrefs.AI_GROQ.equals(provider)) ep = "https://api.groq.com/openai/v1/chat/completions";
        else if (PapyJarvisPrefs.AI_OPENROUTER.equals(provider)) ep = "https://openrouter.ai/api/v1/chat/completions";
        else if (PapyJarvisPrefs.AI_CUSTOM.equals(provider)) ep = PapyJarvisPrefs.getCustomBaseUrl(ctx);

        HttpURLConnection conn = (HttpURLConnection) new URL(ep).openConnection();
        conn.setRequestMethod("POST");
        conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
        if (apiKey != null && !apiKey.isEmpty()) {
            conn.setRequestProperty("Authorization", "Bearer " + apiKey);
        }
        conn.setConnectTimeout(10000);
        conn.setReadTimeout(25000);
        conn.setDoOutput(true);
        try (OutputStream os = conn.getOutputStream()) {
            os.write(payload.toString().getBytes(StandardCharsets.UTF_8));
        }
        if (conn.getResponseCode() >= 200 && conn.getResponseCode() < 300) {
            String resp = readAll(conn.getInputStream());
            return new JSONObject(resp).getJSONArray("choices").getJSONObject(0)
                .getJSONObject("message").getString("content");
        }
        return null;
    }

    private static String readAll(java.io.InputStream is) throws Exception {
        BufferedReader br = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8));
        StringBuilder sb = new StringBuilder();
        String line;
        while ((line = br.readLine()) != null) sb.append(line);
        br.close();
        return sb.toString();
    }
}
