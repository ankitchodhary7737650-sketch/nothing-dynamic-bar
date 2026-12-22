package com.nothinglite.dynamicbar;

import android.animation.ValueAnimator;
import android.app.KeyguardManager;
import android.bluetooth.BluetoothDevice;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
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
import android.provider.MediaStore;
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
import android.view.animation.OvershootInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.SeekBar;
import android.widget.TextView;

import org.json.JSONObject;

import java.util.Locale;

/**
 * Shared Nothing OS × Liquid Glass Dynamic Notch overlay engine.
 * - Uses TYPE_ACCESSIBILITY_OVERLAY when Accessibility is enabled (draws TRUE ABOVE
 *   Android status bar notification icons & network speed!).
 * - Renders REAL app icons (WhatsApp, Instagram, Gmail, Zomato, etc.) on every notification!
 * - Renders crisp Nothing OS Liquid Glass squircle icon tiles (zero emoji!) for Quick Controls!
 */
public class DynamicNotchController {

    public static volatile DynamicNotchController active = null;

    public enum Mode { HIDDEN, POPUP_NOTIF, CONTROLS, MEDIA, ALIGN, FACE_UNLOCK }

    private final Context ctx;
    private final int windowType;
    private final WindowManager wm;
    private final Handler handler = new Handler(Looper.getMainLooper());

    private FrameLayout touchWrapper;
    private LinearLayout pillRoot, notifBox, controlsBox, mediaBox, alignBox, faceBox;
    private FaceUnlockView faceRing;
    private TextView faceTitle, faceSub;
    private ImageView nAppIcon, mArtThumb, mArtBg;
    private TextView nKicker, nTitle, nText, nBtnOpen, nBtnClear, nBtnClose;
    private boolean isCallPopup = false;
    private int musicCol1 = Color.parseColor("#5FE2FF"), musicCol2 = Color.parseColor("#D71921");
    private String lastArtTitle = "";

    // Liquid Glass Quick Controls tiles (exact Nothing OS style)
    private FrameLayout tileTorch, tileRing, tileWifi, tileBt, tileAir, tileLoc,
            tileHot, tileSun, tileMoon, tileCam, tileCalc, tileSet;
    private TextView lblTorch, lblRing;
    private TextView cMusicBtn, cOpenApp, cClose;
    private SeekBar cVolSeek;

    private TextView mTitle, mArtist, mRw10, mPrev, mPlay, mNext, mFf10, mOpen, mClose;
    private ProgressBar mProgress;
    private TextView alignText;
    private WindowManager.LayoutParams lp;

    private GradientDrawable outerGlow, glassBody, shimmerLayer, sheenLayer;
    private ValueAnimator glowAnim, widthAnim;
    private float shimmerPhase = 0f;

    private Mode curMode = Mode.HIDDEN;
    private boolean torchOn = false;
    private long hideAtMs = 0L;
    private int currentGlowColor = Color.parseColor("#5FE2FF");

    private String popupApp = "", popupTitle = "", popupText = "", activeKey = "", activePkg = "";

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
                    showNotifPopup(ctx.getPackageName(), "SOUND", lbl, "System ringer mode changed", "", col);
                }
            } else if (BluetoothDevice.ACTION_ACL_CONNECTED.equals(act) && Prefs.isBtPopup(ctx)) {
                BluetoothDevice dev = intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE);
                String name = "Bluetooth Device";
                try { if (dev != null && dev.getName() != null) name = dev.getName(); } catch (SecurityException ignored) {}
                showNotifPopup("com.android.bluetooth", "BLUETOOTH", name, "Connected", "", "#52A8FF");
            } else if (Intent.ACTION_POWER_CONNECTED.equals(act) && Prefs.isChargeAnim(ctx)) {
                showNotifPopup(ctx.getPackageName(), "CHARGING", "Power Connected", "Fast charging active", "", "#38D96C");
            } else if (Intent.ACTION_USER_PRESENT.equals(act) && Prefs.isFaceUnlockAnim(ctx)) {
                // ONLY Unlock effect plays (Lock-screen "Scanning..." effect removed as requested!)
                LockBarActivity.dismissInstant();
                showUnlockStyleInstant(Prefs.getUnlockStyle(ctx));
            }
        }
    };

    public void hideInstant() {
        handler.post(() -> {
            hideAtMs = 0L;
            if (touchWrapper != null) switchMode(Mode.HIDDEN, false);
        });
    }

    /** Instant real unlock response (NO double pop-up, NO sluggish 900ms wait!). */
    public void showUnlockStyleInstant(String style) {
        final String s = (style == null || style.isEmpty()) ? "rgb_ring" : style;
        handler.post(() -> {
            LockBarActivity.dismissInstant();
            if (touchWrapper == null || faceRing == null) return;
            if (isLandscape() && !Prefs.isShowLandscape(ctx)) return;
            faceRing.setStyle(s);
            faceRing.startSpin();
            faceRing.setUnlocked(false);
            faceTitle.setText("UNLOCKED");
            faceSub.setText("Verified ✓");
            faceSub.setTextColor(Color.parseColor("#38D96C"));
            setGlowHex("#38D96C");
            hideAtMs = System.currentTimeMillis() + 1350L;
            switchMode(Mode.FACE_UNLOCK, true);
            handler.postDelayed(() -> {
                if (curMode == Mode.FACE_UNLOCK && faceRing != null) {
                    faceRing.setUnlocked(true);
                    vib(10);
                }
            }, 180L);
        });
    }

    /** Plays user's selected Unlock style right below the camera cutout! */
    public void showFaceUnlockAnim() {
        showUnlockStyle(Prefs.getUnlockStyle(ctx));
    }

    public void showUnlockStyle(String style) {
        final String s = (style == null || style.isEmpty()) ? "rgb_ring" : style;
        handler.post(() -> {
            if (touchWrapper == null || faceRing == null) return;
            if (isLandscape() && !Prefs.isShowLandscape(ctx)) return;
            faceRing.setStyle(s);
            faceRing.startSpin();
            boolean instantGreen = "check_glow".equals(s) || "pill_unlocked".equals(s);
            boolean isLockPreview = s.startsWith("lock_");

            if (isLockPreview) {
                faceRing.setUnlocked(false);
                faceTitle.setText("lock_face".equals(s) ? "LOCKED" : "LOCKING...");
                faceSub.setText("lock_face".equals(s) ? "Secure Mode" : "Screen Locked");
                faceSub.setTextColor(Color.parseColor("#7CE8FF"));
                setGlowHex("#52A8FF");
            } else if (instantGreen) {
                faceRing.setUnlocked(true);
                faceTitle.setText("pill_unlocked".equals(s) ? "Unlocked" : "Face Recognized!");
                faceSub.setText("Ready to use");
                faceSub.setTextColor(Color.parseColor("#38D96C"));
                setGlowHex("#38D96C");
            } else {
                faceRing.setUnlocked(false);
                faceTitle.setText("blue_glow".equals(s) ? "FACE DETECT" : ("nothing_red".equals(s) ? "NOTHING LOCK" : ("padlock_unlock".equals(s) ? "UNLOCKING..." : "FACE ID")));
                faceSub.setText("blue_glow".equals(s) ? "Looking for your face..." : "Scanning...");
                faceSub.setTextColor("nothing_red".equals(s) ? Color.parseColor("#D71921") : Color.parseColor("#7CE8FF"));
                setGlowHex("nothing_red".equals(s) ? "#D71921" : "#5FE2FF");
            }

            hideAtMs = System.currentTimeMillis() + 1600L;
            switchMode(Mode.FACE_UNLOCK, true);

            if (!isLockPreview && !instantGreen) {
                handler.postDelayed(() -> {
                    if (curMode == Mode.FACE_UNLOCK && faceRing != null) {
                        faceRing.setUnlocked(true);
                        faceTitle.setText("UNLOCKED");
                        faceSub.setText("Verified ✓");
                        faceSub.setTextColor(Color.parseColor("#38D96C"));
                        setGlowHex("#38D96C");
                        vib(10);
                    }
                }, 380L);
            }
        });
    }

    private final Runnable ticker = new Runnable() {
        @Override
        public void run() {
            syncOrientationVisibility();
            long now = System.currentTimeMillis();
            if (curMode == Mode.ALIGN && now >= hideAtMs) {
                hideToBlankCamera();
            } else if ((curMode == Mode.POPUP_NOTIF || curMode == Mode.FACE_UNLOCK) && hideAtMs > 0 && now >= hideAtMs) {
                popupApp = ""; popupTitle = ""; popupText = ""; activeKey = "";
                hideToBlankCamera();
            } else if (curMode == Mode.MEDIA) {
                updateMediaUi();
            }
            handler.postDelayed(this, 250);
        }
    };

    private boolean lastHiddenForLandscape = false;
    private void syncOrientationVisibility() {
        if (touchWrapper == null) return;
        boolean hideNow = isLandscape() && !Prefs.isShowLandscape(ctx);
        if (hideNow != lastHiddenForLandscape) {
            lastHiddenForLandscape = hideNow;
            touchWrapper.setVisibility(hideNow ? View.GONE : View.VISIBLE);
        }
    }

    public DynamicNotchController(Context ctx, int windowType) {
        this.ctx = ctx;
        this.windowType = windowType;
        this.wm = (WindowManager) ctx.getSystemService(Context.WINDOW_SERVICE);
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
        f.addAction(Intent.ACTION_USER_PRESENT);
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

    /** Dedicated Incoming Call popup (Phone + WhatsApp + Telegram) with ONLY real ANSWER & DECLINE buttons! */
    public void showCallPopup(String pkg, String app, String title, String text, String key) {
        handler.post(() -> {
            LockBarActivity.dismissInstant();
            if (touchWrapper == null) return;
            if (isLandscape() && !Prefs.isShowLandscape(ctx)) return;
            isCallPopup = true;
            popupApp = app == null ? "CALL" : app;
            popupTitle = title == null ? "Incoming Call" : title;
            popupText = text == null ? "Ringing..." : text;
            activeKey = key == null ? "" : key;
            activePkg = pkg == null ? "" : pkg;
            try {
                if (!activePkg.isEmpty()) nAppIcon.setImageDrawable(ctx.getPackageManager().getApplicationIcon(activePkg));
                else nAppIcon.setImageResource(R.mipmap.ic_launcher);
            } catch (Throwable ignored) { nAppIcon.setImageResource(R.mipmap.ic_launcher); }

            setGlowHex("#38D96C");
            hideAtMs = System.currentTimeMillis() + 25000L; // Keep call popup visible until answered/declined
            nKicker.setText("● INCOMING CALL · " + popupApp.toUpperCase(Locale.US));
            nKicker.setTextColor(Color.parseColor("#38D96C"));
            nTitle.setText(popupTitle);
            nText.setText(popupText);
            nText.setVisibility(View.VISIBLE);
            // ONLY Answer & Decline — NO "Open" button for incoming calls!
            nBtnOpen.setText("ANSWER");
            nBtnClear.setText("DECLINE");
            nBtnOpen.setVisibility(View.VISIBLE);
            nBtnClear.setVisibility(View.VISIBLE);
            applyCallButtonColors();
            switchMode(Mode.POPUP_NOTIF, true);
        });
    }

    private void applyCallButtonColors() {
        GradientDrawable ansBg = new GradientDrawable();
        ansBg.setCornerRadius(dp(14));
        ansBg.setColor(Color.parseColor("#38D96C"));
        nBtnOpen.setBackground(ansBg);
        nBtnOpen.setTextColor(Color.parseColor("#041409"));

        GradientDrawable decBg = new GradientDrawable();
        decBg.setCornerRadius(dp(14));
        decBg.setColor(Color.parseColor("#D71921"));
        nBtnClear.setBackground(decBg);
        nBtnClear.setTextColor(Color.WHITE);
    }

    /** Backwards-compatible overload */
    public void showNotifPopup(String app, String title, String text, String key, String accentHex) {
        showNotifPopup("", app, title, text, key, accentHex);
    }

    /** Shows notification popup WITH REAL installed app icon (WhatsApp, Instagram, Gmail, etc.)! */
    public void showNotifPopup(String pkg, String app, String title, String text, String key, String accentHex) {
        handler.post(() -> {
            LockBarActivity.dismissInstant();
            if (touchWrapper == null) return;
            if (isLandscape() && !Prefs.isShowLandscape(ctx)) return;
            isCallPopup = false;
            nBtnOpen.setText("OPEN");
            nBtnClear.setText("DISMISS");
            popupApp = app == null ? "ALERT" : app;
            popupTitle = title == null ? "" : title;
            popupText = text == null ? "" : text;
            activeKey = key == null ? "" : key;
            activePkg = pkg == null ? "" : pkg;
            if (Prefs.isHideSensitive(ctx) && !popupText.isEmpty()) {
                popupText = "Hidden content · Tap to open";
            }

            // Load the REAL application icon!
            try {
                if (!activePkg.isEmpty()) {
                    Drawable appIc = ctx.getPackageManager().getApplicationIcon(activePkg);
                    nAppIcon.setImageDrawable(appIc);
                } else {
                    nAppIcon.setImageResource(R.mipmap.ic_launcher);
                }
            } catch (Throwable ignored) {
                nAppIcon.setImageResource(R.mipmap.ic_launcher);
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

    /** Instant 0ms live popup preview when dragging ANY Pop-up Studio slider (no flicker, no reset!). */
    public void updatePopupLivePreview(String title, String text) {
        handler.post(() -> {
            if (touchWrapper == null) return;
            popupApp = "POP-UP PREVIEW";
            popupTitle = title == null ? "Preview" : title;
            popupText = text == null ? "" : text;
            activeKey = "";
            activePkg = ctx.getPackageName();
            try { nAppIcon.setImageResource(R.mipmap.ic_launcher); } catch (Throwable ignored) {}
            nKicker.setText("● " + popupApp);
            nKicker.setTextColor(currentGlowColor);
            nTitle.setText(popupTitle);
            nText.setText(popupText);
            nText.setVisibility(View.VISIBLE);
            boolean small = "small".equals(Prefs.getNotifStyle(ctx));
            nBtnOpen.setVisibility(small ? View.GONE : View.VISIBLE);
            nBtnClear.setVisibility(small ? View.GONE : View.VISIBLE);

            int sec = Math.max(2, Math.min(10, Prefs.getAutoHideSec(ctx)));
            hideAtMs = System.currentTimeMillis() + sec * 1000L;

            if (curMode != Mode.POPUP_NOTIF) {
                switchMode(Mode.POPUP_NOTIF, true);
            } else {
                refreshColors(false);
                updateWindowBounds();
            }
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
            syncOrientationVisibility();
            updateWindowBounds();
        });
    }

    /** Creates one crisp Nothing OS × Liquid Glass squircle tile with vector icon! */
    private FrameLayout makeGlassTile(int iconRes, String label, View.OnClickListener onClick, TextView[] outLbl) {
        FrameLayout tile = new FrameLayout(ctx);
        tile.setBackgroundResource(R.drawable.lg_tile_bg);
        tile.setElevation(dp(4));

        LinearLayout inner = new LinearLayout(ctx);
        inner.setOrientation(LinearLayout.VERTICAL);
        inner.setGravity(Gravity.CENTER);
        inner.setPadding(dp(2), dp(6), dp(2), dp(5));

        ImageView iv = new ImageView(ctx);
        iv.setImageResource(iconRes);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(dp(22), dp(22));
        inner.addView(iv, ilp);

        TextView tv = new TextView(ctx);
        tv.setText(label);
        tv.setTextColor(Color.parseColor("#DDE3EC"));
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9f);
        tv.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        tv.setSingleLine(true);
        tv.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        tlp.topMargin = dp(3);
        inner.addView(tv, tlp);

        if (outLbl != null && outLbl.length > 0) outLbl[0] = tv;

        tile.addView(inner, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT, Gravity.CENTER));
        tile.setOnClickListener(v -> {
            vib(9);
            v.animate().scaleX(0.9f).scaleY(0.9f).setDuration(80)
                    .withEndAction(() -> v.animate().scaleX(1f).scaleY(1f).setDuration(120).start()).start();
            onClick.onClick(v);
        });
        return tile;
    }

    private LinearLayout makeTileRow(View... tiles) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(56));
        rlp.topMargin = dp(6);
        row.setLayoutParams(rlp);
        for (int i = 0; i < tiles.length; i++) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f);
            if (i > 0) lp.setMarginStart(dp(6));
            row.addView(tiles[i], lp);
        }
        return row;
    }

    private void buildViews() {
        touchWrapper = new FrameLayout(ctx);
        touchWrapper.setBackgroundColor(Color.TRANSPARENT);

        pillRoot = new LinearLayout(ctx);
        pillRoot.setOrientation(LinearLayout.VERTICAL);
        pillRoot.setGravity(Gravity.CENTER);
        pillRoot.setElevation(dp(24));

        outerGlow = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                new int[] { 0xAA5FE2FF, 0x88FFFFFF, 0xAAD71921 });
        glassBody = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[] { 0xB8121928, 0xB007090F });
        shimmerLayer = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[] { 0x265FE2FF, 0x08FFFFFF, 0x28D71921 });
        sheenLayer = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[] { 0x48FFFFFF, 0x00FFFFFF });
        LayerDrawable glass = new LayerDrawable(new Drawable[] { outerGlow, glassBody, shimmerLayer, sheenLayer });
        glass.setLayerInset(1, dp(4), dp(4), dp(4), dp(4));
        glass.setLayerInset(2, dp(4), dp(4), dp(4), dp(4));
        glass.setLayerInset(3, dp(10), dp(5), dp(10), dp(22));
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

        // 1b) FACE UNLOCK RGB SPINNING RING BOX (slides cleanly right below the camera cutout!)
        faceBox = new LinearLayout(ctx);
        faceBox.setOrientation(LinearLayout.HORIZONTAL);
        faceBox.setGravity(Gravity.CENTER_VERTICAL);
        faceBox.setVisibility(View.GONE);
        faceRing = new FaceUnlockView(ctx);
        LinearLayout.LayoutParams frlp = new LinearLayout.LayoutParams(dp(44), dp(44));
        frlp.setMarginEnd(dp(12));
        faceBox.addView(faceRing, frlp);
        LinearLayout fCol = new LinearLayout(ctx);
        fCol.setOrientation(LinearLayout.VERTICAL);
        faceTitle = new TextView(ctx);
        faceTitle.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        faceTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        faceTitle.setTextColor(Color.WHITE);
        faceSub = new TextView(ctx);
        faceSub.setTypeface(Typeface.MONOSPACE);
        faceSub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f);
        faceSub.setTextColor(Color.parseColor("#7CE8FF"));
        fCol.addView(faceTitle);
        fCol.addView(faceSub);
        faceBox.addView(fCol);
        pillRoot.addView(faceBox);

        // 2) NOTIFICATION POPUP BOX (WITH REAL APP ICON!)
        notifBox = new LinearLayout(ctx);
        notifBox.setOrientation(LinearLayout.VERTICAL);
        notifBox.setVisibility(View.GONE);

        LinearLayout nTop = new LinearLayout(ctx);
        nTop.setOrientation(LinearLayout.HORIZONTAL);
        nTop.setGravity(Gravity.CENTER_VERTICAL);

        nAppIcon = new ImageView(ctx);
        nAppIcon.setBackgroundResource(R.drawable.lg_icon_frame);
        int ip = dp(5);
        nAppIcon.setPadding(ip, ip, ip, ip);
        nAppIcon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        nAppIcon.setImageResource(R.mipmap.ic_launcher);
        LinearLayout.LayoutParams icLp = new LinearLayout.LayoutParams(dp(42), dp(42));
        icLp.setMarginEnd(dp(10));
        nTop.addView(nAppIcon, icLp);

        LinearLayout nTextCol = new LinearLayout(ctx);
        nTextCol.setOrientation(LinearLayout.VERTICAL);
        nKicker = new TextView(ctx);
        nKicker.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        nKicker.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f);
        nTextCol.addView(nKicker);

        nTitle = new TextView(ctx);
        nTitle.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        nTitle.setSingleLine(true);
        nTitle.setEllipsize(TextUtils.TruncateAt.END);
        nTextCol.addView(nTitle);

        nText = new TextView(ctx);
        nText.setMaxLines(2);
        nText.setEllipsize(TextUtils.TruncateAt.END);
        nText.setPadding(0, dp(1), 0, 0);
        nTextCol.addView(nText);

        nTop.addView(nTextCol, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        nBtnClose = makeChip("×");
        nBtnClose.setOnClickListener(v -> hideToBlankCamera());
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(dp(30), dp(30));
        clp.setMarginStart(dp(8));
        nTop.addView(nBtnClose, clp);
        notifBox.addView(nTop);

        LinearLayout nActs = new LinearLayout(ctx);
        nActs.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams actWrapLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        actWrapLp.topMargin = dp(8);
        nBtnOpen = makeChip("OPEN");
        nBtnOpen.setOnClickListener(v -> {
            if (isCallPopup) {
                if (!DynamicNotifService.triggerAction(DynamicNotifService.actionAnswer, activeKey)) {
                    DynamicNotifService.openNotificationOrApp(ctx, activeKey, activePkg);
                }
                isCallPopup = false;
            } else {
                DynamicNotifService.openNotificationOrApp(ctx, activeKey, activePkg);
            }
            hideToBlankCamera();
        });
        nBtnClear = makeChip("DISMISS");
        nBtnClear.setOnClickListener(v -> {
            if (isCallPopup) {
                DynamicNotifService.triggerAction(DynamicNotifService.actionDecline, activeKey);
                isCallPopup = false;
            }
            hideToBlankCamera();
        });
        LinearLayout.LayoutParams nlp1 = new LinearLayout.LayoutParams(0, dp(31), 1f);
        LinearLayout.LayoutParams nlp2 = new LinearLayout.LayoutParams(0, dp(31), 1f);
        nlp2.setMarginStart(dp(6));
        nActs.addView(nBtnOpen, nlp1);
        nActs.addView(nBtnClear, nlp2);
        notifBox.addView(nActs, actWrapLp);
        pillRoot.addView(notifBox);

        // 3) QUICK CONTROLS PANEL — EXACT NOTHING OS × LIQUID GLASS SQUIRCLE ICON TILES!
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
        cTop.addView(cClose, new LinearLayout.LayoutParams(dp(28), dp(28)));
        controlsBox.addView(cTop);

        TextView[] tLblHolder = new TextView[1];
        TextView[] rLblHolder = new TextView[1];

        tileTorch = makeGlassTile(R.drawable.ic_lg_torch, "Torch", v -> toggleTorch(), tLblHolder);
        lblTorch = tLblHolder[0];
        tileRing = makeGlassTile(R.drawable.ic_lg_bell, "Ring", v -> cycleRinger(), rLblHolder);
        lblRing = rLblHolder[0];
        tileWifi = makeGlassTile(R.drawable.ic_lg_wifi, "Wi-Fi", v -> openPanel("wifi"), null);
        tileBt = makeGlassTile(R.drawable.ic_lg_bt, "BT", v -> openPanel("bt"), null);

        tileAir = makeGlassTile(R.drawable.ic_lg_airplane, "Flight", v -> openPanel("airplane"), null);
        tileLoc = makeGlassTile(R.drawable.ic_lg_location, "GPS", v -> openPanel("location"), null);
        tileHot = makeGlassTile(R.drawable.ic_lg_hotspot, "Hotspot", v -> openPanel("hotspot"), null);
        tileSun = makeGlassTile(R.drawable.ic_lg_sun, "Display", v -> openPanel("display"), null);

        tileMoon = makeGlassTile(R.drawable.ic_lg_moon, "DND", v -> openPanel("dnd"), null);
        tileCam = makeGlassTile(R.drawable.ic_lg_camera, "Camera", v -> launchCamera(), null);
        tileCalc = makeGlassTile(R.drawable.ic_lg_calc, "Calc", v -> launchCalculator(), null);
        tileSet = makeGlassTile(R.drawable.ic_lg_settings, "Settings", v -> openPanel("settings"), null);

        controlsBox.addView(makeTileRow(tileTorch, tileRing, tileWifi, tileBt));
        controlsBox.addView(makeTileRow(tileAir, tileLoc, tileHot, tileSun));
        controlsBox.addView(makeTileRow(tileMoon, tileCam, tileCalc, tileSet));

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
        LinearLayout.LayoutParams r3lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(34));
        r3lp.topMargin = dp(5);
        cMusicBtn = makeChip("♪ Music");
        cMusicBtn.setOnClickListener(v -> { updateMediaUi(); switchMode(Mode.MEDIA, true); });
        cOpenApp = makeChip("Open App");
        cOpenApp.setOnClickListener(v -> { hideToBlankCamera(); openMainApp(); });
        row3.addView(cMusicBtn, weighted(0));
        row3.addView(cOpenApp, weighted(6));
        controlsBox.addView(row3, r3lp);
        pillRoot.addView(controlsBox);

        // 4) MUSIC PLAYER BOX (with translucent real album art background + beat-reactive Liquid Glass glow!)
        mediaBox = new LinearLayout(ctx);
        mediaBox.setOrientation(LinearLayout.VERTICAL);
        mediaBox.setVisibility(View.GONE);
        LinearLayout mTop = new LinearLayout(ctx);
        mTop.setGravity(Gravity.CENTER_VERTICAL);

        mArtThumb = new ImageView(ctx);
        mArtThumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
        mArtThumb.setBackgroundResource(R.drawable.lg_icon_frame);
        mArtThumb.setPadding(dp(2), dp(2), dp(2), dp(2));
        LinearLayout.LayoutParams atlp = new LinearLayout.LayoutParams(dp(44), dp(44));
        atlp.setMarginEnd(dp(10));
        mTop.addView(mArtThumb, atlp);

        LinearLayout mInfoCol = new LinearLayout(ctx);
        mInfoCol.setOrientation(LinearLayout.VERTICAL);
        TextView mKick = new TextView(ctx);
        mKick.setText("● NOW PLAYING");
        mKick.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        mKick.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9f);
        mKick.setTextColor(Color.parseColor("#5FE2FF"));
        mInfoCol.addView(mKick);
        mTop.addView(mInfoCol, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        mClose = makeChip("×");
        mClose.setOnClickListener(v -> hideToBlankCamera());
        mTop.addView(mClose, new LinearLayout.LayoutParams(dp(28), dp(28)));
        mediaBox.addView(mTop);

        mTitle = new TextView(ctx);
        mTitle.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        mTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
        mTitle.setSingleLine(true);
        mTitle.setEllipsize(TextUtils.TruncateAt.END);
        mTitle.setPadding(0, dp(2), 0, 0);
        mInfoCol.addView(mTitle);

        mArtist = new TextView(ctx);
        mArtist.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        mArtist.setSingleLine(true);
        mArtist.setEllipsize(TextUtils.TruncateAt.END);
        mInfoCol.addView(mArtist);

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

        // Background translucent album art layer inside touchWrapper (sits softly behind Liquid Glass in MEDIA mode!)
        mArtBg = new ImageView(ctx);
        mArtBg.setScaleType(ImageView.ScaleType.CENTER_CROP);
        mArtBg.setAlpha(0.32f);
        mArtBg.setVisibility(View.GONE);
        touchWrapper.addView(mArtBg, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT, Gravity.CENTER));
        touchWrapper.addView(pillRoot, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT, Gravity.CENTER));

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
                dp(74), dp(42), windowType,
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
            JSONObject media = DynamicNotifService.getActiveMediaJson(ctx);
            if (media.optBoolean("active", false) && media.optBoolean("playing", false)) {
                updateMediaUi();
                switchMode(Mode.MEDIA, true);
            } else {
                syncControlsUi();
                switchMode(Mode.CONTROLS, true);
            }
        } else if (curMode == Mode.POPUP_NOTIF) {
            DynamicNotifService.openNotificationOrApp(ctx, activeKey, activePkg);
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
                lblRing.setText(r == AudioManager.RINGER_MODE_SILENT ? "Silent"
                        : r == AudioManager.RINGER_MODE_VIBRATE ? "Vibrate" : "Ring");
                tileRing.setBackgroundResource(r == AudioManager.RINGER_MODE_NORMAL
                        ? R.drawable.lg_tile_bg : R.drawable.lg_tile_active_bg);
                int cur = am.getStreamVolume(AudioManager.STREAM_MUSIC);
                int max = Math.max(1, am.getStreamMaxVolume(AudioManager.STREAM_MUSIC));
                cVolSeek.setProgress(Math.round((cur * 100f) / max));
            }
        } catch (Throwable ignored) {}
        lblTorch.setText(torchOn ? "ON" : "Torch");
        tileTorch.setBackgroundResource(torchOn ? R.drawable.lg_tile_active_bg : R.drawable.lg_tile_bg);
    }

    private void updateMediaUi() {
        JSONObject m = DynamicNotifService.getActiveMediaJson(ctx);
        boolean ff = Prefs.isMusicFf(ctx);
        mRw10.setVisibility(ff ? View.VISIBLE : View.GONE);
        mFf10.setVisibility(ff ? View.VISIBLE : View.GONE);
        if (m.optBoolean("active", false)) {
            activePkg = m.optString("pkg", "");
            String tStr = m.optString("title", "Music");
            mTitle.setText(tStr);
            mArtist.setText(m.optString("artist", ""));
            long dur = m.optLong("durationSec", 0L);
            long pos = m.optLong("positionSec", 0L);
            mProgress.setProgress(dur > 0 ? (int) Math.min(100, (pos * 100) / dur) : 0);
            mPlay.setText(m.optBoolean("playing", false) ? "❚❚" : "▶");
            if (!tStr.equals(lastArtTitle)) {
                lastArtTitle = tStr;
                android.graphics.Bitmap art = DynamicNotifService.getActiveAlbumArt(ctx);
                if (art != null) {
                    mArtThumb.setImageBitmap(art);
                    mArtBg.setImageBitmap(art);
                    int[] cols = DynamicNotifService.extractVibrantColors(art);
                    musicCol1 = cols[0];
                    musicCol2 = cols[1];
                } else {
                    mArtThumb.setImageResource(R.drawable.ic_lg_music);
                    mArtBg.setImageDrawable(null);
                    musicCol1 = Color.parseColor("#5FE2FF");
                    musicCol2 = Color.parseColor("#D71921");
                }
            }
        } else {
            lastArtTitle = "";
            mTitle.setText("No active media");
            mArtist.setText("Play any music app");
            mProgress.setProgress(0);
            mPlay.setText("▶");
            mArtThumb.setImageResource(R.drawable.ic_lg_music);
            mArtBg.setImageDrawable(null);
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
        if (mArtBg != null) mArtBg.setVisibility(next == Mode.MEDIA && mArtBg.getDrawable() != null ? View.VISIBLE : View.GONE);
        alignBox.setVisibility(next == Mode.ALIGN ? View.VISIBLE : View.GONE);
        faceBox.setVisibility(next == Mode.FACE_UNLOCK ? View.VISIBLE : View.GONE);
        refreshColors(next == Mode.ALIGN);

        if (widthAnim != null) widthAnim.cancel();
        if (!animate) { updateWindowBounds(); return; }
        int fromW = lp.width <= 0 ? dp(74) : lp.width;
        updateWindowBounds();
        int toW = lp.width;

        // Apply user's chosen Pop-up Animation Style (iPhone / Android / Bottom Rise / Liquid Bloom / Side Glide / Nothing Flip)!
        String animStyle = Prefs.getPopupAnim(ctx);
        if (next == Mode.POPUP_NOTIF || next == Mode.FACE_UNLOCK || next == Mode.CONTROLS || next == Mode.MEDIA) {
            pillRoot.animate().cancel();
            pillRoot.setTranslationX(0f);
            pillRoot.setTranslationY(0f);
            pillRoot.setScaleX(1f);
            pillRoot.setScaleY(1f);
            pillRoot.setRotationX(0f);

            if ("android_drop".equals(animStyle)) {
                pillRoot.setTranslationY(-dp(42));
                pillRoot.setAlpha(0f);
                pillRoot.animate().translationY(0f).alpha(1f).setDuration(220)
                        .setInterpolator(new DecelerateInterpolator(2.0f)).start();
            } else if ("bottom_rise".equals(animStyle) || "bottom".equals(Prefs.getPopupPos(ctx))) {
                pillRoot.setTranslationY(dp(64));
                pillRoot.setAlpha(0f);
                pillRoot.animate().translationY(0f).alpha(1f).setDuration(240)
                        .setInterpolator(new OvershootInterpolator(1.05f)).start();
            } else if ("liquid_bloom".equals(animStyle)) {
                pillRoot.setScaleX(0.68f);
                pillRoot.setScaleY(0.68f);
                pillRoot.setAlpha(0f);
                pillRoot.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(250)
                        .setInterpolator(new OvershootInterpolator(1.15f)).start();
            } else if ("side_glide".equals(animStyle)) {
                pillRoot.setTranslationX(dp(120));
                pillRoot.setAlpha(0f);
                pillRoot.animate().translationX(0f).alpha(1f).setDuration(220)
                        .setInterpolator(new DecelerateInterpolator(1.8f)).start();
            } else if ("nothing_flip".equals(animStyle)) {
                pillRoot.setRotationX(-38f);
                pillRoot.setScaleY(0.85f);
                pillRoot.setAlpha(0f);
                pillRoot.animate().rotationX(0f).scaleY(1f).alpha(1f).setDuration(230)
                        .setInterpolator(new DecelerateInterpolator(1.8f)).start();
            } else {
                // iphone_island: spring morph from camera cutout!
                pillRoot.setTranslationY(-dp(18));
                pillRoot.setScaleX(0.45f);
                pillRoot.setScaleY(0.75f);
                pillRoot.setAlpha(0.25f);
                pillRoot.animate().translationY(0f).scaleX(1f).scaleY(1f).alpha(1f).setDuration(260)
                        .setInterpolator(new OvershootInterpolator(1.12f)).start();
            }
        } else {
            pillRoot.setTranslationX(0f);
            pillRoot.setTranslationY(0f);
            pillRoot.setScaleX(1f);
            pillRoot.setScaleY(1f);
            pillRoot.setRotationX(0f);
        }
        widthAnim = ValueAnimator.ofInt(fromW, toW);
        widthAnim.setDuration(next == Mode.HIDDEN ? 150 : 170);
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
            lp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
            lp.x = dp(Prefs.getXOffsetDp(ctx));
            pillRoot.setPadding(0, 0, 0, 0);
            // User-controlled Idle Camera Glow / Hide slider (0% = 100% invisible behind camera!)
            int idlePct = Prefs.getIdleGlowPct(ctx);
            pillRoot.setAlpha(Prefs.isHideIdle(ctx) ? (idlePct / 100f) : Math.max(0.25f, idlePct / 100f));
            lp.width = dp(Math.max(72, Prefs.getWidthDp(ctx)));
            lp.height = dp(Math.max(38, Prefs.getHeightDp(ctx)));
            lp.y = dp(Prefs.getTopOffsetDp(ctx));
            FrameLayout.LayoutParams fp = (FrameLayout.LayoutParams) pillRoot.getLayoutParams();
            fp.width = dp(Math.max(34, Math.min(Prefs.getWidthDp(ctx), 52)));
            fp.height = dp(Math.max(26, Math.min(Prefs.getHeightDp(ctx), 36)));
            fp.gravity = Gravity.CENTER;
            pillRoot.setLayoutParams(fp);
        } else if (curMode == Mode.ALIGN) {
            lp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
            lp.x = dp(Prefs.getXOffsetDp(ctx));
            pillRoot.setPadding(dp(8), dp(2), dp(8), dp(2));
            pillRoot.setAlpha(1f);
            lp.width = dp(Prefs.getWidthDp(ctx));
            lp.height = dp(Prefs.getHeightDp(ctx));
            lp.y = dp(Prefs.getTopOffsetDp(ctx));
            FrameLayout.LayoutParams fp = (FrameLayout.LayoutParams) pillRoot.getLayoutParams();
            fp.width = FrameLayout.LayoutParams.MATCH_PARENT;
            fp.height = FrameLayout.LayoutParams.MATCH_PARENT;
            pillRoot.setLayoutParams(fp);
        } else if (curMode == Mode.FACE_UNLOCK) {
            lp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
            lp.x = dp(Prefs.getXOffsetDp(ctx));
            pillRoot.setPadding(dp(16), dp(9), dp(20), dp(9));
            pillRoot.setAlpha(1f);
            lp.width = dp(196);
            lp.height = WindowManager.LayoutParams.WRAP_CONTENT;
            lp.y = dp(Math.min(120, Prefs.getPopupDropDp(ctx)));
            FrameLayout.LayoutParams fp = (FrameLayout.LayoutParams) pillRoot.getLayoutParams();
            fp.width = FrameLayout.LayoutParams.MATCH_PARENT;
            fp.height = FrameLayout.LayoutParams.WRAP_CONTENT;
            pillRoot.setLayoutParams(fp);
        } else {
            // POPUP_NOTIF / CONTROLS / MEDIA: User-adjustable position (Top / Center / Bottom + exact Y & X offsets!)
            String pos = Prefs.getPopupPos(ctx);
            if ("bottom".equals(pos)) {
                lp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
                lp.y = dp(Math.max(12, Math.min(220, Prefs.getPopupDropDp(ctx))));
            } else if ("center".equals(pos)) {
                lp.gravity = Gravity.CENTER;
                lp.y = 0;
            } else {
                lp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
                lp.y = dp(Math.max(0, Math.min(500, Prefs.getPopupDropDp(ctx))));
            }
            lp.x = dp(Prefs.getPopupXdp(ctx));
            pillRoot.setPadding(dp(16), dp(14), dp(16), dp(14));
            pillRoot.setAlpha(1f);
            int pct = Math.max(60, Math.min(100, Prefs.getPopupWidthPct(ctx)));
            lp.width = Math.round(screenWidthPx() * (pct / 100f));
            int hDp = Prefs.getPopupHeightDp(ctx);
            lp.height = hDp > 0 ? dp(hDp) : WindowManager.LayoutParams.WRAP_CONTENT;
            pillRoot.setMinimumHeight(hDp > 0 ? dp(hDp) : 0);
            FrameLayout.LayoutParams fp = (FrameLayout.LayoutParams) pillRoot.getLayoutParams();
            fp.width = FrameLayout.LayoutParams.MATCH_PARENT;
            fp.height = hDp > 0 ? dp(hDp) : FrameLayout.LayoutParams.WRAP_CONTENT;
            pillRoot.setLayoutParams(fp);
        }
        try { wm.updateViewLayout(touchWrapper, lp); } catch (Throwable ignored) {}
    }

    private void refreshColors(boolean alignGuide) {
        if (pillRoot == null) return;
        boolean dark = Prefs.isDarkPill(ctx);
        boolean glow = Prefs.isGlyphEnabled(ctx);
        int rad = dp(curMode == Mode.POPUP_NOTIF ? Prefs.getPopupRadiusDp(ctx) : Prefs.getRadiusDp(ctx));
        outerGlow.setCornerRadius(rad + dp(4));
        glassBody.setCornerRadius(rad);
        shimmerLayer.setCornerRadius(rad);
        sheenLayer.setCornerRadius(rad);

        // User-controlled translucent Liquid Glass opacity (default 68% so background softly peeks through!)
        int alpha = Math.round((Math.max(35, Math.min(95, Prefs.getGlassOpacityPct(ctx))) / 100f) * 255f);
        int baseBg;
        try { baseBg = Color.parseColor(Prefs.getBgHex(ctx)); } catch (Throwable ignored) { baseBg = 0xFF06080D; }
        int topBg = Color.argb(Math.min(250, alpha + 18), Math.min(255, Color.red(baseBg) + 28), Math.min(255, Color.green(baseBg) + 34), Math.min(255, Color.blue(baseBg) + 46));
        int botBg = Color.argb(alpha, Color.red(baseBg), Color.green(baseBg), Color.blue(baseBg));

        if (alignGuide) {
            glassBody.setColors(new int[] { topBg, botBg });
            glassBody.setStroke(dp(2), Color.parseColor("#5FE2FF"));
        } else if (dark) {
            glassBody.setColors(new int[] { topBg, botBg });
            glassBody.setStroke(dp(1), glow ? 0xCCFFFFFF : 0x44FFFFFF);
            sheenLayer.setColors(new int[] { 0x48FFFFFF, 0x00FFFFFF });
        } else {
            glassBody.setColors(new int[] { Color.argb(alpha, 255, 255, 255), Color.argb(Math.max(70, alpha - 14), 226, 236, 248) });
            glassBody.setStroke(dp(1), glow ? 0xBB5FE2FF : 0x33000000);
            sheenLayer.setColors(new int[] { 0x6EFFFFFF, 0x00FFFFFF });
        }

        if (!glow || "off".equals(Prefs.getBorderStyle(ctx))) {
            outerGlow.setColors(new int[] { 0, 0, 0 });
        }

        // Responsive auto-scale so text, icons & OPEN/DISMISS/CLOSE buttons NEVER disappear at any width/height!
        float wScale = Math.max(0.72f, Math.min(1.16f, Prefs.getPopupWidthPct(ctx) / 96f));
        int hCustom = Prefs.getPopupHeightDp(ctx);
        float hScale = hCustom > 0 ? Math.max(0.76f, Math.min(1.18f, hCustom / 118f)) : 1.0f;
        float uiScale = Math.min(wScale, hScale);

        int fg = dark ? Color.WHITE : Color.parseColor("#10141C");
        int muted = dark ? Color.parseColor("#C2CAD6") : Color.parseColor("#475160");
        nKicker.setTextSize(TypedValue.COMPLEX_UNIT_SP, Math.max(7.5f, 9.5f * uiScale));
        nTitle.setTextColor(fg);
        nTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, Math.max(10f, Prefs.getTitleSp(ctx) * uiScale));
        nText.setTextColor(muted);
        nText.setTextSize(TypedValue.COMPLEX_UNIT_SP, Math.max(8.5f, Prefs.getSubSp(ctx) * uiScale));
        if (nAppIcon != null && nAppIcon.getLayoutParams() != null) {
            int icSz = dp(Math.round(Math.max(28, Math.min(46, 42 * uiScale))));
            nAppIcon.getLayoutParams().width = icSz;
            nAppIcon.getLayoutParams().height = icSz;
            nAppIcon.requestLayout();
        }
        mTitle.setTextColor(fg);
        mArtist.setTextColor(muted);

        int btnH = dp(Math.round(Math.max(24, Math.min(34, 31 * uiScale))));
        float btnSp = Math.max(8.5f, Math.min(11.5f, 10.5f * uiScale));
        if (nBtnOpen != null && nBtnOpen.getLayoutParams() != null) { nBtnOpen.getLayoutParams().height = btnH; nBtnOpen.setTextSize(TypedValue.COMPLEX_UNIT_SP, btnSp); }
        if (nBtnClear != null && nBtnClear.getLayoutParams() != null) { nBtnClear.getLayoutParams().height = btnH; nBtnClear.setTextSize(TypedValue.COMPLEX_UNIT_SP, btnSp); }
        if (nBtnClose != null && nBtnClose.getLayoutParams() != null) {
            int cSz = dp(Math.round(Math.max(22, Math.min(32, 30 * uiScale))));
            nBtnClose.getLayoutParams().width = cSz;
            nBtnClose.getLayoutParams().height = cSz;
        }

        // Apply crisp glossy Liquid Glass style to ALL pill action buttons
        TextView[] chips = { nBtnOpen, nBtnClear, nBtnClose, cMusicBtn, cOpenApp, cClose, mRw10, mPrev, mPlay, mNext, mFf10, mOpen, mClose };
        for (TextView tv : chips) {
            if (tv == null) continue;
            GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                    dark ? new int[] { 0x3AFFFFFF, 0x1AFFFFFF } : new int[] { 0x28000000, 0x12000000 });
            bg.setCornerRadius(dp(14));
            bg.setStroke(dp(1), dark ? 0x45FFFFFF : 0x22000000);
            tv.setBackground(bg);
            tv.setTextColor(fg);
        }
        if (isCallPopup) applyCallButtonColors();
    }

    private void setGlowHex(String hex) {
        try { currentGlowColor = Color.parseColor(hex); } catch (Throwable ignored) {}
    }

    private void startGlowBreath() {
        glowAnim = ValueAnimator.ofFloat(0f, 1f);
        glowAnim.setDuration(2400);
        glowAnim.setRepeatCount(ValueAnimator.INFINITE);
        glowAnim.addUpdateListener(a -> {
            shimmerPhase = (float) a.getAnimatedValue();
            if (outerGlow == null || !Prefs.isGlyphEnabled(ctx)) return;
            String bs = Prefs.getBorderStyle(ctx);
            if ("off".equals(bs)) {
                outerGlow.setColors(new int[] {0,0,0});
                if (shimmerLayer != null) shimmerLayer.setColors(new int[] {0,0,0});
                return;
            }
            float wave = 0.5f + 0.5f * (float) Math.sin(shimmerPhase * Math.PI * 2.0);
            int al = Math.round((0.55f + 0.45f * wave) * (curMode == Mode.HIDDEN ? (Prefs.getIdleGlowPct(ctx) * 2) : 235));
            al = Math.max(0, Math.min(255, al));
            int sAl = curMode == Mode.HIDDEN ? 0 : Math.round(28 + 38 * wave);

            if (curMode == Mode.MEDIA) {
                // Beat-reactive dancing Liquid Glass colors pulled directly from playing song's album art!
                float beat = (float) Math.pow(0.5f + 0.5f * Math.sin(shimmerPhase * Math.PI * 6.0), 1.8);
                int bAl = Math.round(130 + 125 * beat);
                int cA = Color.argb(bAl, Color.red(musicCol1), Color.green(musicCol1), Color.blue(musicCol1));
                int cB = Color.argb(bAl, Color.red(musicCol2), Color.green(musicCol2), Color.blue(musicCol2));
                int cW = Color.argb(Math.round(bAl * 0.72f), 255, 255, 255);
                outerGlow.setColors(beat > 0.5f ? new int[] {cA, cW, cB} : new int[] {cB, cA, cW});
                if (shimmerLayer != null) {
                    int ms = Math.round(35 + 65 * beat);
                    shimmerLayer.setColors(beat > 0.5f
                            ? new int[] { Color.argb(ms, Color.red(musicCol1), Color.green(musicCol1), Color.blue(musicCol1)), 0x12FFFFFF, Color.argb(ms/2, Color.red(musicCol2), Color.green(musicCol2), Color.blue(musicCol2)) }
                            : new int[] { Color.argb(ms/2, Color.red(musicCol2), Color.green(musicCol2), Color.blue(musicCol2)), Color.argb(ms, 255, 255, 255), Color.argb(ms, Color.red(musicCol1), Color.green(musicCol1), Color.blue(musicCol1)) });
                }
            } else if ("rainbow".equals(bs)) {
                int c1 = Color.argb(al, 95, 226, 255);
                int c2 = Color.argb(al, 180, 110, 255);
                int c3 = Color.argb(al, 255, 55, 110);
                outerGlow.setColors(wave > 0.5f ? new int[] {c1, c2, c3} : new int[] {c3, c1, c2});
                if (shimmerLayer != null) shimmerLayer.setColors(new int[] {Color.argb(sAl, 95, 226, 255), Color.argb(sAl/3, 255, 255, 255), Color.argb(sAl, 215, 25, 33)});
            } else if ("crimson".equals(bs)) {
                outerGlow.setColors(new int[] { Color.argb(al, 215, 25, 33), Color.argb(al, 255, 160, 160), Color.argb(al, 215, 25, 33) });
                if (shimmerLayer != null) shimmerLayer.setColors(new int[] {Color.argb(sAl, 215, 25, 33), 0x0AFFFFFF, Color.argb(sAl/2, 255, 120, 120)});
            } else if ("emerald".equals(bs)) {
                outerGlow.setColors(new int[] { Color.argb(al, 56, 217, 108), Color.argb(al, 175, 255, 220), Color.argb(al, 56, 217, 108) });
                if (shimmerLayer != null) shimmerLayer.setColors(new int[] {Color.argb(sAl, 56, 217, 108), 0x0AFFFFFF, Color.argb(sAl/2, 95, 226, 255)});
            } else {
                // True animated Liquid Glass iridescent sweep!
                int r = Color.red(currentGlowColor), g = Color.green(currentGlowColor), b = Color.blue(currentGlowColor);
                int cA = Color.argb(al, r, g, b);
                int cW = Color.argb(Math.round(al * 0.85f), 255, 255, 255);
                int cR = Color.argb(Math.round(al * 0.78f), 190, 110, 255);
                outerGlow.setColors(wave > 0.5f ? new int[] {cA, cW, cR} : new int[] {cR, cA, cW});
                if (shimmerLayer != null) {
                    shimmerLayer.setColors(wave > 0.5f
                            ? new int[] { Color.argb(sAl, r, g, b), Color.argb(sAl/2, 255, 255, 255), Color.argb(sAl/3, 180, 110, 255) }
                            : new int[] { Color.argb(sAl/3, 180, 110, 255), Color.argb(sAl, 255, 255, 255), Color.argb(sAl/2, r, g, b) });
                }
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

    private void launchCamera() {
        hideToBlankCamera();
        try {
            Intent i = new Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(i);
        } catch (Throwable ignored) {}
    }

    private void launchCalculator() {
        hideToBlankCamera();
        try {
            Intent i = new Intent(Intent.ACTION_MAIN);
            i.addCategory(Intent.CATEGORY_APP_CALCULATOR);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(i);
        } catch (Throwable ignored) {
            try {
                Intent i = ctx.getPackageManager().getLaunchIntentForPackage("com.google.android.calculator");
                if (i != null) { i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); ctx.startActivity(i); }
            } catch (Throwable ignored2) {}
        }
    }

    private void openPanel(String which) {
        hideToBlankCamera();
        try {
            Intent i;
            if ("wifi".equals(which) && Build.VERSION.SDK_INT >= 29) i = new Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY);
            else if ("bt".equals(which)) i = new Intent(Settings.ACTION_BLUETOOTH_SETTINGS);
            else if ("airplane".equals(which)) i = new Intent(Settings.ACTION_AIRPLANE_MODE_SETTINGS);
            else if ("location".equals(which)) i = new Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS);
            else if ("hotspot".equals(which)) i = new Intent(Settings.ACTION_WIRELESS_SETTINGS);
            else if ("dnd".equals(which)) i = new Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS);
            else if ("display".equals(which)) i = new Intent(Settings.ACTION_DISPLAY_SETTINGS);
            else i = new Intent(Settings.ACTION_SETTINGS);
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
