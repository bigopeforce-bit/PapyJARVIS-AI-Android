package com.papyjarvis.al;

import android.content.Context;

import java.util.List;
import java.util.Locale;

/** End-of-day summary. */
public final class NightlySummary {
    private NightlySummary() {}

    public static String handleCommand(Context ctx, String cmd) {
        if (ctx == null || cmd == null) return null;
        String c = cmd.trim().toLowerCase(Locale.ROOT);
        if (!(c.equals("good night summary") || c.equals("nightly summary") || c.equals("daily summary")
                || c.equals("what did i do today") || c.equals("today summary"))) return null;
        try {
            StringBuilder sb = new StringBuilder();
            sb.append("Today's summary, Sir.\n");
            // actions
            try {
                String log = PapyJarvisPrefs.getActionLog(ctx);
                int n = 0;
                if (log != null && !log.trim().isEmpty()) {
                    sb.append("Actions:\n");
                    String[] lines = log.split("\\n");
                    for (int i = 0; i < lines.length && n < 6; i++) {
                        String a = lines[i];
                        if (a == null || a.trim().isEmpty()) continue;
                        sb.append("- ").append(trim(a.trim(), 120)).append('\n');
                        n++;
                    }
                }
                if (n == 0) sb.append("Actions: none logged.\n");
            } catch (Throwable ignored) { sb.append("Actions: unavailable.\n"); }
            // journal count (best-effort via command)
            try {
                String j = Journal.handleCommand(ctx, "list my notes");
                if (j != null && !j.toLowerCase(Locale.ROOT).contains("no notes")) {
                    sb.append("Notes: available (say 'list my notes').\n");
                } else {
                    sb.append("Notes: none.\n");
                }
            } catch (Throwable ignored) { sb.append("Notes: unavailable.\n"); }
            // reminders
            try {
                String t = TimerReminder.handleCommand(ctx, "list timers");
                if (t != null && !t.toLowerCase(Locale.ROOT).contains("no timers")) sb.append("Reminders pending.\n");
                else sb.append("Reminders: none pending.\n");
            } catch (Throwable ignored) {}
            return sb.toString().trim();
        } catch (Throwable t) {
            return "Summary failed: " + t.getMessage();
        }
    }

    private static String trim(String s, int max) { return s.length() > max ? s.substring(0, max) + "..." : s; }
}
