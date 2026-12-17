package com.papyjarvis.al;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * RoutineEngine: multi-step named routines for PapyJARVIS.
 * Stored in private SharedPreferences "papy_routines" as "name=cmd1;cmd2;cmd3" lines.
 */
public final class RoutineEngine {

    private static final String PREF = "papy_routines";
    private static final String KEY_ROUTINES = "routines";
    private static final int MAX_ROUTINES = 30;

    private RoutineEngine() {}

    public static String handleCommand(Context ctx, String cmd) {
        if (ctx == null || cmd == null) return null;
        String c = cmd.trim();
        if (c.isEmpty()) return null;
        String lc = c.toLowerCase(Locale.US);
        try {
            if (lc.equals("list routines") || lc.equals("show routines") || lc.equals("routines") || lc.equals("what routines do i have")) {
                String list = listRoutines(ctx);
                return list.isEmpty() ? "No routines saved. Create one with: \"create routine morning: note: wake up; list memories\"." : "Routines:\n" + list;
            }
            Matcher del = Pattern.compile("(?i)^\\s*(?:delete|remove)\\s+routine\\s+(.+?)\\s*$").matcher(c);
            if (del.find()) {
                String name = normalizeName(del.group(1));
                if (name.isEmpty()) return "Which routine should I delete?";
                return deleteRoutine(ctx, name) ? "Deleted routine \"" + name + "\"." : "No routine named \"" + name + "\" found.";
            }
            Matcher create = Pattern.compile("(?i)^\\s*create\\s+routine\\s+([^:]+?)\\s*:\\s*(.+)$").matcher(c);
            if (create.find()) {
                String name = normalizeName(create.group(1));
                String stepsRaw = create.group(2).trim();
                if (name.isEmpty()) return "Routine name is missing.";
                List<String> steps = parseSteps(stepsRaw);
                if (steps.isEmpty()) return "Give at least one valid step after the colon, separated by ';'.";
                for (String s : steps) { String bad = unsafeReason(s); if (bad != null) return "Routine rejected: step \"" + s + "\" is not allowed (" + bad + ")."; }
                boolean ok = createRoutine(ctx, name, joinSteps(steps));
                return ok ? "Routine \"" + name + "\" saved with " + steps.size() + " step(s)." : "Could not save routine (limit " + MAX_ROUTINES + " reached or invalid name).";
            }
            Matcher run = Pattern.compile("(?i)^\\s*run\\s+routine\\s+(.+?)\\s*$").matcher(c);
            if (run.find()) {
                String name = normalizeName(run.group(1));
                return name.isEmpty() ? "Which routine should I run?" : runRoutineByName(ctx, name);
            }
            if (lc.equals("good night") || lc.equals("goodnight") || lc.equals("good night routine") || lc.equals("run good night")) return runGoodNight(ctx);
            if (lc.equals("good morning") || lc.equals("good morning routine") || lc.equals("morning routine") || lc.equals("run good morning")) return runGoodMorning(ctx);
        } catch (Throwable t) {
            return "Routine error: " + safeMsg(t);
        }
        return null;
    }

    public static String listRoutines(Context ctx) {
        if (ctx == null) return "";
        try {
            Map<String, String> map = loadMap(ctx);
            if (map.isEmpty()) return "";
            StringBuilder sb = new StringBuilder();
            for (Map.Entry<String, String> e : map.entrySet()) {
                if (sb.length() > 0) sb.append('\n');
                sb.append("- ").append(e.getKey()).append(" (").append(countSteps(e.getValue())).append(" step(s)): ").append(e.getValue());
            }
            return sb.toString();
        } catch (Throwable t) { return ""; }
    }

    public static boolean createRoutine(Context ctx, String name, String steps) {
        if (ctx == null) return false;
        try {
            String n = normalizeName(name);
            List<String> clean = parseSteps(steps);
            if (n.isEmpty() || clean.isEmpty()) return false;
            for (String s : clean) if (unsafeReason(s) != null) return false;
            Map<String, String> map = loadMap(ctx);
            String existing = findKeyIgnoreCase(map, n);
            if (existing != null) map.remove(existing);
            else if (map.size() >= MAX_ROUTINES) return false;
            map.put(n, joinSteps(clean));
            saveMap(ctx, map);
            return true;
        } catch (Throwable t) { return false; }
    }

    public static boolean deleteRoutine(Context ctx, String name) {
        if (ctx == null) return false;
        try {
            String n = normalizeName(name);
            Map<String, String> map = loadMap(ctx);
            String existing = findKeyIgnoreCase(map, n);
            if (n.isEmpty() || existing == null) return false;
            map.remove(existing);
            saveMap(ctx, map);
            return true;
        } catch (Throwable t) { return false; }
    }

    private static String runGoodNight(Context ctx) {
        StringBuilder sb = new StringBuilder();
        sb.append("Good night routine:\n");
        // 1) Lights off via SmartHomeBridge if configured
        try {
            if (SmartHomeBridge.isConfigured(ctx)) {
                sb.append("1. Lights off: ").append(oneLine(SmartHomeBridge.callService(ctx, "light", "turn_off", "all"))).append('\n');
            } else {
                sb.append("1. Lights off: skipped (Home Assistant not configured).\n");
            }
        } catch (Throwable t) { sb.append("1. Lights off: error ").append(safeMsg(t)).append('\n'); }
        // 2) Lock/sleep screen
        try {
            RootShell.ExecResult r = RootShell.exec("input keyevent 223", 4000); // KEYCODE_SLEEP
            if (r == null || r.exitCode != 0) r = RootShell.exec("input keyevent 26", 4000); // POWER fallback
            sb.append("2. Lock screen: ").append(summarizeExec(r)).append('\n');
        } catch (Throwable t) { sb.append("2. Lock screen: error ").append(safeMsg(t)).append('\n'); }
        // 3) Silence ringer/media
        try {
            RootShell.ExecResult r = RootShell.exec("cmd media_session volume --stream 3 --set 0", 4000);
            if (r == null || r.exitCode != 0) r = RootShell.exec("service call audio 7 i32 3 i32 0 i32 1", 4000);
            sb.append("3. Silence volume: ").append(summarizeExec(r)).append('\n');
        } catch (Throwable t) { sb.append("3. Silence volume: error ").append(safeMsg(t)).append('\n'); }
        // 4) Journal note
        try {
            sb.append("4. Journal: ").append(oneLine(Journal.addNote(ctx, "Good night routine executed. Sleep well.")));
        } catch (Throwable t) { sb.append("4. Journal: error ").append(safeMsg(t)); }
        return sb.toString();
    }

    private static String runGoodMorning(Context ctx) {
        StringBuilder sb = new StringBuilder();
        sb.append("Good morning routine:\n");
        try {
            RootShell.ExecResult r = RootShell.exec("input keyevent 224", 4000); // WAKEUP
            if (r == null || r.exitCode != 0) r = RootShell.exec("input keyevent 82", 4000);
            sb.append("1. Wake screen: ").append(summarizeExec(r)).append('\n');
        } catch (Throwable t) { sb.append("1. Wake screen: error ").append(safeMsg(t)).append('\n'); }
        try {
            RootShell.ExecResult r = RootShell.exec("cmd media_session volume --stream 3 --set 6", 4000);
            sb.append("2. Volume restore: ").append(summarizeExec(r)).append('\n');
        } catch (Throwable t) { sb.append("2. Volume restore: error ").append(safeMsg(t)).append('\n'); }
        try {
            if (SmartHomeBridge.isConfigured(ctx)) {
                sb.append("3. Lights on: ").append(oneLine(SmartHomeBridge.callService(ctx, "light", "turn_on", "all"))).append('\n');
            } else {
                sb.append("3. Lights on: skipped (Home Assistant not configured).\n");
            }
        } catch (Throwable t) { sb.append("3. Lights on: error ").append(safeMsg(t)).append('\n'); }
        try { sb.append("4. Journal: ").append(oneLine(Journal.addNote(ctx, "Good morning routine executed."))); }
        catch (Throwable t) { sb.append("4. Journal: error ").append(safeMsg(t)); }
        return sb.toString();
    }

    private static String runRoutineByName(Context ctx, String name) {
        Map<String, String> map = loadMap(ctx);
        String real = findKeyIgnoreCase(map, name);
        if (real == null) {
            if ("good night".equals(name) || "goodnight".equals(name)) return runGoodNight(ctx);
            if ("good morning".equals(name) || "morning".equals(name)) return runGoodMorning(ctx);
            return "No routine named \"" + name + "\". Use \"list routines\" to see available ones.";
        }
        List<String> steps = parseSteps(map.get(real));
        if (steps.isEmpty()) return "Routine \"" + real + "\" has no steps.";
        StringBuilder sb = new StringBuilder();
        sb.append("Running routine \"").append(real).append("\":\n");
        int i = 0;
        for (String step : steps) {
            i++;
            String bad = unsafeReason(step);
            if (bad != null) { sb.append(i).append(". ").append(step).append(" -> BLOCKED (").append(bad).append(")\n"); continue; }
            sb.append(i).append(". ").append(step).append(" -> ").append(oneLine(executeStep(ctx, step))).append('\n');
        }
        String out = sb.toString();
        return out.endsWith("\n") ? out.substring(0, out.length() - 1) : out;
    }

    private static String executeStep(Context ctx, String step) {
        String s = step.trim();
        String lc = s.toLowerCase(Locale.US);
        try {
            if (lc.startsWith("shell:")) {
                String cmd = s.substring(6).trim();
                String bad = unsafeReason(cmd);
                return bad != null ? "BLOCKED (" + bad + ")" : summarizeExec(RootShell.exec(cmd, 8000));
            }
            if (lc.startsWith("note:") || lc.startsWith("journal:") || lc.startsWith("memo:")) {
                return Journal.addNote(ctx, s.substring(s.indexOf(':') + 1).trim());
            }
            if (lc.startsWith("remember ")) {
                String r = MemoryPlus.handleCommand(ctx, s);
                return r != null ? r : "Memory command not handled.";
            }
            if (lc.equals("lights off") || lc.equals("turn lights off")) {
                return SmartHomeBridge.isConfigured(ctx) ? SmartHomeBridge.callService(ctx, "light", "turn_off", "all") : "Home Assistant not configured.";
            }
            if (lc.equals("lights on") || lc.equals("turn lights on")) {
                return SmartHomeBridge.isConfigured(ctx) ? SmartHomeBridge.callService(ctx, "light", "turn_on", "all") : "Home Assistant not configured.";
            }
            Matcher wait = Pattern.compile("(?i)^wait\\s+(\\d{1,2})\\s*(s|sec|secs|seconds)?$").matcher(s);
            if (wait.find()) {
                int secs = safeInt(wait.group(1), 1);
                if (secs > 10) secs = 10;
                try { Thread.sleep(secs * 1000L); } catch (InterruptedException ignored) { Thread.currentThread().interrupt(); }
                return "waited " + secs + "s";
            }
            String mem = MemoryPlus.handleCommand(ctx, s);
            if (mem != null) return mem;
            String jr = Journal.handleCommand(ctx, s);
            if (jr != null) return jr;
            return "skipped (unknown step; prefix shell commands with 'shell:')";
        } catch (Throwable t) { return "error: " + safeMsg(t); }
    }

    private static Map<String, String> loadMap(Context ctx) {
        LinkedHashMap<String, String> map = new LinkedHashMap<String, String>();
        try {
            SharedPreferences sp = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE);
            String raw = sp.getString(KEY_ROUTINES, "");
            if (raw == null || raw.isEmpty()) return map;
            for (String line : raw.split("\n")) {
                if (line == null) continue;
                String t = line.trim();
                int eq = t.indexOf('=');
                if (eq <= 0) continue;
                String name = normalizeName(t.substring(0, eq));
                String steps = t.substring(eq + 1).trim();
                if (!name.isEmpty() && !steps.isEmpty()) map.put(name, steps);
            }
        } catch (Throwable ignored) {}
        return map;
    }

    private static void saveMap(Context ctx, Map<String, String> map) {
        try {
            StringBuilder sb = new StringBuilder();
            for (Map.Entry<String, String> e : map.entrySet()) {
                String n = normalizeName(e.getKey());
                String v = joinSteps(parseSteps(e.getValue()));
                if (n.isEmpty() || v.isEmpty()) continue;
                if (sb.length() > 0) sb.append('\n');
                sb.append(n).append('=').append(v);
            }
            SharedPreferences sp = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE);
            sp.edit().putString(KEY_ROUTINES, sb.toString()).apply();
        } catch (Throwable ignored) {}
    }

    private static String findKeyIgnoreCase(Map<String, String> map, String key) {
        if (key == null) return null;
        String needle = key.toLowerCase(Locale.US).trim();
        for (String k : map.keySet()) if (k.toLowerCase(Locale.US).equals(needle)) return k;
        return null;
    }

    private static String normalizeName(String s) {
        if (s == null) return "";
        String t = s.trim().toLowerCase(Locale.US).replaceAll("[\\r\\n\\t=]+", " ").replaceAll("\\s+", " ").trim();
        t = t.replaceAll("^[^a-z0-9]+|[^a-z0-9]+$", "");
        return t.length() > 40 ? t.substring(0, 40).trim() : t;
    }

    private static List<String> parseSteps(String raw) {
        List<String> out = new ArrayList<String>();
        if (raw == null) return out;
        for (String p : raw.replace('\n', ';').replace('\r', ' ').split(";")) {
            String step = p == null ? "" : p.trim().replaceAll("\\s+", " ");
            if (!step.isEmpty()) out.add(step);
        }
        return out;
    }

    private static String joinSteps(List<String> steps) {
        StringBuilder sb = new StringBuilder();
        for (String s : steps) {
            if (s == null || s.trim().isEmpty()) continue;
            if (sb.length() > 0) sb.append(';');
            sb.append(s.trim());
        }
        return sb.toString();
    }

    private static int countSteps(String steps) { return parseSteps(steps).size(); }

    private static String unsafeReason(String step) {
        if (step == null) return "empty";
        String lc = step.toLowerCase(Locale.US);
        if (lc.contains("rm -rf /") || lc.contains("rm -fr /")) return "destructive delete";
        if (lc.contains("reboot")) return "reboot";
        if (lc.contains("factory")) return "factory reset";
        if (lc.contains("wipe")) return "wipe";
        if (lc.contains("dd if=")) return "raw disk write";
        if (lc.contains("mkfs") || lc.contains("format") || lc.contains("> /dev/block") || lc.contains("flash")) return "dangerous disk op";
        return null;
    }

    private static String summarizeExec(RootShell.ExecResult r) {
        if (r == null) return "no result";
        if (r.exitCode == 0) {
            String out = r.stdout == null ? "" : r.stdout.trim();
            return out.isEmpty() ? "ok" : "ok: " + truncate(out, 120);
        }
        String msg = (r.stderr != null && !r.stderr.trim().isEmpty()) ? r.stderr.trim() : (r.stdout == null ? "" : r.stdout.trim());
        if (msg.isEmpty()) msg = "exit " + r.exitCode;
        return "failed (" + r.exitCode + "): " + truncate(msg, 120);
    }

    private static String oneLine(String s) {
        if (s == null) return "";
        String t = s.replace('\n', ' ').replace('\r', ' ').trim();
        return truncate(t, 200);
    }

    private static String truncate(String s, int max) {
        if (s == null) return "";
        return s.length() <= max ? s : s.substring(0, max) + "...";
    }

    private static int safeInt(String s, int def) {
        try { return Integer.parseInt(s.trim()); } catch (Throwable t) { return def; }
    }

    private static String safeMsg(Throwable t) {
        if (t == null) return "unknown";
        String m = t.getMessage();
        return (m == null || m.trim().isEmpty()) ? t.getClass().getSimpleName() : m.trim();
    }
}
