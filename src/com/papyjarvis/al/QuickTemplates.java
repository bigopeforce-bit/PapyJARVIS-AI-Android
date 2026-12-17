package com.papyjarvis.al;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Quick reply templates. */
public final class QuickTemplates {
    private static final String PREF = "papy_templates";

    private QuickTemplates() {}

    public static String handleCommand(Context ctx, String cmd) {
        if (ctx == null || cmd == null) return null;
        String c = cmd.trim();
        String lc = c.toLowerCase(Locale.ROOT);
        try {
            if (lc.equals("list templates") || lc.equals("show templates")) {
                SharedPreferences sp = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE);
                if (sp.getAll().isEmpty()) return "No templates, Sir. Say 'save template <name> as <text>'.";
                StringBuilder sb = new StringBuilder("Templates:\n");
                for (String k : sp.getAll().keySet()) sb.append("- ").append(k).append(": ").append(sp.getString(k, "")).append('\n');
                return sb.toString().trim();
            }
            Matcher save = Pattern.compile("^(?:save|edit|set) template ([a-z0-9 _-]+?) (?:as|to) (.+)$", Pattern.CASE_INSENSITIVE).matcher(c);
            if (save.find()) {
                String name = save.group(1).trim().toLowerCase(Locale.ROOT);
                String text = save.group(2).trim();
                ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putString(name, text).apply();
                return "Template '" + name + "' saved, Sir.";
            }
            Matcher send = Pattern.compile("^(?:send|use|show)(?: the)? ['\"]?([a-z0-9 _-]+?)['\"]? template$", Pattern.CASE_INSENSITIVE).matcher(c);
            if (!send.find()) send = Pattern.compile("^(?:send|use) template ['\"]?([a-z0-9 _-]+?)['\"]?$", Pattern.CASE_INSENSITIVE).matcher(c);
            if (send.find()) {
                String name = send.group(1).trim().toLowerCase(Locale.ROOT);
                String text = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).getString(name, null);
                if (text == null) return "Template '" + name + "' not found, Sir.";
                // "send ..." tries to paste/type it into current field; "show/use" just returns it
                if (lc.startsWith("send")) {
                    ScreenVision.typeTextUnicode(ctx, text);
                    return "Sent template '" + name + "': " + text;
                }
                return "Template '" + name + "': " + text;
            }
            if (lc.startsWith("delete template ")) {
                String name = c.substring("delete template ".length()).trim().toLowerCase(Locale.ROOT);
                SharedPreferences sp = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE);
                if (!sp.contains(name)) return "Template '" + name + "' not found, Sir.";
                sp.edit().remove(name).apply();
                return "Template '" + name + "' deleted, Sir.";
            }
        } catch (Throwable t) {
            return "Template command failed: " + t.getMessage();
        }
        return null;
    }
}
