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
 * Memory+ : small on-device fact store for PapyJARVIS.
 * Facts are stored as "key=value" lines in private SharedPreferences "papy_memoryplus".
 * No personal data is written to Logcat.
 */
public final class MemoryPlus {

    private static final String PREF = "papy_memoryplus";
    private static final String KEY_FACTS = "facts";
    private static final int MAX_FACTS = 100;

    private MemoryPlus() {}

    public static String handleCommand(Context ctx, String cmd) {
        if (ctx == null || cmd == null) return null;
        String c = cmd.trim();
        if (c.isEmpty()) return null;
        String lc = c.toLowerCase(Locale.US);

        try {
            // forget everything
            if (lc.equals("forget everything you know")
                    || lc.equals("forget everything")
                    || lc.equals("clear memories")
                    || lc.equals("clear memory")
                    || lc.equals("wipe memories")) {
                clear(ctx);
                return "Memory cleared. I no longer keep any saved facts.";
            }

            // forget X
            Matcher forget = Pattern.compile("(?i)^\\s*(?:forget|delete\\s+memory|remove\\s+memory)\\s+(?:about\\s+)?(.+?)\\s*$").matcher(c);
            if (forget.find() && !lc.startsWith("forget everything")) {
                String key = normalizeKey(forget.group(1));
                if (key.isEmpty()) return "Tell me what to forget, e.g. \"forget my favorite color\".";
                boolean removed = removeFact(ctx, key);
                return removed ? "Forgot: " + key + "." : "I don't have a memory for \"" + key + "\".";
            }

            // what do you know about X
            Matcher know = Pattern.compile("(?i)^\\s*(?:what\\s+do\\s+you\\s+know\\s+about|what\\s+do\\s+you\\s+remember\\s+about|recall)\\s+(.+?)\\s*[?!.]*\\s*$").matcher(c);
            if (know.find()) {
                String key = normalizeKey(know.group(1));
                if (key.isEmpty()) return "Ask me about something specific, e.g. \"what do you know about my name\".";
                String val = getFact(ctx, key);
                if (val != null) return key + " = " + val;
                // fuzzy: return any fact whose key contains the query
                List<String> matches = searchFacts(ctx, key);
                if (matches.isEmpty()) return "I don't know anything about \"" + key + "\" yet.";
                return "Here's what I know about \"" + key + "\":\n" + joinLines(matches);
            }

            // list memories
            if (lc.equals("list memories") || lc.equals("show memories")
                    || lc.equals("what do you remember") || lc.equals("what do you know")
                    || lc.equals("my memories")) {
                String list = listFacts(ctx);
                if (list.isEmpty()) return "No memories saved yet. Say \"remember that my name is Alex\" to teach me.";
                return "Memories (" + countFacts(ctx) + "):\n" + list;
            }

            // remember that X is Y / remember X is Y
            Matcher remIs = Pattern.compile("(?i)^\\s*remember\\s+(?:that\\s+)?(.+?)\\s+is\\s+(.+?)\\s*[.]*\\s*$").matcher(c);
            if (remIs.find()) {
                String key = normalizeKey(remIs.group(1));
                String value = cleanValue(remIs.group(2));
                if (key.isEmpty() || value.isEmpty()) return "I couldn't parse that. Try: \"remember that my name is Alex\".";
                putFact(ctx, key, value);
                return "Got it. I'll remember " + key + " = " + value + ".";
            }

            // remember X: Y
            Matcher remColon = Pattern.compile("(?i)^\\s*remember\\s+(?:that\\s+)?([^:]{1,80})\\s*:\\s*(.+?)\\s*$").matcher(c);
            if (remColon.find()) {
                String key = normalizeKey(remColon.group(1));
                String value = cleanValue(remColon.group(2));
                if (key.isEmpty() || value.isEmpty()) return "I couldn't parse that. Try: \"remember favorite color: blue\".";
                putFact(ctx, key, value);
                return "Got it. I'll remember " + key + " = " + value + ".";
            }

            // generic "remember ..." as a note-like fact
            Matcher remGeneric = Pattern.compile("(?i)^\\s*remember\\s+(?:that\\s+)?(.+?)\\s*$").matcher(c);
            if (remGeneric.find()) {
                String payload = remGeneric.group(1).trim();
                if (payload.isEmpty()) return "Tell me what to remember.";
                // if it looks like "X = Y" handle it
                int eq = payload.indexOf('=');
                if (eq > 0 && eq < payload.length() - 1) {
                    String key = normalizeKey(payload.substring(0, eq));
                    String value = cleanValue(payload.substring(eq + 1));
                    if (!key.isEmpty() && !value.isEmpty()) {
                        putFact(ctx, key, value);
                        return "Got it. I'll remember " + key + " = " + value + ".";
                    }
                }
                // store as a freeform note keyed by a short slug
                String key = slugFromText(payload);
                putFact(ctx, key, cleanValue(payload));
                return "Remembered: " + cleanValue(payload);
            }
        } catch (Throwable t) {
            return "Memory error: " + safeMsg(t);
        }
        return null;
    }

    /**
     * Extracts simple personal facts from a user/assistant exchange and stores them.
     * Safe, best-effort; never logs content.
     */
    public static void learn(Context ctx, String userText, String assistantReply) {
        if (ctx == null || userText == null) return;
        try {
            String u = userText.trim();
            if (u.isEmpty()) return;
            // my name is X
            Matcher mName = Pattern.compile("(?i)\\bmy\\s+name\\s+is\\s+([A-Za-z][A-Za-z .'-]{1,40})").matcher(u);
            if (mName.find()) putFact(ctx, "my name", cleanValue(mName.group(1)));
            // call me X
            Matcher mCall = Pattern.compile("(?i)\\bcall\\s+me\\s+([A-Za-z][A-Za-z .'-]{1,40})").matcher(u);
            if (mCall.find()) putFact(ctx, "my name", cleanValue(mCall.group(1)));
            // I like/love/prefer X
            Matcher mLike = Pattern.compile("(?i)\\bI\\s+(?:like|love|prefer|enjoy)\\s+([^.!?]{2,60})").matcher(u);
            if (mLike.find()) {
                String v = cleanValue(mLike.group(1));
                if (!v.isEmpty()) putFact(ctx, "likes: " + slugFromText(v), v);
            }
            // my X is Y
            Matcher mMy = Pattern.compile("(?i)\\bmy\\s+([a-z][a-z ]{1,30})\\s+is\\s+([^.!?]{1,60})").matcher(u);
            if (mMy.find()) {
                String key = normalizeKey("my " + mMy.group(1));
                String val = cleanValue(mMy.group(2));
                // avoid capturing overly generic or long stuff
                if (!key.isEmpty() && !val.isEmpty() && !key.equals("my name")) {
                    putFact(ctx, key, val);
                }
            }
            // I live in / I'm from X
            Matcher mLive = Pattern.compile("(?i)\\bI\\s+(?:live\\s+in|am\\s+from|come\\s+from)\\s+([^.!?]{2,60})").matcher(u);
            if (mLive.find()) putFact(ctx, "my location", cleanValue(mLive.group(1)));
        } catch (Throwable ignored) {
            // never leak to logcat
        }
    }

    public static String listFacts(Context ctx) {
        if (ctx == null) return "";
        try {
            Map<String, String> map = loadMap(ctx);
            if (map.isEmpty()) return "";
            StringBuilder sb = new StringBuilder();
            for (Map.Entry<String, String> e : map.entrySet()) {
                if (sb.length() > 0) sb.append('\n');
                sb.append("- ").append(e.getKey()).append(": ").append(e.getValue());
            }
            return sb.toString();
        } catch (Throwable t) {
            return "";
        }
    }

    public static void clear(Context ctx) {
        if (ctx == null) return;
        try {
            SharedPreferences sp = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE);
            sp.edit().putString(KEY_FACTS, "").apply();
        } catch (Throwable ignored) {}
    }

    // --- internal helpers ---

    private static void putFact(Context ctx, String key, String value) {
        if (ctx == null) return;
        String k = normalizeKey(key);
        String v = cleanValue(value);
        if (k.isEmpty() || v.isEmpty()) return;
        Map<String, String> map = loadMap(ctx);
        // update existing (case-insensitive) or add
        String existingKey = findKeyIgnoreCase(map, k);
        if (existingKey != null) map.remove(existingKey);
        map.put(k, v);
        // cap
        while (map.size() > MAX_FACTS) {
            String first = null;
            for (String mk : map.keySet()) { first = mk; break; }
            if (first == null) break;
            map.remove(first);
        }
        saveMap(ctx, map);
    }

    private static String getFact(Context ctx, String key) {
        Map<String, String> map = loadMap(ctx);
        String real = findKeyIgnoreCase(map, key);
        if (real == null) return null;
        return map.get(real);
    }

    private static boolean removeFact(Context ctx, String key) {
        Map<String, String> map = loadMap(ctx);
        String real = findKeyIgnoreCase(map, key);
        if (real == null) {
            // try contains match
            String needle = key.toLowerCase(Locale.US);
            String found = null;
            for (String k : map.keySet()) {
                if (k.toLowerCase(Locale.US).contains(needle)) { found = k; break; }
            }
            if (found == null) return false;
            real = found;
        }
        map.remove(real);
        saveMap(ctx, map);
        return true;
    }

    private static List<String> searchFacts(Context ctx, String query) {
        List<String> out = new ArrayList<String>();
        Map<String, String> map = loadMap(ctx);
        String needle = query.toLowerCase(Locale.US);
        for (Map.Entry<String, String> e : map.entrySet()) {
            if (e.getKey().toLowerCase(Locale.US).contains(needle)
                    || e.getValue().toLowerCase(Locale.US).contains(needle)) {
                out.add("- " + e.getKey() + ": " + e.getValue());
            }
        }
        return out;
    }

    private static int countFacts(Context ctx) {
        return loadMap(ctx).size();
    }

    private static Map<String, String> loadMap(Context ctx) {
        LinkedHashMap<String, String> map = new LinkedHashMap<String, String>();
        try {
            SharedPreferences sp = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE);
            String raw = sp.getString(KEY_FACTS, "");
            if (raw == null || raw.isEmpty()) return map;
            String[] lines = raw.split("\n");
            for (String line : lines) {
                if (line == null) continue;
                String t = line.trim();
                if (t.isEmpty()) continue;
                int eq = t.indexOf('=');
                if (eq <= 0) continue;
                String k = t.substring(0, eq).trim();
                String v = t.substring(eq + 1).trim();
                if (!k.isEmpty() && !v.isEmpty()) map.put(k, v);
            }
        } catch (Throwable ignored) {}
        return map;
    }

    private static void saveMap(Context ctx, Map<String, String> map) {
        try {
            StringBuilder sb = new StringBuilder();
            for (Map.Entry<String, String> e : map.entrySet()) {
                String k = sanitizeLine(e.getKey());
                String v = sanitizeLine(e.getValue());
                if (k.isEmpty() || v.isEmpty()) continue;
                if (sb.length() > 0) sb.append('\n');
                sb.append(k).append('=').append(v);
            }
            SharedPreferences sp = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE);
            sp.edit().putString(KEY_FACTS, sb.toString()).apply();
        } catch (Throwable ignored) {}
    }

    private static String findKeyIgnoreCase(Map<String, String> map, String key) {
        if (key == null) return null;
        String needle = key.toLowerCase(Locale.US).trim();
        for (String k : map.keySet()) {
            if (k.toLowerCase(Locale.US).equals(needle)) return k;
        }
        return null;
    }

    private static String normalizeKey(String s) {
        if (s == null) return "";
        String t = s.trim().toLowerCase(Locale.US);
        t = t.replaceAll("[\\s]+", " ");
        t = t.replaceAll("^[^a-z0-9]+|[^a-z0-9]+$", "");
        if (t.length() > 60) t = t.substring(0, 60).trim();
        return t;
    }

    private static String cleanValue(String s) {
        if (s == null) return "";
        String t = s.trim();
        t = t.replaceAll("[\\r\\n\\t]+", " ");
        t = t.replaceAll("\\s+", " ").trim();
        if (t.length() > 200) t = t.substring(0, 200).trim();
        return t;
    }

    private static String sanitizeLine(String s) {
        if (s == null) return "";
        return s.replace('\n', ' ').replace('\r', ' ').replace('=', ':').trim();
    }

    private static String slugFromText(String s) {
        if (s == null) return "note";
        String t = s.trim().toLowerCase(Locale.US);
        t = t.replaceAll("[^a-z0-9]+", " ").trim();
        if (t.length() > 32) t = t.substring(0, 32).trim();
        if (t.isEmpty()) t = "note";
        return t;
    }

    private static String joinLines(List<String> lines) {
        StringBuilder sb = new StringBuilder();
        for (String l : lines) {
            if (sb.length() > 0) sb.append('\n');
            sb.append(l);
        }
        return sb.toString();
    }

    private static String safeMsg(Throwable t) {
        if (t == null) return "unknown";
        String m = t.getMessage();
        if (m == null || m.trim().isEmpty()) return t.getClass().getSimpleName();
        return m.trim();
    }
}
