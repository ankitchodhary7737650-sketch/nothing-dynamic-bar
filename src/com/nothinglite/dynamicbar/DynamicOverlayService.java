package com.nothinglite.dynamicbar;

import android.animation.ValueAnimator;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.ServiceInfo;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.media.AudioManager;
import android.media.session.MediaController;
import android.media.session.PlaybackState;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public class DynamicOverlayService extends Service {

    public static final String ACTION_UPDATE_STYLE = "com.nothinglite.dynamicbar.UPDATE_STYLE";
    public static final String ACTION_STOP = "com.nothinglite.dynamicbar.STOP_OVERLAY";
    private static final String CHANNEL_ID = "nothing_dynamic_overlay";
    private static final int NOTIF_ID = 301;

    public static volatile boolean isRunning = false;

    private WindowManager wm;
    private WindowManager.LayoutParams lp;
    private LinearLayout pillRoot, compactRow, expandedBox;
    private View redDot;
    private TextView compactLeft, compactRight, expTitle, expSub, expDetail, closeBtn, btnPrev, btnPlay, btnNext, btnTorch, btnOpenActive;
    private GradientDrawable pillBg, dotBg;

    private boolean expanded = false;
    private boolean torchOn = false;
    private String alertTitle = "", alertText = "", alertApp = "", activeOpenKey = "";
    private long alertUntil = 0L;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final SimpleDateFormat timeFmt = new SimpleDateFormat("HH:mm", Locale.getDefault());
    private final SimpleDateFormat dateFmt = new SimpleDateFormat("EEE · dd MMM", Locale.getDefault());

    private final Runnable ticker = new Runnable() {
        @Override
        public void run() {
            updateLiveState();
            handler.postDelayed(this, 1000);
        }
    };

    private final BroadcastReceiver eventRx = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            String kind = intent.getStringExtra("kind");
            if (!"removed".equals(kind)) {
                alertApp = safe(intent.getStringExtra("app"));
                alertTitle = safe(intent.getStringExtra("title"));
                alertText = safe(intent.getStringExtra("text"));
                activeOpenKey = safe(intent.getStringExtra("key"));
                alertUntil = System.currentTimeMillis() + 6000L;
                pulseBorder("#D71921");
            }
            updateLiveState();
        }
    };

    private static String safe(String s) { return s == null ? "" : s; }

    @Override
    public void onCreate() {
        super.onCreate();
        if (!Settings.canDrawOverlays(this)) { stopSelf(); return; }
        isRunning = true;
        startForegroundSafe();
        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        buildOverlay();
        IntentFilter f = new IntentFilter(DynamicNotifService.ACTION_NEW_EVENT);
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(eventRx, f, Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(eventRx, f);
        handler.post(ticker);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null) {
            if (ACTION_STOP.equals(intent.getAction())) { stopSelf(); return START_NOT_STICKY; }
            if (ACTION_UPDATE_STYLE.equals(intent.getAction())) applyStyle();
        }
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        isRunning = false;
        handler.removeCallbacks(ticker);
        try { unregisterReceiver(eventRx); } catch (Throwable ignored) {}
        try { if (pillRoot != null && wm != null) wm.removeView(pillRoot); } catch (Throwable ignored) {}
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) { return null; }

    private void startForegroundSafe() {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (nm != null && Build.VERSION.SDK_INT >= 26) {
            NotificationChannel ch = new NotificationChannel(CHANNEL_ID, "Dynamic Bar Overlay", NotificationManager.IMPORTANCE_MIN);
            ch.setShowBadge(false);
            nm.createNotificationChannel(ch);
        }
        Intent open = new Intent(this, MainActivity.class);
        PendingIntent pi = PendingIntent.getActivity(this, 1, open, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification n = new Notification.Builder(this, CHANNEL_ID)
                .setContentTitle("Nothing Dynamic Bar Active")
                .setContentText("Live overlay running")
                .setSmallIcon(android.R.drawable.ic_menu_compass)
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

    private int dp(int val) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, val, getResources().getDisplayMetrics()));
    }

    private void buildOverlay() {
        pillRoot = new LinearLayout(this);
        pillRoot.setOrientation(LinearLayout.VERTICAL);
        pillRoot.setGravity(Gravity.CENTER_HORIZONTAL);
        pillRoot.setPadding(dp(12), dp(6), dp(12), dp(6));
        pillBg = new GradientDrawable();
        pillRoot.setBackground(pillBg);
        pillRoot.setElevation(dp(10));

        compactRow = new LinearLayout(this);
        compactRow.setOrientation(LinearLayout.HORIZONTAL);
        compactRow.setGravity(Gravity.CENTER_VERTICAL);
        compactRow.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        redDot = new View(this);
        dotBg = new GradientDrawable();
        dotBg.setShape(GradientDrawable.OVAL);
        dotBg.setColor(Color.parseColor("#D71921"));
        redDot.setBackground(dotBg);
        LinearLayout.LayoutParams dotLp = new LinearLayout.LayoutParams(dp(7), dp(7));
        dotLp.setMarginEnd(dp(8));
        compactRow.addView(redDot, dotLp);

        compactLeft = new TextView(this);
        compactLeft.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        compactLeft.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        compactLeft.setSingleLine(true);
        compactLeft.setEllipsize(TextUtils.TruncateAt.END);
        compactRow.addView(compactLeft, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        compactRight = new TextView(this);
        compactRight.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        compactRight.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        compactRight.setSingleLine(true);
        LinearLayout.LayoutParams rightLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        rightLp.setMarginStart(dp(8));
        compactRow.addView(compactRight, rightLp);
        pillRoot.addView(compactRow);

        expandedBox = new LinearLayout(this);
        expandedBox.setOrientation(LinearLayout.VERTICAL);
        expandedBox.setVisibility(View.GONE);
        LinearLayout.LayoutParams expLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        expLp.topMargin = dp(4);
        pillRoot.addView(expandedBox, expLp);

        LinearLayout topRow = new LinearLayout(this);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout textCol = new LinearLayout(this);
        textCol.setOrientation(LinearLayout.VERTICAL);
        expTitle = new TextView(this);
        expTitle.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        expTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        expTitle.setSingleLine(true);
        expTitle.setEllipsize(TextUtils.TruncateAt.END);
        expSub = new TextView(this);
        expSub.setTypeface(Typeface.MONOSPACE);
        expSub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        textCol.addView(expTitle);
        textCol.addView(expSub);
        topRow.addView(textCol, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        closeBtn = makeChip("×");
        closeBtn.setOnClickListener(v -> toggleExpand());
        topRow.addView(closeBtn);
        expandedBox.addView(topRow);

        expDetail = new TextView(this);
        expDetail.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        expDetail.setMaxLines(2);
        expDetail.setEllipsize(TextUtils.TruncateAt.END);
        expDetail.setPadding(0, dp(6), 0, dp(8));
        expandedBox.addView(expDetail);

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.CENTER);

        btnPrev = makeChip("‹‹");
        btnPrev.setOnClickListener(v -> mediaAction("prev"));
        btnPlay = makeChip("⏯");
        btnPlay.setOnClickListener(v -> mediaAction("playpause"));
        btnNext = makeChip("››");
        btnNext.setOnClickListener(v -> mediaAction("next"));
        btnTorch = makeChip("⚡");
        btnTorch.setOnClickListener(v -> toggleTorch());
        btnOpenActive = makeChip("Open");
        btnOpenActive.setOnClickListener(v -> {
            toggleExpand();
            if (!activeOpenKey.isEmpty() && DynamicNotifService.openPendingIntent(activeOpenKey)) return;
            Intent open = new Intent(this, MainActivity.class);
            open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            startActivity(open);
        });

        View[] btns = { btnPrev, btnPlay, btnNext, btnTorch, btnOpenActive };
        for (int i = 0; i < btns.length; i++) {
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(0, dp(34), 1f);
            if (i > 0) blp.setMarginStart(dp(6));
            actions.addView(btns[i], blp);
        }
        expandedBox.addView(actions);

        pillRoot.setOnClickListener(v -> toggleExpand());

        lp = new WindowManager.LayoutParams(
                dp(Prefs.getWidthDp(this)),
                dp(Prefs.getHeightDp(this)),
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        lp.y = dp(Prefs.getTopOffsetDp(this));

        applyStyle();
        updateLiveState();
        wm.addView(pillRoot, lp);
    }

    private TextView makeChip(String label) {
        TextView tv = new TextView(this);
        tv.setText(label);
        tv.setGravity(Gravity.CENTER);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        tv.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        tv.setTextColor(Color.WHITE);
        tv.setPadding(dp(8), dp(6), dp(8), dp(6));
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(14));
        bg.setColor(Color.parseColor("#2AFFFFFF"));
        tv.setBackground(bg);
        return tv;
    }

    private void applyStyle() {
        if (pillRoot == null || lp == null) return;
        boolean dark = Prefs.isDarkPill(this);
        boolean glyph = Prefs.isGlyphEnabled(this);
        pillBg.setColor(dark ? Color.parseColor("#F20A0A0A") : Color.parseColor("#F6FFFFFF"));
        pillBg.setCornerRadius(dp(Prefs.getRadiusDp(this)));
        pillBg.setStroke(dp(1), glyph
                ? (dark ? Color.parseColor("#55FFFFFF") : Color.parseColor("#44D71921"))
                : (dark ? Color.parseColor("#28FFFFFF") : Color.parseColor("#22000000")));
        int fg = dark ? Color.WHITE : Color.parseColor("#111111");
        int muted = dark ? Color.parseColor("#9A9A9A") : Color.parseColor("#555555");
        compactLeft.setTextColor(fg);
        expTitle.setTextColor(fg);
        expSub.setTextColor(muted);
        expDetail.setTextColor(muted);
        int chipBg = dark ? Color.parseColor("#2AFFFFFF") : Color.parseColor("#16000000");
        TextView[] chips = { closeBtn, btnPrev, btnPlay, btnNext, btnTorch, btnOpenActive };
        for (TextView tv : chips) {
            if (tv == null) continue;
            GradientDrawable bg = new GradientDrawable();
            bg.setCornerRadius(dp(14));
            bg.setColor(chipBg);
            tv.setBackground(bg);
            tv.setTextColor((tv == btnTorch && torchOn) ? Color.parseColor("#D71921") : fg);
        }

        if (!expanded) {
            lp.width = dp(Prefs.getWidthDp(this));
            lp.height = dp(Prefs.getHeightDp(this));
        } else {
            lp.width = dp(Math.min(344, Math.max(300, Prefs.getWidthDp(this) + 72)));
            lp.height = WindowManager.LayoutParams.WRAP_CONTENT;
        }
        lp.y = dp(Prefs.getTopOffsetDp(this));
        try { wm.updateViewLayout(pillRoot, lp); } catch (Throwable ignored) {}
    }

    private void pulseBorder(String hex) {
        if (!Prefs.isGlyphEnabled(this)) return;
        pillBg.setStroke(dp(2), Color.parseColor(hex));
        handler.postDelayed(this::applyStyle, 950);
    }

    private void toggleExpand() {
        expanded = !expanded;
        if (expanded) {
            expandedBox.setVisibility(View.VISIBLE);
            compactRow.setVisibility(View.GONE);
            animateWidth(lp.width, dp(Math.min(344, Math.max(300, Prefs.getWidthDp(this) + 72))));
            lp.height = WindowManager.LayoutParams.WRAP_CONTENT;
            pillRoot.setPadding(dp(16), dp(14), dp(16), dp(14));
        } else {
            expandedBox.setVisibility(View.GONE);
            compactRow.setVisibility(View.VISIBLE);
            animateWidth(lp.width, dp(Prefs.getWidthDp(this)));
            lp.height = dp(Prefs.getHeightDp(this));
            pillRoot.setPadding(dp(12), dp(6), dp(12), dp(6));
        }
        try { wm.updateViewLayout(pillRoot, lp); } catch (Throwable ignored) {}
        updateLiveState();
    }

    private void animateWidth(int from, int to) {
        ValueAnimator anim = ValueAnimator.ofInt(from, to);
        anim.setDuration(220);
        anim.setInterpolator(new DecelerateInterpolator());
        anim.addUpdateListener(a -> {
            if (pillRoot == null || lp == null) return;
            lp.width = (int) a.getAnimatedValue();
            try { wm.updateViewLayout(pillRoot, lp); } catch (Throwable ignored) {}
        });
        anim.start();
    }

    private void updateLiveState() {
        SharedPreferences p = Prefs.get(this);
        Date now = new Date();
        String hm = timeFmt.format(now);
        String dt = dateFmt.format(now).toUpperCase(Locale.getDefault());
        int bat = DynamicWidgetProvider.getBatteryPct(this);
        boolean chg = DynamicWidgetProvider.isCharging(this);
        boolean dark = Prefs.isDarkPill(this);
        int mutedColor = dark ? Color.parseColor("#B0B0B0") : Color.parseColor("#555555");

        // Priority 1: Active REAL Call
        String callRaw = p.getString(Prefs.KEY_LAST_CALL, "");
        if (!callRaw.isEmpty()) {
            try {
                JSONObject c = new JSONObject(callRaw);
                activeOpenKey = c.optString("key", "");
                dotBg.setColor(Color.parseColor("#38D96C"));
                compactLeft.setText(c.optString("title", "Call"));
                compactRight.setText("CALL");
                compactRight.setTextColor(Color.parseColor("#38D96C"));
                expTitle.setText(c.optString("title", "Active Call"));
                expSub.setText(c.optString("app", "PHONE"));
                expDetail.setText(c.optString("text", "Tap Open to view call"));
                return;
            } catch (Throwable ignored) {}
        }

        // Priority 2: Fresh Notification pop-in (6s)
        if (!alertTitle.isEmpty() && System.currentTimeMillis() < alertUntil) {
            dotBg.setColor(Color.parseColor("#D71921"));
            compactLeft.setText(alertTitle);
            compactRight.setText("NEW");
            compactRight.setTextColor(Color.parseColor("#D71921"));
            expTitle.setText(alertTitle);
            expSub.setText(alertApp);
            expDetail.setText(alertText);
            return;
        }

        // Priority 3: Active REAL Delivery / Ride
        String delRaw = p.getString(Prefs.KEY_LAST_DELIVERY, "");
        if (!delRaw.isEmpty()) {
            try {
                JSONObject d = new JSONObject(delRaw);
                activeOpenKey = d.optString("key", "");
                dotBg.setColor(Color.parseColor("#38D96C"));
                compactLeft.setText(d.optString("app", "Order"));
                compactRight.setText(d.optInt("progress", -1) >= 0 ? d.optInt("progress") + "%" : "LIVE");
                compactRight.setTextColor(Color.parseColor("#38D96C"));
                expTitle.setText(d.optString("title", d.optString("app", "Delivery")));
                expSub.setText(d.optString("app", "ORDER") + " · LIVE");
                expDetail.setText(d.optString("text", ""));
                return;
            } catch (Throwable ignored) {}
        }

        // Priority 4: Active REAL Maps Navigation
        String navRaw = p.getString(Prefs.KEY_LAST_NAV, "");
        if (!navRaw.isEmpty()) {
            try {
                JSONObject n = new JSONObject(navRaw);
                activeOpenKey = n.optString("key", "");
                dotBg.setColor(Color.parseColor("#52A8FF"));
                compactLeft.setText(n.optString("title", "Maps"));
                compactRight.setText("NAV");
                compactRight.setTextColor(Color.parseColor("#52A8FF"));
                expTitle.setText(n.optString("title", "Navigation"));
                expSub.setText(n.optString("app", "MAPS"));
                expDetail.setText(n.optString("text", ""));
                return;
            } catch (Throwable ignored) {}
        }

        // Priority 5: Active REAL Media Playback
        JSONObject media = DynamicNotifService.getActiveMediaJson(this);
        if (media.optBoolean("active", false) && media.optBoolean("playing", false)) {
            dotBg.setColor(Color.parseColor("#D71921"));
            compactLeft.setText(media.optString("title", "Playing"));
            compactRight.setText("♪");
            compactRight.setTextColor(Color.parseColor("#D71921"));
            expTitle.setText(media.optString("title", ""));
            expSub.setText("NOW PLAYING · " + media.optString("artist", ""));
            expDetail.setText("Real media session active");
            return;
        }

        // Priority 6: Active REAL Timer
        long endMs = p.getLong(Prefs.KEY_TIMER_END_MS, 0L);
        if (endMs > System.currentTimeMillis()) {
            long rem = (endMs - System.currentTimeMillis()) / 1000L;
            String rt = String.format(Locale.US, "%02d:%02d", rem / 60, rem % 60);
            dotBg.setColor(Color.parseColor("#D71921"));
            compactLeft.setText("TIMER");
            compactRight.setText(rt);
            compactRight.setTextColor(Color.parseColor("#D71921"));
            expTitle.setText(rt);
            expSub.setText("TIMER RUNNING");
            expDetail.setText("Countdown active");
            return;
        }

        // Idle: Real Clock + Real Battery %
        activeOpenKey = "";
        dotBg.setColor(Color.parseColor(chg ? "#38D96C" : "#D71921"));
        compactLeft.setText(hm);
        compactRight.setText(bat + "%" + (chg ? "⚡" : ""));
        compactRight.setTextColor(chg ? Color.parseColor("#38D96C") : mutedColor);
        expTitle.setText(hm);
        expSub.setText(dt + " · " + bat + "%" + (chg ? " CHARGING" : ""));
        String wRaw = p.getString(Prefs.KEY_WEATHER_JSON, "");
        if (!wRaw.isEmpty()) {
            try {
                JSONObject w = new JSONObject(wRaw);
                expDetail.setText(w.optString("city") + " · " + w.optInt("temp") + "°C " + w.optString("cond"));
            } catch (Throwable ignored) { expDetail.setText("Tap Open to manage Dynamic Bar"); }
        } else {
            expDetail.setText("Tap Open to manage Dynamic Bar");
        }
    }

    private void mediaAction(String act) {
        MediaController mc = DynamicNotifService.getActiveMediaController(this);
        if (mc != null) {
            try {
                MediaController.TransportControls tc = mc.getTransportControls();
                PlaybackState ps = mc.getPlaybackState();
                boolean playing = ps != null && ps.getState() == PlaybackState.STATE_PLAYING;
                if ("playpause".equals(act)) { if (playing) tc.pause(); else tc.play(); }
                else if ("next".equals(act)) tc.skipToNext();
                else if ("prev".equals(act)) tc.skipToPrevious();
                return;
            } catch (Throwable ignored) {}
        }
        int code = "next".equals(act) ? KeyEvent.KEYCODE_MEDIA_NEXT
                : "prev".equals(act) ? KeyEvent.KEYCODE_MEDIA_PREVIOUS
                : KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE;
        try {
            AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
            if (am == null) return;
            long t = SystemClock.uptimeMillis();
            am.dispatchMediaKeyEvent(new KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, 0));
            am.dispatchMediaKeyEvent(new KeyEvent(t, t, KeyEvent.ACTION_UP, code, 0));
        } catch (Throwable ignored) {}
    }

    private void toggleTorch() {
        try {
            CameraManager cm = (CameraManager) getSystemService(CAMERA_SERVICE);
            if (cm == null) return;
            for (String id : cm.getCameraIdList()) {
                Boolean hasFlash = cm.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE);
                if (Boolean.TRUE.equals(hasFlash)) {
                    torchOn = !torchOn;
                    cm.setTorchMode(id, torchOn);
                    if (btnTorch != null) {
                        int normalFg = Prefs.isDarkPill(this) ? Color.WHITE : Color.parseColor("#111111");
                        btnTorch.setTextColor(torchOn ? Color.parseColor("#D71921") : normalFg);
                    }
                    break;
                }
            }
        } catch (Throwable ignored) {}
    }
}
