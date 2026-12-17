package com.papyjarvis.al;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Simple voice-managed local lists (shopping/todo). */
public final class QuickLists {
    private static final String PREF = "papy_lists";

    private QuickLists() {}

    public static String handleCommand(Context ctx, String cmd) {
        if (ctx == null || cmd == null) return null;
        String c = cmd.trim();
        String lc = c.toLowerCase(Locale.ROOT);
        try {
            Matcher add = Pattern.compile("^(?:add|put) (.+?) (?:to|on|in) my ([a-z0-9 _-]+) list$", Pattern.CASE_INSENSITIVE).matcher(c);
            if (add.find()) {
                String item = add.group(1).trim();
                String list = sanitize(add.group(2));
                addItem(ctx, list, item);
                return "Added '" + item + "' to your " + list + " list, Sir.";
            }
            Matcher rem = Pattern.compile("^(?:remove|delete|check off|tick off) (.+?) (?:from|off) my ([a-z0-9 _-]+) list$", Pattern.CASE_INSENSITIVE).matcher(c);
            if (rem.find()) {
                String item = rem.group(1).trim();
                String list = sanitize(rem.group(2));
                boolean ok = removeItem(ctx, list, item);
                return ok ? "Removed '" + item + "' from your " + list + " list, Sir." : "I couldn't find '" + item + "' on your " + list + " list, Sir.";
            }
            Matcher read = Pattern.compile("^(?:read|show|what(?:'s| is) on) my ([a-z0-9 _-]+) list$", Pattern.CASE_INSENSITIVE).matcher(c);
            if (read.find()) {
                String list = sanitize(read.group(1));
                List<String> items = getItems(ctx, list);
                if (items.isEmpty()) return "Your " + list + " list is empty, Sir.";
                StringBuilder sb = new StringBuilder();
                sb.append(cap(list)).append(" list:\n");
                for (int i = 0; i < items.size(); i++) sb.append(i + 1).append(". ").append(items.get(i)).append('\n');
                return sb.toString().trim();
            }
            Matcher clear = Pattern.compile("^(?:clear|empty|delete) my ([a-z0-9 _-]+) list$", Pattern.CASE_INSENSITIVE).matcher(c);
            if (clear.find()) {
                String list = sanitize(clear.group(1));
                saveItems(ctx, list, new ArrayList<String>());
                return "Cleared your " + list + " list, Sir.";
            }
            if (lc.equals("show my lists") || lc.equals("list my lists")) {
                SharedPreferences sp = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE);
                if (sp.getAll().isEmpty()) return "You have no lists yet, Sir.";
                StringBuilder sb = new StringBuilder("Your lists:\n");
                for (String k : sp.getAll().keySet()) sb.append("- ").append(k).append(" (").append(getItems(ctx, k).size()).append(" items)\n");
                return sb.toString().trim();
            }
        } catch (Throwable t) {
            return "List command failed: " + t.getMessage();
        }
        return null;
    }

    private static void addItem(Context ctx, String list, String item) {
        List<String> items = getItems(ctx, list);
        items.add(item);
        saveItems(ctx, list, items);
    }
    private static boolean removeItem(Context ctx, String list, String item) {
        List<String> items = getItems(ctx, list);
        String needle = item.toLowerCase(Locale.ROOT).trim();
        for (int i = 0; i < items.size(); i++) {
            String it = items.get(i).toLowerCase(Locale.ROOT);
            if (it.equals(needle) || it.contains(needle)) { items.remove(i); saveItems(ctx, list, items); return true; }
        }
        return false;
    }
    private static List<String> getItems(Context ctx, String list) {
        SharedPreferences sp = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE);
        String raw = sp.getString(list, "");
        List<String> out = new ArrayList<String>();
        if (raw == null || raw.isEmpty()) return out;
        for (String s : raw.split("\n")) { String t = s.trim(); if (!t.isEmpty()) out.add(t); }
        return out;
    }
    private static void saveItems(Context ctx, String list, List<String> items) {
        StringBuilder sb = new StringBuilder();
        for (String s : items) { if (sb.length() > 0) sb.append('\n'); sb.append(s.replace("\n", " ").trim()); }
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putString(list, sb.toString()).apply();
    }
    private static String sanitize(String s) { return s == null ? "list" : s.trim().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9 _-]", "").trim(); }
    private static String cap(String s) { return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1); }
}
