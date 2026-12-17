package com.papyjarvis.al;

import android.content.Context;
import android.content.SharedPreferences;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** Quick capture inbox: notes/links/screen text/screenshot refs with tags. */
public final class CaptureInbox {
    private static final String PREF = "papy_captures";
    private static final String KEY = "items";

    private CaptureInbox() {}

    public static String handleCommand(Context ctx, String cmd) {
        if (ctx == null || cmd == null) return null;
        String c = cmd.trim();
        String lc = c.toLowerCase(Locale.ROOT);
        try {
            if (lc.startsWith("capture this") || lc.startsWith("capture note") || lc.startsWith("save capture")) {
                String text = c.replaceFirst("(?i)^(capture this|capture note|save capture)[: ]*", "").trim();
                if (text.isEmpty()) {
                    // capture screen text
                    StringBuilder sbuf = new StringBuilder();
                    java.util.List<String> els = ScreenVision.dumpUiElements();
                    if (els != null) for (String el : els) if (el != null && !el.trim().isEmpty()) sbuf.append(el.trim()).append('\n');
                    String screen = sbuf.toString().trim();
                    if (screen == null || screen.trim().isEmpty()) return "Nothing to capture, Sir. Try 'capture this <text>'.";
                    text = screen.length() > 400 ? screen.substring(0, 400) + "..." : screen;
                    add(ctx, "screen", text, "");
                    return "Captured current screen text, Sir.";
                }
                String tag = extractTag(text);
                add(ctx, "note", stripTag(text), tag);
                return "Captured, Sir." + (tag.isEmpty() ? "" : " (tag: " + tag + ")");
            }
            if (lc.startsWith("capture link ")) {
                String link = c.substring("capture link ".length()).trim();
                add(ctx, "link", link, extractTag(link));
                return "Link captured, Sir.";
            }
            if (lc.equals("show captures") || lc.equals("show my captures") || lc.equals("list captures") || lc.equals("capture inbox")) {
                return list(ctx, 10, null);
            }
            if (lc.equals("show captures from today") || lc.equals("captures today") || lc.equals("show today's captures")) {
                return list(ctx, 20, today());
            }
            if (lc.startsWith("show captures tagged ")) {
                String tag = c.substring("show captures tagged ".length()).trim().toLowerCase(Locale.ROOT);
                return listByTag(ctx, tag);
            }
            if (lc.startsWith("find capture ")) {
                String q = c.substring("find capture ".length()).trim().toLowerCase(Locale.ROOT);
                return find(ctx, q);
            }
            if (lc.equals("clear captures") || lc.equals("clear capture inbox")) {
                ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putString(KEY, "").apply();
                return "Capture inbox cleared, Sir.";
            }
        } catch (Throwable t) {
            return "Capture failed: " + t.getMessage();
        }
        return null;
    }

    public static void add(Context ctx, String kind, String text, String tag) {
        try {
            SharedPreferences sp = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE);
            String raw = sp.getString(KEY, "");
            String ts = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(new Date());
            String day = new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date());
            String line = day + "|" + ts + "|" + safe(kind) + "|" + safe(tag) + "|" + safe(text).replace("\n", " ");
            String next = line + "\n" + (raw == null ? "" : raw);
            // cap
            String[] lines = next.split("\n");
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < lines.length && i < 100; i++) { if (lines[i].trim().isEmpty()) continue; if (sb.length()>0) sb.append('\n'); sb.append(lines[i]); }
            sp.edit().putString(KEY, sb.toString()).apply();
        } catch (Throwable ignored) {}
    }

    private static String list(Context ctx, int limit, String dayFilter) {
        List<String[]> items = read(ctx);
        if (items.isEmpty()) return "Capture inbox is empty, Sir.";
        StringBuilder sb = new StringBuilder("Captures:\n");
        int n = 0;
        for (String[] it : items) {
            if (dayFilter != null && !dayFilter.equals(it[0])) continue;
            sb.append("- [").append(it[2]).append("] ").append(it[4]);
            if (it[3] != null && !it[3].isEmpty()) sb.append(" #").append(it[3]);
            sb.append(" (").append(it[1]).append(")\n");
            n++; if (n >= limit) break;
        }
        if (n == 0) return "No captures found, Sir.";
        return sb.toString().trim();
    }

    private static String listByTag(Context ctx, String tag) {
        List<String[]> items = read(ctx);
        StringBuilder sb = new StringBuilder("Captures #" + tag + ":\n");
        int n = 0;
        for (String[] it : items) {
            if (!tag.equalsIgnoreCase(it[3])) continue;
            sb.append("- ").append(it[4]).append(" (").append(it[1]).append(")\n");
            n++; if (n >= 15) break;
        }
        if (n == 0) return "No captures tagged #" + tag + ", Sir.";
        return sb.toString().trim();
    }

    private static String find(Context ctx, String q) {
        List<String[]> items = read(ctx);
        StringBuilder sb = new StringBuilder("Captures matching '" + q + "':\n");
        int n = 0;
        for (String[] it : items) {
            if (!it[4].toLowerCase(Locale.ROOT).contains(q) && !it[3].toLowerCase(Locale.ROOT).contains(q)) continue;
            sb.append("- ").append(it[4]).append(" (").append(it[1]).append(")\n");
            n++; if (n >= 10) break;
        }
        if (n == 0) return "No matching captures, Sir.";
        return sb.toString().trim();
    }

    private static List<String[]> read(Context ctx) {
        List<String[]> out = new ArrayList<String[]>();
        try {
            String raw = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).getString(KEY, "");
            if (raw == null || raw.isEmpty()) return out;
            for (String line : raw.split("\n")) {
                if (line.trim().isEmpty()) continue;
                String[] p = line.split("\\|", 5);
                if (p.length < 5) continue;
                out.add(p);
            }
        } catch (Throwable ignored) {}
        return out;
    }

    private static String extractTag(String s) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(?:#|tag:)([a-zA-Z0-9_-]+)").matcher(s);
        return m.find() ? m.group(1).toLowerCase(Locale.ROOT) : "";
    }
    private static String stripTag(String s) { return s.replaceAll("(?:#|tag:)[a-zA-Z0-9_-]+", "").trim(); }
    private static String safe(String s) { return s == null ? "" : s.replace("|", "/").replace("\n", " ").trim(); }
    private static String today() { return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date()); }
}
