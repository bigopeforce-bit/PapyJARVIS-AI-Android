package com.papyjarvis.al;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.media.AudioManager;
import android.view.KeyEvent;

/** Turns a single wired/Bluetooth headset button press into on-demand voice. */
public class HeadsetButtonReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context ctx, Intent intent) {
        if (intent == null || !Intent.ACTION_MEDIA_BUTTON.equals(intent.getAction())) return;
        if (!PapyJarvisPrefs.isHeadsetTriggerEnabled(ctx)) return;
        KeyEvent key = intent.getParcelableExtra(Intent.EXTRA_KEY_EVENT);
        if (key == null || key.getAction() != KeyEvent.ACTION_DOWN) return;
        int code = key.getKeyCode();
        if (code != KeyEvent.KEYCODE_HEADSETHOOK && code != KeyEvent.KEYCODE_MEDIA_PLAY && code != KeyEvent.KEYCODE_MEDIA_PAUSE) return;
        Intent i = new Intent(ctx, PapyJarvisService.class);
        i.setAction(PapyJarvisService.ACTION_HEADSET_TOGGLE);
        ctx.startForegroundService(i);
    }
}
