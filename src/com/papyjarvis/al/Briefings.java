package com.papyjarvis.al;

import android.content.Context;
import android.content.SharedPreferences;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** Proactive morning/evening briefings (once per day per slot). */
public final class Briefings {

    private Briefings() {}

    public static String handleCommand(Context ctx, String cmd) {
        if (ctx == null || cmd == null) return null;
        String c = cmd.trim().toLowerCase(Locale.ROOT);
        boolean morning = c.contains("morning briefing") || c.contains("good morning briefing");
        boolean evening = c.contains("evening briefing") || c.contains("good evening briefing");
        if (!morning && !evening) return null;
        return buildBriefing(ctx, morning ? "morning" : "evening");
    }

    /** Called periodically; returns the briefing text when a new slot is due. */
    public static String check(Context ctx) {
        if (ctx == null) return null;
        String slot = null;
        int h = new Date().getHours();
        if (h >= 5 && h <= 11) slot = "morning";
        else if (h >= 19 && h <= 23) slot = "evening";
        if (slot == null) return null;
        try {
            String date = new SimpleDateFormat("yyyyMMdd", Locale.US).format(new Date());
            SharedPreferences sp = ctx.getSharedPreferences("papy_briefings", android.content.Context.MODE_PRIVATE);
            if (sp.getBoolean(slot + "_" + date, false)) return null;
            sp.edit().putBoolean(slot + "_" + date, true).apply();
            return buildBriefing(ctx, slot);
        } catch (Throwable t) {
            return null;
        }
    }

    private static String buildBriefing(Context ctx, String slot) {
        try {
            String b = GeminiBrain.generateBriefing(ctx);
            if (b == null || b.isEmpty()) {
                b = slot.equals("morning") ? "Good morning, Sir. System status unavailable." : "Good evening, Sir. System status unavailable.";
            } else {
                String g = slot.equals("morning") ? "Good morning" : "Good evening";
                if (b.startsWith("Good day")) b = g + b.substring("Good day".length());
            }
            try {
                String cal = CalendarBridge.listUpcoming(ctx, 1);
                if (cal != null && !cal.contains("No upcoming") && !cal.startsWith("Calendar permission")) {
                    String lines = cal;
                    // keep short
                    if (lines.length() > 400) lines = lines.substring(0, 400) + "...";
                    b = b + "\n\n" + lines;
                }
            } catch (Throwable ignored) {}
            return b;
        } catch (Throwable t) {
            return null;
        }
    }
}
