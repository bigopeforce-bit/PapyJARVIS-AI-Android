package com.papyjarvis.al;

import android.content.Context;
import android.content.SharedPreferences;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** Water count, medication reminders with 'taken' confirmation, weight log. */
public final class HealthLog {
    private static final String PREF = "papy_health";
    private static final String DAY = "yyyy-MM-dd";
    private HealthLog() {}

    public static String handleCommand(Context ctx, String cmd) {
        if (ctx == null || cmd == null) return null;
        String c = cmd.trim();
        String lc = c.toLowerCase(Locale.ROOT);
        try {
            // water
            if (lc.equals("drink water") || lc.equals("log water") || lc.equals("water") || lc.equals("had water") || lc.equals("glass of water")) {
                return addWater(ctx, 1);
            }
            java.util.regex.Matcher waterN = java.util.regex.Pattern.compile("(?i)^(?:drank|log|had)\\s+(\\d{1,3})\\s*(?:glasses?|glasses of water|cups?|ml|litres?|liters?)?\\s*(?:of\\s+)?water$").matcher(c);
            if (waterN.find()) {
                int n = Integer.parseInt(waterN.group(1));
                return addWater(ctx, n);
            }
            if (lc.equals("water count") || lc.equals("how much water today") || lc.equals("show water")) {
                return "You've had " + sp(ctx).getInt("water_" + today(), 0) + " glass(es) of water today, Sir.";
            }
            if (lc.equals("reset water")) {
                sp(ctx).edit().putInt("water_" + today(), 0).apply();
                return "Water count reset, Sir.";
            }

            // "remind me to take vitamin d at 8pm" / "medication vitamin d at 20:00"
            java.util.regex.Matcher med = java.util.regex.Pattern.compile(
                    "(?i)^(?:remind me to take|medication|medicine|add medication)\\s+(.+?)\\s+at\\s+(\\d{1,2}(?::\\d{2})?\\s*(?:am|pm)?)$").matcher(c);
            if (med.find()) {
                String name = norm(med.group(1));
                String time = parseTime(med.group(2));
                if (name.isEmpty() || time == null) return "Tell me the medication and time, Sir.";
                String meds = safe(sp(ctx).getString("meds", ""));
                String entry = name + "@" + time;
                if (("," + meds + ",").contains("," + entry + ",")) return "Already remind you about '" + name + "' at " + time + ", Sir.";
                sp(ctx).edit().putString("meds", meds.isEmpty() ? entry : meds + "," + entry).apply();
                return "I'll remind you to take " + name + " at " + time + ", Sir.";
            }
            // "medication taken vitamin d" / "took vitamin d" / "taken vitamin d"
            java.util.regex.Matcher took = java.util.regex.Pattern.compile(
                    "(?i)^(?:medication taken|medicine taken|took|taken|i took)\\s+(.+)$").matcher(c);
            if (took.find()) {
                String name = norm(took.group(1));
                sp(ctx).edit().putLong("took_" + name + "_" + today(), System.currentTimeMillis()).apply();
                return "Noted: " + name + " taken today, Sir.";
            }
            if (lc.equals("show medications") || lc.equals("list medications") || lc.equals("my medications")) {
                String meds = safe(sp(ctx).getString("meds", ""));
                if (meds.isEmpty()) return "No medications tracked, Sir.";
                StringBuilder sb = new StringBuilder("Medications:\n");
                for (String e : meds.split(",")) {
                    String[] p = e.split("@");
                    if (p.length < 2) continue;
                    boolean taken = sp(ctx).contains("took_" + p[0] + "_" + today());
                    sb.append("- ").append(p[0]).append(" at ").append(p[1]).append(" — ").append(taken ? "taken today" : "not yet taken").append('\n');
                }
                return sb.toString().trim();
            }
            if (lc.equals("clear medications")) { sp(ctx).edit().putString("meds", "").apply(); return "Medications cleared, Sir."; }

            // weight "log weight 70 kg" / "weigh 70"
            java.util.regex.Matcher wt = java.util.regex.Pattern.compile("(?i)^(?:log\\s+)?(?:weight|weigh)\\s+(\\d+(?:\\.\\d+)?)\\s*(kg|lbs|pounds)?$").matcher(c);
            if (wt.find()) {
                double v = Double.parseDouble(wt.group(1));
                String unit = wt.group(2) == null ? "kg" : wt.group(2).toLowerCase(Locale.ROOT);
                if (unit.startsWith("lb") || unit.startsWith("pound")) v = v * 0.453592;
                sp(ctx).edit().putFloat("weight_" + today(), (float) v).apply();
                return "Weight logged: " + String.format(Locale.US, "%.1f", v) + " kg, Sir.";
            }
            if (lc.equals("show weight") || lc.equals("last weight")) {
                float w = sp(ctx).getFloat("weight_" + today(), -1);
                return w < 0 ? "No weight logged today, Sir." : "Today's weight: " + String.format(Locale.US, "%.1f", w) + " kg, Sir.";
            }
        } catch (Throwable t) {
            return "Health log failed: " + t.getMessage();
        }
        return null;
    }

    /** Returns medication due reminders, or null. */
    public static String check(Context ctx) {
        try {
            String meds = safe(sp(ctx).getString("meds", ""));
            if (meds.isEmpty()) return null;
            int now = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY) * 60
                    + java.util.Calendar.getInstance().get(java.util.Calendar.MINUTE);
            StringBuilder sb = new StringBuilder();
            for (String e : meds.split(",")) {
                String[] p = e.split("@");
                if (p.length < 2) continue;
                int t = parseMinutes(p[1]);
                if (t < 0) continue;
                boolean taken = sp(ctx).contains("took_" + p[0] + "_" + today());
                boolean fired = sp(ctx).getBoolean("fired_" + p[0] + "_" + today(), false);
                if (!taken && !fired && now >= t && now <= t + 90) {
                    sp(ctx).edit().putBoolean("fired_" + p[0] + "_" + today(), true).apply();
                    if (sb.length() > 0) sb.append(" ");
                    sb.append("Time for ").append(p[0]).append(", Sir. Say '").append(p[0]).append(" taken'.");
                }
            }
            return sb.length() == 0 ? null : sb.toString();
        } catch (Throwable t) { return null; }
    }

    private static String addWater(Context ctx, int n) {
        int total = sp(ctx).getInt("water_" + today(), 0) + n;
        sp(ctx).edit().putInt("water_" + today(), total).apply();
        return "Logged " + n + " glass(es) of water, Sir. Today: " + total + ".";
    }
    private static SharedPreferences sp(Context ctx) { return ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE); }
    private static String norm(String s) { return s == null ? "" : s.trim().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9 _-]", "").replaceAll("\\s+", "_").trim(); }
    private static String safe(String s) { return s == null ? "" : s.trim(); }
    private static String today() { return new SimpleDateFormat(DAY, Locale.US).format(new Date()); }
    private static String parseTime(String raw) {
        try {
            String s = raw.trim().toLowerCase(Locale.ROOT);
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("(\\d{1,2})(?::(\\d{2}))?\\s*(am|pm)?").matcher(s);
            if (!m.find()) return null;
            int h = Integer.parseInt(m.group(1));
            int min = m.group(2) != null ? Integer.parseInt(m.group(2)) : 0;
            String ap = m.group(3);
            if (ap != null) { if (ap.equals("pm") && h < 12) h += 12; if (ap.equals("am") && h == 12) h = 0; }
            return String.format(Locale.US, "%02d:%02d", h, min);
        } catch (Throwable t) { return null; }
    }
    private static int parseMinutes(String hhmm) {
        try { String[] p = hhmm.split(":"); return Integer.parseInt(p[0]) * 60 + Integer.parseInt(p[1]); }
        catch (Throwable t) { return -1; }
    }
}
