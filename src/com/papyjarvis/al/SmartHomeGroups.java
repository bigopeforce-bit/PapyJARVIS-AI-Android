package com.papyjarvis.al;

import android.content.Context;

import java.util.Locale;

/** HA group/scene commands: "turn off all lights", "goodnight scene". */
public final class SmartHomeGroups {
    private SmartHomeGroups() {}

    public static String handleCommand(Context ctx, String cmd) {
        if (ctx == null || cmd == null) return null;
        String c = cmd.trim();
        String lc = c.toLowerCase(Locale.ROOT);
        if (!SmartHomeBridge.isConfigured(ctx)) return null;
        try {
            // "turn off all lights" / "all lights off"
            if (lc.equals("turn off all lights") || lc.equals("all lights off") || lc.equals("lights off everywhere")) {
                return SmartHomeBridge.callService(ctx, "light", "turn_off", "");
            }
            if (lc.equals("turn on all lights") || lc.equals("all lights on")) {
                return SmartHomeBridge.callService(ctx, "light", "turn_on", "");
            }
            // "turn off everything" / "all off"
            if (lc.equals("turn off everything") || lc.equals("all off") || lc.equals("turn off all devices")) {
                String r1 = SmartHomeBridge.callService(ctx, "light", "turn_off", "");
                String r2 = SmartHomeBridge.callService(ctx, "switch", "turn_off", "");
                String r3 = SmartHomeBridge.callService(ctx, "fan", "turn_off", "");
                return "All off: lights, switches, fans. " + r1 + " " + r2 + " " + r3;
            }
            // "goodnight scene" / "activate goodnight" / "run scene movie"
            java.util.regex.Matcher sc = java.util.regex.Pattern.compile(
                    "(?i)^(?:activate|run|start|turn on)?\\s*(?:scene\\s+)?(.+?)\\s+scene$").matcher(c);
            if (sc.find()) {
                String name = sc.group(1).trim().toLowerCase(Locale.ROOT).replaceAll("\\s+", "_");
                if (name.isEmpty()) return "Which scene, Sir?";
                return SmartHomeBridge.callService(ctx, "scene", "turn_on", "scene." + name);
            }
            if (lc.equals("list scenes") || lc.equals("show scenes")) {
                return "Say 'activate <name> scene' to run a Home Assistant scene, e.g. 'goodnight scene'.";
            }
        } catch (Throwable t) {
            return "Smart home group failed: " + t.getMessage();
        }
        return null;
    }
}
