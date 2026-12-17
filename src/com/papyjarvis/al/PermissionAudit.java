package com.papyjarvis.al;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/** Readable report of which apps hold mic/location/camera permissions. */
public final class PermissionAudit {
    private PermissionAudit() {}

    public static String handleCommand(Context ctx, String cmd) {
        if (ctx == null || cmd == null) return null;
        String lc = cmd.trim().toLowerCase(Locale.ROOT);
        String label = null;
        String perm = null;
        if (lc.equals("which apps can hear me") || lc.equals("who can hear me") || lc.equals("apps with microphone") || lc.equals("who has mic access")) {
            label = "microphone (record audio)"; perm = Manifest.permission.RECORD_AUDIO;
        } else if (lc.equals("who has my location") || lc.equals("which apps have my location") || lc.equals("apps with location")) {
            label = "location"; perm = Manifest.permission.ACCESS_FINE_LOCATION;
        } else if (lc.equals("which apps can see me") || lc.equals("apps with camera") || lc.equals("who has camera access")) {
            label = "camera"; perm = Manifest.permission.CAMERA;
        } else if (lc.equals("permission audit") || lc.equals("privacy audit")) {
            return fullAudit(ctx);
        }
        if (perm == null) return null;
        List<String> apps = appsWith(ctx, perm);
        if (apps.isEmpty()) return "No apps have " + label + " permission, Sir.";
        StringBuilder sb = new StringBuilder();
        sb.append("Apps with ").append(label).append(" permission (").append(apps.size()).append("):\n");
        int n = 0;
        for (String a : apps) { if (n >= 25) { sb.append("...and ").append(apps.size() - n).append(" more."); break; } sb.append("- ").append(a).append('\n'); n++; }
        return sb.toString().trim();
    }

    private static String fullAudit(Context ctx) {
        StringBuilder sb = new StringBuilder("Permission audit:\n");
        String[][] checks = {
                {"Microphone", Manifest.permission.RECORD_AUDIO},
                {"Location", Manifest.permission.ACCESS_FINE_LOCATION},
                {"Camera", Manifest.permission.CAMERA},
                {"Contacts", Manifest.permission.READ_CONTACTS},
                {"Calendar", Manifest.permission.READ_CALENDAR}
        };
        for (String[] c : checks) {
            List<String> apps = appsWith(ctx, c[1]);
            sb.append("- ").append(c[0]).append(": ").append(apps.size()).append(" app(s)");
            if (!apps.isEmpty()) sb.append(" (").append(join(apps, 4)).append(")");
            sb.append('\n');
        }
        return sb.toString().trim();
    }

    private static List<String> appsWith(Context ctx, String permission) {
        List<String> out = new ArrayList<String>();
        try {
            PackageManager pm = ctx.getPackageManager();
            List<PackageInfo> pkgs = pm.getInstalledPackages(PackageManager.GET_PERMISSIONS);
            for (PackageInfo pi : pkgs) {
                if (pi.requestedPermissions == null || pi.requestedPermissions.length == 0) continue;
                for (int i = 0; i < pi.requestedPermissions.length; i++) {
                    if (permission.equals(pi.requestedPermissions[i])) {
                        boolean granted = pi.requestedPermissionsFlags != null && i < pi.requestedPermissionsFlags.length
                                && (pi.requestedPermissionsFlags[i] & PackageInfo.REQUESTED_PERMISSION_GRANTED) != 0;
                        if (granted) {
                            String label = pi.applicationInfo != null ? String.valueOf(pm.getApplicationLabel(pi.applicationInfo)) : pi.packageName;
                            out.add(label);
                        }
                        break;
                    }
                }
            }
        } catch (Throwable ignored) {}
        Collections.sort(out, String.CASE_INSENSITIVE_ORDER);
        return out;
    }

    private static String join(List<String> l, int max) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < l.size() && i < max; i++) { if (i > 0) sb.append(", "); sb.append(l.get(i)); }
        if (l.size() > max) sb.append("...");
        return sb.toString();
    }
}
