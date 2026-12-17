package com.papyjarvis.al;

import android.content.Context;

import java.util.List;
import java.util.Locale;

/** Text dump of current screen via accessibility (no TTS). */
public final class ScreenDump {
    private ScreenDump() {}

    public static String handleCommand(Context ctx, String cmd) {
        if (cmd == null) return null;
        String c = cmd.trim().toLowerCase(Locale.ROOT);
        if (!(c.equals("show me the screen") || c.equals("show screen") || c.equals("what's on screen")
                || c.equals("whats on screen") || c.equals("show the screen") || c.equals("display screen")
                || c.equals("screen dump"))) return null;
        try {
            List<String> els = ScreenVision.dumpUiElements();
            if (els == null || els.isEmpty()) return "The screen shows no readable text, Sir. (Accessibility may be off.)";
            StringBuilder sb = new StringBuilder();
            sb.append("Screen text:\n");
            int n = 0;
            for (String e : els) {
                if (e == null) continue;
                String t = e.trim();
                if (t.isEmpty()) continue;
                sb.append("- ").append(t).append('\n');
                n++;
                if (n >= 40) { sb.append("... (truncated)"); break; }
            }
            if (n == 0) return "The screen shows no readable text, Sir.";
            return sb.toString().trim();
        } catch (Throwable t) {
            return "Screen dump failed: " + t.getMessage();
        }
    }
}
