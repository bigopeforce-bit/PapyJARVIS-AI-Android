package com.papyjarvis.al;

import android.content.Context;
import android.content.SharedPreferences;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Journal: voice/text notes for PapyJARVIS.
 * Stored as "epochMillis<TAB>text" lines in private SharedPreferences "papy_journal".
 */
public final class Journal {

    private static final String PREF = "papy_journal";
    private static final String KEY_NOTES = "notes";
    private static final int MAX_NOTES = 300;
    private static final long DAY_MS = 24L * 60L * 60L * 1000L;

    private Journal() {}

    public static String handleCommand(Context ctx, String cmd) {
        if (ctx == null || cmd == null) return null;
        String c = cmd.trim();
        if (c.isEmpty()) return null;
        String lc = c.toLowerCase(Locale.US);

        try {
            // delete last note
            if (lc.equals("delete last note") || lc.equals("remove last note")
                    || lc.equals("delete my last note") || lc.equals("undo last note")) {
                return deleteLast(ctx);
            }

            // show/list recent notes
            Matcher showLast = Pattern.compile("(?i)^\\s*(?:show|list)\\s+(?:my\\s+)?(?:last|recent)\\s+(\\d{1,3})\\s+(?:notes|journal(?:\\s+entries)?)\\s*$").matcher(c);
            if (showLast.find()) {
                int n = safeInt(showLast.group(1), 10);
                return listRecent(ctx, n);
            }
            if (lc.equals("show my last notes") || lc.equals("show last notes")
                    || lc.equals("list notes") || lc.equals("list journal")
                    || lc.equals("show journal") || lc.equals("recent notes")
                    || lc.equals("show my notes")) {
                return listRecent(ctx, 10);
            }

            // what did I say/note last week
            Matcher lastWeek = Pattern.compile("(?i)^\\s*what\\s+did\\s+i\\s+(?:say|note|write|journal)(?:\\s+about\\s+(.+?))?\\s+last\\s+week\\s*[?!.]*\\s*$").matcher(c);
            if (lastWeek.find()) {
                String q = lastWeek.group(1);
                if (q == null || q.trim().isEmpty()) return listSinceDays(ctx, 7);
                return search(ctx, q.trim(), 7);
            }

            // what did I say/note today/yesterday
            Matcher lastDay = Pattern.compile("(?i)^\\s*what\\s+did\\s+i\\s+(?:say|note|write|journal)(?:\\s+about\\s+(.+?))?\\s+(today|yesterday)\\s*[?!.]*\\s*$").matcher(c);
            if (lastDay.find()) {
                String q = lastDay.group(1);
                String when = lastDay.group(2).toLowerCase(Locale.US);
                int days = "yesterday".equals(when) ? 2 : 1;
                if (q == null || q.trim().isEmpty()) return listSinceDays(ctx, days);
                return search(ctx, q.trim(), days);
            }

            // what did I say/note about X (default 7 days)
            Matcher about = Pattern.compile("(?i)^\\s*what\\s+did\\s+i\\s+(?:say|note|write|journal)\\s+about\\s+(.+?)\\s*[?!.]*\\s*$").matcher(c);
            if (about.find()) {
                String q = about.group(1).trim();
                return search(ctx, q, 7);
            }

            // note: ... / journal ...
            Matcher noteColon = Pattern.compile("(?i)^\\s*(?:note|journal|memo)\\s*:\\s*(.+)$").matcher(c);
            if (noteColon.find()) {
                String text = noteColon.group(1).trim();
                return addNote(ctx, text);
            }
            Matcher noteSpace = Pattern.compile("(?i)^\\s*(?:note|journal|memo)\\s+(.+)$").matcher(c);
            if (noteSpace.find()) {
                String text = noteSpace.group(1).trim();
                // avoid swallowing "journal entries" style queries that slipped through
                if (lc.startsWith("journal entries")) return null;
                return addNote(ctx, text);
            }
        } catch (Throwable t) {
            return "Journal error: " + safeMsg(t);
        }
        return null;
    }

    public static String addNote(Context ctx, String text) {
        if (ctx == null) return "Journal unavailable.";
        String t = cleanText(text);
        if (t.isEmpty()) return "Note is empty. Try: \"note: buy milk\".";
        try {
            List<Entry> entries = load(ctx);
            entries.add(new Entry(System.currentTimeMillis(), t));
            while (entries.size() > MAX_NOTES) {
                entries.remove(0);
            }
            save(ctx, entries);
            return "Noted (" + formatTime(System.currentTimeMillis()) + "): " + t;
        } catch (Throwable e) {
            return "Journal error: " + safeMsg(e);
        }
    }

    public static String search(Context ctx, String query, int days) {
        if (ctx == null) return "Journal unavailable.";
        String q = query == null ? "" : query.trim().toLowerCase(Locale.US);
        if (q.isEmpty()) return "What should I search for in your notes?";
        int d = days <= 0 ? 7 : days;
        long cutoff = System.currentTimeMillis() - (d * DAY_MS);
        try {
            List<Entry> entries = load(ctx);
            List<Entry> matches = new ArrayList<Entry>();
            for (Entry e : entries) {
                if (e.ts < cutoff) continue;
                if (e.text.toLowerCase(Locale.US).contains(q)) matches.add(e);
            }
            if (matches.isEmpty()) {
                return "No notes matching \"" + query.trim() + "\" in the last " + d + " day(s).";
            }
            Collections.sort(matches, (a, b) -> Long.compare(b.ts, a.ts));
            StringBuilder sb = new StringBuilder();
            sb.append("Found ").append(matches.size()).append(" note(s) about \"")
              .append(query.trim()).append("\" (last ").append(d).append(" day(s)):\n");
            int limit = Math.min(matches.size(), 20);
            for (int i = 0; i < limit; i++) {
                Entry e = matches.get(i);
                sb.append("- [").append(formatTime(e.ts)).append("] ").append(e.text);
                if (i < limit - 1) sb.append('\n');
            }
            if (matches.size() > limit) sb.append("\n... and ").append(matches.size() - limit).append(" more.");
            return sb.toString();
        } catch (Throwable t) {
            return "Journal error: " + safeMsg(t);
        }
    }

    public static String listRecent(Context ctx, int n) {
        if (ctx == null) return "Journal unavailable.";
        int limit = n <= 0 ? 10 : Math.min(n, 50);
        try {
            List<Entry> entries = load(ctx);
            if (entries.isEmpty()) return "No journal notes yet. Say \"note: your message\" to add one.";
            Collections.sort(entries, (a, b) -> Long.compare(b.ts, a.ts));
            StringBuilder sb = new StringBuilder();
            sb.append("Last ").append(Math.min(limit, entries.size())).append(" note(s):\n");
            int count = Math.min(limit, entries.size());
            for (int i = 0; i < count; i++) {
                Entry e = entries.get(i);
                sb.append("- [").append(formatTime(e.ts)).append("] ").append(e.text);
                if (i < count - 1) sb.append('\n');
            }
            return sb.toString();
        } catch (Throwable t) {
            return "Journal error: " + safeMsg(t);
        }
    }

    // --- internal ---

    private static String listSinceDays(Context ctx, int days) {
        if (ctx == null) return "Journal unavailable.";
        int d = days <= 0 ? 7 : days;
        long cutoff = System.currentTimeMillis() - (d * DAY_MS);
        try {
            List<Entry> entries = load(ctx);
            List<Entry> matches = new ArrayList<Entry>();
            for (Entry e : entries) {
                if (e.ts >= cutoff) matches.add(e);
            }
            if (matches.isEmpty()) return "No notes in the last " + d + " day(s).";
            Collections.sort(matches, (a, b) -> Long.compare(b.ts, a.ts));
            StringBuilder sb = new StringBuilder();
            sb.append("Notes from the last ").append(d).append(" day(s) (").append(matches.size()).append("):\n");
            int limit = Math.min(matches.size(), 30);
            for (int i = 0; i < limit; i++) {
                Entry e = matches.get(i);
                sb.append("- [").append(formatTime(e.ts)).append("] ").append(e.text);
                if (i < limit - 1) sb.append('\n');
            }
            if (matches.size() > limit) sb.append("\n... and ").append(matches.size() - limit).append(" more.");
            return sb.toString();
        } catch (Throwable t) {
            return "Journal error: " + safeMsg(t);
        }
    }

    private static String deleteLast(Context ctx) {
        try {
            List<Entry> entries = load(ctx);
            if (entries.isEmpty()) return "No notes to delete.";
            // remove most recent by timestamp
            int bestIdx = 0;
            for (int i = 1; i < entries.size(); i++) {
                if (entries.get(i).ts >= entries.get(bestIdx).ts) bestIdx = i;
            }
            Entry removed = entries.remove(bestIdx);
            save(ctx, entries);
            return "Deleted last note: " + removed.text;
        } catch (Throwable t) {
            return "Journal error: " + safeMsg(t);
        }
    }

    private static List<Entry> load(Context ctx) {
        List<Entry> out = new ArrayList<Entry>();
        try {
            SharedPreferences sp = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE);
            String raw = sp.getString(KEY_NOTES, "");
            if (raw == null || raw.isEmpty()) return out;
            String[] lines = raw.split("\n");
            for (String line : lines) {
                if (line == null) continue;
                String t = line.trim();
                if (t.isEmpty()) continue;
                int tab = t.indexOf('\t');
                if (tab <= 0) continue;
                String tsStr = t.substring(0, tab).trim();
                String text = t.substring(tab + 1).trim();
                if (text.isEmpty()) continue;
                try {
                    long ts = Long.parseLong(tsStr);
                    out.add(new Entry(ts, text));
                } catch (NumberFormatException ignored) {}
            }
        } catch (Throwable ignored) {}
        return out;
    }

    private static void save(Context ctx, List<Entry> entries) {
        try {
            StringBuilder sb = new StringBuilder();
            for (Entry e : entries) {
                if (e == null || e.text == null) continue;
                String text = cleanText(e.text);
                if (text.isEmpty()) continue;
                if (sb.length() > 0) sb.append('\n');
                sb.append(e.ts).append('\t').append(text);
            }
            SharedPreferences sp = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE);
            sp.edit().putString(KEY_NOTES, sb.toString()).apply();
        } catch (Throwable ignored) {}
    }

    private static String cleanText(String s) {
        if (s == null) return "";
        String t = s.replace('\n', ' ').replace('\r', ' ').replace('\t', ' ').trim();
        t = t.replaceAll("\\s+", " ").trim();
        if (t.length() > 500) t = t.substring(0, 500).trim();
        return t;
    }

    private static String formatTime(long ts) {
        try {
            SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US);
            return sdf.format(new Date(ts));
        } catch (Throwable t) {
            return String.valueOf(ts);
        }
    }

    private static int safeInt(String s, int def) {
        try { return Integer.parseInt(s.trim()); } catch (Throwable t) { return def; }
    }

    private static String safeMsg(Throwable t) {
        if (t == null) return "unknown";
        String m = t.getMessage();
        if (m == null || m.trim().isEmpty()) return t.getClass().getSimpleName();
        return m.trim();
    }

    private static final class Entry {
        final long ts;
        final String text;
        Entry(long ts, String text) { this.ts = ts; this.text = text; }
    }
}
