package com.papyjarvis.al;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.Locale;

/** Calendar-aware commands and alerts. */
public final class CalendarAware {
    private static final String PREF = "papy_calendar_aware";
    private CalendarAware() {}

    public static String handleCommand(Context ctx, String cmd) {
        if (ctx == null || cmd == null) return null;
        String c = cmd.trim();
        String lc = c.toLowerCase(Locale.ROOT);
        try {
            if (lc.equals("next meeting") || lc.equals("what's my next meeting") || lc.equals("whats my next meeting") || lc.equals("next event")) {
                return CalendarBridge.nextEvent(ctx);
            }
            if (lc.equals("when am i free") || lc.equals("when am i free?") || lc.equals("am i free") || lc.equals("free until when")) {
                return CalendarBridge.whenFree(ctx);
            }
            if (lc.startsWith("warn me before my first meeting")) {
                // "warn me before my first meeting 20 min if raining"
                java.util.regex.Matcher m = java.util.regex.Pattern.compile("(\\d{1,3})\\s*(?:min|minutes)").matcher(lc);
                int mins = m.find() ? Integer.parseInt(m.group(1)) : 20;
                boolean ifRain = lc.contains("rain");
                ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit()
                        .putBoolean("depart_warn", true).putInt("depart_mins", mins).putBoolean("depart_rain_only", ifRain).apply();
                return "I'll warn you " + mins + " minutes before your first meeting" + (ifRain ? " if it's raining" : "") + ", Sir.";
            }
            if (lc.equals("cancel meeting warning") || lc.equals("disable meeting warning")) {
                ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putBoolean("depart_warn", false).apply();
                return "Meeting departure warning disabled, Sir.";
            }
            if (lc.equals("meeting silence on") || lc.equals("auto silence meetings on") || lc.equals("silence during meetings on")) {
                ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putBoolean("meeting_silence", true).apply();
                return "I'll auto-silence during calendar meetings, Sir.";
            }
            if (lc.equals("meeting silence off") || lc.equals("auto silence meetings off")) {
                ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putBoolean("meeting_silence", false).apply();
                return "Meeting auto-silence disabled, Sir.";
            }
        } catch (Throwable t) {
            return "Calendar-aware command failed: " + t.getMessage();
        }
        return null;
    }


    /** Periodic check: departure warning and meeting auto-silence. Returns message or null. */
    public static String check(Context ctx) {
        if (ctx == null) return null;
        try {
            SharedPreferences sp = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE);
            StringBuilder out = new StringBuilder();

            // meeting auto-silence
            if (sp.getBoolean("meeting_silence", false)) {
                CalendarBridge.EventInfo busy = CalendarBridge.currentOrNextBusy(ctx);
                long now = System.currentTimeMillis();
                boolean inMeeting = busy != null && busy.startMs <= now && busy.endMs >= now;
                boolean was = sp.getBoolean("meeting_silenced_active", false);
                if (inMeeting && !was) {
                    RootShell.exec("settings put global zen_mode 1 2>/dev/null", 2000);
                    RootShell.exec("cmd media_session volume --stream 3 --set 0 2>/dev/null", 2000);
                    sp.edit().putBoolean("meeting_silenced_active", true).apply();
                    out.append("Meeting detected (" ).append(busy.title == null ? "busy" : busy.title).append("). Silenced, Sir. ");
                } else if (!inMeeting && was) {
                    RootShell.exec("settings put global zen_mode 0 2>/dev/null", 2000);
                    sp.edit().putBoolean("meeting_silenced_active", false).apply();
                    out.append("Meeting ended. Sound restored, Sir. ");
                }
            }

            // departure warning before first meeting
            if (sp.getBoolean("depart_warn", false)) {
                CalendarBridge.EventInfo first = CalendarBridge.firstEventToday(ctx);
                if (first != null) {
                    int mins = sp.getInt("depart_mins", 20);
                    long now = System.currentTimeMillis();
                    long warnAt = first.startMs - mins * 60_000L;
                    String day = new java.text.SimpleDateFormat("yyyyMMdd", Locale.US).format(new java.util.Date());
                    String firedKey = "depart_fired_" + day + "_" + first.id;
                    if (now >= warnAt && now < first.startMs && !sp.getBoolean(firedKey, false)) {
                        boolean rainOnly = sp.getBoolean("depart_rain_only", false);
                        boolean raining = WeatherTrigger.isRainingNow(ctx);
                        if (!rainOnly || raining) {
                            sp.edit().putBoolean(firedKey, true).apply();
                            out.append("Reminder: ").append(first.title == null ? "Meeting" : first.title)
                                    .append(" starts at ").append(CalendarBridge.nextEventTimeText(first.startMs))
                                    .append(raining ? ". It's raining, Sir." : ".")
                                    .append(" ");
                        } else if (rainOnly && !raining) {
                            sp.edit().putBoolean(firedKey, true).apply();
                        }
                    }
                }
            }

            String r = out.toString().trim();
            return r.isEmpty() ? null : r;
        } catch (Throwable t) {
            return null;
        }
    }
}
