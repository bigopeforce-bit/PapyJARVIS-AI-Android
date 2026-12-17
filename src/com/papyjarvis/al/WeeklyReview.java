package com.papyjarvis.al;

import android.content.Context;

import java.util.Locale;

/** AI-assisted weekly digest of journal, habits, spending, calendar and screen time. */
public final class WeeklyReview {
    private WeeklyReview() {}

    public static String handleCommand(Context ctx, String cmd) {
        if (ctx == null || cmd == null) return null;
        String lc = cmd.trim().toLowerCase(Locale.ROOT);
        boolean ai = lc.contains("ai") || lc.contains("digest") || lc.contains("summar");
        if (!(lc.equals("weekly review") || lc.equals("week in review") || lc.equals("my week")
                || lc.startsWith("weekly review") || lc.equals("weekly summary")
                || lc.equals("review my week"))) return null;

        StringBuilder data = new StringBuilder("My week in review:\n");
        // Journal
        try {
            String notes = Journal.listRecent(ctx, 5);
            if (notes != null && !notes.trim().isEmpty()) data.append("Journal:\n").append(trim(notes, 700)).append('\n');
        } catch (Throwable ignored) {}
        // Habits
        try {
            String h = Habits.handleCommand(ctx, "show habits");
            if (h != null && !h.trim().isEmpty()) data.append("Habits:\n").append(trim(h, 500)).append('\n');
        } catch (Throwable ignored) {}
        // Spending
        try {
            String s = MoneyLog.handleCommand(ctx, "spending this week");
            if (s != null && !s.trim().isEmpty()) data.append("Spending:\n").append(trim(s, 500)).append('\n');
        } catch (Throwable ignored) {}
        // Screen time
        try {
            String st = AppTimeLimits.handleCommand(ctx, "screen time today");
            if (st != null && !st.trim().isEmpty()) data.append("Screen time:\n").append(trim(st, 300)).append('\n');
        } catch (Throwable ignored) {}

        String local = "Weekly review, Sir.\n" + data.toString().trim();
        if (!ai) return local;

        try {
            GeminiBrain.BrainResponse resp = GeminiBrain.ask(ctx,
                    "Here is my raw weekly data. Give me a short, friendly, motivating digest with 2-3 highlights "
                    + "and one concrete suggestion for next week. Address me as 'Sir'.\n\n" + data);
            if (resp != null && resp.reply != null && !resp.reply.trim().isEmpty()) {
                return "Weekly review, Sir.\n\n" + resp.reply.trim();
            }
        } catch (Throwable ignored) {}
        return local;
    }

    private static String trim(String s, int max) {
        String out = s == null ? "" : s.trim();
        return out.length() > max ? out.substring(0, max) + "..." : out;
    }
}
