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
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.media.AudioManager;
import android.media.session.MediaController;
import android.media.session.PlaybackState;
import android.net.TrafficStats;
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
import android.view.animation.OvershootInterpolator;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import org.json.JSONObject;

import java.util.Locale;

public class DynamicOverlayService extends Service {

    public static final String ACTION_UPDATE_STYLE = "com.nothinglite.dynamicbar.UPDATE_STYLE";
    public static final String ACTION_TEST_POPUP = "com.nothinglite.dynamicbar.TEST_POPUP";
    public static final String ACTION_STOP = "com.nothinglite.dynamicbar.STOP_OVERLAY";
    private static final String CHANNEL_ID = "nothing_dynamic_overlay";
    private static final int NOTIF_ID = 301;

    public static volatile boolean isRunning = false;

    private enum Mode { HIDDEN, COMPACT, POPUP }

    private WindowManager wm;
    private WindowManager.LayoutParams lp;
    private LinearLayout pillRoot, compactRow, expandedBox;
    private View liveDot, eq1, eq2, eq3;
    private LinearLayout eqBox;
    private TextView compactLeft, compactRight, expKicker, expTitle, expText, expNet;
    private TextView closeBtn, btnPrev, btnPlay, btnNext, btnTorch, btnOpen;
    private ProgressBar progressBar;

    private GradientDrawable outerGlow, glassBody, sheenLayer, dotBg;
    private ValueAnimator glowAnim;
    private ValueAnimator widthAnim;

    private Mode curMode = Mode.HIDDEN;
    private boolean userExpanded = false;
    private boolean torchOn = false;
    private boolean wasPlaying = false;
    private String lastTrackTitle = "";

    private String popupApp = "", popupTitle = "", popupText = "", popupAccent = "#5FE2FF", activeOpenKey = "";
    private String activePkg = "";
    private long popupUntil = 0L;
    private int currentGlowColor = Color.parseColor("#5FE2FF");

    // Live network speed tracking
    private long lastTotalBytes = -1L;
    private long lastSpeedTime = 0L;
    private String netSpeedTxt = "0 KB/s";

    private final Handler handler = new Handler(Looper.getMainLooper());
    private int eqStep = 0;

    private final Runnable ticker = new Runnable() {
        @Override
        public void run() {
            updateNetSpeed();
            updateLiveState();
            animateEqStep();
            handler.postDelayed(this, 650);
        }
    };

    private final BroadcastReceiver eventRx = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            String kind = intent.getStringExtra("kind");
            if (!"removed".equals(kind)) {
                popupApp = safe(intent.getStringExtra("app"));
                popupTitle = safe(intent.getStringExtra("title"));
                popupText = safe(intent.getStringExtra("text"));
                activeOpenKey = safe(intent.getStringExtra("key"));
                popupAccent = safe(intent.getStringExtra("accent"));
                if (popupAccent.isEmpty()) popupAccent = "#D71921";
                int hideMs = Math.max(2, Prefs.getAutoHideSec(DynamicOverlayService.this)) * 1000;
                popupUntil = System.currentTimeMillis() + hideMs;
                userExpanded = false;
                setGlowAccent(popupAccent);
                transitionTo(Mode.POPUP);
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
        startGlowBreath();

        IntentFilter f = new IntentFilter(DynamicNotifService.ACTION_NEW_EVENT);
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(eventRx, f, Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(eventRx, f);
        handler.post(ticker);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null) {
            String act = intent.getAction();
            if (ACTION_STOP.equals(act)) { stopSelf(); return START_NOT_STICKY; }
            if (ACTION_UPDATE_STYLE.equals(act)) applyGlassTheme();
            if (ACTION_TEST_POPUP.equals(act)) {
                popupApp = "DYNAMIC BAR";
                popupTitle = "Liquid Glass Auto Pop-up";
                popupText = "Notification aate hi ye khud khulega aur camera ke peeche chala jaayega.";
                popupAccent = "#5FE2FF";
                activeOpenKey = "";
                popupUntil = System.currentTimeMillis() + (Math.max(3, Prefs.getAutoHideSec(this)) * 1000L);
                setGlowAccent(popupAccent);
                transitionTo(Mode.POPUP);
                updateLiveState();
            }
        }
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        isRunning = false;
        handler.removeCallbacks(ticker);
        if (glowAnim != null) glowAnim.cancel();
        if (widthAnim != null) widthAnim.cancel();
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
            ch.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
            nm.createNotificationChannel(ch);
        }
        Intent open = new Intent(this, MainActivity.class);
        PendingIntent pi = PendingIntent.getActivity(this, 1, open, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification n = new Notification.Builder(this, CHANNEL_ID)
                .setContentTitle("Nothing Dynamic Bar Active")
                .setContentText("Liquid Glass overlay listening for live alerts & music")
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

    private int dp(int val) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, val, getResources().getDisplayMetrics()));
    }

    private void buildOverlay() {
        pillRoot = new LinearLayout(this);
        pillRoot.setOrientation(LinearLayout.VERTICAL);
        pillRoot.setGravity(Gravity.CENTER);
        pillRoot.setPadding(dp(12), dp(5), dp(12), dp(5));
        pillRoot.setElevation(dp(18));

        // 3-layer Liquid Glass Drawable: outer iridescent glow -> frosted glass body -> top specular sheen
        outerGlow = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                new int[] { 0x665FE2FF, 0x55FFFFFF, 0x66D71921 });
        glassBody = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[] { 0xE6141923, 0xEE06070A });
        sheenLayer = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[] { 0x38FFFFFF, 0x00FFFFFF });

        LayerDrawable glass = new LayerDrawable(new Drawable[] { outerGlow, glassBody, sheenLayer });
        glass.setLayerInset(1, dp(2), dp(2), dp(2), dp(2));
        glass.setLayerInset(2, dp(6), dp(3), dp(6), dp(18));
        pillRoot.setBackground(glass);

        // Compact row (NO clock, NO battery!)
        compactRow = new LinearLayout(this);
        compactRow.setOrientation(LinearLayout.HORIZONTAL);
        compactRow.setGravity(Gravity.CENTER_VERTICAL);
        compactRow.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        liveDot = new View(this);
        dotBg = new GradientDrawable();
        dotBg.setShape(GradientDrawable.OVAL);
        dotBg.setColor(Color.parseColor("#5FE2FF"));
        liveDot.setBackground(dotBg);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(dp(7), dp(7));
        dlp.setMarginEnd(dp(7));
        compactRow.addView(liveDot, dlp);

        // Mini equalizer bars for Music
        eqBox = new LinearLayout(this);
        eqBox.setOrientation(LinearLayout.HORIZONTAL);
        eqBox.setGravity(Gravity.CENTER_VERTICAL);
        eq1 = makeEqBar("#FFFFFF"); eq2 = makeEqBar("#D71921"); eq3 = makeEqBar("#5FE2FF");
        eqBox.addView(eq1); eqBox.addView(eq2); eqBox.addView(eq3);
        eqBox.setVisibility(View.GONE);
        LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, dp(14));
        elp.setMarginEnd(dp(6));
        compactRow.addView(eqBox, elp);

        compactLeft = new TextView(this);
        compactLeft.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        compactLeft.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        compactLeft.setSingleLine(true);
        compactLeft.setEllipsize(TextUtils.TruncateAt.END);
        compactRow.addView(compactLeft, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        compactRight = new TextView(this);
        compactRight.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        compactRight.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        compactRight.setSingleLine(true);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        rlp.setMarginStart(dp(6));
        compactRow.addView(compactRight, rlp);

        pillRoot.addView(compactRow);

        // Expanded Liquid Glass Popup
        expandedBox = new LinearLayout(this);
        expandedBox.setOrientation(LinearLayout.VERTICAL);
        expandedBox.setVisibility(View.GONE);
        pillRoot.addView(expandedBox, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        LinearLayout topRow = new LinearLayout(this);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);

        expKicker = new TextView(this);
        expKicker.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        expKicker.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f);
        expKicker.setTextColor(Color.parseColor("#7CE8FF"));
        topRow.addView(expKicker, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        // Subtle live network speed badge sitting behind/inside top strip
        expNet = new TextView(this);
        expNet.setTypeface(Typeface.MONOSPACE);
        expNet.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9);
        expNet.setTextColor(Color.parseColor("#9DA8B8"));
        expNet.setPadding(0, 0, dp(8), 0);
        topRow.addView(expNet);

        closeBtn = makeChip("×");
        closeBtn.setOnClickListener(v -> hideBackToCamera());
        topRow.addView(closeBtn);
        expandedBox.addView(topRow);

        expTitle = new TextView(this);
        expTitle.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        expTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        expTitle.setSingleLine(true);
        expTitle.setEllipsize(TextUtils.TruncateAt.END);
        expTitle.setPadding(0, dp(4), 0, 0);
        expandedBox.addView(expTitle);

        expText = new TextView(this);
        expText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        expText.setMaxLines(2);
        expText.setEllipsize(TextUtils.TruncateAt.END);
        expText.setPadding(0, dp(2), 0, dp(6));
        expandedBox.addView(expText);

        progressBar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progressBar.setMax(100);
        progressBar.setVisibility(View.GONE);
        LinearLayout.LayoutParams pblp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(4));
        pblp.bottomMargin = dp(8);
        expandedBox.addView(progressBar, pblp);

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.CENTER);

        btnPrev = makeChip("‹‹");
        btnPrev.setOnClickListener(v -> { extendPopup(); mediaAction("prev"); });
        btnPlay = makeChip("⏯");
        btnPlay.setOnClickListener(v -> { extendPopup(); mediaAction("playpause"); });
        btnNext = makeChip("››");
        btnNext.setOnClickListener(v -> { extendPopup(); mediaAction("next"); });
        btnTorch = makeChip("⚡");
        btnTorch.setOnClickListener(v -> { extendPopup(); toggleTorch(); });
        btnOpen = makeChip("Open");
        btnOpen.setOnClickListener(v -> {
            hideBackToCamera();
            if (!activeOpenKey.isEmpty() && DynamicNotifService.openPendingIntent(activeOpenKey)) return;
            if (!activePkg.isEmpty()) {
                try {
                    Intent li = getPackageManager().getLaunchIntentForPackage(activePkg);
                    if (li != null) { li.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); startActivity(li); return; }
                } catch (Throwable ignored) {}
            }
            Intent open = new Intent(this, MainActivity.class);
            open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            startActivity(open);
        });

        View[] btns = { btnPrev, btnPlay, btnNext, btnTorch, btnOpen };
        for (int i = 0; i < btns.length; i++) {
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(0, dp(32), 1f);
            if (i > 0) blp.setMarginStart(dp(5));
            actions.addView(btns[i], blp);
        }
        expandedBox.addView(actions);

        pillRoot.setOnClickListener(v -> {
            if (curMode == Mode.POPUP) {
                if (!activeOpenKey.isEmpty() && DynamicNotifService.openPendingIntent(activeOpenKey)) {
                    hideBackToCamera();
                } else {
                    hideBackToCamera();
                }
            } else {
                userExpanded = true;
                transitionTo(Mode.POPUP);
                updateLiveState();
            }
        });

        // Sits RIGHT over the status bar / punch-hole camera cutout so network speed & system bar sit BEHIND popup!
        lp = new WindowManager.LayoutParams(
                dp(36),
                dp(26),
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        lp.y = dp(Prefs.getTopOffsetDp(this));

        wm.addView(pillRoot, lp);
        applyGlassTheme();
        transitionTo(Prefs.isHideIdle(this) ? Mode.HIDDEN : Mode.COMPACT);
        updateLiveState();
    }

    private View makeEqBar(String hex) {
        View v = new View(this);
        GradientDrawable d = new GradientDrawable();
        d.setColor(Color.parseColor(hex));
        d.setCornerRadius(dp(2));
        v.setBackground(d);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(dp(3), dp(8));
        p.setMarginEnd(dp(2));
        v.setLayoutParams(p);
        return v;
    }

    private void animateEqStep() {
        if (eqBox == null || eqBox.getVisibility() != View.VISIBLE) return;
        eqStep = (eqStep + 1) % 4;
        int[][] h = { {5, 13, 8}, {11, 6, 13}, {7, 14, 5}, {13, 9, 11} };
        View[] bars = { eq1, eq2, eq3 };
        for (int i = 0; i < 3; i++) {
            LinearLayout.LayoutParams p = (LinearLayout.LayoutParams) bars[i].getLayoutParams();
            p.height = dp(h[eqStep][i]);
            bars[i].setLayoutParams(p);
        }
    }

    private TextView makeChip(String label) {
        TextView tv = new TextView(this);
        tv.setText(label);
        tv.setGravity(Gravity.CENTER);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        tv.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        tv.setPadding(dp(6), dp(5), dp(6), dp(5));
        return tv;
    }

    private void setGlowAccent(String hex) {
        try {
            int nextColor = Color.parseColor(hex);
            if (nextColor == currentGlowColor) return;
            currentGlowColor = nextColor;
            dotBg.setColor(currentGlowColor);
        } catch (Throwable ignored) {}
    }

    private void startGlowBreath() {
        glowAnim = ValueAnimator.ofFloat(0.32f, 0.92f);
        glowAnim.setDuration(1900);
        glowAnim.setRepeatMode(ValueAnimator.REVERSE);
        glowAnim.setRepeatCount(ValueAnimator.INFINITE);
        glowAnim.addUpdateListener(a -> {
            if (!Prefs.isGlyphEnabled(this) || outerGlow == null) return;
            float f = (float) a.getAnimatedValue();
            int al = Math.round(f * (curMode == Mode.HIDDEN ? 110 : 185));
            int r = Color.red(currentGlowColor), g = Color.green(currentGlowColor), b = Color.blue(currentGlowColor);
            outerGlow.setColors(new int[] {
                    Color.argb(al, r, g, b),
                    Color.argb(Math.round(al * 0.72f), 255, 255, 255),
                    Color.argb(Math.round(al * 0.85f), 215, 25, 33)
            });
        });
        glowAnim.start();
    }

    private void applyGlassTheme() {
        if (pillRoot == null || lp == null) return;
        boolean dark = Prefs.isDarkPill(this);
        boolean glow = Prefs.isGlyphEnabled(this);
        int rad = dp(Prefs.getRadiusDp(this));

        outerGlow.setCornerRadius(rad + dp(2));
        glassBody.setCornerRadius(rad);
        sheenLayer.setCornerRadius(rad);

        if (dark) {
            glassBody.setColors(new int[] { 0xE6141A24, 0xF0050609 });
            glassBody.setStroke(dp(1), glow ? 0x80FFFFFF : 0x33FFFFFF);
            sheenLayer.setColors(new int[] { 0x36FFFFFF, 0x00FFFFFF });
        } else {
            glassBody.setColors(new int[] { 0xE8FFFFFF, 0xDCE8EEF5 });
            glassBody.setStroke(dp(1), glow ? 0x705FE2FF : 0x26000000);
            sheenLayer.setColors(new int[] { 0x60FFFFFF, 0x00FFFFFF });
        }

        if (!glow) outerGlow.setColors(new int[] { 0x00000000, 0x00000000, 0x00000000 });

        int fg = dark ? Color.WHITE : Color.parseColor("#111318");
        int muted = dark ? Color.parseColor("#B5BCC7") : Color.parseColor("#4B5360");
        compactLeft.setTextColor(fg);
        compactRight.setTextColor(muted);
        expTitle.setTextColor(fg);
        expText.setTextColor(muted);

        int chipBg = dark ? Color.parseColor("#2EFFFFFF") : Color.parseColor("#18000000");
        TextView[] chips = { closeBtn, btnPrev, btnPlay, btnNext, btnTorch, btnOpen };
        for (TextView tv : chips) {
            if (tv == null) continue;
            GradientDrawable bg = new GradientDrawable();
            bg.setCornerRadius(dp(14));
            bg.setColor(chipBg);
            bg.setStroke(dp(1), dark ? 0x28FFFFFF : 0x1A000000);
            tv.setBackground(bg);
            tv.setTextColor((tv == btnTorch && torchOn) ? Color.parseColor("#D71921") : fg);
        }

        lp.y = dp(Prefs.getTopOffsetDp(this));
        try { wm.updateViewLayout(pillRoot, lp); } catch (Throwable ignored) {}
    }

    private void extendPopup() {
        popupUntil = System.currentTimeMillis() + 6500L;
    }

    private void hideBackToCamera() {
        userExpanded = false;
        popupUntil = 0L;
        transitionTo(hasLiveCompactActivity() || !Prefs.isHideIdle(this) ? Mode.COMPACT : Mode.HIDDEN);
        updateLiveState();
    }

    private void transitionTo(Mode next) {
        if (pillRoot == null || lp == null) return;
        curMode = next;
        int targetW, targetH;
        if (next == Mode.HIDDEN) {
            // Tucked cleanly right behind/around punch-hole camera!
            expandedBox.setVisibility(View.GONE);
            compactRow.setVisibility(View.GONE);
            pillRoot.setPadding(0, 0, 0, 0);
            pillRoot.setAlpha(Prefs.isGlyphEnabled(this) ? 0.55f : 0.08f);
            targetW = dp(32);
            targetH = dp(24);
        } else if (next == Mode.COMPACT) {
            expandedBox.setVisibility(View.GONE);
            compactRow.setVisibility(View.VISIBLE);
            pillRoot.setPadding(dp(12), dp(5), dp(12), dp(5));
            pillRoot.setAlpha(1f);
            targetW = dp(Prefs.getWidthDp(this));
            targetH = dp(Prefs.getHeightDp(this));
        } else {
            expandedBox.setVisibility(View.VISIBLE);
            compactRow.setVisibility(View.GONE);
            pillRoot.setPadding(dp(15), dp(12), dp(15), dp(12));
            pillRoot.setAlpha(1f);
            targetW = dp(Math.min(346, Math.max(304, Prefs.getWidthDp(this) + 90)));
            targetH = WindowManager.LayoutParams.WRAP_CONTENT;
        }

        if (widthAnim != null) widthAnim.cancel();
        int fromW = lp.width <= 0 ? targetW : lp.width;
        widthAnim = ValueAnimator.ofInt(fromW, targetW);
        widthAnim.setDuration(next == Mode.POPUP ? 310 : 240);
        widthAnim.setInterpolator(next == Mode.POPUP ? new OvershootInterpolator(1.08f) : new DecelerateInterpolator());
        widthAnim.addUpdateListener(a -> {
            if (pillRoot == null || lp == null) return;
            lp.width = (int) a.getAnimatedValue();
            try { wm.updateViewLayout(pillRoot, lp); } catch (Throwable ignored) {}
        });
        lp.height = targetH;
        try { wm.updateViewLayout(pillRoot, lp); } catch (Throwable ignored) {}
        widthAnim.start();
    }

    private boolean hasLiveCompactActivity() {
        SharedPreferences p = Prefs.get(this);
        if (!p.getString(Prefs.KEY_LAST_CALL, "").isEmpty()) return true;
        if (!p.getString(Prefs.KEY_LAST_DELIVERY, "").isEmpty()) return true;
        if (!p.getString(Prefs.KEY_LAST_NAV, "").isEmpty()) return true;
        if (p.getLong(Prefs.KEY_TIMER_END_MS, 0L) > System.currentTimeMillis()) return true;
        JSONObject media = DynamicNotifService.getActiveMediaJson(this);
        return media.optBoolean("active", false) && media.optBoolean("playing", false);
    }

    private void updateNetSpeed() {
        long now = System.currentTimeMillis();
        long rx = TrafficStats.getTotalRxBytes();
        long tx = TrafficStats.getTotalTxBytes();
        if (rx < 0 || tx < 0) return;
        long total = rx + tx;
        if (lastTotalBytes >= 0 && lastSpeedTime > 0 && now > lastSpeedTime) {
            double bps = ((total - lastTotalBytes) * 1000.0) / (now - lastSpeedTime);
            if (bps >= 1024 * 1024) netSpeedTxt = String.format(Locale.US, "%.1f MB/s", bps / (1024 * 1024));
            else netSpeedTxt = String.format(Locale.US, "%.0f KB/s", Math.max(0, bps / 1024));
        }
        lastTotalBytes = total;
        lastSpeedTime = now;
        if (expNet != null) expNet.setText("↓↑ " + netSpeedTxt);
    }

    private void updateLiveState() {
        SharedPreferences p = Prefs.get(this);
        JSONObject media = DynamicNotifService.getActiveMediaJson(this);
        boolean musicPlaying = media.optBoolean("active", false) && media.optBoolean("playing", false);
        String trackTitle = media.optString("title", "");

        // AUTO POP-UP whenever music STARTS or song CHANGES!
        if (musicPlaying && (!wasPlaying || !trackTitle.equals(lastTrackTitle))) {
            wasPlaying = true;
            lastTrackTitle = trackTitle;
            popupApp = "NOW PLAYING";
            popupTitle = trackTitle;
            popupText = media.optString("artist", "");
            activePkg = media.optString("pkg", "");
            popupAccent = "#5FE2FF";
            popupUntil = System.currentTimeMillis() + 3800L;
            setGlowAccent(popupAccent);
            transitionTo(Mode.POPUP);
        } else if (!musicPlaying) {
            wasPlaying = false;
        }

        // Auto-hide POPUP smoothly back behind camera once timeout expires (unless user tapped it)
        if (curMode == Mode.POPUP && !userExpanded && popupUntil > 0 && System.currentTimeMillis() >= popupUntil) {
            popupUntil = 0L;
            transitionTo(hasLiveCompactActivity() || !Prefs.isHideIdle(this) ? Mode.COMPACT : Mode.HIDDEN);
        }

        // Active POPUP view content
        if (curMode == Mode.POPUP) {
            boolean showMediaBtns = musicPlaying;
            btnPrev.setVisibility(showMediaBtns ? View.VISIBLE : View.GONE);
            btnPlay.setVisibility(showMediaBtns ? View.VISIBLE : View.GONE);
            btnNext.setVisibility(showMediaBtns ? View.VISIBLE : View.GONE);

            if (!popupTitle.isEmpty() && System.currentTimeMillis() < popupUntil) {
                expKicker.setText("● " + popupApp.toUpperCase(Locale.US));
                expKicker.setTextColor(currentGlowColor);
                expTitle.setText(popupTitle);
                expText.setText(popupText.isEmpty() ? "Tap to open" : popupText);
                progressBar.setVisibility(View.GONE);
                return;
            }
            // User manually tapped pill to expand — show highest priority real live activity!
            if (fillFromLivePriority(p, media, true)) return;
            expKicker.setText("● LIQUID GLASS BAR");
            expKicker.setTextColor(Color.parseColor("#7CE8FF"));
            expTitle.setText("All Live · Ready");
            expText.setText("Notifications & Music will auto pop-up here.");
            progressBar.setVisibility(View.GONE);
            return;
        }

        // COMPACT / HIDDEN live updates
        boolean hasLive = fillFromLivePriority(p, media, false);
        if (!hasLive && curMode == Mode.COMPACT && Prefs.isHideIdle(this) && !userExpanded) {
            transitionTo(Mode.HIDDEN);
        } else if (hasLive && curMode == Mode.HIDDEN) {
            transitionTo(Mode.COMPACT);
        }
    }

    private boolean fillFromLivePriority(SharedPreferences p, JSONObject media, boolean expanded) {
        // 1. REAL Call
        String callRaw = p.getString(Prefs.KEY_LAST_CALL, "");
        if (!callRaw.isEmpty()) {
            try {
                JSONObject c = new JSONObject(callRaw);
                activeOpenKey = c.optString("key", "");
                eqBox.setVisibility(View.GONE);
                setGlowAccent("#38D96C");
                compactLeft.setText(c.optString("title", "Call"));
                compactRight.setText("CALL");
                compactRight.setTextColor(Color.parseColor("#38D96C"));
                if (expanded) {
                    expKicker.setText("● INCOMING / ACTIVE CALL");
                    expTitle.setText(c.optString("title", "Call"));
                    expText.setText(c.optString("text", ""));
                    progressBar.setVisibility(View.GONE);
                }
                return true;
            } catch (Throwable ignored) {}
        }

        // 2. REAL Delivery / Ride
        String delRaw = p.getString(Prefs.KEY_LAST_DELIVERY, "");
        if (!delRaw.isEmpty()) {
            try {
                JSONObject d = new JSONObject(delRaw);
                activeOpenKey = d.optString("key", "");
                int prog = d.optInt("progress", -1);
                eqBox.setVisibility(View.GONE);
                setGlowAccent("#38D96C");
                compactLeft.setText(d.optString("app", "Order"));
                compactRight.setText(prog >= 0 ? prog + "%" : "LIVE");
                compactRight.setTextColor(Color.parseColor("#38D96C"));
                if (expanded) {
                    expKicker.setText("● " + d.optString("app", "ORDER").toUpperCase(Locale.US));
                    expTitle.setText(d.optString("title", d.optString("app", "Order")));
                    expText.setText(d.optString("text", ""));
                    progressBar.setVisibility(prog >= 0 ? View.VISIBLE : View.GONE);
                    if (prog >= 0) progressBar.setProgress(prog);
                }
                return true;
            } catch (Throwable ignored) {}
        }

        // 3. REAL Maps Navigation
        String navRaw = p.getString(Prefs.KEY_LAST_NAV, "");
        if (!navRaw.isEmpty()) {
            try {
                JSONObject n = new JSONObject(navRaw);
                activeOpenKey = n.optString("key", "");
                eqBox.setVisibility(View.GONE);
                setGlowAccent("#52A8FF");
                compactLeft.setText(n.optString("title", "Maps"));
                compactRight.setText("NAV");
                compactRight.setTextColor(Color.parseColor("#52A8FF"));
                if (expanded) {
                    expKicker.setText("● NAVIGATION");
                    expTitle.setText(n.optString("title", "Maps"));
                    expText.setText(n.optString("text", ""));
                    progressBar.setVisibility(View.GONE);
                }
                return true;
            } catch (Throwable ignored) {}
        }

        // 4. REAL Music Playback
        if (media.optBoolean("active", false) && media.optBoolean("playing", false)) {
            activePkg = media.optString("pkg", "");
            activeOpenKey = "";
            eqBox.setVisibility(View.VISIBLE);
            setGlowAccent("#5FE2FF");
            compactLeft.setText(media.optString("title", "Playing"));
            compactRight.setText("♪");
            compactRight.setTextColor(Color.parseColor("#5FE2FF"));
            if (expanded) {
                long dur = media.optLong("durationSec", 0L);
                long pos = media.optLong("positionSec", 0L);
                expKicker.setText("● NOW PLAYING");
                expTitle.setText(media.optString("title", ""));
                expText.setText(media.optString("artist", ""));
                if (dur > 0) {
                    progressBar.setVisibility(View.VISIBLE);
                    progressBar.setProgress((int) Math.min(100, (pos * 100) / dur));
                } else progressBar.setVisibility(View.GONE);
            }
            return true;
        }

        // 5. REAL Timer Running
        long endMs = p.getLong(Prefs.KEY_TIMER_END_MS, 0L);
        if (endMs > System.currentTimeMillis()) {
            long rem = (endMs - System.currentTimeMillis()) / 1000L;
            String rt = String.format(Locale.US, "%02d:%02d", rem / 60, rem % 60);
            eqBox.setVisibility(View.GONE);
            setGlowAccent("#D71921");
            compactLeft.setText("TIMER");
            compactRight.setText(rt);
            compactRight.setTextColor(Color.parseColor("#D71921"));
            if (expanded) {
                expKicker.setText("● TIMER LIVE");
                expTitle.setText(rt);
                expText.setText("Countdown running");
                progressBar.setVisibility(View.GONE);
            }
            return true;
        }

        // Idle: NO clock, NO battery!
        eqBox.setVisibility(View.GONE);
        activeOpenKey = "";
        compactLeft.setText("LIVE");
        compactRight.setText("↓↑ " + netSpeedTxt);
        return false;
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
                Boolean has = cm.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE);
                if (Boolean.TRUE.equals(has)) {
                    torchOn = !torchOn;
                    cm.setTorchMode(id, torchOn);
                    applyGlassTheme();
                    break;
                }
            }
        } catch (Throwable ignored) {}
    }
}
