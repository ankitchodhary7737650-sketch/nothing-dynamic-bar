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
    private long lastAiTriggerMs = 0L;
    private String lastAiPkg = "";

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
        if (event == null || controller == null || !Prefs.isBarEnabled(this)) return;
        if (event.getEventType() != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return;
        CharSequence pkgCs = event.getPackageName();
        CharSequence clsCs = event.getClassName();
        if (pkgCs == null) return;
        String pkg = pkgCs.toString();
        String cls = clsCs != null ? clsCs.toString().toLowerCase(java.util.Locale.US) : "";

        // Detect REAL AI voice assistants (OK Google / Gemini Live / ChatGPT / Perplexity / Copilot)!
        String aiLabel = null;
        if ("com.google.android.apps.bard".equals(pkg)) {
            aiLabel = "Gemini Live";
        } else if ("com.openai.chatgpt".equals(pkg) && (cls.contains("voice") || cls.contains("assistant") || cls.contains("live") || cls.contains("main"))) {
            aiLabel = "ChatGPT";
        } else if ("com.google.android.googlequicksearchbox".equals(pkg)
                && (cls.contains("assistant") || cls.contains("gemini") || cls.contains("nga") || cls.contains("robin") || cls.contains("voice"))) {
            aiLabel = "Gemini Live";
        } else if ("ai.perplexity.app.android".equals(pkg)) {
            aiLabel = "Perplexity";
        } else if ("com.microsoft.copilot".equals(pkg)) {
            aiLabel = "Copilot";
        }

        if (aiLabel != null) {
            long now = System.currentTimeMillis();
            if (!pkg.equals(lastAiPkg) || (now - lastAiTriggerMs) > 6000L) {
                lastAiPkg = pkg;
                lastAiTriggerMs = now;
                controller.showAiVoicePopup(aiLabel, pkg);
            }
        }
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
