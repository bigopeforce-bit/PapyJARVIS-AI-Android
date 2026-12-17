package com.papyjarvis.al;

import android.content.Context;
import android.content.SharedPreferences;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** Manual expense log: "spent 500 on lunch" -> category totals. */
public final class MoneyLog {
    private static final String PREF = "papy_money";
    private static final String DAY = "yyyy-MM-dd";
    private MoneyLog() {}

    public static String handleCommand(Context ctx, String cmd) {
        if (ctx == null || cmd == null) return null;
        String c = cmd.trim();
        String lc = c.toLowerCase(Locale.ROOT);
        try {
            // "spent 500 on lunch" / "paid 1,200 for groceries" / "spend 50 on coffee"
            java.util.regex.Matcher m = java.util.regex.Pattern.compile(
                    "(?i)^(?:spent|spend|paid|pay|expense)\\s+([0-9][0-9,.]*)\\s*(?:on|for|at)\\s+(.+)$").matcher(c);
            if (m.find()) {
                double amt;
                try { amt = Double.parseDouble(m.group(1).replace(",", "")); }
                catch (Throwable t) { return "I couldn't read that amount, Sir."; }
                String cat = cat(m.group(2));
                String today = today();
                SharedPreferences sp = sp(ctx);
                String key = "d_" + today + "_" + cat;
                float cur = sp.getFloat(key, 0f);
                sp.edit().putFloat(key, cur + (float) amt).apply();
                String log = safe(sp.getString("log", ""));
                String line = today + " | " + String.format(Locale.US, "%.2f", amt) + " | " + cat;
                sp.edit().putString("log", (log.isEmpty() ? line : line + "\n" + log)).apply();
                return "Logged " + String.format(Locale.US, "%.2f", amt) + " for " + cat + " today, Sir.";
            }
            if (lc.equals("spending today") || lc.equals("show spending today") || lc.equals("how much did i spend today")) {
                return summary(ctx, 1, "Today");
            }
            if (lc.equals("spending this week") || lc.equals("show spending this week") || lc.equals("weekly spending")) {
                return summary(ctx, 7, "This week");
            }
            if (lc.equals("show spending") || lc.equals("spending summary")) {
                return summary(ctx, 7, "Last 7 days");
            }
            if (lc.startsWith("spending on ")) {
                String cat = cat(lc.substring("spending on ".length()));
                double total = 0;
                for (int d = 0; d < 7; d++) total += sp(ctx).getFloat("d_" + dateOffset(-d) + "_" + cat, 0f);
                return "You spent " + String.format(Locale.US, "%.2f", total) + " on " + cat + " in the last 7 days, Sir.";
            }
            if (lc.equals("clear spending") || lc.equals("clear expenses")) {
                sp(ctx).edit().clear().apply();
                return "Spending log cleared, Sir.";
            }
        } catch (Throwable t) {
            return "Spending log failed: " + t.getMessage();
        }
        return null;
    }

    private static String summary(Context ctx, int days, String label) {
        SharedPreferences sp = sp(ctx);
        double total = 0;
        StringBuilder byCat = new StringBuilder();
        for (int d = 0; d < days; d++) {
            String day = dateOffset(-d);
            for (String k : sp.getAll().keySet()) {
                if (!k.startsWith("d_" + day + "_")) continue;
                String cat = k.substring(("d_" + day + "_").length());
                float v = sp.getFloat(k, 0f);
                total += v;
                appendCat(byCat, cat, v);
            }
        }
        if (total <= 0) return "No spending logged for " + label.toLowerCase() + ", Sir.";
        StringBuilder sb = new StringBuilder();
        sb.append(label).append(" spending: ").append(String.format(Locale.US, "%.2f", total)).append("\n");
        String cats = byCat.toString();
        if (!cats.isEmpty()) sb.append(cats.trim());
        return sb.toString().trim();
    }

    private static void appendCat(StringBuilder sb, String cat, double v) {
        // aggregate duplicates by simple line merge
        String[] lines = sb.toString().split("\n");
        for (int i = 0; i < lines.length; i++) {
            String[] p = lines[i].trim().split(":", 2);
            if (p.length == 2 && p[0].equals(cat)) {
                double cur = Double.parseDouble(p[1].trim());
                StringBuilder nb = new StringBuilder();
                for (int j = 0; j < lines.length; j++) {
                    if (j == i) nb.append(cat).append(": ").append(String.format(Locale.US, "%.2f", cur + v));
                    else nb.append(lines[j]);
                    if (j < lines.length - 1) nb.append("\n");
                }
                sb.setLength(0); sb.append(nb); return;
            }
        }
        if (sb.length() > 0) sb.append("\n");
        sb.append("- ").append(cat).append(": ").append(String.format(Locale.US, "%.2f", v));
    }

    private static String cat(String s) {
        String c = s == null ? "" : s.trim().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9 _-]", "").trim();
        return c.isEmpty() ? "other" : c;
    }
    private static SharedPreferences sp(Context ctx) { return ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE); }
    private static String safe(String s) { return s == null ? "" : s; }
    private static String today() { return new SimpleDateFormat(DAY, Locale.US).format(new Date()); }
    private static String dateOffset(int days) { return new SimpleDateFormat(DAY, Locale.US).format(new Date(System.currentTimeMillis() + days * 86400000L)); }
}
