package com.papyjarvis.al;

import android.Manifest;
import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.ContentValues;
import android.content.Context;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.provider.CalendarContract;
import android.text.format.DateUtils;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class CalendarBridge {

    private CalendarBridge() {}

    public static boolean hasPermission(Context ctx) {
        if (ctx == null) return false;
        try {
            return ctx.checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED
                    && ctx.checkSelfPermission(Manifest.permission.WRITE_CALENDAR) == PackageManager.PERMISSION_GRANTED;
        } catch (Throwable t) {
            return false;
        }
    }

    public static String addEvent(Context ctx, String title, long startMs, int durationMinutes, String description) {
        if (ctx == null) return "Calendar error: no context.";
        if (!hasPermission(ctx)) return "Calendar permission not granted.";
        if (title == null || title.trim().isEmpty()) return "Calendar error: missing event title.";
        if (durationMinutes <= 0) durationMinutes = 60;
        try {
            long calId = pickWritableCalendarId(ctx);
            if (calId < 0) return "Calendar error: no writable calendar found.";

            ContentValues v = new ContentValues();
            v.put(CalendarContract.Events.CALENDAR_ID, calId);
            v.put(CalendarContract.Events.TITLE, title.trim());
            v.put(CalendarContract.Events.DESCRIPTION, description == null ? "" : description.trim());
            v.put(CalendarContract.Events.DTSTART, startMs);
            v.put(CalendarContract.Events.DTEND, startMs + (durationMinutes * 60L * 1000L));
            v.put(CalendarContract.Events.EVENT_TIMEZONE, java.util.TimeZone.getDefault().getID());
            v.put(CalendarContract.Events.HAS_ALARM, 0);

            ContentResolver cr = ctx.getContentResolver();
            Uri uri = cr.insert(CalendarContract.Events.CONTENT_URI, v);
            if (uri == null) return "Calendar error: failed to create event.";
            String when = formatWhen(startMs);
            return "Calendar event added: \"" + title.trim() + "\" on " + when + ".";
        } catch (SecurityException se) {
            return "Calendar permission not granted.";
        } catch (Throwable t) {
            return "Calendar error: " + safeMsg(t);
        }
    }

    public static String nextEvent(Context ctx) {
        if (ctx == null) return "Calendar error: no context.";
        if (!hasPermission(ctx)) return "Calendar permission not granted.";
        Cursor c = null;
        try {
            long now = System.currentTimeMillis();
            long end = now + 7 * DateUtils.DAY_IN_MILLIS;
            ContentResolver cr = ctx.getContentResolver();
            String[] proj = new String[]{CalendarContract.Events._ID, CalendarContract.Events.TITLE, CalendarContract.Events.DTSTART, CalendarContract.Events.DTEND};
            String sel = CalendarContract.Events.DTSTART + ">=? AND " + CalendarContract.Events.DTSTART + "<=? AND (" + CalendarContract.Events.DELETED + "=0 OR " + CalendarContract.Events.DELETED + " IS NULL)";
            c = cr.query(CalendarContract.Events.CONTENT_URI, proj, sel, new String[]{String.valueOf(now), String.valueOf(end)}, CalendarContract.Events.DTSTART + " ASC");
            if (c == null || !c.moveToFirst()) return "No upcoming meetings, Sir.";
            String title = c.getString(1);
            long start = c.getLong(2);
            long mins = Math.max(0, (start - now) / 60000L);
            String in = mins < 60 ? (mins + " min") : ((mins / 60) + "h " + (mins % 60) + "m");
            return "Next: " + (title == null || title.trim().isEmpty() ? "(untitled)" : title.trim()) + " at " + formatWhen(start) + " (in " + in + ").";
        } catch (SecurityException se) {
            return "Calendar permission not granted.";
        } catch (Throwable t) {
            return "Calendar error: " + safeMsg(t);
        } finally {
            if (c != null) try { c.close(); } catch (Throwable ignored) {}
        }
    }

    public static String whenFree(Context ctx) {
        if (ctx == null) return "Calendar error: no context.";
        if (!hasPermission(ctx)) return "Calendar permission not granted.";
        Cursor c = null;
        try {
            long now = System.currentTimeMillis();
            long end = now + 24 * DateUtils.HOUR_IN_MILLIS;
            ContentResolver cr = ctx.getContentResolver();
            String[] proj = new String[]{CalendarContract.Events.DTSTART, CalendarContract.Events.DTEND, CalendarContract.Events.TITLE};
            String sel = CalendarContract.Events.DTEND + ">=? AND " + CalendarContract.Events.DTSTART + "<=? AND (" + CalendarContract.Events.DELETED + "=0 OR " + CalendarContract.Events.DELETED + " IS NULL)";
            c = cr.query(CalendarContract.Events.CONTENT_URI, proj, sel, new String[]{String.valueOf(now), String.valueOf(end)}, CalendarContract.Events.DTSTART + " ASC");
            long cursor = now;
            while (c != null && c.moveToNext()) {
                long s = c.getLong(0); long e = c.getLong(1);
                if (e <= cursor) continue;
                if (s > cursor) break; // gap now
                if (e > cursor) cursor = e;
            }
            if (cursor <= now + 60_000) return "You're free now, Sir.";
            return "You're free until " + formatWhen(cursor) + ", Sir.";
        } catch (SecurityException se) {
            return "Calendar permission not granted.";
        } catch (Throwable t) {
            return "Calendar error: " + safeMsg(t);
        } finally {
            if (c != null) try { c.close(); } catch (Throwable ignored) {}
        }
    }

    public static EventInfo firstEventToday(Context ctx) {
        if (ctx == null || !hasPermission(ctx)) return null;
        Cursor c = null;
        try {
            Calendar day = Calendar.getInstance();
            day.set(Calendar.HOUR_OF_DAY, 0); day.set(Calendar.MINUTE, 0); day.set(Calendar.SECOND, 0); day.set(Calendar.MILLISECOND, 0);
            long startDay = day.getTimeInMillis();
            long endDay = startDay + DateUtils.DAY_IN_MILLIS;
            ContentResolver cr = ctx.getContentResolver();
            String[] proj = new String[]{CalendarContract.Events._ID, CalendarContract.Events.TITLE, CalendarContract.Events.DTSTART, CalendarContract.Events.DTEND};
            String sel = CalendarContract.Events.DTSTART + ">=? AND " + CalendarContract.Events.DTSTART + "<? AND (" + CalendarContract.Events.DELETED + "=0 OR " + CalendarContract.Events.DELETED + " IS NULL)";
            c = cr.query(CalendarContract.Events.CONTENT_URI, proj, sel, new String[]{String.valueOf(startDay), String.valueOf(endDay)}, CalendarContract.Events.DTSTART + " ASC");
            if (c == null || !c.moveToFirst()) return null;
            EventInfo e = new EventInfo();
            e.id = c.getLong(0); e.title = c.getString(1); e.startMs = c.getLong(2); e.endMs = c.getLong(3);
            return e;
        } catch (Throwable t) {
            return null;
        } finally {
            if (c != null) try { c.close(); } catch (Throwable ignored) {}
        }
    }

    public static EventInfo currentOrNextBusy(Context ctx) {
        if (ctx == null || !hasPermission(ctx)) return null;
        Cursor c = null;
        try {
            long now = System.currentTimeMillis();
            long end = now + 12 * DateUtils.HOUR_IN_MILLIS;
            ContentResolver cr = ctx.getContentResolver();
            String[] proj = new String[]{CalendarContract.Events._ID, CalendarContract.Events.TITLE, CalendarContract.Events.DTSTART, CalendarContract.Events.DTEND};
            String sel = CalendarContract.Events.DTEND + ">=? AND " + CalendarContract.Events.DTSTART + "<=? AND (" + CalendarContract.Events.DELETED + "=0 OR " + CalendarContract.Events.DELETED + " IS NULL)";
            c = cr.query(CalendarContract.Events.CONTENT_URI, proj, sel, new String[]{String.valueOf(now - 5*60_000L), String.valueOf(end)}, CalendarContract.Events.DTSTART + " ASC");
            while (c != null && c.moveToNext()) {
                long s = c.getLong(2); long e = c.getLong(3);
                if (e < now) continue;
                EventInfo ei = new EventInfo(); ei.id=c.getLong(0); ei.title=c.getString(1); ei.startMs=s; ei.endMs=e; return ei;
            }
            return null;
        } catch (Throwable t) { return null; }
        finally { if (c != null) try { c.close(); } catch (Throwable ignored) {} }
    }

    public static final class EventInfo { public long id; public String title; public long startMs; public long endMs; }

    public static String nextEventTimeText(long ms) {
        try { return new java.text.SimpleDateFormat("HH:mm", java.util.Locale.US).format(new java.util.Date(ms)); }
        catch (Throwable t) { return ""; }
    }

    public static String listUpcoming(Context ctx, int days) {
        if (ctx == null) return "Calendar error: no context.";
        if (!hasPermission(ctx)) return "Calendar permission not granted.";
        if (days <= 0) days = 1;
        if (days > 30) days = 30;
        Cursor c = null;
        try {
            long now = System.currentTimeMillis();
            long end = now + days * DateUtils.DAY_IN_MILLIS;
            ContentResolver cr = ctx.getContentResolver();
            String[] proj = new String[] {
                    CalendarContract.Events._ID,
                    CalendarContract.Events.TITLE,
                    CalendarContract.Events.DTSTART,
                    CalendarContract.Events.DTEND
            };
            String sel = CalendarContract.Events.DTSTART + ">=? AND " + CalendarContract.Events.DTSTART + "<=? AND " +
                    "(" + CalendarContract.Events.DELETED + "=0 OR " + CalendarContract.Events.DELETED + " IS NULL)";
            String[] args = new String[] { String.valueOf(now), String.valueOf(end) };
            String order = CalendarContract.Events.DTSTART + " ASC";
            c = cr.query(CalendarContract.Events.CONTENT_URI, proj, sel, args, order);
            if (c == null) return "Calendar error: cannot read events.";
            if (c.getCount() == 0) return "No upcoming events in the next " + days + " day(s).";
            StringBuilder sb = new StringBuilder();
            sb.append("Upcoming events (").append(days).append(" day(s)):\n");
            int count = 0;
            while (c.moveToNext() && count < 15) {
                String title = c.getString(1);
                long start = c.getLong(2);
                sb.append("- ").append(formatWhen(start)).append(": ")
                        .append(title == null || title.trim().isEmpty() ? "(untitled)" : title.trim())
                        .append("\n");
                count++;
            }
            if (c.getCount() > count) sb.append("...and ").append(c.getCount() - count).append(" more.");
            return sb.toString().trim();
        } catch (SecurityException se) {
            return "Calendar permission not granted.";
        } catch (Throwable t) {
            return "Calendar error: " + safeMsg(t);
        } finally {
            if (c != null) try { c.close(); } catch (Throwable ignored) {}
        }
    }

    public static String deleteNextMatching(Context ctx, String titleContains) {
        if (ctx == null) return "Calendar error: no context.";
        if (!hasPermission(ctx)) return "Calendar permission not granted.";
        if (titleContains == null || titleContains.trim().isEmpty()) return "Calendar error: missing title to match.";
        Cursor c = null;
        try {
            long now = System.currentTimeMillis();
            ContentResolver cr = ctx.getContentResolver();
            String[] proj = new String[] { CalendarContract.Events._ID, CalendarContract.Events.TITLE, CalendarContract.Events.DTSTART };
            String sel = CalendarContract.Events.DTSTART + ">=? AND (" + CalendarContract.Events.DELETED + "=0 OR " + CalendarContract.Events.DELETED + " IS NULL)";
            String[] args = new String[] { String.valueOf(now) };
            String order = CalendarContract.Events.DTSTART + " ASC";
            c = cr.query(CalendarContract.Events.CONTENT_URI, proj, sel, args, order);
            if (c == null) return "Calendar error: cannot read events.";
            String needle = titleContains.trim().toLowerCase(Locale.US);
            while (c.moveToNext()) {
                long id = c.getLong(0);
                String title = c.getString(1);
                long start = c.getLong(2);
                String t = title == null ? "" : title;
                if (t.toLowerCase(Locale.US).contains(needle)) {
                    Uri uri = ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, id);
                    int rows = cr.delete(uri, null, null);
                    if (rows > 0) {
                        return "Deleted calendar event: \"" + t + "\" (" + formatWhen(start) + ").";
                    }
                    return "Calendar error: failed to delete event.";
                }
            }
            return "No upcoming event matching \"" + titleContains.trim() + "\".";
        } catch (SecurityException se) {
            return "Calendar permission not granted.";
        } catch (Throwable t) {
            return "Calendar error: " + safeMsg(t);
        } finally {
            if (c != null) try { c.close(); } catch (Throwable ignored) {}
        }
    }

    /**
     * Parses simple calendar commands. Returns null if not a calendar command.
     */
    public static String handleCommand(Context ctx, String command) {
        if (command == null) return null;
        String c = command.trim();
        if (c.isEmpty()) return null;
        String lc = c.toLowerCase(Locale.US);

        boolean add = lc.startsWith("add calendar event") || lc.startsWith("add event") || lc.startsWith("create event")
                || lc.startsWith("schedule event") || lc.startsWith("add to calendar") || lc.startsWith("schedule ");
        boolean show = lc.contains("what's on my calendar") || lc.contains("whats on my calendar")
                || lc.contains("show my calendar") || lc.contains("show my schedule") || lc.contains("my schedule")
                || lc.contains("calendar today") || lc.contains("calendar tomorrow") || lc.equals("calendar")
                || lc.startsWith("list events") || lc.startsWith("upcoming events");
        boolean cancel = lc.startsWith("cancel event") || lc.startsWith("delete event") || lc.startsWith("remove event");

        if (add) {
            ParsedEvent pe = parseAddCommand(c);
            if (pe.title == null || pe.title.trim().isEmpty()) {
                return "Calendar: what is the event title? Example: add calendar event Dentist tomorrow at 3pm.";
            }
            if (pe.startMs <= 0) {
                return "Calendar: when is it? Example: add event Meeting tomorrow at 15:30.";
            }
            return addEvent(ctx, pe.title, pe.startMs, pe.durationMinutes, pe.description);
        }

        if (show) {
            int days = 1;
            if (lc.contains("week") || lc.contains("7 days") || lc.contains("next 7")) days = 7;
            else if (lc.contains("tomorrow")) days = 2;
            else if (lc.contains("today")) days = 1;
            else if (lc.contains("month") || lc.contains("30 days")) days = 30;
            else {
                Matcher m = Pattern.compile("next\\s+(\\d{1,2})\\s+days?").matcher(lc);
                if (m.find()) {
                    try { days = Integer.parseInt(m.group(1)); } catch (Throwable ignored) { days = 1; }
                }
            }
            return listUpcoming(ctx, days);
        }

        if (cancel) {
            String title = c.replaceFirst("(?i)^(cancel|delete|remove)\\s+event\\s*", "").trim();
            if (title.isEmpty()) return "Calendar: which event should I cancel?";
            return deleteNextMatching(ctx, title);
        }

        // Generic calendar mention with a clear "add ..." shape
        if (lc.contains("calendar") && lc.contains(" at ")) {
            ParsedEvent pe = parseAddCommand(c);
            if (pe.title != null && !pe.title.isEmpty() && pe.startMs > 0) {
                return addEvent(ctx, pe.title, pe.startMs, pe.durationMinutes, pe.description);
            }
        }
        return null;
    }

    private static final class ParsedEvent {
        String title;
        long startMs;
        int durationMinutes = 60;
        String description = "";
    }

    private static ParsedEvent parseAddCommand(String raw) {
        ParsedEvent pe = new ParsedEvent();
        String s = raw.trim();
        // strip leading command
        s = s.replaceFirst("(?i)^(add calendar event|add event|create event|schedule event|add to calendar|schedule)\\s*", "");
        s = s.replaceFirst("(?i)^(an?\\s+)?", "");

        // duration "for 30 minutes/2 hours"
        Matcher dur = Pattern.compile("(?i)\\bfor\\s+(\\d{1,3})\\s*(minute|min|minutes|hour|hours|hr|hrs)\\b").matcher(s);
        if (dur.find()) {
            try {
                int n = Integer.parseInt(dur.group(1));
                String u = dur.group(2).toLowerCase(Locale.US);
                pe.durationMinutes = u.startsWith("hour") || u.startsWith("hr") ? n * 60 : n;
            } catch (Throwable ignored) {}
            s = (s.substring(0, dur.start()) + " " + s.substring(dur.end())).trim();
        }

        long when = parseWhenToMillis(s);
        pe.startMs = when;

        // Remove time phrase from title (best-effort)
        String title = s;
        title = title.replaceFirst("(?i)\\b(today|tonight|tomorrow)\\b", " ");
        title = title.replaceFirst("(?i)\\bin\\s+\\d{1,3}\\s*(minute|min|minutes|hour|hours|hr|hrs)\\b", " ");
        title = title.replaceFirst("(?i)\\b(next\\s+)?(monday|tuesday|wednesday|thursday|friday|saturday|sunday)\\b", " ");
        title = title.replaceFirst("(?i)\\b(at\\s+)?\\d{1,2}(:\\d{2})?\\s*(am|pm)?\\b", " ");
        title = title.replaceFirst("(?i)\\bat\\s+\\d{1,2}(:\\d{2})?\\b", " ");
        title = title.replaceAll("(?i)\\b(on|at|this|next)\\b", " ");
        title = title.replaceAll("\\s+", " ").trim();
        // If title ended up empty, try to salvage text before 'tomorrow/today/at/in/on'
        if (title.isEmpty()) {
            Matcher m = Pattern.compile("(?i)^(.*?)(?:\\b(?:tomorrow|today|tonight|in\\s+\\d|at\\s+\\d|on\\s+\\w+|next\\s+\\w+)\\b.*)$").matcher(s);
            if (m.find()) title = m.group(1).trim();
        }
        pe.title = title;
        pe.description = "Created by PapyJARVIS";
        return pe;
    }

    private static long parseWhenToMillis(String text) {
        if (text == null) return -1;
        String lc = text.toLowerCase(Locale.US);
        Calendar now = Calendar.getInstance();
        Calendar cal = (Calendar) now.clone();
        cal.set(Calendar.SECOND, 0);
        cal.set(Calendar.MILLISECOND, 0);

        boolean dateSet = false;
        boolean timeSet = false;

        // relative in N minutes/hours
        Matcher inM = Pattern.compile("(?i)\\bin\\s+(\\d{1,3})\\s*(minute|min|minutes|hour|hours|hr|hrs)\\b").matcher(lc);
        if (inM.find()) {
            try {
                int n = Integer.parseInt(inM.group(1));
                String u = inM.group(2).toLowerCase(Locale.US);
                long delta = u.startsWith("hour") || u.startsWith("hr") ? n * 60L * 60L * 1000L : n * 60L * 1000L;
                return System.currentTimeMillis() + delta;
            } catch (Throwable ignored) {}
        }

        if (lc.contains("tomorrow")) {
            cal.add(Calendar.DAY_OF_YEAR, 1);
            dateSet = true;
        } else if (lc.contains("tonight")) {
            dateSet = true;
            cal.set(Calendar.HOUR_OF_DAY, 20);
            cal.set(Calendar.MINUTE, 0);
            timeSet = true;
        } else if (lc.contains("today")) {
            dateSet = true;
        }

        // weekday
        String[] days = {"sunday","monday","tuesday","wednesday","thursday","friday","saturday"};
        int[] calDays = {Calendar.SUNDAY, Calendar.MONDAY, Calendar.TUESDAY, Calendar.WEDNESDAY, Calendar.THURSDAY, Calendar.FRIDAY, Calendar.SATURDAY};
        for (int i = 0; i < days.length; i++) {
            if (lc.contains(days[i])) {
                int target = calDays[i];
                int current = cal.get(Calendar.DAY_OF_WEEK);
                int diff = (target - current + 7) % 7;
                if (diff == 0) diff = 7; // next occurrence
                cal.add(Calendar.DAY_OF_YEAR, diff);
                dateSet = true;
                break;
            }
        }

        // time 3pm / 3:30 pm / 15:30
        Matcher tm = Pattern.compile("(?i)\\b(?:at\\s+)?(\\d{1,2})(?::(\\d{2}))?\\s*(am|pm)?\\b").matcher(lc);
        if (tm.find()) {
            try {
                int hour = Integer.parseInt(tm.group(1));
                int min = tm.group(2) != null ? Integer.parseInt(tm.group(2)) : 0;
                String ap = tm.group(3);
                if (ap != null) {
                    String a = ap.toLowerCase(Locale.US);
                    if ("pm".equals(a) && hour < 12) hour += 12;
                    if ("am".equals(a) && hour == 12) hour = 0;
                } else {
                    // No am/pm: if hour <= 7 assume pm for convenience (e.g. "at 3" -> 15:00) unless clearly morning
                    if (hour >= 1 && hour <= 7 && !lc.contains("morning")) hour += 12;
                    if (hour == 24) hour = 0;
                }
                if (hour >= 0 && hour <= 23 && min >= 0 && min <= 59) {
                    cal.set(Calendar.HOUR_OF_DAY, hour);
                    cal.set(Calendar.MINUTE, min);
                    timeSet = true;
                }
            } catch (Throwable ignored) {}
        }

        if (!dateSet && !timeSet) return -1;
        if (!timeSet) {
            cal.set(Calendar.HOUR_OF_DAY, 9);
            cal.set(Calendar.MINUTE, 0);
        }
        // if time is in past and no explicit date, roll to next day
        if (!dateSet && cal.getTimeInMillis() <= System.currentTimeMillis()) {
            cal.add(Calendar.DAY_OF_YEAR, 1);
        }
        return cal.getTimeInMillis();
    }

    private static long pickWritableCalendarId(Context ctx) {
        Cursor c = null;
        try {
            ContentResolver cr = ctx.getContentResolver();
            String[] proj = new String[] {
                    CalendarContract.Calendars._ID,
                    CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL
            };
            // Prefer primary writable calendar
            String sel = CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL + ">=" + CalendarContract.Calendars.CAL_ACCESS_CONTRIBUTOR;
            c = cr.query(CalendarContract.Calendars.CONTENT_URI, proj, sel, null,
                    CalendarContract.Calendars.IS_PRIMARY + " DESC, " + CalendarContract.Calendars._ID + " ASC");
            if (c != null && c.moveToFirst()) {
                return c.getLong(0);
            }
        } catch (Throwable ignored) {
        } finally {
            if (c != null) try { c.close(); } catch (Throwable ignored) {}
        }
        // Fallback: any calendar
        Cursor c2 = null;
        try {
            c2 = ctx.getContentResolver().query(CalendarContract.Calendars.CONTENT_URI,
                    new String[] { CalendarContract.Calendars._ID }, null, null, CalendarContract.Calendars._ID + " ASC");
            if (c2 != null && c2.moveToFirst()) return c2.getLong(0);
        } catch (Throwable ignored) {
        } finally {
            if (c2 != null) try { c2.close(); } catch (Throwable ignored) {}
        }
        return -1;
    }

    private static String formatWhen(long ms) {
        try {
            SimpleDateFormat fmt = new SimpleDateFormat("EEE, MMM d yyyy h:mm a", Locale.US);
            return fmt.format(new java.util.Date(ms));
        } catch (Throwable t) {
            return String.valueOf(ms);
        }
    }

    private static String safeMsg(Throwable t) {
        if (t == null) return "unknown error";
        String m = t.getMessage();
        if (m == null || m.trim().isEmpty()) return t.getClass().getSimpleName();
        return t.getClass().getSimpleName() + ": " + m;
    }
}
