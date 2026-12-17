package com.papyjarvis.al;

import android.content.Context;

import java.io.File;
import java.util.Locale;

/** Take a screenshot to /sdcard via screencap. */
public final class ScreenshotBridge {
    private ScreenshotBridge() {}

    public static String handleCommand(Context ctx, String cmd) {
        if (ctx == null || cmd == null) return null;
        String c = cmd.trim().toLowerCase(Locale.ROOT);
        if (!(c.equals("screenshot") || c.equals("take a screenshot") || c.equals("take screenshot")
                || c.equals("capture screen") || c.equals("screen shot"))) return null;
        try {
            File dir = ctx.getExternalFilesDir(null);
            if (dir == null) dir = ctx.getCacheDir();
            File out = new File(dir, "screenshot_" + System.currentTimeMillis() + ".png");
            RootShell.ExecResult r = RootShell.exec("screencap -p " + out.getAbsolutePath(), 8000);
            if (out.exists() && out.length() > 0) return "Screenshot saved: " + out.getAbsolutePath();
            // fallback to /sdcard
            File out2 = new File("/sdcard/Pictures/papy_screenshot_" + System.currentTimeMillis() + ".png");
            RootShell.ExecResult r2 = RootShell.exec("screencap -p " + out2.getAbsolutePath(), 8000);
            if (out2.exists() && out2.length() > 0) return "Screenshot saved: " + out2.getAbsolutePath();
            String err = (r.stderr + " " + r2.stderr).trim();
            return "Screenshot failed, Sir." + (err.isEmpty() ? "" : " " + err);
        } catch (Throwable t) {
            return "Screenshot failed: " + t.getMessage();
        }
    }
}
