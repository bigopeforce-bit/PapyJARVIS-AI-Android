package com.papyjarvis.al;

import android.content.Context;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

/** Export/wipe memory & journal data (extends PrivacyManager scope). */
public final class DataExport {
    private DataExport() {}

    public static String handleCommand(Context ctx, String cmd) {
        if (ctx == null || cmd == null) return null;
        String c = cmd.trim().toLowerCase(Locale.ROOT);
        try {
            if (c.equals("export my memory") || c.equals("export memory")) {
                return exportPrefsFile(ctx, "papy_memory", "papy_memory_export.txt");
            }
            if (c.equals("export my journal") || c.equals("export journal") || c.equals("export notes")) {
                // journal may be stored as prefs or file depending on impl; try both
                String r = exportPrefsFile(ctx, "papy_journal", "papy_journal_export.txt");
                if (r != null && !r.startsWith("Nothing")) return r;
                return exportPrefsFile(ctx, "papy_notes", "papy_notes_export.txt");
            }
            if (c.equals("wipe my memory") || c.equals("clear my memory")) {
                ctx.getSharedPreferences("papy_memory", Context.MODE_PRIVATE).edit().clear().apply();
                return "Memory wiped, Sir.";
            }
            if (c.equals("wipe my journal") || c.equals("clear my journal") || c.equals("clear my notes")) {
                ctx.getSharedPreferences("papy_journal", Context.MODE_PRIVATE).edit().clear().apply();
                ctx.getSharedPreferences("papy_notes", Context.MODE_PRIVATE).edit().clear().apply();
                return "Journal wiped, Sir.";
            }
            if (c.equals("export wake model") || c.equals("export my wake model")) {
                android.content.SharedPreferences sp = ctx.getSharedPreferences("papy_wake_model", Context.MODE_PRIVATE);
                if (sp.getAll().isEmpty()) return "No wake model to export, Sir.";
                StringBuilder sb = new StringBuilder();
                for (String k : sp.getAll().keySet()) sb.append(k).append(": ").append(String.valueOf(sp.getAll().get(k))).append("\n\n");
                java.io.File out = new java.io.File(ctx.getExternalFilesDir(null), "papy_wake_model_export.txt");
                java.io.FileOutputStream fos = new java.io.FileOutputStream(out);
                try { fos.write(sb.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8)); } finally { try { fos.close(); } catch (Throwable ignored) {} }
                return "Wake model exported to " + out.getAbsolutePath();
            }
            if (c.equals("wipe wake model") || c.equals("clear wake model") || c.equals("delete wake model")) {
                LocalWakeEngine.clear(ctx);
                return "Wake model wiped, Sir.";
            }
        } catch (Throwable t) {
            return "Data export failed: " + t.getMessage();
        }
        return null;
    }

    private static String exportPrefsFile(Context ctx, String prefName, String outName) throws Exception {
        android.content.SharedPreferences sp = ctx.getSharedPreferences(prefName, Context.MODE_PRIVATE);
        if (sp.getAll().isEmpty()) return "Nothing to export for " + prefName + ", Sir.";
        StringBuilder sb = new StringBuilder();
        for (String k : sp.getAll().keySet()) {
            Object v = sp.getAll().get(k);
            sb.append(k).append(": ").append(String.valueOf(v)).append("\n\n");
        }
        File out = new File(ctx.getExternalFilesDir(null), outName);
        FileOutputStream fos = new FileOutputStream(out);
        try { fos.write(sb.toString().getBytes(StandardCharsets.UTF_8)); } finally { try { fos.close(); } catch (Throwable ignored) {} }
        return "Exported to " + out.getAbsolutePath();
    }
}
