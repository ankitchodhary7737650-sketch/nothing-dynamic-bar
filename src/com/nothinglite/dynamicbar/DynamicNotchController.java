package com.nothinglite.dynamicbar;

import android.animation.ValueAnimator;
import android.bluetooth.BluetoothDevice;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.res.Configuration;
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
import android.os.Looper;
import android.os.SystemClock;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.SeekBar;
import android.widget.TextView;

import org.json.JSONObject;

import java.util.Locale;

/**
 * Shared Dynamic Notch overlay engine.
 * Runs with TYPE_ACCESSIBILITY_OVERLAY when Accessibility is enabled (draws TRUE ABOVE
 * Android status bar icons & network speed and receives taps right over the camera cutout!)
 * and gracefully falls back to TYPE_APPLICATION_OVERLAY otherwise.
 */
public class DynamicNotchController {

    public static volatile DynamicNotchController active = null;

    public enum Mode { HIDDEN, POPUP_NOTIF, CONTROLS, MEDIA, ALIGN }

    private final Context ctx;
    private final int windowType;
    private final WindowManager wm;
    private final Handler handler = new Handler(Looper.getMainLooper());

    private FrameLayout touchWrapper;
    private LinearLayout pillRoot, notifBox, controlsBox, mediaBox, alignBox;
    private TextView nKicker, nTitle, nText, nBtnOpen, nBtnClear, nBtnClose;
    private TextView cTorch, cRing, cWifi, cBt, cHotspot, cDisplay, cOpenApp, cClose;
    private SeekBar cVolSeek;
    private TextView mTitle, mArtist, mRw10, mPrev, mPlay, mNext, mFf10, mOpen, mClose;
    private ProgressBar mProgress;
    private TextView alignText;
    private WindowManager.LayoutParams lp;

    private GradientDrawable outerGlow, glassBody, sheenLayer;
    private ValueAnimator glowAnim, widthAnim;

    private Mode curMode = Mode.HIDDEN;
    private boolean torchOn = false;
    private long hideAtMs = 0L;
    private int currentGlowColor = Color.parseColor("#5FE2FF");

    private String popupApp = "", popupTitle = "", popupText = "", activeKey = "", activePkg = "";

    // Gesture tracking
    private float downX = 0f, downY = 0f;
    private long downTime = 0L;
    private boolean longPressed = false;
    private final Runnable longPressRunnable = () -> {
        longPressed = true;
        vib(18);
        openMainApp();
    };

    private final BroadcastReceiver sysRx = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            String act = intent.getAction();
            if (AudioManager.RINGER_MODE_CHANGED_ACTION.equals(act) && Prefs.isSysRinger(ctx)) {
                AudioManager am = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
                if (am != null) {
                    int m = am.getRingerMode();
                    String lbl = m == AudioManager.RINGER_MODE_SILENT ? "Silent Mode"
                            : m == AudioManager.RINGER_MODE_VIBRATE ? "Vibrate Mode" : "Ring Mode";
                    String col = m == AudioManager.RINGER_MODE_SILENT ? "#D71921"
                            : m == AudioManager.RINGER_MODE_VIBRATE ? "#F5A623" : "#5FE2FF";
                    showNotifPopup("SOUND", lbl, "System ringer mode changed", "", col);
                }
            } else if (BluetoothDevice.ACTION_ACL_CONNECTED.equals(act) && Prefs.isBtPopup(ctx)) {
                BluetoothDevice dev = intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE);
                String name = "Bluetooth Device";
                try { if (dev != null && dev.getName() != null) name = dev.getName(); } catch (SecurityException ignored) {}
                showNotifPopup("BLUETOOTH", name, "Connected", "", "#52A8FF");
            } else if (Intent.ACTION_POWER_CONNECTED.equals(act) && Prefs.isChargeAnim(ctx)) {
                showNotifPopup("CHARGING", "Power Connected", "Fast charging active", "", "#38D96C");
            }
        }
    };

    private final Runnable ticker = new Runnable() {
        @Override
        public void run() {
            long now = System.currentTimeMillis();
            if (curMode == Mode.ALIGN && now >= hideAtMs) {
                hideToBlankCamera();
            } else if (curMode == Mode.POPUP_NOTIF && hideAtMs > 0 && now >= hideAtMs) {
                // Wipe current notification completely blank & slide straight back behind camera!
                popupApp = ""; popupTitle = ""; popupText = ""; activeKey = "";
                hideToBlankCamera();
            } else if (curMode == Mode.MEDIA) {
                updateMediaUi();
            }
            handler.postDelayed(this, 250);
        }
    };

    public DynamicNotchController(Context ctx, int windowType) {
        this.ctx = ctx;
        this.windowType = windowType;
        this.wm = (WindowManager) ctx.getSystemService(Context.WINDOW_SERVICE);
    }

    public boolean isAccessibilityOverlay() {
        return windowType == WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY;
    }

    private int dp(int v) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, v, ctx.getResources().getDisplayMetrics()));
    }

    private int screenWidthPx() {
        DisplayMetrics dm = ctx.getResources().getDisplayMetrics();
        return dm != null && dm.widthPixels > 0 ? dm.widthPixels : dp(360);
    }

    private boolean isLandscape() {
        return ctx.getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
    }

    private void vib(int ms) {
        try {
            Vibrator v = (Vibrator) ctx.getSystemService(Context.VIBRATOR_SERVICE);
            if (v == null) return;
            if (Build.VERSION.SDK_INT >= 26) v.vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE));
            else v.vibrate(ms);
        } catch (Throwable ignored) {}
    }

    public void attach() {
        if (touchWrapper != null) return;
        active = this;
        buildViews();

        IntentFilter f = new IntentFilter();
        f.addAction(AudioManager.RINGER_MODE_CHANGED_ACTION);
        f.addAction(BluetoothDevice.ACTION_ACL_CONNECTED);
        f.addAction(Intent.ACTION_POWER_CONNECTED);
        try {
            if (Build.VERSION.SDK_INT >= 33) ctx.registerReceiver(sysRx, f, Context.RECEIVER_EXPORTED);
            else ctx.registerReceiver(sysRx, f);
        } catch (Throwable ignored) {}

        startGlowBreath();
        handler.post(ticker);
    }

    public void detach() {
        if (active == this) active = null;
        handler.removeCallbacksAndMessages(null);
        if (glowAnim != null) glowAnim.cancel();
        if (widthAnim != null) widthAnim.cancel();
        try { ctx.unregisterReceiver(sysRx); } catch (Throwable ignored) {}
        try { if (touchWrapper != null && wm != null) wm.removeView(touchWrapper); } catch (Throwable ignored) {}
        touchWrapper = null;
    }

    public void showNotifPopup(String app, String title, String text, String key, String accentHex) {
        handler.post(() -> {
            if (touchWrapper == null) return;
            if (isLandscape() && !Prefs.isShowLandscape(ctx)) return;
            popupApp = app == null ? "ALERT" : app;
            popupTitle = title == null ? "" : title;
            popupText = text == null ? "" : text;
            activeKey = key == null ? "" : key;
            if (Prefs.isHideSensitive(ctx) && !popupText.isEmpty()) {
                popupText = "Hidden content · Tap to open";
            }
            setGlowHex(accentHex);
            int sec = Math.max(2, Math.min(10, Prefs.getAutoHideSec(ctx)));
            hideAtMs = System.currentTimeMillis() + sec * 1000L;
            nKicker.setText("● " + popupApp.toUpperCase(Locale.US));
            nKicker.setTextColor(currentGlowColor);
            nTitle.setText(popupTitle.isEmpty() ? popupApp : popupTitle);
            nText.setText(popupText);
            nText.setVisibility(popupText.isEmpty() ? View.GONE : View.VISIBLE);
            boolean small = "small".equals(Prefs.getNotifStyle(ctx));
            nBtnOpen.setVisibility(small ? View.GONE : View.VISIBLE);
            nBtnClear.setVisibility(small ? View.GONE : View.VISIBLE);
            switchMode(Mode.POPUP_NOTIF, true);
        });
    }

    public void applyInstantStyle(boolean showAlignGuide) {
        handler.post(() -> {
            if (touchWrapper == null || lp == null) return;
            if (showAlignGuide) {
                curMode = Mode.ALIGN;
                hideAtMs = System.currentTimeMillis() + 2600L;
                alignText.setText("ALIGN " + Prefs.getWidthDp(ctx) + "×" + Prefs.getHeightDp(ctx)
                        + "  Y:" + Prefs.getTopOffsetDp(ctx) + "  X:" + Prefs.getXOffsetDp(ctx));
            }
            refreshColors(showAlignGuide);
            updateWindowBounds();
        });
    }

    private void buildViews() {
        // Generous invisible touch wrapper around camera cutout so tapping ALWAYS registers cleanly!
        touchWrapper = new FrameLayout(ctx);
        touchWrapper.setBackgroundColor(Color.TRANSPARENT);

        pillRoot = new LinearLayout(ctx);
        pillRoot.setOrientation(LinearLayout.VERTICAL);
        pillRoot.setGravity(Gravity.CENTER);
        pillRoot.setElevation(dp(24));

        outerGlow = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                new int[] { 0x885FE2FF, 0x66FFFFFF, 0x88D71921 });
        glassBody = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[] { 0xFA0E131D, 0xFF040508 });
        sheenLayer = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[] { 0x35FFFFFF, 0x00FFFFFF });
        LayerDrawable glass = new LayerDrawable(new Drawable[] { outerGlow, glassBody, sheenLayer });
        glass.setLayerInset(1, dp(2), dp(2), dp(2), dp(2));
        glass.setLayerInset(2, dp(8), dp(3), dp(8), dp(18));
        pillRoot.setBackground(glass);

        // 1) ALIGN BOX
        alignBox = new LinearLayout(ctx);
        alignBox.setGravity(Gravity.CENTER);
        alignText = new TextView(ctx);
        alignText.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        alignText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f);
        alignText.setTextColor(Color.parseColor("#5FE2FF"));
        alignBox.addView(alignText);
        alignBox.setVisibility(View.GONE);
        pillRoot.addView(alignBox);

        // 2) NOTIFICATION POPUP BOX (with OPEN / CLEAR / × buttons + swipe-to-dismiss!)
        notifBox = new LinearLayout(ctx);
        notifBox.setOrientation(LinearLayout.VERTICAL);
        notifBox.setVisibility(View.GONE);
        LinearLayout nTop = new LinearLayout(ctx);
        nTop.setOrientation(LinearLayout.HORIZONTAL);
        nTop.setGravity(Gravity.CENTER_VERTICAL);
        nKicker = new TextView(ctx);
        nKicker.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        nKicker.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f);
        nTop.addView(nKicker, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        nBtnClose = makeChip("×");
        nBtnClose.setOnClickListener(v -> hideToBlankCamera());
        nTop.addView(nBtnClose);
        notifBox.addView(nTop);

        nTitle = new TextView(ctx);
        nTitle.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        nTitle.setSingleLine(true);
        nTitle.setEllipsize(TextUtils.TruncateAt.END);
        nTitle.setPadding(0, dp(3), 0, 0);
        notifBox.addView(nTitle);

        nText = new TextView(ctx);
        nText.setMaxLines(2);
        nText.setEllipsize(TextUtils.TruncateAt.END);
        nText.setPadding(0, dp(2), 0, dp(7));
        notifBox.addView(nText);

        LinearLayout nActs = new LinearLayout(ctx);
        nActs.setOrientation(LinearLayout.HORIZONTAL);
        nBtnOpen = makeChip("OPEN");
        nBtnOpen.setOnClickListener(v -> {
            if (!activeKey.isEmpty()) DynamicNotifService.openPendingIntent(activeKey);
            hideToBlankCamera();
        });
        nBtnClear = makeChip("DISMISS");
        nBtnClear.setOnClickListener(v -> hideToBlankCamera());
        LinearLayout.LayoutParams nlp1 = new LinearLayout.LayoutParams(0, dp(30), 1f);
        LinearLayout.LayoutParams nlp2 = new LinearLayout.LayoutParams(0, dp(30), 1f);
        nlp2.setMarginStart(dp(6));
        nActs.addView(nBtnOpen, nlp1);
        nActs.addView(nBtnClear, nlp2);
        notifBox.addView(nActs);
        pillRoot.addView(notifBox);

        // 3) QUICK CONTROLS PANEL (opens on tap over camera when idle — exact user request!)
        controlsBox = new LinearLayout(ctx);
        controlsBox.setOrientation(LinearLayout.VERTICAL);
        controlsBox.setVisibility(View.GONE);
        LinearLayout cTop = new LinearLayout(ctx);
        cTop.setOrientation(LinearLayout.HORIZONTAL);
        cTop.setGravity(Gravity.CENTER_VERTICAL);
        TextView cLbl = new TextView(ctx);
        cLbl.setText("● QUICK CONTROLS");
        cLbl.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        cLbl.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f);
        cLbl.setTextColor(Color.parseColor("#5FE2FF"));
        cTop.addView(cLbl, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        cClose = makeChip("×");
        cClose.setOnClickListener(v -> hideToBlankCamera());
        cTop.addView(cClose);
        controlsBox.addView(cTop);

        LinearLayout row1 = new LinearLayout(ctx);
        row1.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams r1lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(36));
        r1lp.topMargin = dp(8);
        cTorch = makeChip("⚡ Torch");
        cTorch.setOnClickListener(v -> toggleTorch());
        cRing = makeChip("🔔 Ring");
        cRing.setOnClickListener(v -> cycleRinger());
        cWifi = makeChip("📶 Wi-Fi");
        cWifi.setOnClickListener(v -> openPanel("wifi"));
        row1.addView(cTorch, weighted(0));
        row1.addView(cRing, weighted(6));
        row1.addView(cWifi, weighted(6));
        controlsBox.addView(row1, r1lp);

        LinearLayout row2 = new LinearLayout(ctx);
        row2.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams r2lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(36));
        r2lp.topMargin = dp(6);
        cBt = makeChip("🎧 BT");
        cBt.setOnClickListener(v -> openPanel("bt"));
        cHotspot = makeChip("📡 Hotspot");
        cHotspot.setOnClickListener(v -> openPanel("hotspot"));
        cDisplay = makeChip("☀ Display");
        cDisplay.setOnClickListener(v -> openPanel("display"));
        row2.addView(cBt, weighted(0));
        row2.addView(cHotspot, weighted(6));
        row2.addView(cDisplay, weighted(6));
        controlsBox.addView(row2, r2lp);

        cVolSeek = new SeekBar(ctx);
        cVolSeek.setMax(100);
        cVolSeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar sb, int p, boolean fromUser) {
                if (!fromUser) return;
                try {
                    AudioManager am = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
                    if (am != null) {
                        int max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
                        am.setStreamVolume(AudioManager.STREAM_MUSIC, Math.round(p * max / 100f), 0);
                    }
                } catch (Throwable ignored) {}
            }
            @Override public void onStartTrackingTouch(SeekBar sb) {}
            @Override public void onStopTrackingTouch(SeekBar sb) {}
        });
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(28));
        slp.topMargin = dp(8);
        controlsBox.addView(cVolSeek, slp);

        LinearLayout row3 = new LinearLayout(ctx);
        row3.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams r3lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(32));
        r3lp.topMargin = dp(4);
        TextView btnMusicJump = makeChip("♪ Music");
        btnMusicJump.setOnClickListener(v -> { updateMediaUi(); switchMode(Mode.MEDIA, true); });
        cOpenApp = makeChip("Open App");
        cOpenApp.setOnClickListener(v -> { hideToBlankCamera(); openMainApp(); });
        row3.addView(btnMusicJump, weighted(0));
        row3.addView(cOpenApp, weighted(6));
        controlsBox.addView(row3, r3lp);
        pillRoot.addView(controlsBox);

        // 4) MUSIC PLAYER BOX (from video: -10s, prev, play/pause, next, +10s, progress bar!)
        mediaBox = new LinearLayout(ctx);
        mediaBox.setOrientation(LinearLayout.VERTICAL);
        mediaBox.setVisibility(View.GONE);
        LinearLayout mTop = new LinearLayout(ctx);
        mTop.setGravity(Gravity.CENTER_VERTICAL);
        TextView mKick = new TextView(ctx);
        mKick.setText("● NOW PLAYING");
        mKick.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        mKick.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f);
        mKick.setTextColor(Color.parseColor("#5FE2FF"));
        mTop.addView(mKick, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        mClose = makeChip("×");
        mClose.setOnClickListener(v -> hideToBlankCamera());
        mTop.addView(mClose);
        mediaBox.addView(mTop);

        mTitle = new TextView(ctx);
        mTitle.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        mTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        mTitle.setSingleLine(true);
        mTitle.setEllipsize(TextUtils.TruncateAt.END);
        mTitle.setPadding(0, dp(3), 0, 0);
        mediaBox.addView(mTitle);

        mArtist = new TextView(ctx);
        mArtist.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        mArtist.setSingleLine(true);
        mArtist.setEllipsize(TextUtils.TruncateAt.END);
        mArtist.setPadding(0, dp(1), 0, dp(6));
        mediaBox.addView(mArtist);

        mProgress = new ProgressBar(ctx, null, android.R.attr.progressBarStyleHorizontal);
        mProgress.setMax(100);
        LinearLayout.LayoutParams pblp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(4));
        pblp.bottomMargin = dp(8);
        mediaBox.addView(mProgress, pblp);

        LinearLayout mRow = new LinearLayout(ctx);
        mRow.setOrientation(LinearLayout.HORIZONTAL);
        mRw10 = makeChip("-10");
        mRw10.setOnClickListener(v -> seekDelta(-10000));
        mPrev = makeChip("‹‹");
        mPrev.setOnClickListener(v -> mediaAction("prev"));
        mPlay = makeChip("⏯");
        mPlay.setOnClickListener(v -> mediaAction("playpause"));
        mNext = makeChip("››");
        mNext.setOnClickListener(v -> mediaAction("next"));
        mFf10 = makeChip("+10");
        mFf10.setOnClickListener(v -> seekDelta(10000));
        mOpen = makeChip("App");
        mOpen.setOnClickListener(v -> { hideToBlankCamera(); openMediaOrMain(); });
        View[] mBtns = { mRw10, mPrev, mPlay, mNext, mFf10, mOpen };
        for (int i = 0; i < mBtns.length; i++) mRow.addView(mBtns[i], weighted(i == 0 ? 0 : 4));
        mediaBox.addView(mRow, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(32)));
        pillRoot.addView(mediaBox);

        FrameLayout.LayoutParams innerLp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT, Gravity.CENTER);
        touchWrapper.addView(pillRoot, innerLp);

        // Reliable Tap, Long-Press, Swipe-Up & Swipe-Left/Right gesture handler right over the camera cutout!
        touchWrapper.setOnTouchListener((v, ev) -> {
            switch (ev.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downX = ev.getRawX();
                    downY = ev.getRawY();
                    downTime = SystemClock.uptimeMillis();
                    longPressed = false;
                    handler.postDelayed(longPressRunnable, 550);
                    return true;
                case MotionEvent.ACTION_UP:
                    handler.removeCallbacks(longPressRunnable);
                    if (longPressed) return true;
                    float dx = ev.getRawX() - downX;
                    float dy = ev.getRawY() - downY;
                    long dt = SystemClock.uptimeMillis() - downTime;
                    if (Math.abs(dx) > dp(48) && curMode == Mode.POPUP_NOTIF && Prefs.isSwipeDismiss(ctx)) {
                        popupApp = ""; popupTitle = ""; popupText = ""; activeKey = "";
                        hideToBlankCamera();
                        return true;
                    }
                    if (dy < -dp(30) && curMode != Mode.HIDDEN) {
                        hideToBlankCamera();
                        return true;
                    }
                    if (dt < 450 && Math.abs(dx) < dp(24) && Math.abs(dy) < dp(24)) {
                        onNotchTapped();
                        return true;
                    }
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    handler.removeCallbacks(longPressRunnable);
                    return true;
            }
            return false;
        });

        lp = new WindowManager.LayoutParams(
                dp(74),
                dp(42),
                windowType,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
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

        wm.addView(touchWrapper, lp);
        refreshColors(false);
        hideToBlankCamera();
    }

    private LinearLayout.LayoutParams weighted(int startDp) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f);
        if (startDp > 0) p.setMarginStart(dp(startDp));
        return p;
    }

    private void onNotchTapped() {
        vib(10);
        if (curMode == Mode.HIDDEN || curMode == Mode.ALIGN) {
            // Check if real music is actively playing — if yes open music controls, otherwise Quick Controls!
            JSONObject media = DynamicNotifService.getActiveMediaJson(ctx);
            if (media.optBoolean("active", false) && media.optBoolean("playing", false)) {
                updateMediaUi();
                switchMode(Mode.MEDIA, true);
            } else {
                syncControlsUi();
                switchMode(Mode.CONTROLS, true);
            }
        } else if (curMode == Mode.POPUP_NOTIF) {
            if (!activeKey.isEmpty()) DynamicNotifService.openPendingIntent(activeKey);
            hideToBlankCamera();
        } else {
            hideToBlankCamera();
        }
    }

    private void syncControlsUi() {
        try {
            AudioManager am = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
            if (am != null) {
                int r = am.getRingerMode();
                cRing.setText(r == AudioManager.RINGER_MODE_SILENT ? "🔕 Silent"
                        : r == AudioManager.RINGER_MODE_VIBRATE ? "📳 Vibrate" : "🔔 Ring");
                int cur = am.getStreamVolume(AudioManager.STREAM_MUSIC);
                int max = Math.max(1, am.getStreamMaxVolume(AudioManager.STREAM_MUSIC));
                cVolSeek.setProgress(Math.round((cur * 100f) / max));
            }
        } catch (Throwable ignored) {}
        cTorch.setText(torchOn ? "⚡ ON" : "⚡ Torch");
    }

    private void updateMediaUi() {
        JSONObject m = DynamicNotifService.getActiveMediaJson(ctx);
        boolean ff = Prefs.isMusicFf(ctx);
        mRw10.setVisibility(ff ? View.VISIBLE : View.GONE);
        mFf10.setVisibility(ff ? View.VISIBLE : View.GONE);
        if (m.optBoolean("active", false)) {
            activePkg = m.optString("pkg", "");
            mTitle.setText(m.optString("title", "Music"));
            mArtist.setText(m.optString("artist", ""));
            long dur = m.optLong("durationSec", 0L);
            long pos = m.optLong("positionSec", 0L);
            mProgress.setProgress(dur > 0 ? (int) Math.min(100, (pos * 100) / dur) : 0);
            mPlay.setText(m.optBoolean("playing", false) ? "❚❚" : "▶");
        } else {
            mTitle.setText("No active media");
            mArtist.setText("Play any music app");
            mProgress.setProgress(0);
            mPlay.setText("▶");
        }
    }

    private void hideToBlankCamera() {
        hideAtMs = 0L;
        switchMode(Mode.HIDDEN, true);
    }

    private void switchMode(Mode next, boolean animate) {
        if (touchWrapper == null || lp == null) return;
        curMode = next;
        notifBox.setVisibility(next == Mode.POPUP_NOTIF ? View.VISIBLE : View.GONE);
        controlsBox.setVisibility(next == Mode.CONTROLS ? View.VISIBLE : View.GONE);
        mediaBox.setVisibility(next == Mode.MEDIA ? View.VISIBLE : View.GONE);
        alignBox.setVisibility(next == Mode.ALIGN ? View.VISIBLE : View.GONE);
        refreshColors(next == Mode.ALIGN);

        if (widthAnim != null) widthAnim.cancel();
        if (!animate) { updateWindowBounds(); return; }
        int fromW = lp.width <= 0 ? dp(74) : lp.width;
        updateWindowBounds();
        int toW = lp.width;
        widthAnim = ValueAnimator.ofInt(fromW, toW);
        widthAnim.setDuration(next == Mode.HIDDEN ? 240 : 280);
        widthAnim.setInterpolator(new DecelerateInterpolator(1.5f));
        widthAnim.addUpdateListener(a -> {
            if (touchWrapper == null || lp == null) return;
            lp.width = (int) a.getAnimatedValue();
            try { wm.updateViewLayout(touchWrapper, lp); } catch (Throwable ignored) {}
        });
        widthAnim.start();
    }

    private void updateWindowBounds() {
        if (touchWrapper == null || lp == null) return;
        lp.x = dp(Prefs.getXOffsetDp(ctx));

        if (curMode == Mode.HIDDEN) {
            // Blank invisible micro-ring tucked behind the punch-hole camera, with generous 76×44dp tap hitbox!
            pillRoot.setPadding(0, 0, 0, 0);
            pillRoot.setAlpha(Prefs.isHideIdle(ctx) ? (Prefs.isGlyphEnabled(ctx) ? 0.35f : 0.01f) : 0.9f);
            lp.width = dp(Math.max(72, Prefs.getWidthDp(ctx)));
            lp.height = dp(Math.max(38, Prefs.getHeightDp(ctx)));
            lp.y = dp(Prefs.getTopOffsetDp(ctx));
            FrameLayout.LayoutParams fp = (FrameLayout.LayoutParams) pillRoot.getLayoutParams();
            fp.width = dp(Math.max(34, Math.min(Prefs.getWidthDp(ctx), 52)));
            fp.height = dp(Math.max(26, Math.min(Prefs.getHeightDp(ctx), 36)));
            fp.gravity = Gravity.CENTER;
            pillRoot.setLayoutParams(fp);
        } else if (curMode == Mode.ALIGN) {
            pillRoot.setPadding(dp(8), dp(2), dp(8), dp(2));
            pillRoot.setAlpha(1f);
            lp.width = dp(Prefs.getWidthDp(ctx));
            lp.height = dp(Prefs.getHeightDp(ctx));
            lp.y = dp(Prefs.getTopOffsetDp(ctx));
            FrameLayout.LayoutParams fp = (FrameLayout.LayoutParams) pillRoot.getLayoutParams();
            fp.width = FrameLayout.LayoutParams.MATCH_PARENT;
            fp.height = FrameLayout.LayoutParams.MATCH_PARENT;
            pillRoot.setLayoutParams(fp);
        } else {
            // EXPANDED (POPUP_NOTIF / CONTROLS / MEDIA): Full status bar coverage above icons & network speed!
            pillRoot.setPadding(dp(16), dp(12), dp(16), dp(12));
            pillRoot.setAlpha(1f);
            int pct = Math.max(75, Math.min(100, Prefs.getPopupWidthPct(ctx)));
            lp.width = Math.round(screenWidthPx() * (pct / 100f));
            lp.height = WindowManager.LayoutParams.WRAP_CONTENT;
            lp.y = Math.max(0, dp(Math.min(Prefs.getTopOffsetDp(ctx), 4)));
            FrameLayout.LayoutParams fp = (FrameLayout.LayoutParams) pillRoot.getLayoutParams();
            fp.width = FrameLayout.LayoutParams.MATCH_PARENT;
            fp.height = FrameLayout.LayoutParams.WRAP_CONTENT;
            pillRoot.setLayoutParams(fp);
        }
        try { wm.updateViewLayout(touchWrapper, lp); } catch (Throwable ignored) {}
    }

    private void refreshColors(boolean alignGuide) {
        if (pillRoot == null) return;
        boolean dark = Prefs.isDarkPill(ctx);
        boolean glow = Prefs.isGlyphEnabled(ctx);
        int rad = dp(Prefs.getRadiusDp(ctx));
        outerGlow.setCornerRadius(rad + dp(2));
        glassBody.setCornerRadius(rad);
        sheenLayer.setCornerRadius(rad);

        int baseBg;
        try { baseBg = Color.parseColor(Prefs.getBgHex(ctx)); } catch (Throwable ignored) { baseBg = 0xFF06080D; }
        int topBg = Color.argb(248, Math.min(255, Color.red(baseBg) + 18), Math.min(255, Color.green(baseBg) + 22), Math.min(255, Color.blue(baseBg) + 30));
        int botBg = Color.argb(252, Color.red(baseBg), Color.green(baseBg), Color.blue(baseBg));

        if (alignGuide) {
            glassBody.setColors(new int[] { topBg, botBg });
            glassBody.setStroke(dp(2), Color.parseColor("#5FE2FF"));
        } else if (dark) {
            glassBody.setColors(new int[] { topBg, botBg });
            glassBody.setStroke(dp(1), glow ? 0x99FFFFFF : 0x3AFFFFFF);
            sheenLayer.setColors(new int[] { 0x35FFFFFF, 0x00FFFFFF });
        } else {
            glassBody.setColors(new int[] { 0xFAFFFFFF, 0xF5E7EDF5 });
            glassBody.setStroke(dp(1), glow ? 0x885FE2FF : 0x2A000000);
            sheenLayer.setColors(new int[] { 0x60FFFFFF, 0x00FFFFFF });
        }

        String bStyle = Prefs.getBorderStyle(ctx);
        if (!glow || "off".equals(bStyle)) {
            outerGlow.setColors(new int[] { 0, 0, 0 });
        }

        int fg = dark ? Color.WHITE : Color.parseColor("#10141C");
        int muted = dark ? Color.parseColor("#C2CAD6") : Color.parseColor("#475160");
        nTitle.setTextColor(fg);
        nTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, Prefs.getTitleSp(ctx));
        nText.setTextColor(muted);
        nText.setTextSize(TypedValue.COMPLEX_UNIT_SP, Prefs.getSubSp(ctx));
        mTitle.setTextColor(fg);
        mArtist.setTextColor(muted);

        int chipBg = dark ? Color.parseColor("#2EFFFFFF") : Color.parseColor("#1A000000");
        TextView[] chips = { nBtnOpen, nBtnClear, nBtnClose, cTorch, cRing, cWifi, cBt, cHotspot, cDisplay, cOpenApp, cClose, mRw10, mPrev, mPlay, mNext, mFf10, mOpen, mClose };
        for (TextView tv : chips) {
            if (tv == null) continue;
            GradientDrawable bg = new GradientDrawable();
            bg.setCornerRadius(dp(12));
            bg.setColor(chipBg);
            bg.setStroke(dp(1), dark ? 0x30FFFFFF : 0x1A000000);
            tv.setBackground(bg);
            tv.setTextColor((tv == cTorch && torchOn) ? Color.parseColor("#D71921") : fg);
        }
    }

    private void setGlowHex(String hex) {
        try {
            int c = Color.parseColor(hex);
            currentGlowColor = c;
        } catch (Throwable ignored) {}
    }

    private void startGlowBreath() {
        glowAnim = ValueAnimator.ofFloat(0.38f, 1.0f);
        glowAnim.setDuration(1700);
        glowAnim.setRepeatMode(ValueAnimator.REVERSE);
        glowAnim.setRepeatCount(ValueAnimator.INFINITE);
        glowAnim.addUpdateListener(a -> {
            if (outerGlow == null || !Prefs.isGlyphEnabled(ctx)) return;
            String bs = Prefs.getBorderStyle(ctx);
            if ("off".equals(bs)) { outerGlow.setColors(new int[] {0,0,0}); return; }
            int al = Math.round(((float) a.getAnimatedValue()) * (curMode == Mode.HIDDEN ? 110 : 225));
            if ("rainbow".equals(bs)) {
                outerGlow.setColors(new int[] { Color.argb(al, 95, 226, 255), Color.argb(al, 180, 120, 255), Color.argb(al, 255, 65, 110) });
            } else if ("crimson".equals(bs)) {
                outerGlow.setColors(new int[] { Color.argb(al, 215, 25, 33), Color.argb(al, 255, 140, 140), Color.argb(al, 215, 25, 33) });
            } else if ("emerald".equals(bs)) {
                outerGlow.setColors(new int[] { Color.argb(al, 56, 217, 108), Color.argb(al, 160, 255, 210), Color.argb(al, 56, 217, 108) });
            } else {
                int r = Color.red(currentGlowColor), g = Color.green(currentGlowColor), b = Color.blue(currentGlowColor);
                outerGlow.setColors(new int[] { Color.argb(al, r, g, b), Color.argb(Math.round(al*0.75f), 255, 255, 255), Color.argb(Math.round(al*0.85f), 215, 25, 33) });
            }
        });
        glowAnim.start();
    }

    private TextView makeChip(String label) {
        TextView tv = new TextView(ctx);
        tv.setText(label);
        tv.setGravity(Gravity.CENTER);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        tv.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        tv.setPadding(dp(7), dp(5), dp(7), dp(5));
        return tv;
    }

    private void toggleTorch() {
        try {
            CameraManager cm = (CameraManager) ctx.getSystemService(Context.CAMERA_SERVICE);
            if (cm == null) return;
            for (String id : cm.getCameraIdList()) {
                Boolean has = cm.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE);
                if (Boolean.TRUE.equals(has)) {
                    torchOn = !torchOn;
                    cm.setTorchMode(id, torchOn);
                    syncControlsUi();
                    refreshColors(false);
                    break;
                }
            }
        } catch (Throwable ignored) {}
    }

    private void cycleRinger() {
        try {
            AudioManager am = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
            if (am == null) return;
            int cur = am.getRingerMode();
            int next = cur == AudioManager.RINGER_MODE_NORMAL ? AudioManager.RINGER_MODE_VIBRATE
                    : cur == AudioManager.RINGER_MODE_VIBRATE ? AudioManager.RINGER_MODE_SILENT
                    : AudioManager.RINGER_MODE_NORMAL;
            am.setRingerMode(next);
            syncControlsUi();
        } catch (Throwable ignored) {}
    }

    private void openPanel(String which) {
        hideToBlankCamera();
        try {
            Intent i;
            if ("wifi".equals(which) && Build.VERSION.SDK_INT >= 29) i = new Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY);
            else if ("bt".equals(which)) i = new Intent(Settings.ACTION_BLUETOOTH_SETTINGS);
            else if ("hotspot".equals(which)) i = new Intent(Settings.ACTION_WIRELESS_SETTINGS);
            else i = new Intent(Settings.ACTION_DISPLAY_SETTINGS);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(i);
        } catch (Throwable ignored) {}
    }

    private void openMainApp() {
        try {
            Intent i = new Intent(ctx, MainActivity.class);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            ctx.startActivity(i);
        } catch (Throwable ignored) {}
    }

    private void openMediaOrMain() {
        if (!activePkg.isEmpty()) {
            try {
                Intent i = ctx.getPackageManager().getLaunchIntentForPackage(activePkg);
                if (i != null) { i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); ctx.startActivity(i); return; }
            } catch (Throwable ignored) {}
        }
        openMainApp();
    }

    private void mediaAction(String act) {
        MediaController mc = DynamicNotifService.getActiveMediaController(ctx);
        if (mc != null) {
            try {
                MediaController.TransportControls tc = mc.getTransportControls();
                PlaybackState ps = mc.getPlaybackState();
                boolean playing = ps != null && ps.getState() == PlaybackState.STATE_PLAYING;
                if ("playpause".equals(act)) { if (playing) tc.pause(); else tc.play(); }
                else if ("next".equals(act)) tc.skipToNext();
                else if ("prev".equals(act)) tc.skipToPrevious();
                handler.postDelayed(this::updateMediaUi, 220);
                return;
            } catch (Throwable ignored) {}
        }
        int code = "next".equals(act) ? KeyEvent.KEYCODE_MEDIA_NEXT
                : "prev".equals(act) ? KeyEvent.KEYCODE_MEDIA_PREVIOUS
                : KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE;
        try {
            AudioManager am = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
            if (am == null) return;
            long t = SystemClock.uptimeMillis();
            am.dispatchMediaKeyEvent(new KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, 0));
            am.dispatchMediaKeyEvent(new KeyEvent(t, t, KeyEvent.ACTION_UP, code, 0));
        } catch (Throwable ignored) {}
    }

    private void seekDelta(long msDelta) {
        MediaController mc = DynamicNotifService.getActiveMediaController(ctx);
        if (mc == null) return;
        try {
            PlaybackState ps = mc.getPlaybackState();
            if (ps == null) return;
            mc.getTransportControls().seekTo(Math.max(0L, ps.getPosition() + msDelta));
        } catch (Throwable ignored) {}
    }
}
