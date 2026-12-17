package com.papyjarvis.al;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class PluginEngine {

    private static final String PREF_NAME = "papy_plugins";
    private static final String KEY_LINES = "lines";
    private static final int MAX_PLUGINS = 50;

    private PluginEngine() {}

    private static SharedPreferences prefs(Context ctx) {
        return ctx.getApplicationContext().getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
    }

    public static String getPlugins(Context ctx) {
        try {
            if (ctx == null) return "";
            String raw = prefs(ctx).getString(KEY_LINES, "");
            return raw == null ? "" : raw;
        } catch (Throwable t) {
            return "";
        }
    }

    private static boolean isDangerous(String command) {
        if (command == null) return true;
        String c = command.toLowerCase(Locale.ROOT);
        return c.contains("rm -rf /")
                || c.contains("reboot")
                || c.contains("factory")
                || c.contains("wipe")
                || c.contains("dd if=");
    }

    private static String sanitizeField(String s) {
        if (s == null) return "";
        // keep storage compact and single-line; strip newlines and pipes inside fields
        String v = s.replace('\n', ' ').replace('\r', ' ').trim();
        return v.replace("|", " ").trim();
    }

    public static boolean addPlugin(Context ctx, String trigger, String command) {
        try {
            if (ctx == null) return false;
            String t = sanitizeField(trigger);
            String c = sanitizeField(command);
            if (t.isEmpty() || c.isEmpty()) return false;
            if (isDangerous(c)) return false;

            List<String[]> entries = parse(getPlugins(ctx));
            // replace existing same trigger (case-insensitive)
            List<String[]> out = new ArrayList<String[]>();
            String tLower = t.toLowerCase(Locale.ROOT);
            boolean replaced = false;
            for (String[] e : entries) {
                if (e[0].toLowerCase(Locale.ROOT).equals(tLower)) {
                    if (!replaced) {
                        out.add(new String[]{t, c});
                        replaced = true;
                    }
                    // drop duplicates of same trigger
                } else {
                    out.add(e);
                }
            }
            if (!replaced) {
                if (entries.size() >= MAX_PLUGINS) return false;
                out.add(new String[]{t, c});
            }
            return save(ctx, out);
        } catch (Throwable t) {
            return false;
        }
    }

    public static boolean removePlugin(Context ctx, String trigger) {
        try {
            if (ctx == null) return false;
            String t = sanitizeField(trigger);
            if (t.isEmpty()) return false;
            String tLower = t.toLowerCase(Locale.ROOT);
            List<String[]> entries = parse(getPlugins(ctx));
            List<String[]> out = new ArrayList<String[]>();
            boolean removed = false;
            for (String[] e : entries) {
                if (e[0].toLowerCase(Locale.ROOT).equals(tLower)) {
                    removed = true;
                } else {
                    out.add(e);
                }
            }
            if (!removed) return false;
            return save(ctx, out);
        } catch (Throwable t) {
            return false;
        }
    }

    public static String listPlugins(Context ctx) {
        try {
            List<String[]> entries = parse(getPlugins(ctx));
            if (entries.isEmpty()) return "No plugins defined.";
            StringBuilder sb = new StringBuilder();
            int i = 1;
            for (String[] e : entries) {
                sb.append(i++).append(". ").append(e[0]).append(" -> ").append(e[1]).append("\n");
            }
            return sb.toString().trim();
        } catch (Throwable t) {
            return "No plugins defined.";
        }
    }

    /**
     * Matches spoken command against plugin triggers (case-insensitive, equals or contains).
     * Returns null when no plugin matches or spoken is empty. Otherwise runs the mapped
     * command via RootShell.exec and returns a human-readable result.
     */
    public static String handleCommand(Context ctx, String spoken) {
        try {
            if (ctx == null) return null;
            if (spoken == null) return null;
            String s = spoken.trim();
            if (s.isEmpty()) return null;
            String sLower = s.toLowerCase(Locale.ROOT);

            List<String[]> entries = parse(getPlugins(ctx));
            if (entries.isEmpty()) return null;

            // Prefer exact (equals) match first, then contains match.
            String[] exact = null;
            String[] contains = null;
            for (String[] e : entries) {
                String trigLower = e[0].toLowerCase(Locale.ROOT);
                if (sLower.equals(trigLower)) {
                    exact = e;
                    break;
                }
                if (contains == null && (sLower.contains(trigLower) || trigLower.contains(sLower))) {
                    contains = e;
                }
            }
            String[] match = exact != null ? exact : contains;
            if (match == null) return null;

            String trigger = match[0];
            String command = match[1];
            if (command == null || command.trim().isEmpty()) {
                return "Plugin '" + trigger + "' has no command.";
            }
            if (isDangerous(command)) {
                return "Plugin '" + trigger + "' blocked: command refused for safety.";
            }

            RootShell.ExecResult res = RootShell.exec(command, 10000);
            StringBuilder sb = new StringBuilder();
            sb.append("Plugin: ").append(trigger).append("\n");
            sb.append("Command: ").append(command).append("\n");
            sb.append("Exit: ").append(res != null ? res.exitCode : -1).append("\n");
            String out = (res != null) ? res.combined() : "";
            if (out == null || out.trim().isEmpty()) {
                sb.append("Output: (none)");
            } else {
                sb.append("Output:\n").append(trimOutput(out));
            }
            return sb.toString();
        } catch (Throwable t) {
            return "Plugin error: " + safeMsg(t);
        }
    }

    private static String trimOutput(String out) {
        if (out == null) return "";
        String s = out.trim();
        int max = 4000;
        if (s.length() > max) {
            return s.substring(0, max) + "\n...[truncated]";
        }
        return s;
    }

    private static String safeMsg(Throwable t) {
        if (t == null) return "unknown";
        String m = t.getMessage();
        if (m == null || m.trim().isEmpty()) return t.getClass().getSimpleName();
        return m;
    }

    private static boolean save(Context ctx, List<String[]> entries) {
        try {
            StringBuilder sb = new StringBuilder();
            int count = 0;
            for (String[] e : entries) {
                if (e == null || e.length < 2) continue;
                String t = sanitizeField(e[0]);
                String c = sanitizeField(e[1]);
                if (t.isEmpty() || c.isEmpty()) continue;
                if (count > 0) sb.append('\n');
                sb.append(t).append('|').append(c);
                count++;
                if (count >= MAX_PLUGINS) break;
            }
            prefs(ctx).edit().putString(KEY_LINES, sb.toString()).apply();
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    private static List<String[]> parse(String raw) {
        List<String[]> out = new ArrayList<String[]>();
        if (raw == null) return out;
        String s = raw.trim();
        if (s.isEmpty()) return out;
        String[] lines = s.split("\n");
        for (String line : lines) {
            if (line == null) continue;
            String ln = line.trim();
            if (ln.isEmpty()) continue;
            int sep = ln.indexOf('|');
            if (sep <= 0) continue;
            String trigger = ln.substring(0, sep).trim();
            String command = ln.substring(sep + 1).trim();
            if (trigger.isEmpty() || command.isEmpty()) continue;
            out.add(new String[]{trigger, command});
            if (out.size() >= MAX_PLUGINS) break;
        }
        return out;
    }
}
