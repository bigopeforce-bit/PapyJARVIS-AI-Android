package com.papyjarvis.al;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.Locale;

/** User-defined phrase -> command aliases ("when I say X, run Y"). */
public final class CustomPhrases {
    private static final String PREF = "papy_custom_phrases";
    private CustomPhrases() {}

    public static String handleCommand(Context ctx, String cmd) {
        if (ctx == null || cmd == null) return null;
        String c = cmd.trim();
        String lc = c.toLowerCase(Locale.ROOT);
        try {
            // "when I say 'i'm home', run good home" / "when i say hello run good morning"
            java.util.regex.Matcher m = java.util.regex.Pattern.compile(
                    "(?i)^when i say ['\\\"]?(.+?)['\\\"]?\\s*,?\\s*(?:run|do|say|execute)\\s+(.+)$").matcher(c);
            if (m.find()) {
                String phrase = clean(m.group(1));
                String action = m.group(2).trim();
                if (phrase.isEmpty() || action.isEmpty()) return "Give me a phrase and an action, Sir.";
                ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putString(phrase, action).apply();
                return "Got it, Sir. When you say '" + phrase + "', I'll run: " + action;
            }
            // "delete custom phrase X" / "remove phrase X"
            java.util.regex.Matcher d = java.util.regex.Pattern.compile(
                    "(?i)^(?:delete|remove)\\s+(?:custom\\s+)?phrase\\s+(.+)$").matcher(c);
            if (d.find()) {
                String phrase = clean(d.group(1));
                SharedPreferences sp = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE);
                if (!sp.contains(phrase)) return "No phrase '" + phrase + "', Sir.";
                sp.edit().remove(phrase).apply();
                return "Removed phrase '" + phrase + "', Sir.";
            }
            if (lc.equals("list custom phrases") || lc.equals("show phrases") || lc.equals("my phrases")) {
                SharedPreferences sp = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE);
                if (sp.getAll().isEmpty()) return "No custom phrases yet, Sir. Say: when I say 'I'm home', run good morning.";
                StringBuilder sb = new StringBuilder("Custom phrases:\n");
                for (String k : sp.getAll().keySet()) sb.append("- '").append(k).append("' -> ").append(sp.getString(k, "")).append('\n');
                return sb.toString().trim();
            }
        } catch (Throwable t) {
            return "Custom phrase failed: " + t.getMessage();
        }
        return null;
    }

    /** Returns the action to run when text matches a registered phrase, else null. */
    public static String resolve(Context ctx, String text) {
        if (ctx == null || text == null) return null;
        try {
            String t = clean(text);
            SharedPreferences sp = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE);
            // exact first
            String exact = sp.getString(t, null);
            if (exact != null && !exact.trim().isEmpty() && !clean(exact).equals(t)) return exact.trim();
            // phrase contained in the spoken text
            for (String k : sp.getAll().keySet()) {
                String v = sp.getString(k, "");
                if (v == null || v.trim().isEmpty()) continue;
                if (t.equals(k) || t.contains(k)) {
                    if (!clean(v).equals(t)) return v.trim();
                }
            }
        } catch (Throwable ignored) {}
        return null;
    }

    private static String clean(String s) { return s == null ? "" : s.trim().toLowerCase(Locale.ROOT).replaceAll("^['\\\"]+|['\\\"]+$", "").replaceAll("\\s+", " ").trim(); }
}
