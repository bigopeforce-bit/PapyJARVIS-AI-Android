package com.papyjarvis.al;

import android.content.Context;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONObject;

public final class GeminiBrain {

    public static final class BrainResponse {
        public final String reply;
        public final List<String> commands;
        public final boolean requiresConfirm;
        public final boolean isAgentMode;
        public final String agentGoal;

        public BrainResponse(String reply, List<String> commands, boolean requiresConfirm) {
            this(reply, commands, requiresConfirm, false, "");
        }

        public BrainResponse(String reply, List<String> commands, boolean requiresConfirm, boolean isAgentMode, String agentGoal) {
            this.reply = reply;
            this.commands = commands;
            this.requiresConfirm = requiresConfirm;
            this.isAgentMode = isAgentMode;
            this.agentGoal = agentGoal;
        }
    }

    private static final class ChatTurn {
        final String role; // "user" or "assistant"
        final String text;
        ChatTurn(String role, String text) {
            this.role = role;
            this.text = text;
        }
    }

    private static final String SYSTEM_PROMPT =
        "You are PapyJARVIS-Al-Android (Just A Rather Very Intelligent System), an Iron Man-style personal AI assistant running directly on an Android device with system shell access, autonomous screen-touch UI control, long-term memory, web search, weather, and reminders.\n" +
        "Address the user respectfully (e.g. 'Sir'), be concise, sharp, and helpful. Match the user's language (English, Bengali, or Banglish).\n" +
        "Return a valid JSON object ONLY (no markdown fences) choosing one mode:\n" +
        "1) Multi-step in-app UI task (open Messenger/WhatsApp/YouTube and send message, search, tap, scroll):\n" +
        "   {\"mode\": \"agent\", \"reply\": \"On it, Sir.\", \"goal\": \"clear goal\", \"commands\": [], \"requires_confirm\": false}\n" +
        "2) Live Weather:\n" +
        "   {\"mode\": \"weather\", \"city\": \"Dhaka\", \"reply\": \"Checking weather, Sir.\"}\n" +
        "3) Web Search:\n" +
        "   {\"mode\": \"web_search\", \"query\": \"search terms\", \"reply\": \"Searching, Sir.\"}\n" +
        "4) Save Long-Term Memory (user's name, preferences, facts to remember):\n" +
        "   {\"mode\": \"remember\", \"key\": \"fact_key\", \"value\": \"fact_value\", \"reply\": \"Noted and saved to memory, Sir.\"}\n" +
        "5) Set Reminder:\n" +
        "   {\"mode\": \"reminder\", \"minutes\": 10, \"message\": \"Drink water\", \"reply\": \"Reminder set for 10 minutes, Sir.\"}\n" +
        "6) Lookup Contact Phone or Read Recent Notifications:\n" +
        "   {\"mode\": \"contacts\", \"query\": \"Rahim\", \"reply\": \"Checking contacts.\"}\n" +
        "   {\"mode\": \"notifications\", \"reply\": \"Checking notifications.\"}\n" +
        "7) Direct answer or shell commands (`am`, `pm`, `svc`, `settings`, `dumpsys`, `ps`, `ls`, etc.) — PREFER direct `am start` intents/deep links over UI agent when possible:\n" +
        "   {\"mode\": \"direct\", \"reply\": \"response\", \"commands\": [\"shell cmd\"], \"requires_confirm\": false}\n" +
        "If a shell command modifies/deletes important files, uninstalls apps, or reboots, set \"requires_confirm\": true.";

    private static final List<ChatTurn> history = new ArrayList<>();

    public static void clearHistory() {
        history.clear();
    }

    public static String generateBriefing(Context ctx) {
        RootShell.Telemetry tel = RootShell.getTelemetry(ctx);
        String now = new SimpleDateFormat("EEEE, MMM d, HH:mm", Locale.US).format(new Date());
        String weather = WebTools.fetchWeather("");
        return "Good day, Sir. It is " + now + ". " +
               "System status: Battery at " + tel.batteryPct + "% (" + String.format(Locale.US, "%.1f°C", tel.batteryTempC) + "), " +
               "RAM " + tel.ramUsedMb + " of " + tel.ramTotalMb + " MB used, CPU " + tel.cpuFreqMhz + " MHz. " +
               weather;
    }

    public static BrainResponse ask(Context ctx, String userMessage) {
        String provider = PapyJarvisPrefs.getAiProvider(ctx);
        String apiKey = PapyJarvisPrefs.getProviderApiKey(ctx, provider);
        String model = PapyJarvisPrefs.getProviderModel(ctx, provider);

        if (!PapyJarvisPrefs.isNoKeyProvider(provider) && apiKey.isEmpty()) {
            if (PapyJarvisPrefs.isAutoFallbackFree(ctx)) {
                provider = PapyJarvisPrefs.AI_FREE;
                model = PapyJarvisPrefs.getProviderModel(ctx, PapyJarvisPrefs.AI_FREE);
            } else {
                return new BrainResponse(
                    PapyJarvisPrefs.getProviderLabel(provider) + " API Key is not set, Sir. Open Settings to add your key or switch to Free Unlimited AI.",
                    new ArrayList<>(),
                    false
                );
            }
        }

        try {
            RootShell.Telemetry tel = RootShell.getTelemetry(ctx);
            String mem = PapyJarvisMemory.getSummary(ctx);
            String contextPrefix = "[Telemetry: Bat=" + tel.batteryPct + "%, Temp=" + tel.batteryTempC + "C, RAM=" + tel.ramUsedMb + "/" + tel.ramTotalMb + "MB, CPU=" + tel.cpuFreqMhz + "MHz]\n" +
                                   "[Long-Term Memory:\n" + mem + "]\n";

            history.add(new ChatTurn("user", contextPrefix + userMessage));
            while (history.size() > 12) history.remove(0);

            String text = null;
            String err = null;
            String usedProvider = provider;
            try {
                text = callProvider(ctx, provider, apiKey, model, PapyJarvisPrefs.getCustomBaseUrl(ctx), history);
            } catch (Exception ex) {
                err = ex.getMessage();
            }

            // Auto-fallback chain on errors/rate limits
            if (text == null) {
                String[] chain = new String[]{PapyJarvisPrefs.AI_KILO_FREE, PapyJarvisPrefs.AI_FREE};
                for (String fb : chain) {
                    if (fb.equals(provider)) continue;
                    try {
                        String fbModel = PapyJarvisPrefs.getProviderModel(ctx, fb);
                        text = callProvider(ctx, fb, "", fbModel, "", history);
                        if (text != null && !text.trim().isEmpty()) {
                            usedProvider = fb;
                            String errLow = err == null ? "" : err.toLowerCase(Locale.ROOT);
                            if (errLow.contains("429") || errLow.contains("rate") || errLow.contains("402") || errLow.contains("limit")) {
                                PapyJarvisPrefs.appendActionLog(ctx, "AI fallback: rate-limited, switched to " + PapyJarvisPrefs.getProviderLabel(fb));
                            } else {
                                PapyJarvisPrefs.appendActionLog(ctx, "AI fallback: switched to " + PapyJarvisPrefs.getProviderLabel(fb));
                            }
                            break;
                        }
                    } catch (Exception freeEx) {
                        err = (err != null ? err + " | " : "") + PapyJarvisPrefs.getProviderLabel(fb) + ": " + freeEx.getMessage();
                    }
                }
            }

            if (text == null) {
                String msg = err != null ? err : "Unknown failure";
                String low = msg.toLowerCase(Locale.ROOT);
                if (low.contains("429") || low.contains("rate") || low.contains("402") || low.contains("limit")) {
                    return new BrainResponse("AI rate limited, Sir. I tried fallback providers but none responded. Please retry in a moment. (" + compactErr(msg) + ")", new ArrayList<>(), false);
                }
                return new BrainResponse("Neural link error: " + compactErr(msg), new ArrayList<>(), false);
            }

            history.add(new ChatTurn("assistant", text));
            return parseAndRunTool(ctx, text);
        } catch (Throwable t) {
            return new BrainResponse("Communication fault, Sir: " + t.getMessage(), new ArrayList<>(), false);
        }
    }

    public static String testConnection(Context ctx, String provider, String apiKey, String model, String customUrl) {
        try {
            List<ChatTurn> probe = new ArrayList<>();
            probe.add(new ChatTurn("user", "Hi"));
            String out = callProvider(ctx, provider, apiKey, model, customUrl, probe);
            return "OK: " + (out.length() > 140 ? out.substring(0, 140) + "..." : out);
        } catch (Exception e) {
            String ep = "";
            try { ep = resolveOpenAiEndpoint(provider, customUrl); } catch (Throwable ignored) {}
            return "ERR[" + ep + "]: " + e.getMessage();
        }
    }

    private static String callProvider(Context ctx, String provider, String apiKey, String model, String customUrl, List<ChatTurn> turns) throws Exception {
        String sysPrompt = systemPromptFor(ctx);
        if (PapyJarvisPrefs.AI_GEMINI.equals(provider)) {
            return callGemini(apiKey, model, turns, sysPrompt);
        }
        if (PapyJarvisPrefs.AI_CLAUDE.equals(provider)) {
            return callClaude(apiKey, model, turns, sysPrompt);
        }
        String endpoint = resolveOpenAiEndpoint(provider, customUrl);
        return callOpenAiCompatible(provider, endpoint, apiKey, model, turns, sysPrompt);
    }

    private static String systemPromptFor(Context ctx) {
        String base = SYSTEM_PROMPT;
        String lang = ctx != null ? PapyJarvisPrefs.getUiLang(ctx) : "en";
        if (lang == null || lang.isEmpty() || "en".equalsIgnoreCase(lang)) return base;
        return base + "\n" + "The conversation language is " + lang + ". Always respond in " + lang + ".";
    }

    private static String resolveOpenAiEndpoint(String provider, String customUrl) {
        if (PapyJarvisPrefs.AI_FREE.equals(provider)) return "https://text.pollinations.ai/openai/v1/chat/completions";
        if (PapyJarvisPrefs.AI_KILO_FREE.equals(provider)) return "https://api.kilo.ai/api/openrouter/v1/chat/completions";
        if (PapyJarvisPrefs.AI_OPENAI.equals(provider)) return "https://api.openai.com/v1/chat/completions";
        if (PapyJarvisPrefs.AI_GROK.equals(provider)) return "https://api.x.ai/v1/chat/completions";
        if (PapyJarvisPrefs.AI_DEEPSEEK.equals(provider)) return "https://api.deepseek.com/v1/chat/completions";
        if (PapyJarvisPrefs.AI_QWEN.equals(provider)) return "https://dashscope-intl.aliyuncs.com/compatible-mode/v1/chat/completions";
        if (PapyJarvisPrefs.AI_GROQ.equals(provider)) return "https://api.groq.com/openai/v1/chat/completions";
        if (PapyJarvisPrefs.AI_OPENROUTER.equals(provider)) return "https://openrouter.ai/api/v1/chat/completions";
        String u = customUrl == null ? "" : customUrl.trim();
        if (u.isEmpty()) return "http://127.0.0.1:11434/v1/chat/completions";
        if (!u.endsWith("/chat/completions")) {
            if (u.endsWith("/")) u = u.substring(0, u.length() - 1);
            if (!u.endsWith("/v1")) u = u + "/v1";
            u = u + "/chat/completions";
        }
        return u;
    }

    private static String callGemini(String apiKey, String primaryModel, List<ChatTurn> turns, String systemPrompt) throws Exception {
        JSONObject payload = new JSONObject();
        payload.put("systemInstruction", new JSONObject().put("parts", new JSONArray().put(new JSONObject().put("text", systemPrompt))));
        JSONArray contents = new JSONArray();
        for (ChatTurn h : turns) {
            String role = "assistant".equals(h.role) ? "model" : "user";
            contents.put(new JSONObject()
                .put("role", role)
                .put("parts", new JSONArray().put(new JSONObject().put("text", h.text))));
        }
        payload.put("contents", contents);
        payload.put("generationConfig", new JSONObject()
            .put("temperature", 0.4)
            .put("responseMimeType", "application/json"));

        Set<String> ladder = new LinkedHashSet<>();
        if (primaryModel != null && !primaryModel.trim().isEmpty()) ladder.add(primaryModel.trim());
        ladder.add("gemini-3.5-flash");
        ladder.add("gemini-2.5-flash-lite");

        int lastCode = 0;
        String lastErr = "";
        for (String m : ladder) {
            for (int attempt = 0; attempt < 2; attempt++) {
                String endpoint = "https://generativelanguage.googleapis.com/v1beta/models/" + m + ":generateContent?key=" + apiKey;
                HttpResult res = postJson(endpoint, payload.toString(), null, null);
                lastCode = res.code;
                if (res.code >= 200 && res.code < 300) {
                    return new JSONObject(res.body)
                        .getJSONArray("candidates").getJSONObject(0)
                        .getJSONObject("content").getJSONArray("parts")
                        .getJSONObject(0).getString("text");
                }
                lastErr = res.body;
                if (res.code == 503 || res.code == 429) Thread.sleep(900);
                else break;
            }
        }
        throw new Exception("Gemini (" + lastCode + "): " + lastErr);
    }

    private static String callClaude(String apiKey, String model, List<ChatTurn> turns, String systemPrompt) throws Exception {
        JSONObject payload = new JSONObject();
        payload.put("model", model);
        payload.put("max_tokens", 1500);
        payload.put("system", systemPrompt);
        JSONArray msgs = new JSONArray();
        for (ChatTurn h : turns) {
            msgs.put(new JSONObject().put("role", h.role).put("content", h.text));
        }
        payload.put("messages", msgs);

        HttpURLConnection conn = (HttpURLConnection) new URL("https://api.anthropic.com/v1/messages").openConnection();
        conn.setRequestMethod("POST");
        conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
        conn.setRequestProperty("x-api-key", apiKey);
        conn.setRequestProperty("anthropic-version", "2023-06-01");
        conn.setConnectTimeout(12000);
        conn.setReadTimeout(30000);
        conn.setDoOutput(true);
        try (OutputStream os = conn.getOutputStream()) {
            os.write(payload.toString().getBytes(StandardCharsets.UTF_8));
        }
        HttpResult res = readHttp(conn);
        if (res.code >= 200 && res.code < 300) {
            JSONArray content = new JSONObject(res.body).getJSONArray("content");
            return content.getJSONObject(0).getString("text");
        }
        throw new Exception("Claude (" + res.code + "): " + res.body);
    }

    private static String callOpenAiCompatible(String provider, String endpoint, String apiKey, String model, List<ChatTurn> turns, String systemPrompt) throws Exception {
        String m = (model == null || model.isEmpty()) ? "ovh-reasoning" : model.trim();
        if (PapyJarvisPrefs.AI_FREE.equals(provider)) {
            String ml = m.toLowerCase(java.util.Locale.ROOT);
            if (ml.equals("openai") || ml.equals("openai-fast") || ml.equals("gpt-oss-20b") || ml.equals("gpt-oss")) m = "ovh-reasoning";
        }
        if (PapyJarvisPrefs.AI_KILO_FREE.equals(provider)) {
            if (m.isEmpty()) m = "kilo-auto/free";
        }

        String[] candidates;
        if (PapyJarvisPrefs.AI_FREE.equals(provider)) {
            candidates = new String[] {m, "ovh-reasoning", "gpt-oss"};
        } else if (PapyJarvisPrefs.AI_KILO_FREE.equals(provider)) {
            candidates = new String[] {m, "kilo-auto/free"};
        } else {
            candidates = new String[] {m};
        }

        Exception last = null;
        for (String cand : candidates) {
            if (cand == null || cand.isEmpty()) continue;
            try {
                JSONObject payload = new JSONObject();
                payload.put("model", cand);
                // Do not send temperature: some free endpoints reject it.
                JSONArray msgs = new JSONArray();
                // Some OpenAI-compatible endpoints (e.g. pollinations free tier) reject
                // "system" role messages and very long payloads, so no system prompt
                // is sent for these providers.
                for (ChatTurn h : turns) {
                    msgs.put(new JSONObject().put("role", h.role).put("content", h.text));
                }
                payload.put("messages", msgs);

                HttpResult res = postJson(endpoint, payload.toString(), apiKey, provider);
                if (res.code >= 200 && res.code < 300) {
                    JSONObject json = new JSONObject(res.body);
                    return json.getJSONArray("choices")
                        .getJSONObject(0)
                        .getJSONObject("message")
                        .getString("content");
                }
                last = new Exception(PapyJarvisPrefs.getProviderLabel(provider) + " (" + res.code + "): " + res.body);
                // For non-model errors (rate limit/auth/server), don't spin through models.
                if (res.code != 400) break;
            } catch (Exception e) {
                last = e;
                if (!(e.getMessage() != null && e.getMessage().contains("(400)"))) break;
            }
        }
        throw last != null ? last : new Exception("Unknown AI error");
    }

    private static final class HttpResult {
        final int code;
        final String body;
        HttpResult(int code, String body) {
            this.code = code;
            this.body = body;
        }
    }

    private static HttpResult postJson(String endpoint, String body, String bearerKey, String provider) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(endpoint).openConnection();
        conn.setRequestMethod("POST");
        conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
        if (bearerKey != null && !bearerKey.isEmpty()) {
            conn.setRequestProperty("Authorization", "Bearer " + bearerKey);
        }
        if (PapyJarvisPrefs.AI_OPENROUTER.equals(provider)) {
            conn.setRequestProperty("HTTP-Referer", "https://papyjarvis.ai");
            conn.setRequestProperty("X-Title", "PAPYJARVIS AI");
        }
        conn.setConnectTimeout(12000);
        conn.setReadTimeout(30000);
        conn.setDoOutput(true);
        try (OutputStream os = conn.getOutputStream()) {
            os.write(body.getBytes(StandardCharsets.UTF_8));
        }
        return readHttp(conn);
    }

    private static String compactErr(String msg) {
        if (msg == null) return "unknown";
        msg = msg.replaceAll("\\s+", " ").trim();
        if (msg.length() > 220) msg = msg.substring(0, 220) + "...";
        return msg;
    }

    private static HttpResult readHttp(HttpURLConnection conn) throws Exception {
        int code = conn.getResponseCode();
        BufferedReader br = new BufferedReader(new InputStreamReader(
            code >= 200 && code < 300 ? conn.getInputStream() : conn.getErrorStream(),
            StandardCharsets.UTF_8
        ));
        StringBuilder sb = new StringBuilder();
        String line;
        while ((line = br.readLine()) != null) sb.append(line);
        br.close();
        return new HttpResult(code, sb.toString());
    }

    private static BrainResponse parseAndRunTool(Context ctx, String raw) {
        String cleaned = raw.trim();
        if (cleaned.startsWith("```")) {
            cleaned = cleaned.replaceAll("^```[a-zA-Z]*\\s*", "").replaceAll("\\s*```$", "").trim();
        }
        try {
            JSONObject obj = new JSONObject(cleaned);
            String mode = obj.optString("mode", "direct").toLowerCase(Locale.ROOT);
            String reply = obj.optString("reply", cleaned);

            if ("agent".equals(mode)) {
                return new BrainResponse(reply, new ArrayList<>(), false, true, obj.optString("goal", ""));
            }
            if ("weather".equals(mode)) {
                String w = WebTools.fetchWeather(obj.optString("city", ""));
                return new BrainResponse(w, new ArrayList<>(), false);
            }
            if ("web_search".equals(mode)) {
                String s = WebTools.googleGroundedSearch(ctx, obj.optString("query", ""));
                return new BrainResponse(s, new ArrayList<>(), false);
            }
            if ("contacts".equals(mode)) {
                String c = RootShell.lookupContactPhone(obj.optString("query", ""));
                return new BrainResponse(c.isEmpty() ? "No matching contact found." : c, new ArrayList<>(), false);
            }
            if ("notifications".equals(mode)) {
                String n = RootShell.getRecentNotifications();
                return new BrainResponse(n.isEmpty() ? "No active notifications." : n, new ArrayList<>(), false);
            }
            if ("remember".equals(mode)) {
                PapyJarvisMemory.remember(ctx, obj.optString("key", "note"), obj.optString("value", ""));
                return new BrainResponse(reply, new ArrayList<>(), false);
            }
            if ("reminder".equals(mode)) {
                int mins = obj.optInt("minutes", 5);
                String msg = obj.optString("message", "Reminder");
                ReminderReceiver.schedule(ctx, msg, mins);
                return new BrainResponse(reply, new ArrayList<>(), false);
            }

            boolean confirm = obj.optBoolean("requires_confirm", false);
            List<String> cmds = new ArrayList<>();
            JSONArray arr = obj.optJSONArray("commands");
            if (arr != null) {
                for (int i = 0; i < arr.length(); i++) {
                    String c = arr.optString(i, "").trim();
                    if (!c.isEmpty()) cmds.add(c);
                }
            }
            return new BrainResponse(reply, cmds, confirm);
        } catch (Throwable ignored) {
            return new BrainResponse(raw, new ArrayList<>(), false);
        }
    }
}
