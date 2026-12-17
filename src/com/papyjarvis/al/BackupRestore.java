package com.papyjarvis.al;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Iterator;
import java.util.Locale;
import java.util.Map;

/** Export/import Papy settings, routines, templates, rules and memory to one JSON file. */
public final class BackupRestore {
    private static final String[] PREFS = new String[]{
            "papy_memory", "papy_journal", "papy_notes", "papy_templates", "papy_timers",
            "papy_weather_trigger", "papy_macros", "papy_modes", "papy_focus_schedule",
            "papy_device_actions", "papy_location", "papy_bt_routines", "papy_routines",
            "papy_prefs", "papy_settings", "papy_memory_plus"
    };

    private BackupRestore() {}

    public static String handleCommand(Context ctx, String cmd) {
        if (ctx == null || cmd == null) return null;
        String c = cmd.trim().toLowerCase(Locale.ROOT);
        try {
            if (c.equals("backup settings") || c.equals("export settings") || c.equals("backup papy")) {
                JSONObject root = new JSONObject();
                for (String name : PREFS) {
                    SharedPreferences sp = ctx.getSharedPreferences(name, Context.MODE_PRIVATE);
                    Map<String, ?> all = sp.getAll();
                    if (all == null || all.isEmpty()) continue;
                    JSONObject o = new JSONObject();
                    for (Map.Entry<String, ?> e : all.entrySet()) {
                        o.put(e.getKey(), e.getValue() == null ? JSONObject.NULL : e.getValue());
                    }
                    root.put(name, o);
                }
                File out = new File(ctx.getExternalFilesDir(null), "papy_backup.json");
                FileOutputStream fos = new FileOutputStream(out);
                try { fos.write(root.toString(2).getBytes(StandardCharsets.UTF_8)); } finally { try { fos.close(); } catch (Throwable ignored) {} }
                return "Backup saved to " + out.getAbsolutePath() + ", Sir.";
            }
            if (c.startsWith("restore settings") || c.startsWith("import settings") || c.equals("restore papy")) {
                String path = c.startsWith("restore settings ") ? cmd.trim().substring("restore settings ".length()).trim()
                        : (c.startsWith("import settings ") ? cmd.trim().substring("import settings ".length()).trim() : "");
                File f = path.isEmpty() ? new File(ctx.getExternalFilesDir(null), "papy_backup.json") : new File(path);
                if (!f.exists()) return "Backup file not found: " + f.getAbsolutePath();
                String json = readFile(f);
                JSONObject root = new JSONObject(json);
                int prefsCount = 0;
                Iterator<String> keys = root.keys();
                while (keys.hasNext()) {
                    String name = keys.next();
                    JSONObject o = root.optJSONObject(name);
                    if (o == null) continue;
                    SharedPreferences sp = ctx.getSharedPreferences(name, Context.MODE_PRIVATE);
                    SharedPreferences.Editor ed = sp.edit();
                    Iterator<String> kk = o.keys();
                    while (kk.hasNext()) {
                        String k = kk.next();
                        Object v = o.opt(k);
                        if (v instanceof Boolean) ed.putBoolean(k, (Boolean) v);
                        else if (v instanceof Integer) ed.putInt(k, (Integer) v);
                        else if (v instanceof Long) ed.putLong(k, (Long) v);
                        else if (v instanceof Double) ed.putFloat(k, ((Double) v).floatValue());
                        else if (v instanceof String) ed.putString(k, (String) v);
                        else ed.putString(k, String.valueOf(v));
                    }
                    ed.apply();
                    prefsCount++;
                }
                return "Restored " + prefsCount + " preference groups from " + f.getAbsolutePath() + ", Sir. Restart the service for full effect.";
            }
        } catch (Throwable t) {
            return "Backup/restore failed: " + t.getMessage();
        }
        return null;
    }

    private static String readFile(File f) throws Exception {
        java.io.FileInputStream fis = new java.io.FileInputStream(f);
        try {
            java.io.ByteArrayOutputStream baos = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[4096]; int n;
            while ((n = fis.read(buf)) >= 0) baos.write(buf, 0, n);
            return new String(baos.toByteArray(), StandardCharsets.UTF_8);
        } finally { try { fis.close(); } catch (Throwable ignored) {} }
    }
}
