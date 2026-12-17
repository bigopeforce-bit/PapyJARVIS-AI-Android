package com.papyjarvis.al;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.media.AudioManager;
import android.media.Ringtone;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.graphics.Color;
import android.graphics.Typeface;

/** Find-my-phone: ring loudly, max volume, flash/SOS, full-screen banner. */
public final class FindMyPhone {
    private static Ringtone ringtone;
    private static boolean active = false;
    private static int prevRing = -1, prevMusic = -1, prevAlarm = -1;

    private FindMyPhone() {}

    public static String handleCommand(Context ctx, String cmd) {
        if (ctx == null || cmd == null) return null;
        String c = cmd.trim().toLowerCase(java.util.Locale.ROOT);
        if (c.equals("find my phone") || c.equals("where is my phone") || c.equals("ring my phone") || c.equals("i can't find my phone")) {
            start(ctx);
            return "Ringing now, Sir. Say 'stop find my phone' to stop.";
        }
        if (c.equals("stop find my phone") || c.equals("stop ringing") || c.equals("i found my phone") || c.equals("found my phone")) {
            stop(ctx);
            return "Find my phone stopped, Sir.";
        }
        return null;
    }

    public static void start(Context ctx) {
        try {
            active = true;
            AudioManager am = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
            if (am != null) {
                prevRing = am.getStreamVolume(AudioManager.STREAM_RING);
                prevMusic = am.getStreamVolume(AudioManager.STREAM_MUSIC);
                prevAlarm = am.getStreamVolume(AudioManager.STREAM_ALARM);
                am.setStreamVolume(AudioManager.STREAM_RING, am.getStreamMaxVolume(AudioManager.STREAM_RING), 0);
                am.setStreamVolume(AudioManager.STREAM_MUSIC, am.getStreamMaxVolume(AudioManager.STREAM_MUSIC), 0);
                am.setStreamVolume(AudioManager.STREAM_ALARM, am.getStreamMaxVolume(AudioManager.STREAM_ALARM), 0);
                am.setRingerMode(AudioManager.RINGER_MODE_NORMAL);
            }
            Uri alarm = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM);
            if (alarm == null) alarm = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE);
            ringtone = RingtoneManager.getRingtone(ctx.getApplicationContext(), alarm);
            if (ringtone != null) {
                if (Build.VERSION.SDK_INT >= 28) ringtone.setLooping(true);
                ringtone.play();
            }
            // flash SOS
            FlashlightTools.startSOS(ctx);
            // fullscreen banner
            Intent i = new Intent(ctx, FindPhoneActivity.class);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            ctx.startActivity(i);
        } catch (Throwable ignored) {}
    }

    public static void stop(Context ctx) {
        active = false;
        try { if (ringtone != null && ringtone.isPlaying()) ringtone.stop(); } catch (Throwable ignored) {}
        try { FlashlightTools.stopSOS(ctx); } catch (Throwable ignored) {}
        try {
            AudioManager am = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
            if (am != null) {
                if (prevRing >= 0) am.setStreamVolume(AudioManager.STREAM_RING, prevRing, 0);
                if (prevMusic >= 0) am.setStreamVolume(AudioManager.STREAM_MUSIC, prevMusic, 0);
                if (prevAlarm >= 0) am.setStreamVolume(AudioManager.STREAM_ALARM, prevAlarm, 0);
            }
        } catch (Throwable ignored) {}
        try { FindPhoneActivity.requestFinish(); } catch (Throwable ignored) {}
    }

    public static boolean isActive() { return active; }

    public static class FindPhoneActivity extends Activity {
        private static volatile FindPhoneActivity inst;
        public static void requestFinish() { try { if (inst != null) inst.finish(); } catch (Throwable ignored) {} }
        @Override protected void onCreate(Bundle savedInstanceState) {
            super.onCreate(savedInstanceState);
            inst = this;
            try {
                getWindow().addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED
                        | WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
                        | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            } catch (Throwable ignored) {}
            LinearLayout root = new LinearLayout(this);
            root.setOrientation(LinearLayout.VERTICAL);
            root.setGravity(Gravity.CENTER);
            root.setBackgroundColor(Color.parseColor("#B00020"));
            TextView t = new TextView(this);
            t.setText("I'M HERE, SIR");
            t.setTextColor(Color.WHITE);
            t.setTextSize(34);
            t.setTypeface(Typeface.DEFAULT_BOLD);
            t.setGravity(Gravity.CENTER);
            TextView sub = new TextView(this);
            sub.setText("Tap to stop ringing / flash");
            sub.setTextColor(Color.WHITE);
            sub.setTextSize(18);
            sub.setGravity(Gravity.CENTER);
            root.addView(t);
            root.addView(sub);
            root.setOnClickListener(v -> { stop(FindPhoneActivity.this); finish(); });
            setContentView(root);
        }
        @Override protected void onDestroy() { if (inst == this) inst = null; super.onDestroy(); }
    }
}
