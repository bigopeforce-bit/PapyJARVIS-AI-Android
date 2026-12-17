package com.papyjarvis.al;

import android.content.Context;

import java.util.Locale;

/** Gives example shell commands for common tasks (no execution). */
public final class ShellCraft {
    private ShellCraft() {}

    public static String handleCommand(Context ctx, String cmd) {
        if (cmd == null) return null;
        String c = cmd.trim().toLowerCase(Locale.ROOT);
        String prefix = "give me a command to ";
        if (!c.startsWith(prefix)) return null;
        String task = c.substring(prefix.length()).trim().replaceAll("[.!?]+$", "");
        if (task.isEmpty()) return "Tell me the task, Sir.";
        String mapped = map(task);
        if (mapped != null) return "Command: " + mapped;
        // generic safe hint
        return "I don't have a canned command for '" + task + "', Sir. Try describing it as an Android shell action (am, pm, input, svc, dumpsys).";
    }

    private static String map(String task) {
        if (task.contains("screenshot") || task.contains("screen shot")) return "screencap -p /sdcard/papy.png";
        if (task.contains("type ") || task.contains("input text")) return "input text 'hello'";
        if (task.contains("open settings")) return "am start -a android.settings.SETTINGS";
        if (task.contains("toggle wifi") || task.contains("toggle wi-fi")) return "svc wifi enable (or disable)";
        if (task.contains("toggle bluetooth")) return "svc bluetooth enable (or disable)";
        if (task.contains("list packages") || task.contains("list apps")) return "pm list packages | head";
        if (task.contains("battery")) return "dumpsys battery | grep level";
        if (task.contains("reboot")) return "reboot (needs confirmation/root)";
        if (task.contains("volume up")) return "input keyevent 24";
        if (task.contains("volume down")) return "input keyevent 25";
        if (task.contains("home")) return "input keyevent 3";
        if (task.contains("back")) return "input keyevent 4";
        return null;
    }
}
