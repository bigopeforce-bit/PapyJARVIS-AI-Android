package com.papyjarvis.al;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Simple voice timers/reminders stored in prefs (checked by service tick). */
public final class TimerReminder {
    private static final String PREF = "papy_timers";
    private static final String KEY = "entries"; // lines: id|epochMillis|text|repeat|firedDay

    private TimerReminder() {}

    public static String handleCommand(Context ctx, String cmd) {
        if (ctx == null || cmd == null) return null;
        String c = cmd.trim();
        String lc = c.toLowerCase(Locale.ROOT);
        try {
            Matcher mt = Pattern.compile("^set timer for (\\d+)\\s*(minute|minutes|min|second|seconds|sec)(?: to (.+))?$").matcher(lc);
            if (mt.find()) {
                int n = Integer.parseInt(mt.group(1));
                String unit = mt.group(2);
                String text = mt.group(3) != null ? mt.group(3).trim() : "timer";
                long ms = unit.startsWith("sec") ? n * 1000L : n * 60_000L;
                long due = System.currentTimeMillis() + Math.max(1000L, ms);
                add(ctx, due, text, "once");
                return "Timer set for " + n + " " + (unit.startsWith("sec") ? "seconds" : "minutes") + (mt.group(3) != null ? ": " + text : "") + ", Sir.";
            }
            Matcher rm = Pattern.compile("^(?:remind me|reminder) at ([0-9]{1,2})(?::([0-9]{2}))?\\s*(am|pm)?(?: to| that)? (.+)$").matcher(lc);
            if (rm.find()) {
                int h = Integer.parseInt(rm.group(1));
                int m = rm.group(2) != null ? Integer.parseInt(rm.group(2)) : 0;
                String ap = rm.group(3);
                String text = rm.group(4).trim();
                if (ap != null) {
                    if (ap.equals("pm") && h < 12) h += 12;
                    if (ap.equals("am") && h == 12) h = 0;
                }
                long due = nextTimeMillis(h, m);
                add(ctx, due, text, "once");
                return "Reminder set for " + fmtTime(h, m) + ": " + text + ", Sir.";
            }
            Matcher ed = Pattern.compile("^every day at ([0-9]{1,2})(?::([0-9]{2}))?\\s*(am|pm)?[, ]+(.+)$").matcher(lc);
            if (ed.find()) {
                int h = Integer.parseInt(ed.group(1));
                int m = ed.group(2) != null ? Integer.parseInt(ed.group(2)) : 0;
                String ap = ed.group(3);
                String text = ed.group(4).trim();
                if (ap != null) {
                    if (ap.equals("pm") && h < 12) h += 12;
                    if (ap.equals("am") && h == 12) h = 0;
                }
                // store as next occurrence but repeat daily
                long due = nextTimeMillis(h, m);
                add(ctx, due, text, "daily@" + h + ":" + m);
                return "Daily reminder set for " + fmtTime(h, m) + ": " + text + ", Sir.";
            }
            // daily action: "every day at 7am run <command>"
            Matcher da = Pattern.compile("^every day at ([0-9]{1,2})(?::([0-9]{2}))?\\s*(am|pm)?[, ]+(?:run|do|execute) (.+)$", Pattern.CASE_INSENSITIVE).matcher(c);
            if (da.find()) {
                int h = Integer.parseInt(da.group(1));
                int m = da.group(2) != null ? Integer.parseInt(da.group(2)) : 0;
                String ap = da.group(3);
                String action = da.group(4).trim();
                if (ap != null) {
                    if (ap.equalsIgnoreCase("pm") && h < 12) h += 12;
                    if (ap.equalsIgnoreCase("am") && h == 12) h = 0;
                }
                long due = nextTimeMillis(h, m);
                add(ctx, due, "RUN:" + action, "daily@" + h + ":" + m);
                return "Daily action scheduled for " + fmtTime(h, m) + ": " + action + ", Sir.";
            }
            if (lc.equals("list timers") || lc.equals("list reminders") || lc.equals("show timers") || lc.equals("show reminders")) {
                List<String> lines = read(ctx);
                if (lines.isEmpty()) return "No timers or reminders, Sir.";
                StringBuilder sb = new StringBuilder("Timers/reminders:\n");
                int i = 1;
                for (String l : lines) {
                    String[] p = l.split("\\|", 5);
                    if (p.length < 4) continue;
                    sb.append(i++).append(". ").append(p[2]).append(" (").append(p[3].startsWith("daily") ? "daily" : "once").append(")\n");
                }
                return sb.toString().trim();
            }
            if (lc.startsWith("cancel timer") || lc.startsWith("delete timer") || lc.equals("clear timers")) {
                write(ctx, new ArrayList<String>());
                return "Timers cleared, Sir.";
            }
        } catch (Throwable t) {
            return "Timer/reminder command failed: " + t.getMessage();
        }
        return null;
    }

    /** Check due items; returns message to speak/show or null. */
    public static String check(Context ctx) {
        if (ctx == null) return null;
        try {
            List<String> lines = read(ctx);
            if (lines.isEmpty()) return null;
            long now = System.currentTimeMillis();
            String today = dayKey(now);
            List<String> keep = new ArrayList<String>();
            List<String> dueMsgs = new ArrayList<String>();
            boolean changed = false;
            for (String l : lines) {
                String[] p = l.split("\\|", 5);
                if (p.length < 4) { changed = true; continue; }
                long due = parseLong(p[1], 0);
                String text = p[2];
                String repeat = p[3];
                String firedDay = p.length >= 5 ? p[4] : "";
                if (repeat.startsWith("daily@")) {
                    int[] hm = parseHm(repeat.substring(6));
                    if (isDueToday(now, hm[0], hm[1]) && !today.equals(firedDay)) {
                        dueMsgs.add(text);
                        keep.add(p[0] + "|" + due + "|" + text + "|" + repeat + "|" + today);
                        changed = true;
                    } else {
                        keep.add(l);
                    }
                } else {
                    if (due > 0 && now >= due) {
                        dueMsgs.add(text);
                        changed = true; // drop once
                    } else {
                        keep.add(l);
                    }
                }
            }
            if (changed) write(ctx, keep);
            if (dueMsgs.isEmpty()) return null;
            // If a single scheduled action (RUN:...), return it raw for the service to execute
            if (dueMsgs.size() == 1) {
                String m = dueMsgs.get(0);
                if (m != null && m.startsWith("RUN:")) return m;
                return "Reminder: " + m + ", Sir.";
            }
            // mixed: execute none automatically, just report
            StringBuilder sb = new StringBuilder("Reminders due, Sir:\n");
            for (String m : dueMsgs) sb.append("- ").append(m).append('\n');
            return sb.toString().trim();
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static boolean isDueToday(long now, int h, int m) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(now);
        int ch = c.get(Calendar.HOUR_OF_DAY);
        int cm = c.get(Calendar.MINUTE);
        return (ch > h) || (ch == h && cm >= m);
    }

    private static long nextTimeMillis(int h, int m) {
        Calendar c = Calendar.getInstance();
        c.set(Calendar.HOUR_OF_DAY, h);
        c.set(Calendar.MINUTE, m);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        long t = c.getTimeInMillis();
        if (t <= System.currentTimeMillis()) c.add(Calendar.DAY_OF_YEAR, 1);
        return c.getTimeInMillis();
    }

    private static String fmtTime(int h, int m) {
        String ap = h >= 12 ? "PM" : "AM";
        int h12 = h % 12; if (h12 == 0) h12 = 12;
        return h12 + ":" + (m < 10 ? "0" : "") + m + " " + ap;
    }

    private static void add(Context ctx, long due, String text, String repeat) {
        List<String> lines = read(ctx);
        lines.add(("t" + System.currentTimeMillis()) + "|" + due + "|" + sanitize(text) + "|" + repeat + "|");
        while (lines.size() > 50) lines.remove(0);
        write(ctx, lines);
    }

    private static String sanitize(String s) { return s == null ? "" : s.replace("|", "/").replace("\n", " ").trim(); }
    private static long parseLong(String s, long def) { try { return Long.parseLong(s.trim()); } catch (Throwable t) { return def; } }
    private static int[] parseHm(String s) {
        try { String[] p = s.split(":"); return new int[]{Integer.parseInt(p[0]), Integer.parseInt(p[1])}; }
        catch (Throwable t) { return new int[]{9, 0}; }
    }
    private static String dayKey(long ms) {
        Calendar c = Calendar.getInstance(); c.setTimeInMillis(ms);
        return c.get(Calendar.YEAR) + "-" + c.get(Calendar.DAY_OF_YEAR);
    }
    private static List<String> read(Context ctx) {
        SharedPreferences sp = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE);
        String raw = sp.getString(KEY, "");
        List<String> out = new ArrayList<String>();
        if (raw == null || raw.isEmpty()) return out;
        for (String l : raw.split("\n")) { String t = l.trim(); if (!t.isEmpty()) out.add(t); }
        return out;
    }
    private static void write(Context ctx, List<String> lines) {
        SharedPreferences sp = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE);
        StringBuilder sb = new StringBuilder();
        for (String l : lines) { if (sb.length() > 0) sb.append('\n'); sb.append(l); }
        sp.edit().putString(KEY, sb.toString()).apply();
    }
}
