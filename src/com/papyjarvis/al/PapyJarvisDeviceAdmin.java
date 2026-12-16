package com.papyjarvis.al;

import android.app.admin.DeviceAdminReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * Device admin receiver for PapyJARVIS-Al-Android.
 * The user activates this app as a Device Admin via
 * Settings > Security > Device admin / PIN security.
 */
public class PapyJarvisDeviceAdmin extends DeviceAdminReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        // Device admin activation happens through the system Settings UI.
    }
}
