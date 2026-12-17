package com.papyjarvis.al;

import android.content.Context;
import android.util.DisplayMetrics;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONObject;

public final class ScreenAgent {

    public interface AgentListener {
        void onStep(int step, int maxSteps, String status);
        void onFinished(String finalReply);
    }

    private static final int MAX_STEPS = 15;
    public static volatile boolean cancelRequested = false;

    private static final String AGENT_SYSTEM_PROMPT =
        "You are AndroDive (inside PapyJARVIS-Al-Android), an ultra-fast autonomous Android operator.\n" +
        "OPTIMIZE FOR SPEED (Root/ADB Hybrid):\n" +
        "- Whenever a step can be done via `shell` (Android Intent / Deep Link / `am start` / `svc` / `settings` / `content query`), PREFER `shell` over UI tapping.\n" +
        "- Otherwise use `tap`/`type`/`swipe` using exact [x,y] coordinates from UI nodes or the live screenshot.\n" +
        "Return a valid JSON object ONLY (no markdown) with this schema:\n" +
        "{\n" +
        "  \"thought\": \"brief reason\",\n" +
        "  \"target_label\": \"button or item label being acted on\",\n" +
        "  \"action\": \"open_app|tap|long_press|swipe|type|key|shell|wait|done\",\n" +
        "  \"package\": \"app name or package for open_app\",\n" +
        "  \"x\": 0, \"y\": 0,\n" +
        "  \"x2\": 0, \"y2\": 0,\n" +
        "  \"text\": \"text to type\",\n" +
        "  \"submit\": false,\n" +
        "  \"keycode\": 4,\n" +
        "  \"command\": \"shell command\",\n" +
        "  \"ms\": 1200,\n" +
        "  \"reply\": \"short status or final message in user's language\"\n" +
        "}\n" +
        "Keycodes: 4=BACK, 3=HOME, 66=ENTER. When finished, return action=\"done\".";

    public static void stop() {
        cancelRequested = true;
    }

    public static void runTask(Context ctx, String goal, AgentListener listener) {
        cancelRequested = false;
        new Thread(() -> {
            String provider = PapyJarvisPrefs.getAiProvider(ctx);
            if (!PapyJarvisPrefs.isNoKeyProvider(provider) && PapyJarvisPrefs.getProviderApiKey(ctx, provider).isEmpty() && !PapyJarvisPrefs.isAutoFallbackFree(ctx)) {
                listener.onFinished("AI API Key is not set, Sir. Enable Free AI or enter a key in Settings.");
                return;
            }

            DisplayMetrics dm = ctx.getResources().getDisplayMetrics();
            int screenW = dm.widthPixels;
            int screenH = dm.heightPixels;
            List<String> history = new ArrayList<>();

            for (int step = 1; step <= MAX_STEPS; step++) {
                if (cancelRequested) {
                    listener.onFinished("AndroDive stopped immediately, Sir.");
                    return;
                }

                long capMs = 0;
                listener.onStep(step, MAX_STEPS, "Capturing screen...");
                String fg = ScreenVision.getForegroundApp();
                List<String> elements = ScreenVision.dumpUiElements();
                String screenshotB64 = null;
                if (PapyJarvisPrefs.isAndroDiveVisionEnabled(ctx) || elements.size() < 3) {
                    AndroDiveEngine.CaptureFrame frame = AndroDiveEngine.captureFrame(ctx);
                    screenshotB64 = frame.base64Jpeg;
                    capMs = frame.captureMs;
                }

                if (cancelRequested) {
                    listener.onFinished("AndroDive stopped immediately, Sir.");
                    return;
                }

                listener.onStep(step, MAX_STEPS, "Planning (" + capMs + "ms cap)...");
                String userPrompt = buildStepPrompt(goal, step, screenW, screenH, fg, elements, history);
                JSONObject actionObj = AndroDiveEngine.queryVisionAction(ctx, AGENT_SYSTEM_PROMPT, userPrompt, screenshotB64);
                if (actionObj == null) {
                    listener.onFinished("Lost neural link during step " + step + ", Sir.");
                    return;
                }

                String action = actionObj.optString("action", "done");
                String reply = actionObj.optString("reply", "");
                String thought = actionObj.optString("thought", action);
                String targetLabel = actionObj.optString("target_label", "");
                String cmd = actionObj.optString("command", "");

                if ("done".equals(action)) {
                    listener.onFinished(reply.isEmpty() ? "Task completed, Sir." : reply);
                    return;
                }

                if (AndroDiveEngine.isDestructiveAction(action, thought + " " + targetLabel, cmd)) {
                    listener.onStep(step, MAX_STEPS, "Awaiting Confirm Gate...");
                    boolean ok = AndroDiveEngine.requestHumanConfirm(
                        ctx,
                        "Confirm action?",
                        "Action: " + action + "\nTarget: " + (targetLabel.isEmpty() ? thought : targetLabel)
                    );
                    if (!ok || cancelRequested) {
                        listener.onFinished("Action cancelled at AndroDive safety gate, Sir.");
                        return;
                    }
                }

                long act0 = System.currentTimeMillis();
                String execOutcome = executeAction(ctx, action, actionObj);
                long actMs = System.currentTimeMillis() - act0;
                listener.onStep(step, MAX_STEPS, thought + " (" + actMs + "ms)");
                history.add("Step " + step + ": " + action + " (" + thought + ") -> " + execOutcome);
                if (history.size() > 8) history.remove(0);
            }

            listener.onFinished("Reached max steps (" + MAX_STEPS + "), Sir. Check the screen.");
        }).start();
    }

    private static String buildStepPrompt(String goal, int step, int w, int h, String fg, List<String> elements, List<String> history) {
        StringBuilder sb = new StringBuilder();
        sb.append("GOAL: ").append(goal).append("\n");
        sb.append("STEP: ").append(step).append("/").append(MAX_STEPS).append(" | SCREEN: ").append(w).append("x").append(h).append("\n");
        sb.append("FOREGROUND: ").append(fg).append("\n");
        if (!history.isEmpty()) {
            sb.append("PREVIOUS STEPS:\n");
            for (String hItem : history) sb.append("- ").append(hItem).append("\n");
        }
        sb.append("VISIBLE UI ELEMENTS:\n");
        if (elements.isEmpty()) {
            sb.append("(none via uiautomator — rely on screenshot)\n");
        } else {
            for (String el : elements) sb.append(el).append("\n");
        }
        return sb.toString();
    }

    private static String executeAction(Context ctx, String action, JSONObject o) {
        try {
            switch (action) {
                case "open_app": {
                    String rawPkg = o.optString("package", "");
                    String pkg = ScreenVision.resolvePackage(ctx, rawPkg);
                    if (pkg.isEmpty()) return "Empty package";
                    AndroDiveEngine.fastExec("monkey -p '" + pkg.replace("'", "") + "' -c android.intent.category.LAUNCHER 1", 5000);
                    Thread.sleep(1000);
                    return "Opened " + pkg;
                }
                case "tap": {
                    int x = o.optInt("x", 0), y = o.optInt("y", 0);
                    AndroDiveEngine.fastExec("input tap " + x + " " + y, 3000);
                    Thread.sleep(450);
                    return "Tapped (" + x + "," + y + ")";
                }
                case "long_press": {
                    int x = o.optInt("x", 0), y = o.optInt("y", 0);
                    AndroDiveEngine.fastExec("input swipe " + x + " " + y + " " + x + " " + y + " 650", 3000);
                    Thread.sleep(500);
                    return "Long-pressed (" + x + "," + y + ")";
                }
                case "swipe": {
                    int x1 = o.optInt("x", 540), y1 = o.optInt("y", 1600);
                    int x2 = o.optInt("x2", 540), y2 = o.optInt("y2", 600);
                    AndroDiveEngine.fastExec("input swipe " + x1 + " " + y1 + " " + x2 + " " + y2 + " 280", 3000);
                    Thread.sleep(500);
                    return "Swiped (" + x1 + "," + y1 + ")->(" + x2 + "," + y2 + ")";
                }
                case "type": {
                    int x = o.optInt("x", 0), y = o.optInt("y", 0);
                    String text = o.optString("text", "");
                    boolean submit = o.optBoolean("submit", false);
                    if (x > 0 && y > 0) {
                        AndroDiveEngine.fastExec("input tap " + x + " " + y, 3000);
                        Thread.sleep(250);
                    }
                    ScreenVision.typeTextUnicode(ctx, text);
                    if (submit) {
                        Thread.sleep(120);
                        AndroDiveEngine.fastExec("input keyevent 66", 3000);
                    }
                    Thread.sleep(500);
                    return "Typed \"" + text + "\"";
                }
                case "key": {
                    int kc = o.optInt("keycode", 4);
                    AndroDiveEngine.fastExec("input keyevent " + kc, 3000);
                    Thread.sleep(600);
                    return "Key " + kc;
                }
                case "shell": {
                    String cmd = o.optString("command", "");
                    if (PapyJarvisPrefs.isSafetyShieldEnabled(ctx) && RootShell.isDangerousCommand(cmd)) {
                        return "Blocked dangerous command";
                    }
                    AndroDiveEngine.fastExec(cmd, 8000);
                    Thread.sleep(600);
                    return "Shell executed";
                }
                case "wait": {
                    long ms = Math.min(5000, Math.max(250, o.optLong("ms", 1200)));
                    Thread.sleep(ms);
                    return "Waited " + ms + "ms";
                }
                default:
                    return "Unknown action";
            }
        } catch (Throwable t) {
            return "Action error: " + t.getMessage();
        }
    }
}
