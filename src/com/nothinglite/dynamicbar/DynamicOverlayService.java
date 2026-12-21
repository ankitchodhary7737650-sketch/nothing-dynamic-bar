package com.nothinglite.dynamicbar;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;
import android.provider.Settings;
import android.view.WindowManager;

public class DynamicOverlayService extends Service {

    public static final String ACTION_UPDATE_STYLE = "com.nothinglite.dynamicbar.UPDATE_STYLE";
    public static final String ACTION_TEST_POPUP = "com.nothinglite.dynamicbar.TEST_POPUP";
    public static final String ACTION_STOP = "com.nothinglite.dynamicbar.STOP_OVERLAY";
    private static final String CHANNEL_ID = "nothing_dynamic_overlay";
    private static final int NOTIF_ID = 301;

    public static volatile boolean isRunning = false;
    private DynamicNotchController controller;

    @Override
    public void onCreate() {
        super.onCreate();
        // If Accessibility overlay is already active, don't create a duplicate bar!
        if (DynamicAccessibilityService.isConnected) { stopSelf(); return; }
        if (!Settings.canDrawOverlays(this)) { stopSelf(); return; }
        isRunning = true;
        startForegroundSafe();
        controller = new DynamicNotchController(this, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY);
        controller.attach();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null) {
            String act = intent.getAction();
            if (ACTION_STOP.equals(act)) { stopSelf(); return START_NOT_STICKY; }
            if (ACTION_UPDATE_STYLE.equals(act) && DynamicNotchController.active != null) {
                DynamicNotchController.active.applyInstantStyle(true);
            }
            if (ACTION_TEST_POPUP.equals(act) && DynamicNotchController.active != null) {
                DynamicNotchController.active.showNotifPopup(
                        getPackageName(),
                        "DYNAMIC BAR", "Notification Pop-up",
                        "Auto-hides behind camera after timer completes.",
                        "", "#5FE2FF");
            }
        }
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        isRunning = false;
        if (controller != null) { controller.detach(); controller = null; }
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) { return null; }

    private void startForegroundSafe() {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (nm != null && Build.VERSION.SDK_INT >= 26) {
            NotificationChannel ch = new NotificationChannel(CHANNEL_ID, "Dynamic Bar Overlay", NotificationManager.IMPORTANCE_MIN);
            ch.setShowBadge(false);
            ch.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
            nm.createNotificationChannel(ch);
        }
        Intent open = new Intent(this, MainActivity.class);
        PendingIntent pi = PendingIntent.getActivity(this, 1, open, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification n = new Notification.Builder(this, CHANNEL_ID)
                .setContentTitle("Nothing Dynamic Bar Active")
                .setContentText("AB Studio")
                .setSmallIcon(android.R.drawable.ic_menu_compass)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setContentIntent(pi)
                .setOngoing(true)
                .build();
        try {
            if (Build.VERSION.SDK_INT >= 34) startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
            else startForeground(NOTIF_ID, n);
        } catch (Throwable ignored) {
            try { startForeground(NOTIF_ID, n); } catch (Throwable ignored2) {}
        }
    }
}
