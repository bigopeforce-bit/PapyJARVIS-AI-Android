package com.papyjarvis.al;

import android.content.Context;
import android.hardware.camera2.CameraManager;
import android.os.Handler;
import android.os.Looper;

import java.util.Locale;

/** Flashlight control including SOS. */
public final class FlashlightTools {
    private static final Object LOCK = new Object();
    private static boolean on = false;
    private static Thread sosThread;
    private static volatile boolean sosRunning = false;

    private FlashlightTools() {}

    public static String handleCommand(Context ctx, String cmd) {
        if (ctx == null || cmd == null) return null;
        String c = cmd.trim().toLowerCase(Locale.ROOT);
        try {
            if (c.equals("flashlight on") || c.equals("torch on") || c.equals("turn on flashlight") || c.equals("turn on torch")) {
                stopSos();
                setTorch(ctx, true);
                return "Flashlight on, Sir.";
            }
            if (c.equals("flashlight off") || c.equals("torch off") || c.equals("turn off flashlight") || c.equals("turn off torch")) {
                stopSos();
                setTorch(ctx, false);
                return "Flashlight off, Sir.";
            }
            if (c.equals("sos") || c.equals("sos flashlight") || c.equals("flash sos") || c.equals("sos blink")) {
                startSos(ctx);
                return "SOS blinking, Sir. Say 'flashlight off' to stop.";
            }
            if (c.startsWith("flashlight for ")) {
                // "flashlight for 30 seconds"
                java.util.regex.Matcher m = java.util.regex.Pattern.compile("flashlight for (\\d+)\\s*(second|seconds|sec|minute|minutes|min)").matcher(c);
                if (m.find()) {
                    int n = Integer.parseInt(m.group(1));
                    long ms = m.group(2).startsWith("min") ? n * 60_000L : n * 1000L;
                    stopSos();
                    setTorch(ctx, true);
                    new Handler(Looper.getMainLooper()).postDelayed(() -> { try { setTorch(ctx, false); } catch (Throwable ignored) {} }, ms);
                    return "Flashlight on for " + n + " " + (m.group(2).startsWith("min") ? "minutes" : "seconds") + ", Sir.";
                }
            }
        } catch (Throwable t) {
            return "Flashlight failed: " + t.getMessage();
        }
        return null;
    }

    private static void setTorch(Context ctx, boolean enable) throws Exception {
        CameraManager cm = (CameraManager) ctx.getSystemService(Context.CAMERA_SERVICE);
        if (cm == null) throw new IllegalStateException("No camera service");
        String id = cm.getCameraIdList()[0];
        cm.setTorchMode(id, enable);
        on = enable;
    }

    public static void startSOS(Context ctx) { startSos(ctx); }
    public static void stopSOS(Context ctx) { stopSos(); }

    private static void startSos(final Context ctx) {
        stopSos();
        sosRunning = true;
        sosThread = new Thread(() -> {
            // ... --- ... pattern: dot 200, dash 600
            int dot = 200, dash = 600, gap = 200, letterGap = 600;
            int[] pattern = {dot,gap,dot,gap,dot, letterGap, dash,gap,dash,gap,dash, letterGap, dot,gap,dot,gap,dot};
            try {
                while (sosRunning) {
                    boolean torchOn = false;
                    for (int i = 0; i < pattern.length && sosRunning; i++) {
                        torchOn = !torchOn;
                        try { setTorch(ctx, torchOn); } catch (Throwable ignored) {}
                        try { Thread.sleep(pattern[i]); } catch (Throwable ignored) {}
                    }
                    try { setTorch(ctx, false); } catch (Throwable ignored) {}
                    try { Thread.sleep(1200); } catch (Throwable ignored) {}
                }
            } finally {
                try { setTorch(ctx, false); } catch (Throwable ignored) {}
            }
        }, "papy-sos");
        sosThread.start();
    }

    private static void stopSos() {
        sosRunning = false;
        Thread t = sosThread;
        sosThread = null;
        if (t != null) try { t.interrupt(); } catch (Throwable ignored) {}
    }
}
