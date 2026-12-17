package com.papyjarvis.al;

import android.Manifest;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.location.Location;
import android.location.LocationManager;
import android.net.Uri;
import android.os.Build;

import java.util.List;
import java.util.Locale;

public final class EmergencyBridge {

    private static final String PREF = "papy_emergency";
    private static final String KEY_NUMBER = "number";
    private static final String KEY_MESSAGE = "message";
    private static final String KEY_LOCATION = "include_location";

    private EmergencyBridge() {}

    public static void configure(Context ctx, String number, String message, boolean includeLocation) {
        try {
            SharedPreferences sp = prefs(ctx);
            sp.edit()
                    .putString(KEY_NUMBER, number == null ? "" : number.trim())
                    .putString(KEY_MESSAGE, message == null ? "" : message.trim())
                    .putBoolean(KEY_LOCATION, includeLocation)
                    .apply();
        } catch (Throwable ignored) {}
    }

    public static boolean isConfigured(Context ctx) {
        try {
            String num = prefs(ctx).getString(KEY_NUMBER, "");
            return num != null && !num.trim().isEmpty();
        } catch (Throwable t) {
            return false;
        }
    }

    public static String getSummary(Context ctx) {
        try {
            SharedPreferences sp = prefs(ctx);
            String num = safe(sp.getString(KEY_NUMBER, ""));
            if (num.isEmpty()) return "Emergency contact: not configured.";
            boolean loc = sp.getBoolean(KEY_LOCATION, true);
            String msg = safe(sp.getString(KEY_MESSAGE, ""));
            String preview = msg.isEmpty() ? "(default message)" : (msg.length() > 60 ? msg.substring(0, 60) + "..." : msg);
            return "Emergency contact: " + num + ", location=" + (loc ? "on" : "off") + ", message: " + preview;
        } catch (Throwable t) {
            return "Emergency contact: unavailable.";
        }
    }

    /**
     * Handles emergency/help commands. Returns null if not an emergency command.
     * IMPORTANT: does NOT send SMS automatically. Returns "CONFIRM_EMERGENCY:<payload>"
     * so the integrator shows an approval card before sending.
     */
    public static String handleCommand(Context ctx, String cmd) {
        if (cmd == null) return null;
        String c = cmd.trim().toLowerCase(Locale.US);
        if (c.isEmpty()) return null;
        if (c.startsWith("set emergency contact")) {
            String rest = c.substring("set emergency contact".length()).trim();
            if (rest.isEmpty()) return "Give me a number, Sir.";
            configure(ctx, rest, defaultMessage(ctx), includeLocation(ctx));
            return "Emergency contact set to " + rest + ", Sir.";
        }
        if (c.startsWith("set emergency message")) {
            String rest = c.substring("set emergency message".length()).trim();
            if (rest.isEmpty()) return "Say what the message should be, Sir.";
            String num = prefs(ctx).getString(KEY_NUMBER, "");
            boolean loc = prefs(ctx).getBoolean(KEY_LOCATION, true);
            configure(ctx, num, rest, loc);
            return "Emergency message set, Sir.";
        }
        if (c.contains("emergency location on") || c.equals("set emergency location on")) {
            String num = prefs(ctx).getString(KEY_NUMBER, "");
            String msg = prefs(ctx).getString(KEY_MESSAGE, "");
            configure(ctx, num, msg, true);
            return "Emergency location on, Sir.";
        }
        if (c.contains("emergency location off") || c.equals("set emergency location off")) {
            String num = prefs(ctx).getString(KEY_NUMBER, "");
            String msg = prefs(ctx).getString(KEY_MESSAGE, "");
            configure(ctx, num, msg, false);
            return "Emergency location off, Sir.";
        }
        boolean isEmergency = c.equals("emergency") || c.equals("help")
                || c.equals("send help") || c.equals("call emergency contact")
                || c.equals("emergency help") || c.equals("i need help")
                || c.equals("send sos") || c.equals("sos");
        if (!isEmergency) return null;
        try {
            if (!isConfigured(ctx)) {
                return "Emergency contact is not configured. Set one first (number + message).";
            }
            String payload = buildPayload(ctx);
            return "CONFIRM_EMERGENCY:" + payload;
        } catch (Throwable t) {
            return "Emergency error: " + safeMsg(t);
        }
    }

    /**
     * Builds the encoded payload carried in CONFIRM_EMERGENCY:<payload>.
     * Format: number=<n>;loc=<0|1>;body=<url-encoded body>
     */
    public static String buildPayload(Context ctx) {
        try {
            SharedPreferences sp = prefs(ctx);
            String number = safe(sp.getString(KEY_NUMBER, ""));
            boolean includeLoc = sp.getBoolean(KEY_LOCATION, true);
            String body = buildSmsBody(ctx);
            return "number=" + Uri.encode(number)
                    + ";loc=" + (includeLoc ? "1" : "0")
                    + ";body=" + Uri.encode(body);
        } catch (Throwable t) {
            return "number=;loc=0;body=" + Uri.encode("Emergency help requested.");
        }
    }

    /**
     * Builds the SMS body. Appends last known location if enabled and permission granted.
     */
    public static String buildSmsBody(Context ctx) {
        try {
            SharedPreferences sp = prefs(ctx);
            String msg = safe(sp.getString(KEY_MESSAGE, ""));
            if (msg.isEmpty()) msg = "I need help. This is an emergency alert from PapyJARVIS.";
            boolean includeLoc = sp.getBoolean(KEY_LOCATION, true);
            if (includeLoc) {
                String loc = lastLocationString(ctx);
                msg = msg + " " + loc;
            }
            return msg;
        } catch (Throwable t) {
            return "I need help. (PapyJARVIS emergency alert)";
        }
    }

    private static String lastLocationString(Context ctx) {
        try {
            if (ctx == null) return "Location: unavailable.";
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                if (ctx.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED
                        && ctx.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
                    return "Location: permission not granted.";
                }
            }
            Object svc = ctx.getSystemService(Context.LOCATION_SERVICE);
            if (!(svc instanceof LocationManager)) return "Location: unavailable.";
            LocationManager lm = (LocationManager) svc;
            Location best = null;
            List<String> providers = null;
            try { providers = lm.getProviders(true); } catch (Throwable ignored) {}
            if (providers != null) {
                for (String p : providers) {
                    try {
                        Location l = lm.getLastKnownLocation(p);
                        if (l == null) continue;
                        if (best == null || l.getTime() > best.getTime()) best = l;
                    } catch (SecurityException se) {
                        return "Location: permission not granted.";
                    } catch (Throwable ignored) {}
                }
            }
            if (best == null) {
                // try passive last resort
                try { best = lm.getLastKnownLocation(LocationManager.PASSIVE_PROVIDER); } catch (Throwable ignored) {}
            }
            if (best == null) return "Location: unavailable.";
            String lat = String.format(Locale.US, "%.5f", best.getLatitude());
            String lon = String.format(Locale.US, "%.5f", best.getLongitude());
            return "Location: https://maps.google.com/?q=" + lat + "," + lon + " (" + lat + "," + lon + ")";
        } catch (SecurityException se) {
            return "Location: permission not granted.";
        } catch (Throwable t) {
            return "Location: unavailable.";
        }
    }

    private static String defaultMessage(Context ctx) {
        try { return prefs(ctx).getString(KEY_MESSAGE, ""); } catch (Throwable t) { return ""; }
    }

    private static boolean includeLocation(Context ctx) {
        try { return prefs(ctx).getBoolean(KEY_LOCATION, true); } catch (Throwable t) { return true; }
    }

    private static SharedPreferences prefs(Context ctx) {
        return ctx.getApplicationContext().getSharedPreferences(PREF, Context.MODE_PRIVATE);
    }

    private static String safe(String s) { return s == null ? "" : s.trim(); }

    private static String safeMsg(Throwable t) {
        if (t == null) return "unknown error";
        String m = t.getMessage();
        return (m == null || m.trim().isEmpty()) ? t.getClass().getSimpleName() : m.trim();
    }

    /**
     * Accelerometer shake detector. Calls onShake when a shake above ~2.7g is detected,
     * with a 500ms debounce. Integrator wires this to emit a confirmation prompt (never auto-send).
     */
    public static class ShakeDetector implements SensorEventListener {
        private static final float SHAKE_THRESHOLD_G = 2.7f;
        private static final long DEBOUNCE_MS = 500L;

        private final Context ctx;
        private final Runnable onShake;
        private SensorManager sensorManager;
        private Sensor accelerometer;
        private long lastShakeMs = 0L;

        public ShakeDetector(Context ctx, Runnable onShake) {
            this.ctx = ctx == null ? null : ctx.getApplicationContext();
            this.onShake = onShake;
        }

        public void start() {
            try {
                if (ctx == null) return;
                Object svc = ctx.getSystemService(Context.SENSOR_SERVICE);
                if (!(svc instanceof SensorManager)) return;
                sensorManager = (SensorManager) svc;
                accelerometer = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
                if (accelerometer == null) return;
                sensorManager.registerListener(this, accelerometer, SensorManager.SENSOR_DELAY_UI);
            } catch (Throwable ignored) {}
        }

        public void stop() {
            try {
                if (sensorManager != null) sensorManager.unregisterListener(this);
            } catch (Throwable ignored) {}
        }

        @Override
        public void onSensorChanged(SensorEvent event) {
            try {
                if (event == null || event.values == null || event.values.length < 3) return;
                float x = event.values[0];
                float y = event.values[1];
                float z = event.values[2];
                float gX = x / SensorManager.GRAVITY_EARTH;
                float gY = y / SensorManager.GRAVITY_EARTH;
                float gZ = z / SensorManager.GRAVITY_EARTH;
                float gForce = (float) Math.sqrt(gX * gX + gY * gY + gZ * gZ);
                if (gForce >= SHAKE_THRESHOLD_G) {
                    long now = System.currentTimeMillis();
                    if (now - lastShakeMs < DEBOUNCE_MS) return;
                    lastShakeMs = now;
                    if (onShake != null) {
                        try { onShake.run(); } catch (Throwable ignored) {}
                    }
                }
            } catch (Throwable ignored) {}
        }

        @Override
        public void onAccuracyChanged(Sensor sensor, int accuracy) {
            // no-op
        }
    }
}
