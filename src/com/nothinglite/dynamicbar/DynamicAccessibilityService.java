package com.nothinglite.dynamicbar;

import android.accessibilityservice.AccessibilityService;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;

/**
 * Accessibility-backed overlay so the Dynamic Bar draws TRUE ABOVE Android's
 * status bar notification icons & right-side network speed, and captures taps
 * reliably right over the punch-hole camera cutout.
 */
public class DynamicAccessibilityService extends AccessibilityService {

    public static volatile boolean isConnected = false;
    private DynamicNotchController controller;

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        isConnected = true;
        // Stop fallback service if running so we don't draw two bars!
        try { stopService(new android.content.Intent(this, DynamicOverlayService.class)); } catch (Throwable ignored) {}
        controller = new DynamicNotchController(this, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY);
        controller.attach();
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        // No screen content reading — only used for status-bar-top Z-order overlay!
    }

    @Override
    public void onInterrupt() {}

    @Override
    public void onDestroy() {
        isConnected = false;
        if (controller != null) { controller.detach(); controller = null; }
        super.onDestroy();
    }
}
