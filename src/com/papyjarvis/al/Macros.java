package com.papyjarvis.al;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Simple named tap/swipe/key macros (recorded as commands). */
public final class Macros {
    private static final String PREF = "papy_macros";

    private Macros() {}

    public static String handleCommand(Context ctx, String cmd) {
        if (ctx == null || cmd == null) return null;
        String c = cmd.trim();
        String lc = c.toLowerCase(Locale.ROOT);
        try {
            // Touch-record: "record macro touch <name> for 5 seconds" (best-effort via getevent; needs shell/root)
            Matcher recTouch = Pattern.compile("^(?:record|capture) macro touch ([a-z0-9 _-]+?)(?:\\s+for\\s+(\\d+)\\s*(?:seconds|sec|s))?$", Pattern.CASE_INSENSITIVE).matcher(c);
            if (recTouch.find()) {
                String name = sanitizeName(recTouch.group(1));
                int sec = recTouch.group(2) != null ? Integer.parseInt(recTouch.group(2)) : 5;
                sec = Math.max(2, Math.min(sec, 15));
                return recordTouchMacro(ctx, name, sec);
            }
            // "record macro checkin: tap 500 1200; wait 500; tap 500 1400"
            Matcher rec = Pattern.compile("^(?:record|save) macro ([a-z0-9 _-]+)\\s*[:=]\\s*(.+)$", Pattern.CASE_INSENSITIVE).matcher(c);
            if (rec.find()) {
                String name = sanitizeName(rec.group(1));
                String steps = rec.group(2).trim();
                if (name.isEmpty() || steps.isEmpty()) return "Macro name or steps missing, Sir.";
                ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putString(name, steps).apply();
                return "Macro '" + name + "' saved, Sir.";
            }
            if (lc.startsWith("run macro ")) {
                String name = sanitizeName(c.substring("run macro ".length()));
                String steps = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).getString(name, null);
                if (steps == null) return "Macro '" + name + "' not found, Sir.";
                return runSteps(ctx, name, steps);
            }
            if (lc.equals("list macros") || lc.equals("show macros")) {
                SharedPreferences sp = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE);
                if (sp.getAll().isEmpty()) return "No macros saved, Sir.";
                StringBuilder sb = new StringBuilder("Macros:\n");
                for (String k : sp.getAll().keySet()) sb.append("- ").append(k).append(": ").append(sp.getString(k, "")).append('\n');
                return sb.toString().trim();
            }
            if (lc.startsWith("delete macro ")) {
                String name = sanitizeName(c.substring("delete macro ".length()));
                SharedPreferences sp = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE);
                if (!sp.contains(name)) return "Macro '" + name + "' not found, Sir.";
                sp.edit().remove(name).apply();
                return "Macro '" + name + "' deleted, Sir.";
            }
            if (lc.startsWith("show macro ")) {
                String name = sanitizeName(c.substring("show macro ".length()));
                String steps = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).getString(name, null);
                if (steps == null) return "Macro '" + name + "' not found, Sir.";
                return "Macro '" + name + "': " + steps;
            }
        } catch (Throwable t) {
            return "Macro failed: " + t.getMessage();
        }
        return null;
    }

    private static String runSteps(Context ctx, String name, String steps) {
        String[] parts = steps.split(";");
        int ok = 0;
        for (String raw : parts) {
            String s = raw.trim();
            if (s.isEmpty()) continue;
            String sl = s.toLowerCase(Locale.ROOT);
            try {
                if (sl.startsWith("tap ")) {
                    String[] a = sl.split("\\s+");
                    if (a.length >= 3) RootShell.exec("input tap " + a[1] + " " + a[2], 3000);
                } else if (sl.startsWith("swipe ")) {
                    String[] a = sl.split("\\s+");
                    if (a.length >= 5) RootShell.exec("input swipe " + a[1] + " " + a[2] + " " + a[3] + " " + a[4] + (a.length >= 6 ? " " + a[5] : ""), 4000);
                } else if (sl.startsWith("key ")) {
                    String[] a = sl.split("\\s+");
                    if (a.length >= 2) RootShell.exec("input keyevent " + a[1], 2000);
                } else if (sl.startsWith("type ")) {
                    String text = s.substring(5);
                    ScreenVision.typeTextUnicode(ctx, text);
                } else if (sl.startsWith("wait ")) {
                    long ms = Long.parseLong(sl.split("\\s+")[1]);
                    Thread.sleep(Math.max(0, Math.min(ms, 10000)));
                } else if (sl.startsWith("open ")) {
                    // delegate to OpenByVoice
                    OpenByVoice.handleCommand(ctx, s);
                } else {
                    // try as shell command
                    RootShell.exec(s, 5000);
                }
                ok++;
            } catch (Throwable ignored) {}
        }
        return "Macro '" + name + "' ran (" + ok + " steps), Sir.";
    }

    private static String recordTouchMacro(Context ctx, String name, int sec) {
        if (name.isEmpty()) return "Give the macro a name, Sir.";
        try {
            // Best-effort: capture touch events with getevent -lt; parse simple tap positions.
            RootShell.ExecResult r = RootShell.exec("timeout " + sec + " getevent -lt 2>/dev/null", (sec + 3) * 1000L);
            String out = r.stdout == null ? "" : r.stdout;
            if (out.trim().isEmpty()) {
                return "Couldn't record touches (no getevent output). Save steps manually: 'record macro " + name + ": tap X Y; wait 500; tap X Y'.";
            }
            // Parse ABS_MT_POSITION_X/Y or ABS_X/Y pairs
            java.util.ArrayList<int[]> points = new java.util.ArrayList<int[]>();
            Integer x = null, y = null;
            boolean tracking = false;
            String[] lines = out.split("\\n");
            for (String line : lines) {
                String l = line.trim();
                if (l.contains("ABS_MT_TRACKING_ID")) {
                    String hex = lastHex(l);
                    if (hex != null) {
                        long id = parseHex(hex);
                        if (id == 0xffffffffL || id < 0) { // up
                            if (x != null && y != null) { points.add(new int[]{x, y}); }
                            x = null; y = null; tracking = false;
                        } else {
                            tracking = true;
                        }
                    }
                } else if (l.contains("ABS_MT_POSITION_X") || l.contains("ABS_X")) {
                    String hex = lastHex(l);
                    if (hex != null) x = (int) parseHex(hex);
                } else if (l.contains("ABS_MT_POSITION_Y") || l.contains("ABS_Y")) {
                    String hex = lastHex(l);
                    if (hex != null) y = (int) parseHex(hex);
                } else if (l.contains("BTN_TOUCH") && l.contains("UP")) {
                    if (x != null && y != null) { points.add(new int[]{x, y}); }
                    x = null; y = null;
                }
            }
            if (x != null && y != null) points.add(new int[]{x, y});
            if (points.isEmpty()) {
                return "No tap positions detected. Save manually: 'record macro " + name + ": tap X Y; wait 500'.";
            }
            StringBuilder steps = new StringBuilder();
            for (int i = 0; i < points.size(); i++) {
                if (i > 0) steps.append("; wait 400; ");
                int[] pt = points.get(i);
                steps.append("tap ").append(pt[0]).append(" ").append(pt[1]);
            }
            ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putString(name, steps.toString()).apply();
            return "Macro '" + name + "' recorded (" + points.size() + " taps): " + steps + ". Say 'run macro " + name + "'.";
        } catch (Throwable t) {
            return "Touch macro recording failed: " + t.getMessage();
        }
    }

    private static String lastHex(String l) {
        try {
            String[] parts = l.trim().split("\\s+");
            if (parts.length == 0) return null;
            String last = parts[parts.length - 1];
            if (last.startsWith("0x") || last.startsWith("0X")) return last.substring(2);
            // sometimes hex without 0x
            if (last.matches("[0-9a-fA-F]+") && l.contains("ABS_") || l.contains("BTN_") || l.contains("TRACKING")) return last;
            return null;
        } catch (Throwable t) { return null; }
    }
    private static long parseHex(String hex) {
        try { return Long.parseLong(hex, 16); } catch (Throwable t) { return -1; }
    }

    private static String sanitizeName(String n) {
        if (n == null) return "";
        String s = n.trim().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9 _-]", "").trim();
        return s;
    }
}
