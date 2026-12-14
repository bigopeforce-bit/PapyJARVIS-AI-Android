package com.jarvis.ai;

import android.content.Context;
import android.util.DisplayMetrics;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

public final class ScreenAgent {

    public interface AgentListener {
        void onStep(int step, int maxSteps, String status);
        void onFinished(String finalReply);
    }

    private static final int MAX_STEPS = 15;
    public static volatile boolean cancelRequested = false;

    private static final String AGENT_SYSTEM_PROMPT =
        "You are J.A.R.V.I.S. Autonomous Phone Operator running with root access on Android.\n" +
        "OPTIMIZE FOR SPEED (Root-First Hybrid):\n" +
        "- Whenever a step can be done via `shell` (Android Intent / Deep Link / `am start` / `svc` / `settings` / `content query`), PREFER `shell` over UI tapping! Examples:\n" +
        "  * YouTube search: am start -a android.intent.action.VIEW -d \"https://www.youtube.com/results?search_query=QUERY\"\n" +
        "  * Open Settings page: am start -a android.settings.WIFI_SETTINGS (or BLUETOOTH_SETTINGS, APPLICATION_DEVELOPMENT_SETTINGS)\n" +
        "  * Direct Call: am start -a android.intent.action.CALL -d \"tel:NUMBER\"\n" +
        "  * WhatsApp direct chat: am start -a android.intent.action.VIEW -d \"https://wa.me/NUMBER\"\n" +
        "- Only use `tap`/`type`/`swipe` when inside an app UI that has no direct command (e.g., Messenger inbox, tapping a specific chat, typing a message).\n" +
        "Return a valid JSON object ONLY (no markdown) with this schema:\n" +
        "{\n" +
        "  \"thought\": \"brief reason\",\n" +
        "  \"action\": \"open_app|tap|long_press|swipe|type|key|shell|wait|done\",\n" +
        "  \"package\": \"app name or package for open_app\",\n" +
        "  \"x\": 0, \"y\": 0,\n" +
        "  \"x2\": 0, \"y2\": 0,\n" +
        "  \"text\": \"text to type\",\n" +
        "  \"submit\": false,\n" +
        "  \"keycode\": 4,\n" +
        "  \"command\": \"root shell command\",\n" +
        "  \"ms\": 1500,\n" +
        "  \"reply\": \"short status or final message in user's language\"\n" +
        "}\n" +
        "Rules:\n" +
        "- Use 'open_app' first if the target app is not in foreground.\n" +
        "- Use exact [x,y] coordinates from the UI elements list.\n" +
        "- For 'type', provide x,y of the input field (if not already focused), 'text', and 'submit': true only if pressing Enter should send/search.\n" +
        "- Keycodes: 4=BACK, 3=HOME, 66=ENTER.\n" +
        "- When the goal is completely finished, return action=\"done\" with a clear 'reply'.\n" +
        "- Never repeat the exact same failing tap more than twice; try scrolling ('swipe') or 'back' instead.";

    public static void stop() {
        cancelRequested = true;
    }

    public static void runTask(Context ctx, String goal, AgentListener listener) {
        cancelRequested = false;
        new Thread(() -> {
            String apiKey = JarvisPrefs.getApiKey(ctx);
            if (apiKey.isEmpty()) {
                listener.onFinished("Gemini API Key is required for autonomous screen control, Sir.");
                return;
            }

            DisplayMetrics dm = ctx.getResources().getDisplayMetrics();
            int screenW = dm.widthPixels;
            int screenH = dm.heightPixels;
            List<String> history = new ArrayList<>();

            for (int step = 1; step <= MAX_STEPS; step++) {
                if (cancelRequested) {
                    listener.onFinished("Automation stopped by user, Sir.");
                    return;
                }

                listener.onStep(step, MAX_STEPS, "Reading screen...");
                String fg = ScreenVision.getForegroundApp();
                List<String> elements = ScreenVision.dumpUiElements();
                String screenshotB64 = elements.size() < 3 ? ScreenVision.captureScreenshotBase64(ctx) : null;

                if (cancelRequested) {
                    listener.onFinished("Automation stopped by user, Sir.");
                    return;
                }

                listener.onStep(step, MAX_STEPS, "Thinking...");
                JSONObject actionObj = queryNextAction(ctx, apiKey, goal, step, screenW, screenH, fg, elements, screenshotB64, history);
                if (actionObj == null) {
                    listener.onFinished("Lost neural link during step " + step + ", Sir.");
                    return;
                }

                String action = actionObj.optString("action", "done");
                String reply = actionObj.optString("reply", "");
                String thought = actionObj.optString("thought", action);
                listener.onStep(step, MAX_STEPS, thought);

                if ("done".equals(action)) {
                    listener.onFinished(reply.isEmpty() ? "Task completed, Sir." : reply);
                    return;
                }

                String execOutcome = executeAction(ctx, action, actionObj);
                history.add("Step " + step + ": " + action + " (" + thought + ") -> " + execOutcome);
                if (history.size() > 8) history.remove(0);
            }

            listener.onFinished("Reached max steps (" + MAX_STEPS + "), Sir. Check the screen.");
        }).start();
    }

    private static String executeAction(Context ctx, String action, JSONObject o) {
        try {
            switch (action) {
                case "open_app": {
                    String rawPkg = o.optString("package", "");
                    String pkg = ScreenVision.resolvePackage(ctx, rawPkg);
                    if (pkg.isEmpty()) return "Empty package";
                    RootShell.exec("monkey -p '" + pkg.replace("'", "") + "' -c android.intent.category.LAUNCHER 1", 5000);
                    Thread.sleep(1200);
                    return "Opened " + pkg;
                }
                case "tap": {
                    int x = o.optInt("x", 0);
                    int y = o.optInt("y", 0);
                    RootShell.exec("input tap " + x + " " + y, 3000);
                    Thread.sleep(650);
                    return "Tapped (" + x + "," + y + ")";
                }
                case "long_press": {
                    int x = o.optInt("x", 0);
                    int y = o.optInt("y", 0);
                    RootShell.exec("input swipe " + x + " " + y + " " + x + " " + y + " 650", 3000);
                    Thread.sleep(700);
                    return "Long-pressed (" + x + "," + y + ")";
                }
                case "swipe": {
                    int x1 = o.optInt("x", 540);
                    int y1 = o.optInt("y", 1600);
                    int x2 = o.optInt("x2", 540);
                    int y2 = o.optInt("y2", 600);
                    RootShell.exec("input swipe " + x1 + " " + y1 + " " + x2 + " " + y2 + " 300", 3000);
                    Thread.sleep(700);
                    return "Swiped (" + x1 + "," + y1 + ")->(" + x2 + "," + y2 + ")";
                }
                case "type": {
                    int x = o.optInt("x", 0);
                    int y = o.optInt("y", 0);
                    String text = o.optString("text", "");
                    boolean submit = o.optBoolean("submit", false);
                    if (x > 0 && y > 0) {
                        RootShell.exec("input tap " + x + " " + y, 3000);
                        Thread.sleep(300);
                    }
                    ScreenVision.typeTextUnicode(ctx, text);
                    if (submit) {
                        Thread.sleep(150);
                        RootShell.exec("input keyevent 66", 3000);
                    }
                    Thread.sleep(700);
                    return "Typed \"" + text + "\"";
                }
                case "key": {
                    int kc = o.optInt("keycode", 4);
                    RootShell.exec("input keyevent " + kc, 3000);
                    Thread.sleep(900);
                    return "Key " + kc;
                }
                case "shell": {
                    String cmd = o.optString("command", "");
                    if (JarvisPrefs.isSafetyShieldEnabled(ctx) && RootShell.isDangerousCommand(cmd)) {
                        return "Blocked dangerous command";
                    }
                    RootShell.ExecResult r = RootShell.exec(cmd, 8000);
                    Thread.sleep(800);
                    return "Shell exit=" + r.exitCode;
                }
                case "wait": {
                    long ms = Math.min(5000, Math.max(300, o.optLong("ms", 1500)));
                    Thread.sleep(ms);
                    return "Waited " + ms + "ms";
                }
                default:
                    return "Unknown action";
            }
        } catch (Throwable t) {
            return "Err: " + t.getMessage();
        }
    }

    private static JSONObject queryNextAction(
        Context ctx,
        String apiKey,
        String goal,
        int step,
        int screenW,
        int screenH,
        String fg,
        List<String> elements,
        String screenshotB64,
        List<String> history
    ) {
        try {
            String model = JarvisPrefs.getModel(ctx);
            String endpoint = "https://generativelanguage.googleapis.com/v1beta/models/" + model + ":generateContent?key=" + apiKey;

            StringBuilder prompt = new StringBuilder();
            prompt.append("GOAL: ").append(goal).append("\n");
            prompt.append("STEP: ").append(step).append("/").append(MAX_STEPS).append("\n");
            prompt.append("SCREEN: ").append(screenW).append("x").append(screenH).append("\n");
            prompt.append("FOREGROUND: ").append(fg).append("\n");
            if (!history.isEmpty()) {
                prompt.append("HISTORY:\n");
                for (String h : history) prompt.append("- ").append(h).append("\n");
            }
            prompt.append("UI_ELEMENTS (").append(elements.size()).append("):\n");
            for (String el : elements) prompt.append(el).append("\n");

            JSONArray parts = new JSONArray();
            parts.put(new JSONObject().put("text", prompt.toString()));
            if (screenshotB64 != null) {
                parts.put(new JSONObject().put("inlineData",
                    new JSONObject().put("mimeType", "image/jpeg").put("data", screenshotB64)));
            }

            JSONObject payload = new JSONObject()
                .put("systemInstruction", new JSONObject().put("parts", new JSONArray().put(new JSONObject().put("text", AGENT_SYSTEM_PROMPT))))
                .put("contents", new JSONArray().put(new JSONObject().put("role", "user").put("parts", parts)))
                .put("generationConfig", new JSONObject().put("temperature", 0.2).put("responseMimeType", "application/json"));

            HttpURLConnection conn = (HttpURLConnection) new URL(endpoint).openConnection();
            conn.setRequestMethod("POST");
            conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
            conn.setConnectTimeout(10000);
            conn.setReadTimeout(25000);
            conn.setDoOutput(true);
            try (OutputStream os = conn.getOutputStream()) {
                os.write(payload.toString().getBytes(StandardCharsets.UTF_8));
            }
            if (conn.getResponseCode() < 200 || conn.getResponseCode() >= 300) return null;

            BufferedReader br = new BufferedReader(new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = br.readLine()) != null) sb.append(line);
            br.close();

            String text = new JSONObject(sb.toString())
                .getJSONArray("candidates").getJSONObject(0)
                .getJSONObject("content").getJSONArray("parts")
                .getJSONObject(0).getString("text").trim();

            if (text.startsWith("```")) {
                text = text.replaceAll("^```[a-zA-Z]*\\s*", "").replaceAll("\\s*```$", "").trim();
            }
            return new JSONObject(text);
        } catch (Throwable t) {
            return null;
        }
    }
}
