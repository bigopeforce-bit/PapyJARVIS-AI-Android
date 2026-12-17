package com.papyjarvis.al;

import android.app.usage.UsageStats;
import android.app.usage.UsageStatsManager;
import android.content.Context;
import android.content.SharedPreferences;

import java.util.Date;
import java.util.List;
import java.util.Locale;

/** Daily app time limits and screen-time reporting (needs Usage Access). */
public final class AppTimeLimits {
    private static final String PREF = "papy_app_limits";
    private AppTimeLimits() {}

    public static String handleCommand(Context ctx, String cmd) {
        if (ctx == null || cmd == null) return null;
        String c = cmd.trim();
        String lc = c.toLowerCase(Locale.ROOT);
        try {
            // "limit instagram to 30 minutes" / "app limit youtube 1 hour"
            java.util.regex.Matcher lim = java.util.regex.Pattern.compile(
                    "(?i)^(?:limit|app limit|set limit for)\\s+(.+?)\\s+to\\s+(\\d{1,4})\\s*(minutes?|mins?|hours?|hrs?)$").matcher(c);
            if (lim.find()) {
                String app = resolveApp(ctx, lim.group(1));
                int n = Integer.parseInt(lim.group(2));
                if (lim.group(3).toLowerCase(Locale.ROOT).startsWith("hour") || lim.group(3).toLowerCase(Locale.ROOT).startsWith("hr")) n *= 60;
                sp(ctx).edit().putInt("limit_" + app, n).apply();
                return "Daily limit for " + app + " set to " + n + " minutes, Sir.";
            }
            // "remove limit instagram"
            java.util.regex.Matcher rm = java.util.regex.Pattern.compile("(?i)^(?:remove|clear|delete)\\s+(?:app\\s+)?limit\\s+(?:for\\s+)?(.+)$").matcher(c);
            if (rm.find()) {
                String app = resolveApp(ctx, rm.group(1));
                sp(ctx).edit().remove("limit_" + app).apply();
                return "Limit for " + app + " removed, Sir.";
            }
            if (lc.equals("show app limits") || lc.equals("list app limits")) {
                SharedPreferences sp = sp(ctx);
                StringBuilder sb = new StringBuilder("App time limits:\n");
                int n = 0;
                for (String k : sp.getAll().keySet()) {
                    if (!k.startsWith("limit_")) continue;
                    String app = k.substring("limit_".length());
                    int limit = sp.getInt(k, 0);
                    int used = minutesToday(ctx, app);
                    sb.append("- ").append(app).append(": ").append(used).append("/").append(limit).append(" min today\n");
                    n++;
                }
                if (n == 0) return "No app limits set, Sir. Say 'limit instagram to 30 minutes'.";
                return sb.toString().trim();
            }
            if (lc.equals("screen time today") || lc.equals("show screen time") || lc.equals("phone time today")) {
                UsageStatsManager um = usage(ctx);
                if (um == null) return "Usage Access is off. Enable it in Settings > Apps > Special app access > Usage access.";
                long start = startOfDay();
                long now = System.currentTimeMillis();
                List<UsageStats> stats = um.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, start, now);
                if (stats == null || stats.isEmpty()) return "No usage data available yet, Sir. Usage Access may just have been enabled.";
                long total = 0;
                UsageStats top = null; long topMs = 0;
                for (UsageStats s : stats) {
                    long ms = s.getTotalTimeInForeground();
                    total += ms;
                    if (ms > topMs) { topMs = ms; top = s; }
                }
                StringBuilder sb = new StringBuilder();
                sb.append("Screen time today: ").append(Math.round(total / 60000f)).append(" min");
                if (top != null) sb.append(", most used: ").append(pkgName(ctx, top.getPackageName())).append(" (").append(Math.round(topMs / 60000f)).append(" min)");
                sb.append(", across ").append(stats.size()).append(" apps.");
                return sb.toString();
            }
            if (lc.startsWith("screen time for ")) {
                String app = resolveApp(ctx, lc.substring("screen time for ".length()));
                return app + " used " + minutesToday(ctx, app) + " minutes today, Sir.";
            }
        } catch (Throwable t) {
            return "App time failed: " + t.getMessage();
        }
        return null;
    }

    /** Returns alerts for apps exceeding their daily limit (once per app/day). */
    public static String check(Context ctx) {
        try {
            SharedPreferences sp = sp(ctx);
            String today = new java.text.SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date());
            StringBuilder sb = new StringBuilder();
            for (String k : sp.getAll().keySet()) {
                if (!k.startsWith("limit_")) continue;
                String app = k.substring("limit_".length());
                int limit = sp.getInt(k, 0);
                int used = minutesToday(ctx, app);
                String firedKey = "fired_" + app + "_" + today;
                if (limit > 0 && used > limit && !sp.getBoolean(firedKey, false)) {
                    sp.edit().putBoolean(firedKey, true).apply();
                    if (sb.length() > 0) sb.append(" ");
                    sb.append(app).append(" has used ").append(used).append(" min today (limit ").append(limit).append("), Sir.");
                }
            }
            return sb.length() == 0 ? null : sb.toString();
        } catch (Throwable t) { return null; }
    }

    private static int minutesToday(Context ctx, String app) {
        try {
            UsageStatsManager um = usage(ctx);
            if (um == null) return 0;
            String pkg = pkgForName(ctx, app);
            List<UsageStats> stats = um.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, startOfDay(), System.currentTimeMillis());
            if (stats == null) return 0;
            long ms = 0;
            for (UsageStats s : stats) if (s.getPackageName().equals(pkg)) ms += s.getTotalTimeInForeground();
            return Math.round(ms / 60000f);
        } catch (Throwable t) { return 0; }
    }

    private static UsageStatsManager usage(Context ctx) {
        try { return (UsageStatsManager) ctx.getSystemService(Context.USAGE_STATS_SERVICE); }
        catch (Throwable t) { return null; }
    }
    private static long startOfDay() {
        java.util.Calendar c = java.util.Calendar.getInstance();
        c.set(java.util.Calendar.HOUR_OF_DAY, 0); c.set(java.util.Calendar.MINUTE, 0); c.set(java.util.Calendar.SECOND, 0); c.set(java.util.Calendar.MILLISECOND, 0);
        return c.getTimeInMillis();
    }
    private static String resolveApp(Context ctx, String raw) {
        String r = raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT);
        if (r.contains(".")) return r;
        java.util.Map<String, String> apps = ScreenVision.getInstalledApps(ctx);
        for (java.util.Map.Entry<String, String> e : apps.entrySet()) {
            if (e.getKey().toLowerCase(Locale.ROOT).contains(r) || e.getValue().toLowerCase(Locale.ROOT).contains(r)) return e.getValue();
        }
        return r.replaceAll("\\s+", "");
    }
    private static String pkgForName(Context ctx, String app) {
        if (app.contains(".")) return app;
        return resolveApp(ctx, app);
    }
    private static String pkgName(Context ctx, String pkg) {
        try { return (String) ScreenVision.getInstalledApps(ctx).get(pkg); }
        catch (Throwable t) { return pkg; }
    }
    private static SharedPreferences sp(Context ctx) { return ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE); }
}
