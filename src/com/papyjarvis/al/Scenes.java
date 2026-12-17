package com.papyjarvis.al;

import android.content.Context;

import java.util.Locale;

/** Named smart scenes (simple local device actions). */
public final class Scenes {
    private Scenes() {}

    public static String handleCommand(Context ctx, String cmd) {
        if (ctx == null || cmd == null) return null;
        String c = cmd.trim().toLowerCase(Locale.ROOT);
        try {
            if (c.equals("movie night") || c.equals("start movie night") || c.equals("scene movie night")) {
                // best-effort: silence ringer, lower media, open YouTube if present
                RootShell.exec("cmd media_session volume --stream 3 --set 3 2>/dev/null", 3000);
                RootShell.exec("settings put global zen_mode 1 2>/dev/null", 3000);
                RootShell.ExecResult r = RootShell.exec("cmd package resolve-activity --brief com.google.android.youtube 2>/dev/null | tail -n 1", 4000);
                String comp = r.stdout == null ? "" : r.stdout.trim();
                if (comp.contains("/")) RootShell.exec("am start -n " + comp, 4000);
                PapyJarvisPrefs.appendActionLog(ctx, "SCENE: movie night");
                return "Movie night scene on, Sir. Volume lowered and distractions reduced.";
            }
            if (c.equals("work mode") || c.equals("start work mode") || c.equals("focus mode")
                    || c.equals("start focus mode") || c.equals("scene work")) {
                RootShell.exec("settings put global zen_mode 1 2>/dev/null", 3000);
                RootShell.exec("cmd media_session volume --stream 3 --set 0 2>/dev/null", 3000);
                PapyJarvisPrefs.appendActionLog(ctx, "SCENE: work mode");
                return "Work mode on, Sir. Notifications silenced and media muted.";
            }
            if (c.equals("work mode off") || c.equals("focus mode off") || c.equals("exit work mode") || c.equals("exit focus mode")) {
                RootShell.exec("settings put global zen_mode 0 2>/dev/null", 3000);
                PapyJarvisPrefs.appendActionLog(ctx, "SCENE: work/focus off");
                return "Work/focus mode off, Sir.";
            }
            if (c.equals("driving mode") || c.equals("start driving mode")) {
                RootShell.exec("settings put global zen_mode 1 2>/dev/null", 3000);
                ctx.getSharedPreferences("papy_modes", Context.MODE_PRIVATE).edit().putBoolean("driving", true).apply();
                PapyJarvisPrefs.appendActionLog(ctx, "SCENE: driving mode");
                return "Driving mode on, Sir. I'll keep things quiet.";
            }
            if (c.equals("driving mode off") || c.equals("stop driving mode")) {
                ctx.getSharedPreferences("papy_modes", Context.MODE_PRIVATE).edit().putBoolean("driving", false).apply();
                RootShell.exec("settings put global zen_mode 0 2>/dev/null", 3000);
                return "Driving mode off, Sir.";
            }
        } catch (Throwable t) {
            return "Scene failed: " + t.getMessage();
        }
        return null;
    }
}
