package com.papyjarvis.al;

import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.hardware.camera2.CameraManager;
import android.os.BatteryManager;
import android.os.PowerManager;
import java.io.BufferedReader;
import java.io.DataOutputStream;
import java.io.FileReader;
import java.io.InputStreamReader;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

public final class RootShell {

    public static final String PRIV_ROOT = "ROOT";
    public static final String PRIV_ADB = "ADB";
    public static final String PRIV_NONE = "NONE";

    private static volatile Context appCtx;
    private static volatile Boolean cachedSuAvailable;

    public static void init(Context ctx) {
        if (ctx != null) appCtx = ctx.getApplicationContext();
    }

    public static void invalidatePrivilegeCache() {
        cachedSuAvailable = null;
    }

    public static final class ExecResult {
        public final int exitCode;
        public final String stdout;
        public final String stderr;

        public ExecResult(int exitCode, String stdout, String stderr) {
            this.exitCode = exitCode;
            this.stdout = stdout;
            this.stderr = stderr;
        }

        public String combined() {
            StringBuilder sb = new StringBuilder();
            if (stdout != null && !stdout.trim().isEmpty()) sb.append(stdout.trim());
            if (stderr != null && !stderr.trim().isEmpty()) {
                if (sb.length() > 0) sb.append("\n");
                sb.append("[ERR] ").append(stderr.trim());
            }
            return sb.toString();
        }
    }

    public static final class Telemetry {
        public int batteryPct;
        public float batteryTempC;
        public int ramUsedMb;
        public int ramTotalMb;
        public int cpuFreqMhz;
        public boolean rootActive;
    }

    private static final Pattern DANGEROUS_PATTERN = Pattern.compile(
        "(?i)(\\brm\\s+-[a-z]*r[a-z]*f\\s+/|\\bmkfs\\b|\\bdd\\s+if=|>/dev/block|flash_image|fastboot|wipe\\s+data|--wipe_data|\\breboot\\s+(bootloader|recovery|edl)\\b|\\bformat\\b)"
    );

    public static boolean isDangerousCommand(String cmd) {
        if (cmd == null) return false;
        return DANGEROUS_PATTERN.matcher(cmd).find();
    }

    public static boolean checkRootAvailable() {
        ExecResult res = execSu("id", 2500);
        boolean ok = res.exitCode == 0 && res.stdout != null && res.stdout.contains("uid=0");
        cachedSuAvailable = ok;
        return ok;
    }

    public static String getActivePrivilegeMode() {
        String pref = appCtx != null ? PapyJarvisPrefs.getExecMode(appCtx) : PapyJarvisPrefs.EXEC_MODE_AUTO;
        if (PapyJarvisPrefs.EXEC_MODE_ROOT.equals(pref)) {
            return checkRootAvailable() ? PRIV_ROOT : PRIV_NONE;
        }
        if (PapyJarvisPrefs.EXEC_MODE_ADB.equals(pref)) {
            return (appCtx != null && AdbBridge.isAdbReady(appCtx)) ? PRIV_ADB : PRIV_NONE;
        }
        if (checkRootAvailable()) return PRIV_ROOT;
        if (appCtx != null && AdbBridge.isAdbReady(appCtx)) return PRIV_ADB;
        return PRIV_NONE;
    }

    public static ExecResult exec(String command, long timeoutMs) {
        String pref = appCtx != null ? PapyJarvisPrefs.getExecMode(appCtx) : PapyJarvisPrefs.EXEC_MODE_AUTO;
        if (PapyJarvisPrefs.EXEC_MODE_ADB.equals(pref)) {
            return execAdbSanitized(command, timeoutMs);
        }
        if (PapyJarvisPrefs.EXEC_MODE_ROOT.equals(pref)) {
            return execSu(command, timeoutMs);
        }
        // AUTO: prefer su if available, else fall back to In-App ADB Bridge
        Boolean suOk = cachedSuAvailable;
        if (suOk == null) suOk = checkRootAvailable();
        if (suOk) {
            return execSu(command, timeoutMs);
        }
        if (appCtx != null && AdbBridge.isPortOpen(AdbBridge.detectAdbPort(appCtx), 350)) {
            return execAdbSanitized(command, timeoutMs);
        }
        return execSu(command, timeoutMs);
    }

    private static ExecResult execAdbSanitized(String command, long timeoutMs) {
        if (appCtx == null) {
            return new ExecResult(-1, "", "ADB bridge not initialized");
        }
        String sanitized = command;
        if (sanitized != null && sanitized.contains("drop_caches")) {
            // Non-root ADB shell cannot write /proc/sys/vm/drop_caches; run am kill-all cleanly.
            sanitized = "am kill-all";
        }
        return AdbBridge.exec(appCtx, sanitized, timeoutMs);
    }

    public static ExecResult execSu(String command, long timeoutMs) {
        Process process = null;
        try {
            process = new ProcessBuilder("su").start();
            DataOutputStream os = new DataOutputStream(process.getOutputStream());
            os.writeBytes(command + "\n");
            os.writeBytes("exit\n");
            os.flush();
            os.close();

            StringBuilder out = new StringBuilder();
            StringBuilder err = new StringBuilder();

            final Process proc = process;
            Thread tOut = new Thread(() -> readStream(proc.getInputStream(), out));
            Thread tErr = new Thread(() -> readStream(proc.getErrorStream(), err));
            tOut.start();
            tErr.start();

            boolean finished = process.waitFor(timeoutMs, TimeUnit.MILLISECONDS);
            if (!finished) {
                process.destroyForcibly();
                return new ExecResult(-1, out.toString(), "Command timed out after " + timeoutMs + "ms");
            }
            tOut.join(1000);
            tErr.join(1000);
            return new ExecResult(process.exitValue(), out.toString(), err.toString());
        } catch (Throwable t) {
            if (process != null) process.destroyForcibly();
            return new ExecResult(-1, "", t.getMessage() != null ? t.getMessage() : "Root execution failed");
        }
    }

    private static void readStream(java.io.InputStream is, StringBuilder sb) {
        try (BufferedReader br = new BufferedReader(new InputStreamReader(is))) {
            String line;
            int count = 0;
            while ((line = br.readLine()) != null && count < 200) {
                sb.append(line).append("\n");
                count++;
            }
        } catch (Throwable ignored) {}
    }

    public static Telemetry getTelemetry(Context ctx) {
        Telemetry t = new Telemetry();
        try {
            Intent bat = ctx.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            if (bat != null) {
                int level = bat.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
                int scale = bat.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
                t.batteryPct = (level >= 0 && scale > 0) ? (level * 100 / scale) : 0;
                int temp = bat.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0);
                t.batteryTempC = temp / 10.0f;
            }
        } catch (Throwable ignored) {}

        try (BufferedReader br = new BufferedReader(new FileReader("/proc/meminfo"))) {
            long totalKb = 0, availKb = 0;
            String line;
            while ((line = br.readLine()) != null) {
                if (line.startsWith("MemTotal:")) totalKb = parseKb(line);
                else if (line.startsWith("MemAvailable:")) availKb = parseKb(line);
                if (totalKb > 0 && availKb > 0) break;
            }
            t.ramTotalMb = (int) (totalKb / 1024);
            t.ramUsedMb = (int) ((totalKb - availKb) / 1024);
        } catch (Throwable ignored) {}

        try (BufferedReader br = new BufferedReader(new FileReader("/sys/devices/system/cpu/cpu0/cpufreq/scaling_cur_freq"))) {
            String line = br.readLine();
            if (line != null) t.cpuFreqMhz = Integer.parseInt(line.trim()) / 1000;
        } catch (Throwable ignored) {}

        return t;
    }

    private static long parseKb(String line) {
        String[] parts = line.trim().split("\\s+");
        if (parts.length >= 2) {
            try { return Long.parseLong(parts[1]); } catch (NumberFormatException ignored) {}
        }
        return 0;
    }

    public static String unlockPhone(Context ctx) {
        String pin = PapyJarvisPrefs.getUnlockPin(ctx);
        if (pin.isEmpty()) {
            return "Unlock PIN is not configured in Settings, Sir.";
        }
        String safePin = pin.replaceAll("[^a-zA-Z0-9]", "");
        String cmd = "input keyevent 224 && sleep 0.4 && input swipe 540 2000 540 500 220 && sleep 0.5 && input text " + safePin + " && input keyevent 66";
        ExecResult res = exec(cmd, 6000);
        if (res.exitCode == 0) {
            return "Device unlocked, Sir.";
        }
        return "Unlock sequence failed: " + res.combined();
    }

    public static String tryOfflineCommand(Context ctx, String rawText) {
        if (rawText == null) return null;
        String lower = rawText.toLowerCase(Locale.ROOT).trim();

        String passphrase = PapyJarvisPrefs.getUnlockPassphrase(ctx);
        if ((!passphrase.isEmpty() && lower.contains(passphrase)) || lower.contains("unlock my phone") || lower.contains("phone unlock")) {
            return unlockPhone(ctx);
        }

        if (lower.equals("wifi on") || lower.contains("turn on wifi") || lower.contains("enable wifi") || lower.contains("wifi on koro")) {
            exec("svc wifi enable", 3000);
            return "Wi-Fi enabled, Sir.";
        }
        if (lower.equals("wifi off") || lower.contains("turn off wifi") || lower.contains("disable wifi") || lower.contains("wifi off koro")) {
            exec("svc wifi disable", 3000);
            return "Wi-Fi disabled, Sir.";
        }
        if (lower.contains("torch on") || lower.contains("flashlight on") || lower.contains("light on")) {
            setTorch(ctx, true);
            return "Flashlight activated, Sir.";
        }
        if (lower.contains("torch off") || lower.contains("flashlight off") || lower.contains("light off")) {
            setTorch(ctx, false);
            return "Flashlight deactivated, Sir.";
        }
        if (lower.contains("battery status") || lower.equals("battery") || lower.equals("sys check")) {
            Telemetry t = getTelemetry(ctx);
            return String.format(Locale.US, "Battery at %d%% (%.1f°C). RAM usage: %d of %d MB. CPU at %d MHz.",
                    t.batteryPct, t.batteryTempC, t.ramUsedMb, t.ramTotalMb, t.cpuFreqMhz);
        }
        if (lower.equals("lock phone") || lower.contains("lock my phone") || lower.contains("screen off")) {
            exec("input keyevent 26", 3000);
            return "Screen locked, Sir.";
        }
        if (lower.contains("morning routine") || lower.contains("good morning routine")) {
            String w = WebTools.fetchWeather("");
            Telemetry t = getTelemetry(ctx);
            return "Morning routine, Sir. " + w + " Battery " + t.batteryPct + "%, RAM " + t.ramUsedMb + "/" + t.ramTotalMb + " MB.";
        }
        if (lower.contains("night routine") || lower.contains("bedtime routine")) {
            Telemetry t = getTelemetry(ctx);
            return "Night routine, Sir. Battery " + t.batteryPct + "%. " + (t.batteryPct < 25 ? "Consider charging." : "Power is fine.");
        }
        if (lower.startsWith("run routine ")) {
            String name = lower.substring("run routine ".length()).trim();
            if (name.contains("morning")) return tryOfflineCommand(ctx, "morning routine");
            if (name.contains("night") || name.contains("bed")) return tryOfflineCommand(ctx, "night routine");
        }
        // custom quick routine commands saved in settings
        String qa = PapyJarvisPrefs.getQuickActions(ctx);
        if (qa != null && !qa.isEmpty()) {
            // no-op: handled by UI mapping; keep for completeness
        }
        String wifiRoutine = PapyJarvisPrefs.getRoutineWifi(ctx);
        if (wifiRoutine != null && !wifiRoutine.trim().isEmpty() && (lower.contains("wifi connected routine") || lower.contains("run wifi routine"))) {
            return "Running Wi-Fi routine: " + wifiRoutine;
        }

        if (lower.contains("undo") || lower.contains("revert that") || lower.contains("undo last")) {
            String last = PapyJarvisPrefs.getLastReversibleAction(ctx);
            if (last == null || last.isEmpty()) return "Nothing to undo, Sir.";
            String inverse = inverseOf(last);
            if (inverse == null) return "Last action (" + last + ") cannot be undone safely, Sir.";
            String res = exec(inverse, 4000).combined();
            PapyJarvisPrefs.setLastReversibleAction(ctx, "");
            PapyJarvisPrefs.appendActionLog(ctx, "UNDO: " + last + " -> " + inverse);
            return "Undone: " + last + ". " + res;
        }

        java.util.regex.Matcher rm = java.util.regex.Pattern.compile("remind me(?: in)? (\\d+) (minute|minutes|min|hour|hours|hr) to (.+)").matcher(lower);
        if (rm.find()) {
            int n = 0;
            try { n = Integer.parseInt(rm.group(1)); } catch (Throwable ignored) {}
            String unit = rm.group(2);
            String msg = rm.group(3).trim();
            int minutes = unit.startsWith("h") || unit.startsWith("hr") ? n * 60 : n;
            ReminderReceiver.schedule(ctx, msg, minutes);
            PapyJarvisPrefs.appendActionLog(ctx, "REMINDER: " + msg + " in " + minutes + " min");
            return "Reminder set for " + minutes + " minutes: " + msg;
        }
        return null;
    }

    private static String inverseOf(String action) {
        if (action == null) return null;
        String a = action.toLowerCase(Locale.ROOT);
        if (a.contains("wifi on") || a.contains("enable wifi")) return "svc wifi disable";
        if (a.contains("wifi off") || a.contains("disable wifi")) return "svc wifi enable";
        if (a.contains("torch on") || a.contains("flashlight on")) return "input keyevent 79";
        if (a.contains("torch off") || a.contains("flashlight off")) return "input keyevent 79";
        return null;
    }

    public static String recordReversible(Context ctx, String userText, String shellCommand) {
        PapyJarvisPrefs.setLastReversibleAction(ctx, userText);
        return null;
    }

    public static void setTorch(Context ctx, boolean on) {
        try {
            CameraManager cm = (CameraManager) ctx.getSystemService(Context.CAMERA_SERVICE);
            if (cm != null && cm.getCameraIdList().length > 0) {
                cm.setTorchMode(cm.getCameraIdList()[0], on);
            }
        } catch (Throwable ignored) {}
    }

    public static void grantSystemPermissionsSelf(Context ctx) {
        String pkg = ctx.getPackageName();
        exec("dumpsys deviceidle whitelist +" + pkg + " >/dev/null 2>&1; " +
             "appops set " + pkg + " RECORD_AUDIO allow >/dev/null 2>&1; " +
             "appops set " + pkg + " SYSTEM_ALERT_WINDOW allow >/dev/null 2>&1; " +
             "pm grant " + pkg + " android.permission.RECORD_AUDIO >/dev/null 2>&1; " +
             "pm grant " + pkg + " android.permission.POST_NOTIFICATIONS >/dev/null 2>&1", 5000);
    }

    public static String lookupContactPhone(String nameQuery) {
        if (nameQuery == null || nameQuery.trim().isEmpty()) return "";
        String safe = nameQuery.trim().replace("'", "");
        ExecResult res = exec(
            "content query --uri content://com.android.contacts/data/phones --projection display_name:data1 --where \"display_name LIKE '%" + safe + "%'\" | head -n 5",
            4000
        );
        return res.stdout != null ? res.stdout.trim() : "";
    }

    public static String getRecentNotifications() {
        ExecResult res = exec(
            "dumpsys notification --noredact | grep -E 'pkg=|android.title=|android.text=' | head -n 25",
            4000
        );
        return res.stdout != null ? res.stdout.trim() : "";
    }
}
