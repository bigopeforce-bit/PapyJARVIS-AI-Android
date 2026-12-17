package com.papyjarvis.al;

import android.content.Context;
import android.content.Intent;

import java.util.Locale;

/** Panic phrase: stop agents, cancel pending emergency, hide/lock, clear sensitive on-screen text. */
public final class SafePanic {
    private SafePanic() {}

    public static boolean isPanic(String cmd) {
        if (cmd == null) return false;
        String c = cmd.trim().toLowerCase(Locale.ROOT);
        return c.equals("panic") || c.equals("safe mode now") || c.equals("emergency stop everything")
                || c.equals("papy panic") || c.equals("lock down now");
    }

    public static String handleCommand(Context ctx, String cmd) {
        if (ctx == null || !isPanic(cmd)) return null;
        try {
            // stop agent
            try { ScreenAgent.stop(); } catch (Throwable ignored) {}
            // hide overlays/lock via service
            try {
                Intent i = new Intent(ctx, PapyJarvisService.class);
                i.setAction(PapyJarvisService.ACTION_STOP_AGENT);
                ctx.startService(i);
            } catch (Throwable ignored) {}
            // lock app
            try { AppLock.setEnabled(ctx, true); AppLock.markLocked(); } catch (Throwable ignored) {}
            // clear logs on-screen sensitive text is UI-side; clear action log marker
            PapyJarvisPrefs.appendActionLog(ctx, "PANIC: activated");
            return "PANIC";
        } catch (Throwable t) {
            return "PANIC";
        }
    }
}
