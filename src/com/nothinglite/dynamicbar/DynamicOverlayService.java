package com.nothinglite.dynamicbar;

import android.animation.ValueAnimator;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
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
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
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
    public static volatile DynamicOverlayService instance = null;

    private enum Mode { HIDDEN, COMPACT, POPUP, ALIGN }

    private WindowManager wm;
    private WindowManager.LayoutParams lp;
    private LinearLayout pillRoot, compactRow, expandedBox;
    private View liveDot, eq1, eq2, eq3;
    private LinearLayout eqBox;
    private TextView compactLeft, compactRight, expKicker, expTitle, expText;
    private TextView closeBtn, btnPrev, btnPlay, btnNext, btnTorch, btnOpen;
    private ProgressBar progressBar;

    private GradientDrawable outerGlow, glassBody, sheenLayer, dotBg;
    private ValueAnimator glowAnim, widthAnim;

    private Mode curMode = Mode.HIDDEN;
    private boolean userExpanded = false;
    private boolean torchOn = false;

    private String popupApp = "", popupTitle = "", popupText = "", activeOpenKey = "", activePkg = "";
    private long popupUntil = 0L;
    private long alignUntil = 0L;
    private int currentGlowColor = Color.parseColor("#5FE2FF");
    private int eqStep = 0;

    private final Handler handler = new Handler(Looper.getMainLooper());

    private final Runnable ticker = new Runnable() {
        @Override
        public void run() {
            updateTick();
            handler.postDelayed(this, 300);
        }
    };

    private static String safe(String s) { return s == null ? "" : s; }

    @Override
    public void onCreate() {
        super.onCreate();
        if (!Settings.canDrawOverlays(this)) { stopSelf(); return; }
        isRunning = true;
        instance = this;
        startForegroundSafe();
        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        buildOverlay();
        startGlowBreath();
        handler.post(ticker);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null) {
            String act = intent.getAction();
            if (ACTION_STOP.equals(act)) { stopSelf(); return START_NOT_STICKY; }
            if (ACTION_UPDATE_STYLE.equals(act)) applyInstantStyle(true);
            if (ACTION_TEST_POPUP.equals(act)) {
                showPopupNow("DYNAMIC BAR", "Test Notification Pop-up",
                        "Notification aate hi ye status bar & network speed ke upar pop-up hokar camera ke peeche chala jaayega.",
                        "", "#5FE2FF");
            }
        }
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        isRunning = false;
        instance = null;
        handler.removeCallbacks(ticker);
        if (glowAnim != null) glowAnim.cancel();
        if (widthAnim != null) widthAnim.cancel();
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
                .setContentText("Listening silently for new notifications")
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

    private int getScreenWidthPx() {
        DisplayMetrics dm = getResources().getDisplayMetrics();
        return dm != null && dm.widthPixels > 0 ? dm.widthPixels : dp(360);
    }

    /** Called directly by DynamicNotifService ONLY for genuinely new notifications! */
    public void showPopupNow(String app, String title, String text, String key, String accentHex) {
        handler.post(() -> {
            popupApp = safe(app);
            popupTitle = safe(title);
            popupText = safe(text);
            activeOpenKey = safe(key);
            userExpanded = false;
            alignUntil = 0L;
            int hideMs = Math.max(2, Math.min(10, Prefs.getAutoHideSec(this))) * 1000;
            popupUntil = System.currentTimeMillis() + hideMs;
            setGlowColor(accentHex);
            setModeInstant(Mode.POPUP, true);
            fillPopupView();
        });
    }

    /** Called directly from MainActivity sliders & +/- buttons with ZERO delay! */
    public void applyInstantStyle(boolean showAlignGuide) {
        handler.post(() -> {
            if (pillRoot == null || lp == null) return;
            if (showAlignGuide) {
                alignUntil = System.currentTimeMillis() + 2600L;
                popupUntil = 0L;
                userExpanded = false;
                curMode = Mode.ALIGN;
            }
            refreshVisualColors(showAlignGuide);
            updateLayoutImmediate();
        });
    }

    private void buildOverlay() {
        pillRoot = new LinearLayout(this);
        pillRoot.setOrientation(LinearLayout.VERTICAL);
        pillRoot.setGravity(Gravity.CENTER);
        pillRoot.setPadding(dp(12), dp(4), dp(12), dp(4));
        pillRoot.setElevation(dp(24));

        outerGlow = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                new int[] { 0x775FE2FF, 0x66FFFFFF, 0x77D71921 });
        glassBody = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[] { 0xF5121722, 0xFA050609 });
        sheenLayer = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[] { 0x3AFFFFFF, 0x00FFFFFF });

        LayerDrawable glass = new LayerDrawable(new Drawable[] { outerGlow, glassBody, sheenLayer });
        glass.setLayerInset(1, dp(2), dp(2), dp(2), dp(2));
        glass.setLayerInset(2, dp(6), dp(3), dp(6), dp(16));
        pillRoot.setBackground(glass);

        compactRow = new LinearLayout(this);
        compactRow.setOrientation(LinearLayout.HORIZONTAL);
        compactRow.setGravity(Gravity.CENTER_VERTICAL);
        compactRow.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.MATCH_PARENT));

        liveDot = new View(this);
        dotBg = new GradientDrawable();
        dotBg.setShape(GradientDrawable.OVAL);
        dotBg.setColor(currentGlowColor);
        liveDot.setBackground(dotBg);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(dp(7), dp(7));
        dlp.setMarginEnd(dp(7));
        compactRow.addView(liveDot, dlp);

        eqBox = new LinearLayout(this);
        eqBox.setOrientation(LinearLayout.HORIZONTAL);
        eqBox.setGravity(Gravity.CENTER_VERTICAL);
        eq1 = makeEqBar("#FFFFFF"); eq2 = makeEqBar("#D71921"); eq3 = makeEqBar("#5FE2FF");
        eqBox.addView(eq1); eqBox.addView(eq2); eqBox.addView(eq3);
        eqBox.setVisibility(View.GONE);
        LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(14));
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
        topRow.addView(expKicker, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        closeBtn = makeChip("×");
        closeBtn.setOnClickListener(v -> hideBackToCamera());
        topRow.addView(closeBtn);
        expandedBox.addView(topRow);

        expTitle = new TextView(this);
        expTitle.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        expTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        expTitle.setSingleLine(true);
        expTitle.setEllipsize(TextUtils.TruncateAt.END);
        expTitle.setPadding(0, dp(3), 0, 0);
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
        LinearLayout.LayoutParams pblp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(4));
        pblp.bottomMargin = dp(8);
        expandedBox.addView(progressBar, pblp);

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.CENTER);
        btnPrev = makeChip("‹‹");
        btnPrev.setOnClickListener(v -> { userExpanded = true; mediaAction("prev"); });
        btnPlay = makeChip("⏯");
        btnPlay.setOnClickListener(v -> { userExpanded = true; mediaAction("playpause"); });
        btnNext = makeChip("››");
        btnNext.setOnClickListener(v -> { userExpanded = true; mediaAction("next"); });
        btnTorch = makeChip("⚡");
        btnTorch.setOnClickListener(v -> { userExpanded = true; toggleTorch(); });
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
                if (!activeOpenKey.isEmpty()) DynamicNotifService.openPendingIntent(activeOpenKey);
                hideBackToCamera();
            } else {
                userExpanded = true;
                alignUntil = 0L;
                setModeInstant(Mode.POPUP, true);
                fillPopupView();
            }
        });

        // CRITICAL FIX: Draw inside the physical camera cutout area so NOTHING gets clipped top/bottom
        // and wide popups cleanly cover status bar notification icons & right-side network speed!
        lp = new WindowManager.LayoutParams(
                dp(Prefs.getWidthDp(this)),
                dp(Prefs.getHeightDp(this)),
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                        | WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        if (Build.VERSION.SDK_INT >= 30) {
            lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        } else if (Build.VERSION.SDK_INT >= 28) {
            lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        }
        lp.x = dp(Prefs.getXOffsetDp(this));
        lp.y = dp(Prefs.getTopOffsetDp(this));

        wm.addView(pillRoot, lp);
        refreshVisualColors(false);
        setModeInstant(Prefs.isHideIdle(this) ? Mode.HIDDEN : Mode.COMPACT, false);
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

    private TextView makeChip(String label) {
        TextView tv = new TextView(this);
        tv.setText(label);
        tv.setGravity(Gravity.CENTER);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        tv.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        tv.setPadding(dp(6), dp(5), dp(6), dp(5));
        return tv;
    }

    private void setGlowColor(String hex) {
        try {
            int c = Color.parseColor(hex);
            if (c == currentGlowColor) return;
            currentGlowColor = c;
            dotBg.setColor(c);
        } catch (Throwable ignored) {}
    }

    private void startGlowBreath() {
        glowAnim = ValueAnimator.ofFloat(0.35f, 0.95f);
        glowAnim.setDuration(1800);
        glowAnim.setRepeatMode(ValueAnimator.REVERSE);
        glowAnim.setRepeatCount(ValueAnimator.INFINITE);
        glowAnim.addUpdateListener(a -> {
            if (!Prefs.isGlyphEnabled(this) || outerGlow == null) return;
            float f = (float) a.getAnimatedValue();
            int al = Math.round(f * (curMode == Mode.HIDDEN ? 105 : 205));
            int r = Color.red(currentGlowColor), g = Color.green(currentGlowColor), b = Color.blue(currentGlowColor);
            outerGlow.setColors(new int[] {
                    Color.argb(al, r, g, b),
                    Color.argb(Math.round(al * 0.72f), 255, 255, 255),
                    Color.argb(Math.round(al * 0.85f), 215, 25, 33)
            });
        });
        glowAnim.start();
    }

    private void refreshVisualColors(boolean alignGuide) {
        if (pillRoot == null) return;
        boolean dark = Prefs.isDarkPill(this);
        boolean glow = Prefs.isGlyphEnabled(this);
        int rad = dp(Prefs.getRadiusDp(this));

        outerGlow.setCornerRadius(rad + dp(2));
        glassBody.setCornerRadius(rad);
        sheenLayer.setCornerRadius(rad);

        if (alignGuide) {
            glassBody.setColors(new int[] { 0xF5152030, 0xFA06070B });
            glassBody.setStroke(dp(2), Color.parseColor("#5FE2FF"));
        } else if (dark) {
            // High opacity frosted glass so background status bar & network speed stay cleanly hidden behind popup!
            glassBody.setColors(new int[] { 0xF7111622, 0xFC040508 });
            glassBody.setStroke(dp(1), glow ? 0x99FFFFFF : 0x44FFFFFF);
            sheenLayer.setColors(new int[] { 0x3AFFFFFF, 0x00FFFFFF });
        } else {
            glassBody.setColors(new int[] { 0xF8FFFFFF, 0xF4E6ECF5 });
            glassBody.setStroke(dp(1), glow ? 0x885FE2FF : 0x30000000);
            sheenLayer.setColors(new int[] { 0x66FFFFFF, 0x00FFFFFF });
        }
        if (!glow && !alignGuide) outerGlow.setColors(new int[] { 0, 0, 0 });

        int fg = dark ? Color.WHITE : Color.parseColor("#10141C");
        int muted = dark ? Color.parseColor("#B8C0CC") : Color.parseColor("#475160");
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
            bg.setStroke(dp(1), dark ? 0x30FFFFFF : 0x1A000000);
            tv.setBackground(bg);
            tv.setTextColor((tv == btnTorch && torchOn) ? Color.parseColor("#D71921") : fg);
        }
    }

    /** Instant ZERO-LAG geometry update used while dragging sliders or tapping +/- buttons */
    private void updateLayoutImmediate() {
        if (pillRoot == null || lp == null) return;
        if (widthAnim != null) widthAnim.cancel();

        lp.x = dp(Prefs.getXOffsetDp(this));
        lp.y = dp(Prefs.getTopOffsetDp(this));

        if (curMode == Mode.ALIGN) {
            expandedBox.setVisibility(View.GONE);
            compactRow.setVisibility(View.VISIBLE);
            eqBox.setVisibility(View.GONE);
            compactLeft.setText("CAMERA ALIGN");
            compactRight.setText(Prefs.getWidthDp(this) + "×" + Prefs.getHeightDp(this));
            pillRoot.setPadding(dp(10), dp(2), dp(10), dp(2));
            pillRoot.setAlpha(1f);
            lp.width = dp(Prefs.getWidthDp(this));
            lp.height = dp(Prefs.getHeightDp(this));
        } else if (curMode == Mode.HIDDEN) {
            expandedBox.setVisibility(View.GONE);
            compactRow.setVisibility(View.GONE);
            pillRoot.setPadding(0, 0, 0, 0);
            pillRoot.setAlpha(Prefs.isGlyphEnabled(this) ? 0.55f : 0.06f);
            lp.width = dp(Math.max(28, Math.min(Prefs.getWidthDp(this), 44)));
            lp.height = dp(Math.max(22, Math.min(Prefs.getHeightDp(this), 32)));
        } else if (curMode == Mode.COMPACT) {
            expandedBox.setVisibility(View.GONE);
            compactRow.setVisibility(View.VISIBLE);
            pillRoot.setPadding(dp(10), dp(2), dp(10), dp(2));
            pillRoot.setAlpha(1f);
            lp.width = dp(Prefs.getWidthDp(this));
            lp.height = dp(Prefs.getHeightDp(this));
        } else {
            // POPUP: wide enough to physically sit OVER status bar notifications (left) AND network speed (right)!
            expandedBox.setVisibility(View.VISIBLE);
            compactRow.setVisibility(View.GONE);
            pillRoot.setPadding(dp(16), dp(12), dp(16), dp(12));
            pillRoot.setAlpha(1f);
            int sw = getScreenWidthPx();
            int pct = Math.max(75, Math.min(100, Prefs.getPopupWidthPct(this)));
            lp.width = Math.round(sw * (pct / 100f));
            lp.height = WindowManager.LayoutParams.WRAP_CONTENT;
            // Pin popup slightly higher (0..top) so status bar icons + right net speed are completely hidden behind it!
            lp.y = Math.max(0, dp(Math.min(Prefs.getTopOffsetDp(this), 6)));
        }

        try { wm.updateViewLayout(pillRoot, lp); } catch (Throwable ignored) {}
    }

    private void setModeInstant(Mode next, boolean animate) {
        if (pillRoot == null || lp == null) return;
        curMode = next;
        if (widthAnim != null) widthAnim.cancel();
        refreshVisualColors(next == Mode.ALIGN);

        if (!animate) {
            updateLayoutImmediate();
            return;
        }

        int fromW = lp.width <= 0 ? dp(Prefs.getWidthDp(this)) : lp.width;
        updateLayoutImmediate();
        int targetW = lp.width;
        widthAnim = ValueAnimator.ofInt(fromW, targetW);
        // Fast collapse (< 350ms, well inside 2s!) & crisp pop-in (260ms!)
        widthAnim.setDuration(next == Mode.POPUP ? 260 : 300);
        widthAnim.setInterpolator(new DecelerateInterpolator(1.6f));
        widthAnim.addUpdateListener(a -> {
            if (pillRoot == null || lp == null) return;
            lp.width = (int) a.getAnimatedValue();
            try { wm.updateViewLayout(pillRoot, lp); } catch (Throwable ignored) {}
        });
        widthAnim.start();
    }

    private void hideBackToCamera() {
        userExpanded = false;
        popupUntil = 0L;
        alignUntil = 0L;
        Mode target = (hasCompactLive() || !Prefs.isHideIdle(this)) ? Mode.COMPACT : Mode.HIDDEN;
        setModeInstant(target, true);
    }

    private boolean hasCompactLive() {
        SharedPreferences p = Prefs.get(this);
        if (!p.getString(Prefs.KEY_LAST_CALL, "").isEmpty()) return true;
        if (!p.getString(Prefs.KEY_LAST_DELIVERY, "").isEmpty()) return true;
        if (!p.getString(Prefs.KEY_LAST_NAV, "").isEmpty()) return true;
        if (p.getLong(Prefs.KEY_TIMER_END_MS, 0L) > System.currentTimeMillis()) return true;
        JSONObject m = DynamicNotifService.getActiveMediaJson(this);
        return m.optBoolean("active", false) && m.optBoolean("playing", false);
    }

    private void updateTick() {
        long now = System.currentTimeMillis();

        // Exit camera align guide smoothly after 2.6s
        if (curMode == Mode.ALIGN && now >= alignUntil) {
            hideBackToCamera();
            return;
        }

        // Collapse notification POPUP smoothly back behind camera immediately after timer completes (300ms < 2s!)
        if (curMode == Mode.POPUP && !userExpanded && popupUntil > 0 && now >= popupUntil) {
            hideBackToCamera();
            return;
        }

        if (curMode == Mode.ALIGN) return;

        // Animate equalizer bars only if visible
        if (eqBox.getVisibility() == View.VISIBLE && curMode == Mode.COMPACT) {
            eqStep = (eqStep + 1) % 4;
            int[][] h = { {5, 13, 8}, {11, 6, 13}, {7, 14, 5}, {13, 9, 11} };
            View[] bars = { eq1, eq2, eq3 };
            for (int i = 0; i < 3; i++) {
                LinearLayout.LayoutParams p = (LinearLayout.LayoutParams) bars[i].getLayoutParams();
                p.height = dp(h[eqStep][i]);
                bars[i].setLayoutParams(p);
            }
        }

        if (curMode == Mode.POPUP) {
            if (!userExpanded && popupUntil > 0 && now < popupUntil) return;
            fillPopupView();
            return;
        }

        // Compact / Hidden — NEVER auto-popup here! Only update pill quietly.
        boolean live = fillCompactView();
        if (!live && curMode == Mode.COMPACT && Prefs.isHideIdle(this)) {
            setModeInstant(Mode.HIDDEN, true);
        } else if (live && curMode == Mode.HIDDEN) {
            setModeInstant(Mode.COMPACT, true);
        }
    }

    private void fillPopupView() {
        JSONObject media = DynamicNotifService.getActiveMediaJson(this);
        boolean playing = media.optBoolean("active", false) && media.optBoolean("playing", false);
        btnPrev.setVisibility(playing ? View.VISIBLE : View.GONE);
        btnPlay.setVisibility(playing ? View.VISIBLE : View.GONE);
        btnNext.setVisibility(playing ? View.VISIBLE : View.GONE);

        if (!userExpanded && !popupTitle.isEmpty() && System.currentTimeMillis() < popupUntil) {
            expKicker.setText("● " + popupApp.toUpperCase(Locale.US));
            expKicker.setTextColor(currentGlowColor);
            expTitle.setText(popupTitle);
            expText.setText(popupText.isEmpty() ? "Tap to open" : popupText);
            progressBar.setVisibility(View.GONE);
            return;
        }

        SharedPreferences p = Prefs.get(this);
        String callRaw = p.getString(Prefs.KEY_LAST_CALL, "");
        if (!callRaw.isEmpty()) {
            try {
                JSONObject c = new JSONObject(callRaw);
                activeOpenKey = c.optString("key", "");
                expKicker.setText("● CALL");
                expKicker.setTextColor(Color.parseColor("#38D96C"));
                expTitle.setText(c.optString("title", "Call"));
                expText.setText(c.optString("text", ""));
                progressBar.setVisibility(View.GONE);
                return;
            } catch (Throwable ignored) {}
        }
        String delRaw = p.getString(Prefs.KEY_LAST_DELIVERY, "");
        if (!delRaw.isEmpty()) {
            try {
                JSONObject d = new JSONObject(delRaw);
                activeOpenKey = d.optString("key", "");
                int prog = d.optInt("progress", -1);
                expKicker.setText("● " + d.optString("app", "ORDER").toUpperCase(Locale.US));
                expKicker.setTextColor(Color.parseColor("#38D96C"));
                expTitle.setText(d.optString("title", d.optString("app", "Order")));
                expText.setText(d.optString("text", ""));
                progressBar.setVisibility(prog >= 0 ? View.VISIBLE : View.GONE);
                if (prog >= 0) progressBar.setProgress(prog);
                return;
            } catch (Throwable ignored) {}
        }
        String navRaw = p.getString(Prefs.KEY_LAST_NAV, "");
        if (!navRaw.isEmpty()) {
            try {
                JSONObject n = new JSONObject(navRaw);
                activeOpenKey = n.optString("key", "");
                expKicker.setText("● MAPS");
                expKicker.setTextColor(Color.parseColor("#52A8FF"));
                expTitle.setText(n.optString("title", "Navigation"));
                expText.setText(n.optString("text", ""));
                progressBar.setVisibility(View.GONE);
                return;
            } catch (Throwable ignored) {}
        }
        if (playing) {
            activePkg = media.optString("pkg", "");
            long dur = media.optLong("durationSec", 0L);
            long pos = media.optLong("positionSec", 0L);
            expKicker.setText("● NOW PLAYING");
            expKicker.setTextColor(Color.parseColor("#5FE2FF"));
            expTitle.setText(media.optString("title", ""));
            expText.setText(media.optString("artist", ""));
            if (dur > 0) {
                progressBar.setVisibility(View.VISIBLE);
                progressBar.setProgress((int) Math.min(100, (pos * 100) / dur));
            } else progressBar.setVisibility(View.GONE);
            return;
        }
        expKicker.setText("● NOTHING DYNAMIC BAR");
        expKicker.setTextColor(Color.parseColor("#5FE2FF"));
        expTitle.setText("Listening silently");
        expText.setText("Sirf nayi notification aane par auto pop-up hoga.");
        progressBar.setVisibility(View.GONE);
    }

    private boolean fillCompactView() {
        SharedPreferences p = Prefs.get(this);
        String callRaw = p.getString(Prefs.KEY_LAST_CALL, "");
        if (!callRaw.isEmpty()) {
            try {
                JSONObject c = new JSONObject(callRaw);
                activeOpenKey = c.optString("key", "");
                eqBox.setVisibility(View.GONE);
                setGlowColor("#38D96C");
                compactLeft.setText(c.optString("title", "Call"));
                compactRight.setText("CALL");
                compactRight.setTextColor(Color.parseColor("#38D96C"));
                return true;
            } catch (Throwable ignored) {}
        }
        String delRaw = p.getString(Prefs.KEY_LAST_DELIVERY, "");
        if (!delRaw.isEmpty()) {
            try {
                JSONObject d = new JSONObject(delRaw);
                activeOpenKey = d.optString("key", "");
                eqBox.setVisibility(View.GONE);
                setGlowColor("#38D96C");
                compactLeft.setText(d.optString("app", "Order"));
                compactRight.setText(d.optInt("progress", -1) >= 0 ? d.optInt("progress") + "%" : "LIVE");
                compactRight.setTextColor(Color.parseColor("#38D96C"));
                return true;
            } catch (Throwable ignored) {}
        }
        String navRaw = p.getString(Prefs.KEY_LAST_NAV, "");
        if (!navRaw.isEmpty()) {
            try {
                JSONObject n = new JSONObject(navRaw);
                activeOpenKey = n.optString("key", "");
                eqBox.setVisibility(View.GONE);
                setGlowColor("#52A8FF");
                compactLeft.setText(n.optString("title", "Maps"));
                compactRight.setText("NAV");
                compactRight.setTextColor(Color.parseColor("#52A8FF"));
                return true;
            } catch (Throwable ignored) {}
        }
        JSONObject media = DynamicNotifService.getActiveMediaJson(this);
        if (media.optBoolean("active", false) && media.optBoolean("playing", false)) {
            activePkg = media.optString("pkg", "");
            eqBox.setVisibility(View.VISIBLE);
            setGlowColor("#5FE2FF");
            compactLeft.setText(media.optString("title", "Music"));
            compactRight.setText("♪");
            compactRight.setTextColor(Color.parseColor("#5FE2FF"));
            return true;
        }
        long endMs = p.getLong(Prefs.KEY_TIMER_END_MS, 0L);
        if (endMs > System.currentTimeMillis()) {
            long rem = (endMs - System.currentTimeMillis()) / 1000L;
            eqBox.setVisibility(View.GONE);
            setGlowColor("#D71921");
            compactLeft.setText("TIMER");
            compactRight.setText(String.format(Locale.US, "%02d:%02d", rem / 60, rem % 60));
            compactRight.setTextColor(Color.parseColor("#D71921"));
            return true;
        }
        eqBox.setVisibility(View.GONE);
        activeOpenKey = "";
        compactLeft.setText("LIVE");
        compactRight.setText("");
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
                    refreshVisualColors(false);
                    break;
                }
            }
        } catch (Throwable ignored) {}
    }
}
