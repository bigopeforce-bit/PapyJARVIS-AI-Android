package com.papyjarvis.al;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.Locale;

/** Driving dashboard: quick replies + non-VIP noise block while driving. */
public final class DrivingDashboard {
    private static final String PREF = "papy_driving_dash";
    private DrivingDashboard() {}

    public static String handleCommand(Context ctx, String cmd) {
        if (ctx == null || cmd == null) return null;
        String c = cmd.trim();
        String lc = c.toLowerCase(Locale.ROOT);
        try {
            SharedPreferences sp = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE);
            if (lc.equals("driving dashboard on")) { sp.edit().putBoolean("enabled", true).apply(); return "Driving dashboard enabled, Sir."; }
            if (lc.equals("driving dashboard off")) { sp.edit().putBoolean("enabled", false).apply(); return "Driving dashboard disabled, Sir."; }
            if (lc.equals("driving dashboard status")) { return "Driving dashboard is " + (isEnabled(ctx)?"on":"off") + ", Sir."; }

            boolean driving = ctx.getSharedPreferences("papy_modes", Context.MODE_PRIVATE).getBoolean("driving", false);
            if (!driving && !isEnabled(ctx)) return null;

            // quick reply shortcuts
            if (lc.equals("reply yes") || lc.equals("reply no") || lc.equals("reply ok") || lc.equals("reply on my way") || lc.equals("reply i'm on my way")) {
                String msg = c.substring("reply ".length()).trim();
                if (msg.equalsIgnoreCase("i'm on my way")) msg = "I'm on my way.";
                SmartNotify.handleCommand(ctx, "draft reply"); // ensure draft exists? no - better direct
                // store quick draft to last
                NotificationBridge.Record rec = null;
                java.util.List<NotificationBridge.Record> recs = NotificationBridge.getRecent();
                if (recs != null && !recs.isEmpty()) rec = recs.get(0);
                if (rec == null) return "No recent message to reply to, Sir.";
                ctx.getSharedPreferences("papy_smart_notify", Context.MODE_PRIVATE).edit().putString("draft_reply", msg).putString("draft_who", rec.title).putLong("draft_ts", System.currentTimeMillis()).apply();
                return "Draft reply to " + (rec.title==null||rec.title.isEmpty()?"last message":rec.title) + ": " + msg + ". Say 'confirm send drafted reply' to send.";
            }
            java.util.regex.Matcher eta = java.util.regex.Pattern.compile("(?i)^reply eta (\\d{1,3}) ?(min|mins|minutes)?$").matcher(c);
            if (eta.find()) {
                String msg = "ETA " + eta.group(1) + " minutes.";
                NotificationBridge.Record rec = null;
                java.util.List<NotificationBridge.Record> recs = NotificationBridge.getRecent();
                if (recs != null && !recs.isEmpty()) rec = recs.get(0);
                if (rec == null) return "No recent message to reply to, Sir.";
                ctx.getSharedPreferences("papy_smart_notify", Context.MODE_PRIVATE).edit().putString("draft_reply", msg).putString("draft_who", rec.title).putLong("draft_ts", System.currentTimeMillis()).apply();
                return "Draft reply: " + msg + " Say 'confirm send drafted reply' to send.";
            }
        } catch (Throwable ignored) {}
        return null;
    }

    public static boolean isEnabled(Context ctx) {
        if (ctx == null) return true;
        try { return ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).getBoolean("enabled", true); }
        catch (Throwable t) { return true; }
    }

    public static boolean shouldBlockNonVip(Context ctx) {
        if (ctx == null) return false;
        try {
            boolean driving = ctx.getSharedPreferences("papy_modes", Context.MODE_PRIVATE).getBoolean("driving", false);
            return driving && isEnabled(ctx);
        } catch (Throwable t) { return false; }
    }
}
