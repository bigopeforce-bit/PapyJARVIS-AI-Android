package com.papyjarvis.al;

import android.content.Context;
import android.content.SharedPreferences;
import android.preference.PreferenceManager;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class PrivacyManager {

    private PrivacyManager() {}

    public static String exportSummary(Context ctx) {
        try {
            if (ctx == null) return "No context.";
            StringBuilder sb = new StringBuilder();
            sb.append("PapyJARVIS Privacy Export\n");
            sb.append("=========================\n\n");

            // Default SharedPreferences
            sb.append("[default SharedPreferences]\n");
            try {
                SharedPreferences def = PreferenceManager.getDefaultSharedPreferences(ctx);
                appendPrefs(sb, def);
            } catch (Throwable t) {
                sb.append("(unavailable: ").append(safeMsg(t)).append(")\n");
            }
            sb.append("\n");

            // Named prefs of interest
            appendNamedPrefs(sb, ctx, "papy_plugins");
            sb.append("\n");
            appendNamedPrefs(sb, ctx, "papy_smarthome");
            sb.append("\n");
            appendNamedPrefs(sb, ctx, "papy_wake_model");
            sb.append("\n");

            // Memory summary (best-effort)
            sb.append("[memory]\n");
            try {
                String mem = PapyJarvisMemory.getSummary(ctx);
                if (mem == null || mem.trim().isEmpty()) {
                    sb.append("(none)\n");
                } else {
                    sb.append(mem).append("\n");
                }
            } catch (Throwable t) {
                sb.append("(skipped: ").append(safeMsg(t)).append(")\n");
            }
            sb.append("\n");

            // Action log length
            sb.append("[action_log]\n");
            try {
                String log = PapyJarvisPrefs.getActionLog(ctx);
                int len = (log == null) ? 0 : log.length();
                int lines = 0;
                if (log != null && !log.isEmpty()) {
                    lines = log.split("\n", -1).length;
                }
                sb.append("length=").append(len).append(" chars, lines=").append(lines).append("\n");
            } catch (Throwable t) {
                sb.append("(unavailable: ").append(safeMsg(t)).append(")\n");
            }
            sb.append("\n");

            // Cache size
            sb.append("[cache]\n");
            try {
                long bytes = cacheSizeBytes(ctx);
                sb.append("size=").append(bytes).append(" bytes\n");
            } catch (Throwable t) {
                sb.append("(unavailable: ").append(safeMsg(t)).append(")\n");
            }

            return sb.toString().trim();
        } catch (Throwable t) {
            return "Export failed: " + safeMsg(t);
        }
    }

    public static void wipeAll(Context ctx) {
        try {
            if (ctx == null) return;

            // Clear default SharedPreferences
            try {
                PreferenceManager.getDefaultSharedPreferences(ctx).edit().clear().apply();
            } catch (Throwable ignored) {}

            // Clear named prefs
            clearNamedPrefs(ctx, "papy_plugins");
            clearNamedPrefs(ctx, "papy_smarthome");
            clearNamedPrefs(ctx, "papy_wake_model");

            // Also clear the app's main config prefs used by PapyJarvisPrefs
            try {
                ctx.getApplicationContext().getSharedPreferences("papyjarvis_config", Context.MODE_PRIVATE)
                        .edit().clear().apply();
            } catch (Throwable ignored) {}

            // Clear memory prefs directly (in case PapyJarvisMemory.clearAll not available)
            try {
                ctx.getApplicationContext().getSharedPreferences("papyjarvis_memory", Context.MODE_PRIVATE)
                        .edit().clear().apply();
            } catch (Throwable ignored) {}

            // Clear action log via PapyJarvisPrefs
            try {
                PapyJarvisPrefs.clearActionLog(ctx);
            } catch (Throwable ignored) {}

            // Delete files in cache dir (non-recursive)
            try {
                File cache = ctx.getCacheDir();
                if (cache != null && cache.isDirectory()) {
                    File[] kids = cache.listFiles();
                    if (kids != null) {
                        for (File f : kids) {
                            if (f == null) continue;
                            if (f.isFile()) {
                                try { f.delete(); } catch (Throwable ignored) {}
                            } else if (f.isDirectory()) {
                                // non-recursive: only delete empty dirs
                                try { f.delete(); } catch (Throwable ignored) {}
                            }
                        }
                    }
                }
            } catch (Throwable ignored) {}

        } catch (Throwable ignored) {
            // never throw
        }
    }

    public static long cacheSizeBytes(Context ctx) {
        try {
            if (ctx == null) return 0L;
            File cache = ctx.getCacheDir();
            if (cache == null || !cache.exists()) return 0L;
            return sizeOf(cache, 0, 2); // shallow depth limit
        } catch (Throwable t) {
            return 0L;
        }
    }

    private static long sizeOf(File f, int depth, int maxDepth) {
        try {
            if (f == null || !f.exists()) return 0L;
            if (f.isFile()) return f.length();
            if (f.isDirectory()) {
                long total = 0L;
                File[] kids = f.listFiles();
                if (kids == null) return 0L;
                for (File k : kids) {
                    if (k == null) continue;
                    if (k.isFile()) {
                        total += k.length();
                    } else if (k.isDirectory() && depth < maxDepth) {
                        total += sizeOf(k, depth + 1, maxDepth);
                    }
                }
                return total;
            }
            return 0L;
        } catch (Throwable t) {
            return 0L;
        }
    }

    private static void appendNamedPrefs(StringBuilder sb, Context ctx, String name) {
        sb.append("[").append(name).append(" SharedPreferences]\n");
        try {
            SharedPreferences sp = ctx.getApplicationContext().getSharedPreferences(name, Context.MODE_PRIVATE);
            appendPrefs(sb, sp);
        } catch (Throwable t) {
            sb.append("(unavailable: ").append(safeMsg(t)).append(")\n");
        }
    }

    private static void appendPrefs(StringBuilder sb, SharedPreferences sp) {
        if (sp == null) {
            sb.append("(null)\n");
            return;
        }
        Map<String, ?> all;
        try {
            all = sp.getAll();
        } catch (Throwable t) {
            sb.append("(unavailable: ").append(safeMsg(t)).append(")\n");
            return;
        }
        if (all == null || all.isEmpty()) {
            sb.append("(empty)\n");
            return;
        }
        List<String> keys = new ArrayList<String>(all.keySet());
        Collections.sort(keys, new Comparator<String>() {
            @Override
            public int compare(String a, String b) {
                if (a == null) return b == null ? 0 : -1;
                if (b == null) return 1;
                return a.compareToIgnoreCase(b);
            }
        });
        for (String k : keys) {
            if (k == null) continue;
            Object v = all.get(k);
            String shown = formatValue(k, v);
            sb.append(k).append("=").append(shown).append("\n");
        }
    }

    private static String formatValue(String key, Object v) {
        if (isSensitiveKey(key)) return "[redacted]";
        if (v == null) return "null";
        try {
            String s = String.valueOf(v);
            if (s == null) return "null";
            // keep export readable and avoid dumping huge blobs
            int max = 500;
            if (s.length() > max) {
                return s.substring(0, max) + "...(len=" + s.length() + ")";
            }
            return s;
        } catch (Throwable t) {
            return "[unreadable]";
        }
    }

    private static boolean isSensitiveKey(String key) {
        if (key == null) return false;
        String k = key.toLowerCase(Locale.ROOT);
        return k.contains("key")
                || k.contains("token")
                || k.contains("password")
                || k.contains("pin")
                || k.contains("secret");
    }

    private static void clearNamedPrefs(Context ctx, String name) {
        try {
            ctx.getApplicationContext().getSharedPreferences(name, Context.MODE_PRIVATE)
                    .edit().clear().apply();
        } catch (Throwable ignored) {}
    }

    private static String safeMsg(Throwable t) {
        if (t == null) return "unknown";
        String m = t.getMessage();
        if (m == null || m.trim().isEmpty()) return t.getClass().getSimpleName();
        return m;
    }
}
