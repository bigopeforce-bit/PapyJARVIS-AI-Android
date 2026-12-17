package com.papyjarvis.al;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;

import java.util.List;
import java.util.Locale;

/** Open apps or Android settings screens by voice. */
public final class OpenByVoice {
    private OpenByVoice() {}

    public static String handleCommand(Context ctx, String cmd) {
        if (ctx == null || cmd == null) return null;
        String c = cmd.trim();
        String lc = c.toLowerCase(Locale.ROOT);
        try {
            // "open settings" / "open wifi settings" etc.
            if (lc.equals("open settings") || lc.equals("open system settings")) {
                return launchIntent(ctx, new Intent(android.provider.Settings.ACTION_SETTINGS), "Settings");
            }
            if (lc.contains("wifi settings") || lc.contains("wi-fi settings")) {
                return launchIntent(ctx, new Intent(android.provider.Settings.ACTION_WIFI_SETTINGS), "Wi-Fi settings");
            }
            if (lc.contains("bluetooth settings")) {
                return launchIntent(ctx, new Intent(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS), "Bluetooth settings");
            }
            if (lc.contains("accessibility settings")) {
                return launchIntent(ctx, new Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS), "Accessibility settings");
            }
            if (lc.contains("notification settings")) {
                return launchIntent(ctx, new Intent(android.provider.Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS), "Notification settings");
            }
            if (lc.contains("location settings")) {
                return launchIntent(ctx, new Intent(android.provider.Settings.ACTION_LOCATION_SOURCE_SETTINGS), "Location settings");
            }
            if (lc.startsWith("open ") || lc.startsWith("launch ") || lc.startsWith("start app ")) {
                String name = lc.replaceFirst("^(open|launch|start app)\\s+", "").trim();
                if (name.isEmpty()) return null;
                // don't steal other module commands like "open that link"
                if (name.equals("that link") || name.equals("the link") || name.equals("link from notification")) return null;
                String pkg = resolveApp(ctx, name);
                if (pkg == null) return "I couldn't find app '" + name + "', Sir.";
                Intent launch = ctx.getPackageManager().getLaunchIntentForPackage(pkg);
                if (launch == null) return "I can't open '" + name + "', Sir.";
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                ctx.startActivity(launch);
                return "Opening " + name + ", Sir.";
            }
        } catch (Throwable t) {
            return "Couldn't open that: " + t.getMessage();
        }
        return null;
    }

    private static String launchIntent(Context ctx, Intent i, String label) {
        try { i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); ctx.startActivity(i); return "Opening " + label + ", Sir."; }
        catch (Throwable t) { return "Couldn't open " + label + ": " + t.getMessage(); }
    }

    private static String resolveApp(Context ctx, String name) {
        try {
            PackageManager pm = ctx.getPackageManager();
            Intent intent = new Intent(Intent.ACTION_MAIN, null);
            intent.addCategory(Intent.CATEGORY_LAUNCHER);
            List<ResolveInfo> apps = pm.queryIntentActivities(intent, 0);
            String needle = name.toLowerCase(Locale.ROOT);
            String best = null;
            for (ResolveInfo ri : apps) {
                String label = ri.loadLabel(pm).toString().toLowerCase(Locale.ROOT);
                String pkg = ri.activityInfo.packageName;
                if (label.equals(needle) || pkg.equalsIgnoreCase(name)) return pkg;
                if (label.contains(needle) || needle.contains(label)) best = pkg;
            }
            return best;
        } catch (Throwable t) {
            return null;
        }
    }
}
