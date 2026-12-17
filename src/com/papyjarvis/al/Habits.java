package com.papyjarvis.al;

import android.content.Context;
import android.content.SharedPreferences;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** Habits with daily check-in and streaks. */
public final class Habits {
    private static final String PREF = "papy_habits";
    private static final String DAY = "yyyy-MM-dd";
    private Habits() {}

    public static String handleCommand(Context ctx, String cmd) {
        if (ctx == null || cmd == null) return null;
        String c = cmd.trim();
        String lc = c.toLowerCase(Locale.ROOT);
        try {
            // "new habit meditation" / "add habit exercise"
            java.util.regex.Matcher add = java.util.regex.Pattern.compile(
                    "(?i)^(?:new|add|create)\\s+habit\\s+(.+)$").matcher(c);
            if (add.find()) {
                String name = norm(add.group(1));
                if (name.isEmpty()) return "What's the habit called, Sir?";
                SharedPreferences sp = sp(ctx);
                String names = safe(sp.getString("names", ""));
                if (("," + names + ",").contains("," + name + ",")) return "You already track '" + name + "', Sir.";
                sp.edit().putString("names", names.isEmpty() ? name : names + "," + name).apply();
                return "Tracking new habit '" + name + "', Sir. Say '" + name + " check' each day.";
            }
            // "habit meditation check" / "meditation check" / "checked meditation" / "did meditation"
            java.util.regex.Matcher chk = java.util.regex.Pattern.compile(
                    "(?i)^(?:habit\\s+)?(.+?)\\s+(?:check|checked|done|complete|completed)$").matcher(c);
            if (chk.find()) {
                String name = norm(chk.group(1));
                if (!has(ctx, name)) return "You're not tracking '" + name + "', Sir. Say 'new habit " + name + "'.";
                return checkIn(ctx, name);
            }
            // "show habits" / "list habits"
            if (lc.equals("show habits") || lc.equals("list habits") || lc.equals("my habits")) {
                return summary(ctx);
            }
            java.util.regex.Matcher status = java.util.regex.Pattern.compile("(?i)^(?:habit\\s+)?(.+?)\\s+streak$").matcher(c);
            if (status.find()) {
                String name = norm(status.group(1));
                if (!has(ctx, name)) return "You're not tracking '" + name + "', Sir.";
                return habitLine(ctx, name);
            }
            if (lc.equals("clear habits") || lc.equals("delete all habits")) {
                sp(ctx).edit().clear().apply();
                return "Habits cleared, Sir.";
            }
        } catch (Throwable t) {
            return "Habit failed: " + t.getMessage();
        }
        return null;
    }

    private static String checkIn(Context ctx, String name) {
        String today = today();
        SharedPreferences sp = sp(ctx);
        String last = safe(sp.getString("last_" + name, ""));
        if (today.equals(last)) return "You already checked '" + name + "' today, Sir. Nice work.";
        int streak = sp.getInt("streak_" + name, 0);
        String yesterday = dateOffset(-1);
        if (yesterday.equals(last)) streak += 1;
        else if (!last.isEmpty() && !today.equals(last)) streak = 1;
        else streak = Math.max(1, streak);
        sp.edit().putString("last_" + name, today).putInt("streak_" + name, streak).apply();
        return "'" + name + "' checked in, Sir. Streak: " + streak + " day" + (streak == 1 ? "" : "s") + ".";
    }

    /** Returns a nudge string for habits missed yesterday/today, or null. */
    public static String check(Context ctx) {
        try {
            List<String> names = names(ctx);
            if (names.isEmpty()) return null;
            String yesterday = dateOffset(-1);
            StringBuilder sb = new StringBuilder();
            for (String n : names) {
                String last = safe(sp(ctx).getString("last_" + n, ""));
                if (last.isEmpty()) continue;
                if (!last.equals(yesterday) && !last.equals(today())) {
                    if (sb.length() > 0) sb.append(", ");
                    sb.append(n);
                }
            }
            if (sb.length() == 0) return null;
            return "Habits not checked yesterday: " + sb + ". Say '<habit> check' to keep your streak, Sir.";
        } catch (Throwable t) { return null; }
    }

    private static String summary(Context ctx) {
        List<String> names = names(ctx);
        if (names.isEmpty()) return "No habits yet, Sir. Say 'new habit meditation'.";
        StringBuilder sb = new StringBuilder("Habits:\n");
        for (String n : names) sb.append("- ").append(habitLine(ctx, n)).append('\n');
        return sb.toString().trim();
    }

    private static String habitLine(Context ctx, String n) {
        SharedPreferences sp = sp(ctx);
        int streak = sp.getInt("streak_" + n, 0);
        String last = safe(sp.getString("last_" + n, ""));
        boolean doneToday = today().equals(last);
        return n + " — " + streak + " day streak, " + (doneToday ? "done today" : (last.isEmpty() ? "not started" : "last " + last));
    }

    private static List<String> names(Context ctx) {
        List<String> out = new ArrayList<String>();
        String cur = safe(sp(ctx).getString("names", ""));
        for (String n : cur.split(",")) if (!n.trim().isEmpty()) out.add(n.trim());
        return out;
    }
    private static boolean has(Context ctx, String name) { return names(ctx).contains(name); }
    private static SharedPreferences sp(Context ctx) { return ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE); }
    private static String norm(String s) { return s == null ? "" : s.trim().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9 _-]", "").replaceAll("\\s+", "_").trim(); }
    private static String safe(String s) { return s == null ? "" : s.trim(); }
    private static String today() { return new SimpleDateFormat(DAY, Locale.US).format(new Date()); }
    private static String dateOffset(int days) { return new SimpleDateFormat(DAY, Locale.US).format(new Date(System.currentTimeMillis() + days * 86400000L)); }
}
