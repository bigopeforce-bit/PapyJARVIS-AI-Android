package com.papyjarvis.al;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.Calendar;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Scheduled focus/DND window. */
public final class FocusSchedule {
    private static final String PREF = "papy_focus_schedule";

    private FocusSchedule() {}

    public static String handleCommand(Context ctx, String cmd) {
        if (ctx == null || cmd == null) return null;
        String c = cmd.trim();
        String lc = c.toLowerCase(Locale.ROOT);
        try {
            Matcher m = Pattern.compile("^focus mode from ([0-9]{1,2})(?::([0-9]{2}))?\\s*(am|pm)?\\s*(?:to|-|until)\\s*([0-9]{1,2})(?::([0-9]{2}))?\\s*(am|pm)?$", Pattern.CASE_INSENSITIVE).matcher(c);
            if (m.find()) {
                int sh = hour(m.group(1), m.group(2), m.group(3));
                int sm = m.group(2) != null ? Integer.parseInt(m.group(2)) : 0;
                int eh = hour(m.group(4), m.group(5), m.group(6));
                int em = m.group(5) != null ? Integer.parseInt(m.group(5)) : 0;
                SharedPreferences sp = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE);
                sp.edit().putBoolean("enabled", true).putInt("sh", sh).putInt("sm", sm)
                        .putInt("eh", eh).putInt("em", em).putBoolean("applied", false).apply();
                // apply now if inside window
                check(ctx);
                return "Focus schedule set: " + fmt(sh, sm) + " to " + fmt(eh, em) + ", Sir.";
            }
            if (lc.equals("clear focus schedule") || lc.equals("focus schedule off") || lc.equals("disable focus schedule")) {
                SharedPreferences sp = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE);
                boolean wasApplied = sp.getBoolean("applied", false);
                sp.edit().putBoolean("enabled", false).putBoolean("applied", false).apply();
                if (wasApplied) RootShell.exec("settings put global zen_mode 0 2>/dev/null", 3000);
                return "Focus schedule cleared, Sir.";
            }
            if (lc.equals("focus schedule status") || lc.equals("show focus schedule")) {
                SharedPreferences sp = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE);
                if (!sp.getBoolean("enabled", false)) return "No focus schedule set, Sir.";
                return "Focus schedule: " + fmt(sp.getInt("sh", 9), sp.getInt("sm", 0)) + " to "
                        + fmt(sp.getInt("eh", 17), sp.getInt("em", 0)) + (sp.getBoolean("applied", false) ? " (active now)." : ".");
            }
        } catch (Throwable t) {
            return "Focus schedule failed: " + t.getMessage();
        }
        return null;
    }

    /** Apply/deactivate scheduled focus based on current time. */
    public static void check(Context ctx) {
        if (ctx == null) return;
        try {
            SharedPreferences sp = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE);
            if (!sp.getBoolean("enabled", false)) return;
            int sh = sp.getInt("sh", 9), sm = sp.getInt("sm", 0);
            int eh = sp.getInt("eh", 17), em = sp.getInt("em", 0);
            Calendar now = Calendar.getInstance();
            int cur = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE);
            int start = sh * 60 + sm;
            int end = eh * 60 + em;
            boolean inside = (start <= end) ? (cur >= start && cur < end) : (cur >= start || cur < end);
            boolean applied = sp.getBoolean("applied", false);
            if (inside && !applied) {
                RootShell.exec("settings put global zen_mode 1 2>/dev/null", 3000);
                RootShell.exec("cmd media_session volume --stream 3 --set 0 2>/dev/null", 3000);
                sp.edit().putBoolean("applied", true).apply();
                PapyJarvisPrefs.appendActionLog(ctx, "FOCUS: schedule activated");
            } else if (!inside && applied) {
                RootShell.exec("settings put global zen_mode 0 2>/dev/null", 3000);
                sp.edit().putBoolean("applied", false).apply();
                PapyJarvisPrefs.appendActionLog(ctx, "FOCUS: schedule ended");
            }
        } catch (Throwable ignored) {}
    }

    private static int hour(String h, String m, String ap) {
        int hh = Integer.parseInt(h);
        if (ap != null) {
            String a = ap.toLowerCase(Locale.ROOT);
            if (a.equals("pm") && hh < 12) hh += 12;
            if (a.equals("am") && hh == 12) hh = 0;
        }
        return hh;
    }
    private static String fmt(int h, int m) {
        String ap = h >= 12 ? "PM" : "AM";
        int h12 = h % 12; if (h12 == 0) h12 = 12;
        return h12 + ":" + (m < 10 ? "0" : "") + m + " " + ap;
    }
}
