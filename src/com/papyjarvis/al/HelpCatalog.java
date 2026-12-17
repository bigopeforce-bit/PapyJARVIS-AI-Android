package com.papyjarvis.al;

import android.content.Context;
import android.content.pm.PackageManager;
import java.util.Locale;

/** Dynamic "what can you do" help based on permissions/modules. */
public final class HelpCatalog {
    private HelpCatalog() {}

    public static String handleCommand(Context ctx, String cmd) {
        if (cmd == null) return null;
        String c = cmd.trim().toLowerCase(Locale.ROOT);
        if (!(c.equals("what can you do") || c.equals("help") || c.equals("commands") || c.equals("show commands") || c.equals("what can you do?"))) return null;
        StringBuilder sb = new StringBuilder();
        sb.append("I can help with, Sir:\n");
        sb.append("- Chat/AI, web search, weather, briefings\n");
        sb.append("- Apps: open/launch apps, settings screens, scroll/back/home/type\n");
        sb.append("- Device: flashlight/SOS, screenshots, screen text, diagnostics (battery/storage/wifi/bluetooth)\n");
        sb.append("- Notes/memory: remember/forget/recall, journal notes, lists (shopping/todo)\n");
        sb.append("- Time: timers, reminders, every-day reminders/actions, morning/evening briefings\n");
        sb.append("- Routines/scenes/profiles: good night/morning, movie night, work/home/night/car, macros\n");
        sb.append("- Files: find/open/share files, OCR screen/photo\n");
        sb.append("- Tools: calculator/unit/currency, clipboard, templates, translations\n");
        sb.append("- Location: set home, arrive/leave routines + reminders, parking spot, find my car\n");
        sb.append("- Charging: on-plug/full routines, nightly charging profile, low-battery alerts\n");
        sb.append("- Safety: emergency confirm+countdown SMS draft, panic phrase, find my phone\n");
        sb.append("- Privacy: privacy mode, wipe logs, export/backup/restore, capture inbox\n");
        boolean hasContacts = ctx.checkSelfPermission(android.Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED;
        sb.append("- Calls/SMS: ").append(hasContacts ? "ready (contact lookup)" : "needs Contacts permission").append("\n");
        boolean hasLoc = ctx.checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED;
        sb.append("- Location features: ").append(hasLoc ? "location permission granted" : "needs Location permission").append("\n");
        boolean hasNotif = NotificationBridge.isListening(ctx);
        sb.append("- Notifications: ").append(hasNotif ? "listener active" : "needs Notification Access").append("\n");
        sb.append("- New: next meeting / when am I free / meeting silence, warn before first meeting, trusted home unlock, routine wizard, thermal guard, driving dashboard quick replies.\nTip: say 'help' anytime.");
        return sb.toString().trim();
    }
}
