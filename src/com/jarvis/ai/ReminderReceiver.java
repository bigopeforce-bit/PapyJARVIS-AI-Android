package com.jarvis.ai;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public class ReminderReceiver extends BroadcastReceiver {

    public static void schedule(Context ctx, String message, int delayMinutes) {
        long triggerAt = System.currentTimeMillis() + Math.max(1, delayMinutes) * 60_000L;
        Intent i = new Intent(ctx, ReminderReceiver.class);
        i.putExtra("msg", message);
        int reqCode = (int) (System.currentTimeMillis() & 0x7fffffff);
        PendingIntent pi = PendingIntent.getBroadcast(ctx, reqCode, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
        if (am != null) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi);
        }
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        String msg = intent.getStringExtra("msg");
        if (msg == null || msg.isEmpty()) msg = "Reminder, Sir.";

        NotificationManager nm = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null) {
            Notification n = new Notification.Builder(context, "jarvis_core_channel")
                .setContentTitle("J.A.R.V.I.S. // REMINDER")
                .setContentText(msg)
                .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
                .setAutoCancel(true)
                .build();
            nm.notify((int) (System.currentTimeMillis() & 0x7fff), n);
        }

        if (JarvisPrefs.isVoiceReplyEnabled(context)) {
            Intent svc = new Intent(context, JarvisService.class);
            svc.setAction(JarvisService.ACTION_SPEAK);
            svc.putExtra(JarvisService.EXTRA_TEXT, "Reminder, Sir: " + msg);
            context.startForegroundService(svc);
        }
    }
}
