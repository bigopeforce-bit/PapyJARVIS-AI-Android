package com.papyjarvis.al;

import android.accessibilityservice.AccessibilityService;
import android.view.accessibility.AccessibilityEvent;

/**
 * Accessibility service for PapyJARVIS-Al-Android.
 * Gives the app's accessibility agent access to window content and
 * touch exploration so the device UI can be inspected/controlled.
 */
public class PapyJarvisAccessibilityService extends AccessibilityService {
    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        // Intentionally empty: the accessibility service grants the app
        // access to accessibility events via the XML service config.
    }

    @Override
    public void onInterrupt() {
        // No interruption handling needed.
    }
}
