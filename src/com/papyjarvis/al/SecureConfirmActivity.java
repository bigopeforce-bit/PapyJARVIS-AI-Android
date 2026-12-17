package com.papyjarvis.al;

import android.app.Activity;
import android.app.KeyguardManager;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.widget.Toast;

/** Biometric/PIN gate for dangerous commands: only forwards confirm after device unlock. */
public class SecureConfirmActivity extends Activity {

    private static final int REQ_UNLOCK = 901;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        boolean appLock = getIntent().getBooleanExtra("app_lock", false);
        KeyguardManager km = (KeyguardManager) getSystemService(KEYGUARD_SERVICE);
        Intent challenge = null;
        if (appLock && km == null) { finish(); return; }
        if (km != null) {
            if (Build.VERSION.SDK_INT >= 26 && km.isDeviceSecure()) {
                challenge = km.createConfirmDeviceCredentialIntent("Confirm action", "Unlock to approve this dangerous command.");
            } else if (Build.VERSION.SDK_INT < 26 && km.isKeyguardSecure()) {
                challenge = km.createConfirmDeviceCredentialIntent("Confirm action", "Unlock to approve this dangerous command.");
            }
        }
        if (challenge != null) {
            startActivityForResult(challenge, REQ_UNLOCK);
        } else {
            Toast.makeText(this, "No device lock set; confirm gate cannot be used.", Toast.LENGTH_LONG).show();
            finish();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_UNLOCK) {
            if (resultCode == RESULT_OK) {
                if (getIntent().getBooleanExtra("app_lock", false)) {
                    AppLock.markUnlocked();
                    Intent mi = new Intent(this, MainActivity.class);
                    mi.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
                    startActivity(mi);
                    finish();
                    return;
                }
                Intent i = new Intent(this, PapyJarvisService.class);
                i.setAction(PapyJarvisService.ACTION_CONFIRM_DANGEROUS);
                startForegroundService(i);
                Toast.makeText(this, "Approved, Sir.", Toast.LENGTH_SHORT).show();
            } else {
                Intent i = new Intent(this, PapyJarvisService.class);
                i.setAction(PapyJarvisService.ACTION_CANCEL_DANGEROUS);
                startForegroundService(i);
                Toast.makeText(this, "Cancelled, Sir.", Toast.LENGTH_SHORT).show();
            }
            finish();
        }
    }
}
