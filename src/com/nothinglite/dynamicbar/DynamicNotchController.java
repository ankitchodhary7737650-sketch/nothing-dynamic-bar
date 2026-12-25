package com.nothinglite.dynamicbar;

import android.animation.ValueAnimator;
import android.app.KeyguardManager;
import android.bluetooth.BluetoothDevice;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.res.Configuration;
import android.database.ContentObserver;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.net.Uri;
import android.os.BatteryManager;
import android.graphics.Outline;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.ClipDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.view.ViewOutlineProvider;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.location.Location;
import android.location.LocationManager;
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
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

import org.json.JSONArray;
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

    public enum Mode { HIDDEN, POPUP_NOTIF, CONTROLS, MEDIA, MAP, TIMER, TORCH, AI_VOICE, BT_DEVICE, CHARGE, SCREENSHOT, ALIGN, FACE_UNLOCK }

    private final Context ctx;
    private final int windowType;
    private final WindowManager wm;
    private final Handler handler = new Handler(Looper.getMainLooper());

    private FrameLayout touchWrapper;
    private LinearLayout pillRoot, scrollInner, notifBox, nReplyRow, controlsBox, mediaBox, mapBox, timerBox, torchBox, aiBox, btBox, chargeBox, shotBox, alignBox, idlePillBox, faceBox;
    private View idleDot, idleBar1, idleBar2, idleBar3;
    private FaceUnlockView idleFaceView;
    private boolean idleUnlockActive = false;
    private final Runnable resetIdleUnlock = () -> {
        idleUnlockActive = false;
        if (idleFaceView != null) {
            idleFaceView.setUnlocked(false);
            idleFaceView.setIdleStatic(true);
        }
        refreshColors(false);
    };
    private ValueAnimator idleWaveAnim;
    private boolean idleWaveActive = false;
    private long lastAiSessionMs = 0L;
    private int idleWaveTick = 0;

    public boolean isIdleWaveActive() { return idleWaveActive; }
    private ScrollView contentScroll;
    private TextView scrollHint;
    private FaceUnlockView faceRing;
    private DotMatrixTextView faceTitle, nKicker, nTitle, mKick, mTitle, cLbl, mapTitle, timerTitle, torchTitle, aiTitle, btTitle, chargeTitle, shotTitle;
    private TextView faceSub, nText, nBtnOpen, nBtnClear, nBtnClose;
    private ImageView nAppIcon, mArtThumb, mArtBg, mapPin, shotThumb;
    private EarbudsView earbudsView;
    private TextView btSub, chargeSub, shotShareBtn, shotDelBtn, shotCloseBtn;
    private ProgressBar chargeBar;
    private Uri lastShotUri = null;
    private long lastShotId = -1L;
    private ContentObserver shotObserver;
    private MiniMapView miniMapView;
    private TextView mapSub, mapPill, mapOpenBtn, mapExitBtn;
    private ProgressBar mapRouteBar;
    private RingTimerView ringTimer;
    private TimerRulerView timerRuler;
    private TextView timerSub, timerStartBtn, timerClose;
    private TorchSwitchView torchSwitchView;
    private TextView torchSub, torchToggleBtn, torchCloseBtn;
    private SiriDropView siriDropView;
    private TextView aiSub, aiCloseBtn;
    private String lastAiPkg = "";
    private int rulerMinutes = 15;
    private DotMatrixTextView.DotGridDrawable nothingBgDrawable;
    private LayerDrawable glassLayer;
    private String lastNavTitle = "", lastNavText = "", lastNavPkg = "com.google.android.apps.maps";
    private int lastNavProg = 42;
    private long lastMapGpsMs = 0L;
    private boolean isActiveCall = false;
    private boolean speakerOn = false;
    private long activeCallStartMs = 0L;
    private final java.util.List<ImageView> tileIconViews = new java.util.ArrayList<>();
    private final java.util.List<TextView> tileLabelViews = new java.util.ArrayList<>();
    private final java.util.List<FrameLayout> tileFrames = new java.util.ArrayList<>();
    private LinearLayout nActsRow, cRow3, mMainSplit, mCenterCol, mLyricsCol, mTimeRow, mBtnRow, mTopHdrRow;
    private View mLyricsDivider;
    private LinearLayout[] cTileRows = new LinearLayout[3];
    private boolean isCallPopup = false;
    private int musicCol1 = Color.parseColor("#5FE2FF"), musicCol2 = Color.parseColor("#9C4DFF");
    private String lastArtTitle = "";
    private String lastLyricsKey = "";
    private volatile JSONObject currentLyrics = null;
    private volatile boolean lyricsFetching = false;
    private boolean lastMediaPlaying = false;

    // Liquid Glass Quick Controls tiles (exact Nothing OS style)
    private FrameLayout tileTorch, tileRing, tileWifi, tileBt, tileAir, tileLoc,
            tileHot, tileSun, tileMoon, tileCam, tileCalc, tileSet;
    private TextView lblTorch, lblRing;
    private TextView cMusicBtn, cOpenApp, cClose;
    private SeekBar cVolSeek;

    private TextView mArtist, mTimeCur, mTimeTot, mRw10, mPrev, mPlay, mNext, mFf10, mOpen, mLrcBtn, mClose;
    private TextView mLyricCurr, mLyricNext1, mLyricNext2;
    private ProgressBar mProgress;
    private TextView alignText;
    private DancingWaveView auraWave, mSpectrum, mMiniWave;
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
    private boolean horizDragging = false;
    private boolean seekBarTouching = false;
    private final Runnable longPressRunnable = () -> {
        longPressed = true;
        vib(18);
        openMainApp();
    };

    private void resetDragVisuals() {
        horizDragging = false;
        if (pillRoot != null) { pillRoot.animate().cancel(); pillRoot.setTranslationX(0f); pillRoot.setAlpha(1f); }
        if (auraWave != null) { auraWave.animate().cancel(); auraWave.setTranslationX(0f); auraWave.setAlpha(1f); }
        if (mArtBg != null) { mArtBg.animate().cancel(); mArtBg.setTranslationX(0f); mArtBg.setAlpha(0.32f); }
    }

    private void applyHorizontalDrag(float dx) {
        float fade = Math.max(0.18f, 1f - Math.abs(dx) / Math.max(1f, screenWidthPx() * 0.58f));
        if (pillRoot != null) { pillRoot.setTranslationX(dx); pillRoot.setAlpha(fade); }
        if (auraWave != null) { auraWave.setTranslationX(dx); auraWave.setAlpha(fade); }
        if (mArtBg != null) { mArtBg.setTranslationX(dx); mArtBg.setAlpha(0.32f * fade); }
    }

    private void dismissWithSlide(float dx) {
        horizDragging = false;
        vib(12);
        float targetX = (dx >= 0 ? 1f : -1f) * screenWidthPx() * 0.92f;
        popupApp = ""; popupTitle = ""; popupText = ""; activeKey = "";
        isCallPopup = false;
        if (pillRoot != null) {
            pillRoot.animate().translationX(targetX).alpha(0f).setDuration(180)
                    .setInterpolator(new DecelerateInterpolator(1.6f))
                    .withEndAction(() -> {
                        resetDragVisuals();
                        hideAtMs = 0L;
                        switchMode(Mode.HIDDEN, false);
                    }).start();
        } else {
            hideToBlankCamera();
        }
        if (auraWave != null && auraWave.getVisibility() == View.VISIBLE) {
            auraWave.animate().translationX(targetX).alpha(0f).setDuration(180).start();
        }
        if (mArtBg != null && mArtBg.getVisibility() == View.VISIBLE) {
            mArtBg.animate().translationX(targetX).alpha(0f).setDuration(180).start();
        }
    }

    private void springBackDrag() {
        horizDragging = false;
        if (pillRoot != null) pillRoot.animate().translationX(0f).alpha(1f).setDuration(160)
                .setInterpolator(new OvershootInterpolator(1.1f)).start();
        if (auraWave != null && auraWave.getVisibility() == View.VISIBLE) {
            auraWave.animate().translationX(0f).alpha(1f).setDuration(160).start();
        }
        if (mArtBg != null && mArtBg.getVisibility() == View.VISIBLE) {
            mArtBg.animate().translationX(0f).alpha(0.32f).setDuration(160).start();
        }
    }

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
                String name = "Bluetooth Audio";
                int bat = -1;
                try {
                    if (dev != null && dev.getName() != null) name = dev.getName();
                    if (dev != null) {
                        Object res = dev.getClass().getMethod("getBatteryLevel").invoke(dev);
                        if (res instanceof Integer) bat = (Integer) res;
                    }
                } catch (Throwable ignored) {}
                showBtConnectPopup(name, bat);
            } else if (Intent.ACTION_POWER_CONNECTED.equals(act) && Prefs.isChargeAnim(ctx)) {
                String src = "Charging";
                try {
                    Intent bs = ctx.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
                    int plug = bs != null ? bs.getIntExtra(BatteryManager.EXTRA_PLUGGED, -1) : -1;
                    if (plug == BatteryManager.BATTERY_PLUGGED_AC) src = "Fast Charging";
                    else if (plug == BatteryManager.BATTERY_PLUGGED_USB) src = "USB Charging";
                    else if (plug == BatteryManager.BATTERY_PLUGGED_WIRELESS) src = "Wireless Charging";
                } catch (Throwable ignored) {}
                showChargingPopup(src);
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

    /** Opens the Neon Liquid Glass Music Dynamic Bar (with live spectrum & synced lyrics). */
    public void showMusicPopup() {
        handler.post(() -> {
            if (!Prefs.isBarEnabled(ctx)) return;
            LockBarActivity.dismissInstant();
            if (touchWrapper == null) return;
            if (isLandscape() && !Prefs.isShowLandscape(ctx)) return;
            updateMediaUi();
            switchMode(Mode.MEDIA, true);
        });
    }

    /** Opens the REAL iOS-style Live Maps Dynamic Island card with OpenStreetMap mini-map & route bar! */
    public void showMapPopup(String pkg, String app, String title, String text, String key, int progress) {
        handler.post(() -> {
            if (!Prefs.isBarEnabled(ctx)) return;
            LockBarActivity.dismissInstant();
            if (touchWrapper == null) return;
            if (isLandscape() && !Prefs.isShowLandscape(ctx)) return;
            lastNavPkg = (pkg == null || pkg.isEmpty()) ? "com.google.android.apps.maps" : pkg;
            lastNavTitle = (title == null || title.isEmpty()) ? "Live Navigation" : title;
            lastNavText = text == null ? "" : text;
            lastNavProg = progress >= 0 ? Math.max(4, Math.min(100, progress)) : 45;
            activeKey = key == null ? "" : key;
            activePkg = lastNavPkg;
            applyMapTexts();
            updateMapGps();
            hideAtMs = 0L;
            switchMode(Mode.MAP, true);
        });
    }

    public void openLiveMapFromApp() {
        handler.post(() -> {
            LockBarActivity.dismissInstant();
            if (touchWrapper == null) return;
            String raw = Prefs.get(ctx).getString(Prefs.KEY_LAST_NAV, "");
            if (raw != null && !raw.isEmpty()) {
                try {
                    JSONObject o = new JSONObject(raw);
                    lastNavPkg = o.optString("pkg", "com.google.android.apps.maps");
                    lastNavTitle = o.optString("title", "Live Location");
                    lastNavText = o.optString("text", "");
                    lastNavProg = o.optInt("progress", -1);
                    if (lastNavProg < 0) lastNavProg = 42;
                    activeKey = o.optString("key", "");
                    activePkg = lastNavPkg;
                } catch (Throwable ignored) {}
            } else {
                lastNavPkg = "com.google.android.apps.maps";
                lastNavTitle = Prefs.get(ctx).getString(Prefs.KEY_CITY, "LIVE LOCATION");
                lastNavText = "Real GPS · OpenStreetMap";
                lastNavProg = 40;
                activePkg = lastNavPkg;
            }
            applyMapTexts();
            updateMapGps();
            hideAtMs = 0L;
            switchMode(Mode.MAP, true);
        });
    }

    public void openLiveTimerFromApp() {
        handler.post(() -> {
            LockBarActivity.dismissInstant();
            if (touchWrapper == null) return;
            updateTimerUi();
            hideAtMs = 0L;
            switchMode(Mode.TIMER, true);
        });
    }

    private void applyMapTexts() {
        if (mapTitle == null) return;
        mapTitle.setText(lastNavTitle);
        mapSub.setText(lastNavText.isEmpty() ? "Open Maps for turn-by-turn" : lastNavText);
        // Extract real distance like "300m" / "1.2 km" from live notification text
        String dist = "LIVE";
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(\\d+(?:\\.\\d+)?\\s*(?:m|km|min|hr))", java.util.regex.Pattern.CASE_INSENSITIVE)
                .matcher(lastNavTitle + " " + lastNavText);
        if (m.find()) dist = "↑ " + m.group(1) + "  •  ROUTE";
        else dist = "↑ GPS LIVE";
        mapPill.setText(dist);
        if (mapRouteBar != null) mapRouteBar.setProgress(Math.max(5, Math.min(100, lastNavProg)));
        try {
            mapPin.setImageDrawable(ctx.getPackageManager().getApplicationIcon(lastNavPkg));
        } catch (Throwable ignored) {
            mapPin.setImageResource(R.drawable.ic_lg_location);
        }
    }

    private void updateMapGps() {
        lastMapGpsMs = System.currentTimeMillis();
        if (miniMapView == null) return;
        try {
            LocationManager lm = (LocationManager) ctx.getSystemService(Context.LOCATION_SERVICE);
            Location best = null;
            if (lm != null && (ctx.checkSelfPermission("android.permission.ACCESS_FINE_LOCATION") == android.content.pm.PackageManager.PERMISSION_GRANTED
                    || ctx.checkSelfPermission("android.permission.ACCESS_COARSE_LOCATION") == android.content.pm.PackageManager.PERMISSION_GRANTED)) {
                for (String prov : lm.getProviders(true)) {
                    Location l = lm.getLastKnownLocation(prov);
                    if (l != null && (best == null || l.getTime() > best.getTime())) best = l;
                }
            }
            if (best != null) {
                miniMapView.setLocation(best.getLatitude(), best.getLongitude(), best.hasBearing() ? best.getBearing() : 0f);
                if (lastNavText == null || lastNavText.isEmpty() || lastNavText.startsWith("Real GPS") || lastNavText.startsWith("Lat ")) {
                    int spd = best.hasSpeed() ? Math.round(best.getSpeed() * 3.6f) : 0;
                    mapSub.setText(String.format(Locale.US, "Lat %.4f, Lon %.4f%s",
                            best.getLatitude(), best.getLongitude(), spd > 0 ? " · " + spd + " km/h" : ""));
                }
            } else {
                String latS = Prefs.get(ctx).getString(Prefs.KEY_LAT, "");
                String lonS = Prefs.get(ctx).getString(Prefs.KEY_LON, "");
                if (!latS.isEmpty() && !lonS.isEmpty()) {
                    miniMapView.setLocation(Double.parseDouble(latS), Double.parseDouble(lonS), 0f);
                } else {
                    miniMapView.clearLocation();
                }
            }
        } catch (Throwable ignored) {}
    }

    private void updateTimerUi() {
        if (ringTimer == null) return;
        long endMs = Prefs.get(ctx).getLong(Prefs.KEY_TIMER_END_MS, 0L);
        int tot = Math.max(1, Prefs.get(ctx).getInt(Prefs.KEY_TIMER_TOTAL_SEC, 60));
        long remSec = endMs > 0 ? Math.max(0L, (endMs - System.currentTimeMillis()) / 1000L) : 0L;
        float frac = endMs > 0 ? Math.min(1f, remSec / (float) tot) : 1f;
        String shortLbl = remSec >= 60 ? (remSec / 60 + "m") : String.format(Locale.US, "%02d", remSec);
        boolean nothing = Prefs.isNothingMode(ctx);
        ringTimer.setState(frac, endMs > 0 ? shortLbl : "ON", Color.parseColor("#5FE2FF"), nothing);
        if (timerTitle != null) timerTitle.setText(endMs > 0 ? "Timer" : "Start Timer");
        if (timerSub != null) timerSub.setText(endMs > 0 ? fmtSec(remSec) : (rulerMinutes + ":00"));
        if (timerStartBtn != null) timerStartBtn.setText(endMs > 0 ? "Stop" : "Start");
        if (timerRuler != null) {
            timerRuler.setVisibility(endMs > 0 ? View.GONE : View.VISIBLE);
            timerRuler.setNothingMode(nothing);
        }
    }

    public void setMasterEnabled(boolean enabled) {
        handler.post(() -> {
            if (touchWrapper == null) return;
            if (!enabled) {
                hideAtMs = 0L;
                isActiveCall = false;
                isCallPopup = false;
                switchMode(Mode.HIDDEN, false);
                touchWrapper.setVisibility(View.GONE);
            } else {
                syncOrientationVisibility();
                refreshColors(false);
                updateWindowBounds();
            }
        });
    }

    public void syncAndShowTorch(boolean on) {
        this.torchOn = on;
        showTorchAnimPopup(on);
    }

    public void showTorchAnimPopup(boolean on) {
        handler.post(() -> {
            if (!Prefs.isBarEnabled(ctx) || touchWrapper == null || torchSwitchView == null) return;
            this.torchOn = on;
            syncControlsUi();
            torchSwitchView.setNothingMode(Prefs.isNothingMode(ctx));
            torchSwitchView.setTorchOn(on, true);
            if (torchTitle != null) torchTitle.setText(on ? "Flashlight On" : "Flashlight Off");
            if (torchSub != null) torchSub.setText(on ? "Tap to turn off" : "Tap to turn on");
            if (torchToggleBtn != null) torchToggleBtn.setText(on ? "Off" : "On");
            hideAtMs = System.currentTimeMillis() + 3400L;
            switchMode(Mode.TORCH, true);
        });
    }

    public void showBtConnectPopup(String deviceName, int batteryPct) {
        handler.post(() -> {
            if (!Prefs.isBarEnabled(ctx) || touchWrapper == null || btBox == null) return;
            if (isLandscape() && !Prefs.isShowLandscape(ctx)) return;
            LockBarActivity.dismissInstant();
            btTitle.setText(deviceName == null || deviceName.isEmpty() ? "Wireless Earbuds" : deviceName);
            btSub.setText(batteryPct >= 0 && batteryPct <= 100 ? ("Connected · " + batteryPct + "%") : "Connected");
            earbudsView.setNothingMode(Prefs.isNothingMode(ctx));
            earbudsView.startSpin();
            hideAtMs = System.currentTimeMillis() + 4200L;
            switchMode(Mode.BT_DEVICE, true);
        });
    }

    public void showChargingPopup(String sourceLabel) {
        handler.post(() -> {
            if (!Prefs.isBarEnabled(ctx) || touchWrapper == null || chargeBox == null) return;
            if (isLandscape() && !Prefs.isShowLandscape(ctx)) return;
            LockBarActivity.dismissInstant();
            chargeTitle.setText(sourceLabel == null || sourceLabel.isEmpty() ? "Charging" : sourceLabel);
            chargeSub.setText("Power connected");
            if (chargeBar != null) {
                chargeBar.setIndeterminate(true);
            }
            hideAtMs = System.currentTimeMillis() + 3600L;
            switchMode(Mode.CHARGE, true);
        });
    }

    private void checkLatestScreenshot() {
        if (!Prefs.isBarEnabled(ctx)) return;
        try {
            String[] proj = {
                    MediaStore.Images.Media._ID,
                    MediaStore.Images.Media.DISPLAY_NAME,
                    MediaStore.Images.Media.DATE_ADDED
            };
            long nowSec = System.currentTimeMillis() / 1000L;
            try (Cursor c = ctx.getContentResolver().query(
                    MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                    proj, null, null,
                    MediaStore.Images.Media.DATE_ADDED + " DESC")) {
                if (c != null && c.moveToFirst()) {
                    long id = c.getLong(0);
                    String name = c.getString(1);
                    long added = c.getLong(2);
                    if (id == lastShotId || Math.abs(nowSec - added) > 10L) return;
                    if (name == null || !name.toLowerCase(Locale.US).contains("screenshot")) return;
                    lastShotId = id;
                    Uri uri = Uri.withAppendedPath(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, String.valueOf(id));
                    lastShotUri = uri;
                    Bitmap thumb = null;
                    if (Build.VERSION.SDK_INT >= 29) {
                        thumb = ctx.getContentResolver().loadThumbnail(uri, new android.util.Size(160, 160), null);
                    }
                    final Bitmap fThumb = thumb;
                    handler.post(() -> {
                        if (touchWrapper == null || shotBox == null) return;
                        if (fThumb != null) shotThumb.setImageBitmap(fThumb);
                        else shotThumb.setImageURI(uri);
                        shotTitle.setText("Screenshot");
                        hideAtMs = System.currentTimeMillis() + 6500L;
                        switchMode(Mode.SCREENSHOT, true);
                    });
                }
            }
        } catch (Throwable ignored) {}
    }

    /** Natural iOS 27 Water-Drop AI Voice Pop-up (triggered by Gemini Live / OK Google / ChatGPT!). */
    public void showAiVoicePopup(String label, String pkg) {
        handler.post(() -> {
            if (!Prefs.isBarEnabled(ctx) || touchWrapper == null || siriDropView == null) return;
            if (isLandscape() && !Prefs.isShowLandscape(ctx)) return;
            LockBarActivity.dismissInstant();
            lastAiPkg = pkg == null ? "" : pkg;
            lastAiSessionMs = System.currentTimeMillis();
            String title = (label == null || label.isEmpty()) ? "Gemini Live" : label;
            aiTitle.setText(title);
            aiSub.setText("Listening");
            siriDropView.setNothingMode(Prefs.isNothingMode(ctx));
            siriDropView.triggerDrop();
            hideAtMs = System.currentTimeMillis() + 4500L;
            switchMode(Mode.AI_VOICE, true);
        });
    }

    public void showActiveCallPopup(String pkg, String app, String title, String text, String key) {
        handler.post(() -> {
            if (!Prefs.isBarEnabled(ctx)) return;
            LockBarActivity.dismissInstant();
            if (touchWrapper == null) return;
            if (isLandscape() && !Prefs.isShowLandscape(ctx)) return;
            isCallPopup = true;
            isActiveCall = true;
            if (activeCallStartMs <= 0L) activeCallStartMs = System.currentTimeMillis();
            popupApp = app == null ? "CALL" : app;
            popupTitle = title == null ? "Active Call" : title;
            popupText = text == null ? "Connected" : text;
            activeKey = key == null ? "" : key;
            activePkg = pkg == null ? "" : pkg;
            try {
                if (!activePkg.isEmpty()) nAppIcon.setImageDrawable(ctx.getPackageManager().getApplicationIcon(activePkg));
                else nAppIcon.setImageResource(R.mipmap.ic_launcher);
            } catch (Throwable ignored) { nAppIcon.setImageResource(R.mipmap.ic_launcher); }

            speakerOn = DynamicNotifService.isCallSpeakerOn(ctx);

            setGlowHex("#38D96C");
            hideAtMs = 0L; // Keep active call bar visible until ended or swiped!
            nKicker.setText("● ON CALL · " + fmtSec((System.currentTimeMillis() - activeCallStartMs) / 1000L));
            nKicker.setTextColor(Color.parseColor("#38D96C"));
            nTitle.setText(popupTitle);
            nText.setText(speakerOn ? "Speaker ON" : "Earpiece active");
            nText.setVisibility(View.VISIBLE);
            nBtnOpen.setText(speakerOn ? "SPEAKER ✓" : "SPEAKER");
            nBtnClear.setText("END CALL");
            nBtnOpen.setVisibility(View.VISIBLE);
            nBtnClear.setVisibility(View.VISIBLE);
            if (nReplyRow != null) nReplyRow.setVisibility(View.GONE);
            applyCallButtonColors();
            switchMode(Mode.POPUP_NOTIF, true);
        });
    }

    private void toggleSpeakerDuringCall() {
        boolean want = !DynamicNotifService.isCallSpeakerOn(ctx);
        boolean ok = DynamicNotifService.setCallSpeakerSmart(ctx, want);
        speakerOn = ok ? want : DynamicNotifService.isCallSpeakerOn(ctx);
        if (nText != null) nText.setText(speakerOn ? "Speaker ON" : "Earpiece active");
        if (nBtnOpen != null) nBtnOpen.setText(speakerOn ? "SPEAKER ✓" : "SPEAKER");
        applyCallButtonColors();
        vib(10);
    }

    /** Instant real unlock response (NO double pop-up, NO sluggish 900ms wait!). */
    public void showUnlockStyleInstant(String style) {
        final String s = (style == null || style.isEmpty()) ? "rgb_ring" : style;
        handler.post(() -> {
            if (!Prefs.isBarEnabled(ctx)) return;
            LockBarActivity.dismissInstant();
            if (touchWrapper == null || faceRing == null) return;
            if (isLandscape() && !Prefs.isShowLandscape(ctx)) return;
            // When Always-Show Camera Pill is ON, animate Face ID -> Green Tick RIGHT INSIDE the pill (zero separate popup!)
            if (Prefs.isAlwaysPill(ctx) && curMode == Mode.HIDDEN && idlePillBox != null && idleFaceView != null) {
                playInPillFaceUnlock(s);
                return;
            }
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

    /** Plays REAL Angry Red Shaking Head ("NO! Wrong Face!") inside Always-Show pill OR as popup when pill is OFF! */
    public void showWrongFaceAnim() {
        handler.post(() -> {
            if (!Prefs.isBarEnabled(ctx) || touchWrapper == null) return;
            if (isLandscape() && !Prefs.isShowLandscape(ctx)) return;
            // Double sharp error buzz!
            try {
                Vibrator v = (Vibrator) ctx.getSystemService(Context.VIBRATOR_SERVICE);
                if (v != null) {
                    if (Build.VERSION.SDK_INT >= 26) {
                        v.vibrate(VibrationEffect.createWaveform(new long[]{0, 55, 60, 55}, -1));
                    } else {
                        v.vibrate(110);
                    }
                }
            } catch (Throwable ignored) {}

            if (Prefs.isAlwaysPill(ctx) && curMode == Mode.HIDDEN && idlePillBox != null && idleFaceView != null) {
                handler.removeCallbacks(resetIdleUnlock);
                idleUnlockActive = true;
                idleFaceView.setVisibility(View.VISIBLE);
                if (idleDot != null) idleDot.setVisibility(View.GONE);
                idleFaceView.setStyle("angry_fail");
                idleFaceView.setIdleStatic(false);
                idleFaceView.setUnlocked(false);
                idleFaceView.startSpin();
                glassBody.setStroke(dp(2), Color.parseColor("#D71921"));
                // Also shake the whole pill gently left-right like Nothing OS error shake!
                pillRoot.animate().cancel();
                pillRoot.setTranslationX(0f);
                android.animation.ObjectAnimator shake = android.animation.ObjectAnimator.ofFloat(
                        pillRoot, "translationX", 0f, -dp(7), dp(7), -dp(5), dp(5), -dp(2), 0f);
                shake.setDuration(420L);
                shake.start();
                handler.postDelayed(resetIdleUnlock, 1750L);
                return;
            }
            if (faceRing == null) return;
            faceRing.setStyle("angry_fail");
            faceRing.setIdleStatic(false);
            faceRing.setUnlocked(false);
            faceRing.startSpin();
            faceTitle.setText("WRONG FACE");
            faceSub.setText("Try again");
            faceSub.setTextColor(Color.parseColor("#D71921"));
            setGlowHex("#D71921");
            hideAtMs = System.currentTimeMillis() + 1650L;
            switchMode(Mode.FACE_UNLOCK, true);
            android.animation.ObjectAnimator shake = android.animation.ObjectAnimator.ofFloat(
                    pillRoot, "translationX", 0f, -dp(9), dp(9), -dp(6), dp(6), 0f);
            shake.setDuration(440L);
            shake.start();
        });
    }

    private void playInPillFaceUnlock(String style) {
        handler.removeCallbacks(resetIdleUnlock);
        idleUnlockActive = true;
        idleFaceView.setVisibility(View.VISIBLE);
        if (idleDot != null) idleDot.setVisibility(View.GONE);
        idleFaceView.setStyle(style);
        idleFaceView.setIdleStatic(false);
        idleFaceView.setUnlocked(false);
        idleFaceView.startSpin();
        glassBody.setStroke(dp(2), Color.parseColor("#38D96C"));
        handler.postDelayed(() -> {
            if (idleFaceView != null && idleUnlockActive) {
                idleFaceView.setUnlocked(true);
                vib(10);
            }
        }, 220L);
        handler.postDelayed(resetIdleUnlock, 1700L);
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
            if (Prefs.isAlwaysPill(ctx) && !s.startsWith("lock_") && curMode == Mode.HIDDEN && idlePillBox != null && idleFaceView != null) {
                playInPillFaceUnlock(s);
                return;
            }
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
            } else if ((curMode == Mode.POPUP_NOTIF || curMode == Mode.FACE_UNLOCK || curMode == Mode.TORCH || curMode == Mode.AI_VOICE || curMode == Mode.BT_DEVICE || curMode == Mode.CHARGE || curMode == Mode.SCREENSHOT) && hideAtMs > 0 && now >= hideAtMs) {
                popupApp = ""; popupTitle = ""; popupText = ""; activeKey = "";
                hideToBlankCamera();
            } else if (curMode == Mode.POPUP_NOTIF && isActiveCall && activeCallStartMs > 0L) {
                if (nKicker != null) nKicker.setText("● ON CALL · " + fmtSec((now - activeCallStartMs) / 1000L));
            } else if (curMode == Mode.MEDIA) {
                updateMediaUi();
            } else if (curMode == Mode.MAP) {
                if (now - lastMapGpsMs > 4000L) updateMapGps();
            } else if (curMode == Mode.TIMER) {
                updateTimerUi();
            }
            if ((++idleWaveTick & 1) == 0) {
                updateIdleWaveState();
            }
            handler.postDelayed(this, 250);
        }
    };

    /**
     * Smart real-audio detector for the 3 white bars inside the Always-Show Camera Pill:
     *  - Music / song playing -> ANIMATE
     *  - Voice message played -> ANIMATE
     *  - AI assistant SPEAKING (Gemini Live / ChatGPT audio output) -> ANIMATE
     *  - User SPEAKING TO AI (mic active during AI session, no assistant audio out) -> STILL!
     *  - Sending a voice message (mic active outside AI session) -> ANIMATE
     */
    private void updateIdleWaveState() {
        if (idlePillBox == null || curMode != Mode.HIDDEN || !Prefs.isAlwaysPill(ctx)) {
            setIdleWaveAnimating(false);
            return;
        }
        try {
            android.os.PowerManager pm = (android.os.PowerManager) ctx.getSystemService(Context.POWER_SERVICE);
            if (pm != null && !pm.isInteractive()) {
                setIdleWaveAnimating(false);
                return;
            }
            AudioManager am = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
            if (am == null) { setIdleWaveAnimating(false); return; }

            boolean audioOutActive = am.isMusicActive();
            boolean assistantAudioOut = false;
            boolean micActive = false;

            if (Build.VERSION.SDK_INT >= 26) {
                try {
                    java.util.List<android.media.AudioPlaybackConfiguration> pbs = am.getActivePlaybackConfigurations();
                    if (pbs != null) {
                        for (android.media.AudioPlaybackConfiguration cfg : pbs) {
                            android.media.AudioAttributes attr = cfg.getAudioAttributes();
                            if (attr == null) continue;
                            int u = attr.getUsage();
                            if (u == android.media.AudioAttributes.USAGE_ASSISTANT) {
                                assistantAudioOut = true;
                                audioOutActive = true;
                            } else if (u == android.media.AudioAttributes.USAGE_MEDIA
                                    || u == android.media.AudioAttributes.USAGE_GAME
                                    || u == android.media.AudioAttributes.USAGE_VOICE_COMMUNICATION) {
                                audioOutActive = true;
                            }
                        }
                    }
                } catch (Throwable ignored) {}
                try {
                    java.util.List<android.media.AudioRecordingConfiguration> recs = am.getActiveRecordingConfigurations();
                    micActive = recs != null && !recs.isEmpty();
                } catch (Throwable ignored) {}
            }

            long now = System.currentTimeMillis();
            boolean inAiSession = assistantAudioOut || (lastAiSessionMs > 0L && (now - lastAiSessionMs) < 90_000L);
            boolean shouldAnimate;
            if (inAiSession) {
                // AI Assistant rule: animate ONLY when assistant speaks (output audio), stay STILL when user speaks (mic only)!
                shouldAnimate = audioOutActive;
            } else {
                // Music, voice note playback, OR sending a voice message -> animate!
                shouldAnimate = audioOutActive || micActive;
            }
            setIdleWaveAnimating(shouldAnimate);
        } catch (Throwable ignored) {
            setIdleWaveAnimating(false);
        }
    }

    private void setIdleWaveAnimating(boolean active) {
        if (idleWaveActive == active) return;
        idleWaveActive = active;
        if (!active) {
            if (idleWaveAnim != null) { idleWaveAnim.cancel(); idleWaveAnim = null; }
        handler.removeCallbacks(resetIdleUnlock);
        if (idleFaceView != null) idleFaceView.stopSpin();
            resetIdleBarHeights();
            return;
        }
        if (idleWaveAnim != null) idleWaveAnim.cancel();
        idleWaveAnim = ValueAnimator.ofFloat(0f, (float) (Math.PI * 2.0));
        idleWaveAnim.setDuration(920L);
        idleWaveAnim.setRepeatCount(ValueAnimator.INFINITE);
        idleWaveAnim.setInterpolator(new android.view.animation.LinearInterpolator());
        idleWaveAnim.addUpdateListener(a -> {
            if (!idleWaveActive || idlePillBox == null || idlePillBox.getVisibility() != View.VISIBLE) return;
            float ph = (float) a.getAnimatedValue();
            int hDp = Math.max(24, Math.min(54, Prefs.getHeightDp(ctx)));
            int minH = dp(Math.max(4, Math.round(hDp * 0.14f)));
            int maxH = dp(Math.max(12, Math.round(hDp * 0.50f)));
            int span = Math.max(4, maxH - minH);
            applyBarH(idleBar1, minH + Math.round(span * (0.25f + 0.75f * (0.5f + 0.5f * (float) Math.sin(ph * 1.0f)))));
            applyBarH(idleBar2, minH + Math.round(span * (0.35f + 0.65f * (0.5f + 0.5f * (float) Math.sin(ph * 1.0f + 1.8f)))));
            applyBarH(idleBar3, minH + Math.round(span * (0.25f + 0.75f * (0.5f + 0.5f * (float) Math.sin(ph * 1.0f + 3.4f)))));
        });
        idleWaveAnim.start();
    }

    private void applyBarH(View v, int hPx) {
        if (v == null || v.getLayoutParams() == null) return;
        if (v.getLayoutParams().height != hPx) {
            v.getLayoutParams().height = hPx;
            v.requestLayout();
        }
    }

    private void resetIdleBarHeights() {
        int hDp = Math.max(24, Math.min(54, Prefs.getHeightDp(ctx)));
        int barShort = dp(Math.max(5, Math.min(11, Math.round(hDp * 0.22f))));
        int barTall = dp(Math.max(10, Math.min(20, Math.round(hDp * 0.42f))));
        applyBarH(idleBar1, barShort);
        applyBarH(idleBar2, barTall);
        applyBarH(idleBar3, barShort);
    }

    private boolean lastHiddenForLandscape = false;
    private void syncOrientationVisibility() {
        if (touchWrapper == null) return;
        boolean masterOff = !Prefs.isBarEnabled(ctx);
        boolean hideNow = masterOff || (isLandscape() && !Prefs.isShowLandscape(ctx));
        if (hideNow != lastHiddenForLandscape || masterOff) {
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

        // Lightweight real Screenshot observer (fires only when a new screenshot is saved!)
        try {
            shotObserver = new ContentObserver(handler) {
                @Override public void onChange(boolean selfChange) {
                    new Thread(() -> checkLatestScreenshot()).start();
                }
            };
            ctx.getContentResolver().registerContentObserver(
                    MediaStore.Images.Media.EXTERNAL_CONTENT_URI, true, shotObserver);
        } catch (Throwable ignored) {}

        startGlowBreath();
        handler.post(ticker);
    }

    public void detach() {
        if (active == this) active = null;
        handler.removeCallbacksAndMessages(null);
        if (idleWaveAnim != null) { idleWaveAnim.cancel(); idleWaveAnim = null; }
        handler.removeCallbacks(resetIdleUnlock);
        if (idleFaceView != null) idleFaceView.stopSpin();
        if (glowAnim != null) glowAnim.cancel();
        if (widthAnim != null) widthAnim.cancel();
        try { if (shotObserver != null) ctx.getContentResolver().unregisterContentObserver(shotObserver); } catch (Throwable ignored) {}
        try { ctx.unregisterReceiver(sysRx); } catch (Throwable ignored) {}
        try { if (touchWrapper != null && wm != null) wm.removeView(touchWrapper); } catch (Throwable ignored) {}
        touchWrapper = null;
    }

    /** Dedicated Incoming Call popup (Phone + WhatsApp + Telegram) with ONLY real ANSWER & DECLINE buttons! */
    public void showCallPopup(String pkg, String app, String title, String text, String key) {
        handler.post(() -> {
            if (!Prefs.isBarEnabled(ctx)) return;
            LockBarActivity.dismissInstant();
            if (touchWrapper == null) return;
            if (isLandscape() && !Prefs.isShowLandscape(ctx)) return;
            isCallPopup = true;
            isActiveCall = false;
            activeCallStartMs = 0L;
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
            if (nReplyRow != null) nReplyRow.setVisibility(View.GONE);
            applyCallButtonColors();
            switchMode(Mode.POPUP_NOTIF, true);
        });
    }

    private void applyCallButtonColors() {
        GradientDrawable ansBg = new GradientDrawable();
        ansBg.setCornerRadius(dp(18));
        if (isActiveCall) {
            ansBg.setColor(speakerOn ? Color.parseColor("#52A8FF") : 0x33FFFFFF);
            ansBg.setStroke(dp(1), speakerOn ? Color.parseColor("#7CE8FF") : 0x66FFFFFF);
            nBtnOpen.setBackground(ansBg);
            nBtnOpen.setTextColor(Color.WHITE);
        } else {
            ansBg.setColor(Color.parseColor("#38D96C"));
            nBtnOpen.setBackground(ansBg);
            nBtnOpen.setTextColor(Color.parseColor("#041409"));
        }

        GradientDrawable decBg = new GradientDrawable();
        decBg.setCornerRadius(dp(18));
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
            if (!Prefs.isBarEnabled(ctx)) return;
            LockBarActivity.dismissInstant();
            if (touchWrapper == null) return;
            if (isLandscape() && !Prefs.isShowLandscape(ctx)) return;
            isCallPopup = false;
            isActiveCall = false;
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
            if (nReplyRow != null) {
                nReplyRow.setVisibility(!small && DynamicNotifService.hasQuickReply(activeKey) ? View.VISIBLE : View.GONE);
            }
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
        tileIconViews.add(iv);
        tileLabelViews.add(tv);
        tileFrames.add(tile);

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
        touchWrapper = new FrameLayout(ctx) {
            @Override
            protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
                if (pillRoot == null) {
                    super.onMeasure(widthMeasureSpec, heightMeasureSpec);
                    return;
                }
                int wMode = MeasureSpec.getMode(widthMeasureSpec);
                int wSize = MeasureSpec.getSize(widthMeasureSpec);
                int hMode = MeasureSpec.getMode(heightMeasureSpec);
                int hSize = MeasureSpec.getSize(heightMeasureSpec);
                if (hMode == MeasureSpec.EXACTLY && wMode == MeasureSpec.EXACTLY) {
                    super.onMeasure(widthMeasureSpec, heightMeasureSpec);
                    return;
                }
                // Measure pillRoot FIRST so overlay wraps tightly around popup (NEVER expands full-screen!)
                int pWSpec = MeasureSpec.makeMeasureSpec(wSize, wMode == MeasureSpec.UNSPECIFIED ? MeasureSpec.UNSPECIFIED : wMode);
                int pHSpec = MeasureSpec.makeMeasureSpec(hSize, hMode == MeasureSpec.EXACTLY ? MeasureSpec.EXACTLY : MeasureSpec.AT_MOST);
                pillRoot.measure(pWSpec, pHSpec);
                int pw = pillRoot.getMeasuredWidth();
                int ph = pillRoot.getMeasuredHeight();
                // Lock mArtBg & auraWave strictly to pillRoot exact pixel bounds (fixes screen-edge border line bug!)
                int exactW = MeasureSpec.makeMeasureSpec(pw, MeasureSpec.EXACTLY);
                int exactH = MeasureSpec.makeMeasureSpec(ph, MeasureSpec.EXACTLY);
                if (mArtBg != null && mArtBg.getVisibility() != View.GONE) {
                    mArtBg.measure(exactW, exactH);
                }
                if (auraWave != null && auraWave.getVisibility() != View.GONE) {
                    auraWave.measure(exactW, exactH);
                }
                setMeasuredDimension(pw, ph);
            }

            @Override
            public boolean onInterceptTouchEvent(MotionEvent ev) {
                if (!Prefs.isSwipeDismiss(ctx) || curMode == Mode.HIDDEN || curMode == Mode.ALIGN || seekBarTouching) {
                    return super.onInterceptTouchEvent(ev);
                }
                switch (ev.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        downX = ev.getRawX();
                        downY = ev.getRawY();
                        downTime = SystemClock.uptimeMillis();
                        longPressed = false;
                        horizDragging = false;
                        break;
                    case MotionEvent.ACTION_MOVE:
                        float dx = ev.getRawX() - downX;
                        float dy = ev.getRawY() - downY;
                        if (Math.abs(dx) > dp(16) && Math.abs(dx) > Math.abs(dy) * 1.35f) {
                            horizDragging = true;
                            handler.removeCallbacks(longPressRunnable);
                            return true; // Steal horizontal swipe cleanly even over buttons, album art, map or tiles!
                        }
                        break;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        if (horizDragging) return true;
                        break;
                }
                return super.onInterceptTouchEvent(ev);
            }
        };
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
        glassLayer = new LayerDrawable(new Drawable[] { outerGlow, glassBody, shimmerLayer, sheenLayer });
        glassLayer.setLayerInset(1, dp(4), dp(4), dp(4), dp(4));
        glassLayer.setLayerInset(2, dp(4), dp(4), dp(4), dp(4));
        glassLayer.setLayerInset(3, dp(10), dp(5), dp(10), dp(22));
        nothingBgDrawable = new DotMatrixTextView.DotGridDrawable(ctx, dp(26));
        pillRoot.setBackground(glassLayer);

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

        // 1a) ALWAYS-VISIBLE CAMERA PILL (iPhone Dynamic Island / Nothing Pill — ON/OFF & resizable!)
        idlePillBox = new LinearLayout(ctx);
        idlePillBox.setOrientation(LinearLayout.HORIZONTAL);
        idlePillBox.setGravity(Gravity.CENTER_VERTICAL);
        idlePillBox.setVisibility(View.GONE);
        idleDot = new View(ctx);
        GradientDrawable idBg = new GradientDrawable();
        idBg.setShape(GradientDrawable.OVAL);
        idBg.setColor(Color.parseColor("#D71921"));
        idleDot.setBackground(idBg);
        idleDot.setVisibility(View.GONE);
        idlePillBox.addView(idleDot, new LinearLayout.LayoutParams(dp(9), dp(9)));
        // Crisp Face ID badge inside Always-Show Camera Pill (turns into glowing Green Tick on unlock!)
        idleFaceView = new FaceUnlockView(ctx);
        idleFaceView.setIdleStatic(true);
        idleFaceView.setStyle(Prefs.isNothingMode(ctx) ? "nothing_red" : "rgb_ring");
        idlePillBox.addView(idleFaceView, new LinearLayout.LayoutParams(dp(22), dp(22)));
        View idleSpacer = new View(ctx);
        idlePillBox.addView(idleSpacer, new LinearLayout.LayoutParams(0, 1, 1f));
        LinearLayout idleBarsWrap = new LinearLayout(ctx);
        idleBarsWrap.setOrientation(LinearLayout.HORIZONTAL);
        idleBarsWrap.setGravity(Gravity.CENTER_VERTICAL);
        idleBar1 = makeIdleWaveBar(dp(3), dp(7));
        idleBar2 = makeIdleWaveBar(dp(3), dp(13));
        idleBar3 = makeIdleWaveBar(dp(3), dp(7));
        LinearLayout.LayoutParams ib2Lp = new LinearLayout.LayoutParams(dp(3), dp(13));
        ib2Lp.setMarginStart(dp(3)); ib2Lp.setMarginEnd(dp(3));
        idleBarsWrap.addView(idleBar1, new LinearLayout.LayoutParams(dp(3), dp(7)));
        idleBarsWrap.addView(idleBar2, ib2Lp);
        idleBarsWrap.addView(idleBar3, new LinearLayout.LayoutParams(dp(3), dp(7)));
        idlePillBox.addView(idleBarsWrap);
        pillRoot.addView(idlePillBox, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.MATCH_PARENT));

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
        faceTitle = new DotMatrixTextView(ctx);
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

        // Scrollable container for POPUP_NOTIF, CONTROLS & MEDIA (lets user smoothly scroll to buttons when bar height is small!)
        contentScroll = new ScrollView(ctx) {
            @Override
            public boolean onInterceptTouchEvent(MotionEvent ev) {
                if (!Prefs.isPopupScroll(ctx) || !canScrollVerticallyAny()) return false;
                return super.onInterceptTouchEvent(ev);
            }
            @Override
            public boolean onTouchEvent(MotionEvent ev) {
                if (!Prefs.isPopupScroll(ctx) || !canScrollVerticallyAny()) return false;
                return super.onTouchEvent(ev);
            }
            @Override
            protected void onScrollChanged(int l, int t, int oldl, int oldt) {
                super.onScrollChanged(l, t, oldl, oldt);
                updateScrollHint();
            }
        };
        contentScroll.setFillViewport(true);
        contentScroll.setVerticalScrollBarEnabled(true);
        contentScroll.setScrollbarFadingEnabled(false);
        contentScroll.setScrollBarSize(dp(3));
        contentScroll.setVerticalFadingEdgeEnabled(true);
        contentScroll.setFadingEdgeLength(dp(12));
        contentScroll.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
        contentScroll.setVisibility(View.GONE);
        // Keep horizontal swipe-dismiss & tap-to-open working even when contentScroll is visible!
        contentScroll.setOnTouchListener((v, ev) -> {
            switch (ev.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downX = ev.getRawX();
                    downY = ev.getRawY();
                    downTime = SystemClock.uptimeMillis();
                    longPressed = false;
                    handler.postDelayed(longPressRunnable, 550);
                    break;
                case MotionEvent.ACTION_MOVE:
                    if (Math.abs(ev.getRawX() - downX) > dp(10) || Math.abs(ev.getRawY() - downY) > dp(10)) {
                        handler.removeCallbacks(longPressRunnable);
                    }
                    break;
                case MotionEvent.ACTION_UP:
                    handler.removeCallbacks(longPressRunnable);
                    if (!longPressed) {
                        float dx = ev.getRawX() - downX;
                        float dy = ev.getRawY() - downY;
                        long dt = SystemClock.uptimeMillis() - downTime;
                        if (Math.abs(dx) > dp(46) && Math.abs(dx) > Math.abs(dy) * 1.25f
                                && curMode != Mode.HIDDEN && Prefs.isSwipeDismiss(ctx)) {
                            dismissWithSlide(dx);
                            return true;
                        }
                        if (dt < 380 && Math.abs(dx) < dp(16) && Math.abs(dy) < dp(16)) {
                            onNotchTapped();
                            return true;
                        }
                        if (dy < -dp(36) && !canScrollVerticallyAny() && curMode != Mode.HIDDEN) {
                            hideToBlankCamera();
                            return true;
                        }
                    }
                    break;
                case MotionEvent.ACTION_CANCEL:
                    handler.removeCallbacks(longPressRunnable);
                    break;
            }
            return false; // Let ScrollView handle smooth vertical scrolling!
        });

        scrollInner = new LinearLayout(ctx);
        scrollInner.setOrientation(LinearLayout.VERTICAL);
        scrollInner.setGravity(Gravity.CENTER_VERTICAL);
        contentScroll.addView(scrollInner, new ScrollView.LayoutParams(
                ScrollView.LayoutParams.MATCH_PARENT, ScrollView.LayoutParams.WRAP_CONTENT));
        pillRoot.addView(contentScroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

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
        nKicker = new DotMatrixTextView(ctx);
        nKicker.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        nKicker.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f);
        nTextCol.addView(nKicker);

        nTitle = new DotMatrixTextView(ctx);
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

        nActsRow = new LinearLayout(ctx);
        nActsRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams actWrapLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        actWrapLp.topMargin = dp(8);
        nBtnOpen = makeChip("OPEN");
        nBtnOpen.setOnClickListener(v -> {
            if (isCallPopup) {
                if (isActiveCall) {
                    toggleSpeakerDuringCall();
                    return;
                }
                DynamicNotifService.answerCallSmart(ctx, activeKey, activePkg);
                // Transition smoothly into Active Call bar with SPEAKER + END CALL controls!
                activeCallStartMs = System.currentTimeMillis();
                showActiveCallPopup(activePkg, popupApp, popupTitle, "Connected", activeKey);
                return;
            } else {
                DynamicNotifService.openNotificationOrApp(ctx, activeKey, activePkg);
            }
            hideToBlankCamera();
        });
        nBtnClear = makeChip("DISMISS");
        nBtnClear.setOnClickListener(v -> {
            if (isCallPopup) {
                DynamicNotifService.endOrDeclineCallSmart(ctx, activeKey);
                isCallPopup = false;
                isActiveCall = false;
                activeCallStartMs = 0L;
            }
            hideToBlankCamera();
        });
        LinearLayout.LayoutParams nlp1 = new LinearLayout.LayoutParams(0, dp(31), 1f);
        LinearLayout.LayoutParams nlp2 = new LinearLayout.LayoutParams(0, dp(31), 1f);
        nlp2.setMarginStart(dp(6));
        nActsRow.addView(nBtnOpen, nlp1);
        nActsRow.addView(nBtnClear, nlp2);
        notifBox.addView(nActsRow, actWrapLp);

        // 1-tap Real RemoteInput Quick Reply Chips (for WhatsApp / Messages / Telegram!)
        nReplyRow = new LinearLayout(ctx);
        nReplyRow.setOrientation(LinearLayout.HORIZONTAL);
        nReplyRow.setVisibility(View.GONE);
        String[] qReplies = { "OK", "Busy", "Call back" };
        for (int i = 0; i < qReplies.length; i++) {
            final String qr = qReplies[i];
            TextView chip = makeChip(qr);
            chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.2f);
            chip.setPadding(dp(4), dp(3), dp(4), dp(3));
            chip.setOnClickListener(v -> {
                boolean sent = DynamicNotifService.sendQuickReply(ctx, activeKey, qr);
                vib(sent ? 14 : 6);
                android.widget.Toast.makeText(ctx, sent ? ("Sent: " + qr) : "Open app to reply", android.widget.Toast.LENGTH_SHORT).show();
                hideToBlankCamera();
            });
            LinearLayout.LayoutParams qlp = new LinearLayout.LayoutParams(0, dp(26), 1f);
            if (i > 0) qlp.setMarginStart(dp(5));
            nReplyRow.addView(chip, qlp);
        }
        LinearLayout.LayoutParams rrlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        rrlp.topMargin = dp(5);
        notifBox.addView(nReplyRow, rrlp);
        scrollInner.addView(notifBox);

        // 3) QUICK CONTROLS PANEL — EXACT NOTHING OS × LIQUID GLASS SQUIRCLE ICON TILES!
        controlsBox = new LinearLayout(ctx);
        controlsBox.setOrientation(LinearLayout.VERTICAL);
        controlsBox.setVisibility(View.GONE);

        LinearLayout cTop = new LinearLayout(ctx);
        cTop.setOrientation(LinearLayout.HORIZONTAL);
        cTop.setGravity(Gravity.CENTER_VERTICAL);
        cLbl = new DotMatrixTextView(ctx);
        cLbl.setText("Quick Controls");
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

        cTileRows[0] = makeTileRow(tileTorch, tileRing, tileWifi, tileBt);
        cTileRows[1] = makeTileRow(tileAir, tileLoc, tileHot, tileSun);
        cTileRows[2] = makeTileRow(tileMoon, tileCam, tileCalc, tileSet);
        controlsBox.addView(cTileRows[0]);
        controlsBox.addView(cTileRows[1]);
        controlsBox.addView(cTileRows[2]);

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
            @Override public void onStartTrackingTouch(SeekBar sb) { seekBarTouching = true; }
            @Override public void onStopTrackingTouch(SeekBar sb) { seekBarTouching = false; }
        });
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(28));
        slp.topMargin = dp(8);
        controlsBox.addView(cVolSeek, slp);

        cRow3 = new LinearLayout(ctx);
        cRow3.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams r3lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(34));
        r3lp.topMargin = dp(5);
        cMusicBtn = makeChip("♪ Music");
        cMusicBtn.setOnClickListener(v -> { updateMediaUi(); switchMode(Mode.MEDIA, true); });
        cOpenApp = makeChip("Open App");
        cOpenApp.setOnClickListener(v -> { hideToBlankCamera(); openMainApp(); });
        cRow3.addView(cMusicBtn, weighted(0));
        cRow3.addView(cOpenApp, weighted(6));
        controlsBox.addView(cRow3, r3lp);
        scrollInner.addView(controlsBox);

        // 4) NEON LIQUID GLASS MUSIC PLAYER BOX (Dancing Spectrum + Album Art + Center Controls + Right Live Synced Lyrics!)
        mediaBox = new LinearLayout(ctx);
        mediaBox.setOrientation(LinearLayout.VERTICAL);
        mediaBox.setGravity(Gravity.CENTER_VERTICAL);
        mediaBox.setVisibility(View.GONE);

        // Top dancing spectrum equalizer bar (matches uploaded neon reference image!)
        mSpectrum = new DancingWaveView(ctx, DancingWaveView.MODE_SPECTRUM);
        LinearLayout.LayoutParams specLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(22));
        specLp.bottomMargin = dp(4);
        mediaBox.addView(mSpectrum, specLp);

        // Main Horizontal Split: [Album Art] | [Center Info + Progress + Controls] | [Right Live Synced Lyrics]
        mMainSplit = new LinearLayout(ctx);
        mMainSplit.setOrientation(LinearLayout.HORIZONTAL);
        mMainSplit.setGravity(Gravity.CENTER_VERTICAL);

        // Left Rounded Album Art Thumbnail
        mArtThumb = new ImageView(ctx);
        mArtThumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
        mArtThumb.setBackgroundResource(R.drawable.lg_icon_frame);
        mArtThumb.setPadding(dp(2), dp(2), dp(2), dp(2));
        mArtThumb.setClipToOutline(true);
        mArtThumb.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), dp(12));
            }
        });
        LinearLayout.LayoutParams atlp = new LinearLayout.LayoutParams(dp(64), dp(64));
        atlp.setMarginEnd(dp(10));
        mMainSplit.addView(mArtThumb, atlp);

        // Center Column: Header + Title/Artist + Progress/Time + Playback Controls
        mCenterCol = new LinearLayout(ctx);
        mCenterCol.setOrientation(LinearLayout.VERTICAL);
        mCenterCol.setGravity(Gravity.CENTER_VERTICAL);

        mTopHdrRow = new LinearLayout(ctx);
        mTopHdrRow.setOrientation(LinearLayout.HORIZONTAL);
        mTopHdrRow.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout mTextStack = new LinearLayout(ctx);
        mTextStack.setOrientation(LinearLayout.VERTICAL);
        mKick = new DotMatrixTextView(ctx);
        mKick.setText("Now Playing");
        mKick.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        mKick.setTextSize(TypedValue.COMPLEX_UNIT_SP, 8.2f);
        mKick.setTextColor(Color.parseColor("#5FE2FF"));
        mKick.setSingleLine(true);
        mTextStack.addView(mKick);

        mTitle = new DotMatrixTextView(ctx);
        mTitle.setTypeface(Typeface.SANS_SERIF, Typeface.BOLD);
        mTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        mTitle.setSingleLine(true);
        mTitle.setEllipsize(TextUtils.TruncateAt.END);
        mTextStack.addView(mTitle);

        mArtist = new TextView(ctx);
        mArtist.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        mArtist.setSingleLine(true);
        mArtist.setEllipsize(TextUtils.TruncateAt.END);
        mTextStack.addView(mArtist);

        mTopHdrRow.addView(mTextStack, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        mLrcBtn = makeChip("LRC");
        mLrcBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 8.2f);
        mLrcBtn.setPadding(dp(5), dp(2), dp(5), dp(2));
        mLrcBtn.setOnClickListener(v -> {
            boolean next = !Prefs.isShowLyrics(ctx);
            Prefs.get(ctx).edit().putBoolean(Prefs.KEY_SHOW_LYRICS, next).apply();
            vib(8);
            refreshColors(false);
            updateWindowBounds();
        });
        LinearLayout.LayoutParams lrcLp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(22));
        lrcLp.setMarginStart(dp(4));
        mTopHdrRow.addView(mLrcBtn, lrcLp);

        mClose = makeChip("×");
        mClose.setPadding(0, 0, 0, 0);
        mClose.setOnClickListener(v -> hideToBlankCamera());
        LinearLayout.LayoutParams mcLp = new LinearLayout.LayoutParams(dp(24), dp(24));
        mcLp.setMarginStart(dp(4));
        mTopHdrRow.addView(mClose, mcLp);
        mCenterCol.addView(mTopHdrRow);

        // Gradient Progress Bar (Cyan -> Violet -> Pink)
        mProgress = new ProgressBar(ctx, null, android.R.attr.progressBarStyleHorizontal);
        mProgress.setMax(100);
        GradientDrawable pTrack = new GradientDrawable();
        pTrack.setCornerRadius(dp(4));
        pTrack.setColor(0x38FFFFFF);
        GradientDrawable pFill = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                new int[] { Color.parseColor("#5FE2FF"), Color.parseColor("#9C4DFF"), Color.parseColor("#FF4FD8") });
        pFill.setCornerRadius(dp(4));
        LayerDrawable pbLd = new LayerDrawable(new Drawable[] {
                pTrack, new ClipDrawable(pFill, Gravity.LEFT, ClipDrawable.HORIZONTAL)
        });
        pbLd.setId(0, android.R.id.background);
        pbLd.setId(1, android.R.id.progress);
        mProgress.setProgressDrawable(pbLd);
        LinearLayout.LayoutParams pblp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(4));
        pblp.topMargin = dp(5);
        mCenterCol.addView(mProgress, pblp);

        mTimeRow = new LinearLayout(ctx);
        mTimeRow.setOrientation(LinearLayout.HORIZONTAL);
        mTimeCur = new TextView(ctx);
        mTimeCur.setText("00:00");
        mTimeCur.setTypeface(Typeface.MONOSPACE);
        mTimeCur.setTextSize(TypedValue.COMPLEX_UNIT_SP, 8.2f);
        mTimeCur.setTextColor(0xBBFFFFFF);
        mTimeTot = new TextView(ctx);
        mTimeTot.setText("00:00");
        mTimeTot.setTypeface(Typeface.MONOSPACE);
        mTimeTot.setTextSize(TypedValue.COMPLEX_UNIT_SP, 8.2f);
        mTimeTot.setTextColor(0x99FFFFFF);
        mTimeTot.setGravity(Gravity.END);
        mTimeRow.addView(mTimeCur, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        mTimeRow.addView(mTimeTot, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout.LayoutParams trLp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        trLp.topMargin = dp(1);
        trLp.bottomMargin = dp(4);
        mCenterCol.addView(mTimeRow, trLp);

        // Playback Controls Row (ALWAYS 100% visible & auto-scaled at ANY height/width!)
        mBtnRow = new LinearLayout(ctx);
        mBtnRow.setOrientation(LinearLayout.HORIZONTAL);
        mBtnRow.setGravity(Gravity.CENTER);
        mRw10 = makeChip("-10");
        mRw10.setPadding(dp(2), 0, dp(2), 0);
        mRw10.setOnClickListener(v -> seekDelta(-10000));
        mPrev = makeChip("‹‹");
        mPrev.setPadding(dp(2), 0, dp(2), 0);
        mPrev.setOnClickListener(v -> mediaAction("prev"));
        mPlay = makeChip("▶");
        mPlay.setPadding(0, 0, 0, 0);
        mPlay.setOnClickListener(v -> mediaAction("playpause"));
        mNext = makeChip("››");
        mNext.setPadding(dp(2), 0, dp(2), 0);
        mNext.setOnClickListener(v -> mediaAction("next"));
        mFf10 = makeChip("+10");
        mFf10.setPadding(dp(2), 0, dp(2), 0);
        mFf10.setOnClickListener(v -> seekDelta(10000));
        mOpen = makeChip("App");
        mOpen.setPadding(dp(2), 0, dp(2), 0);
        mOpen.setOnClickListener(v -> { hideToBlankCamera(); openMediaOrMain(); });

        mBtnRow.addView(mRw10, weighted(0));
        mBtnRow.addView(mPrev, weighted(3));
        mBtnRow.addView(mPlay, weighted(4));
        mBtnRow.addView(mNext, weighted(4));
        mBtnRow.addView(mFf10, weighted(3));
        mBtnRow.addView(mOpen, weighted(3));
        mCenterCol.addView(mBtnRow, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(34)));

        mMainSplit.addView(mCenterCol, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.35f));

        // Subtle glass vertical divider before Lyrics panel
        mLyricsDivider = new View(ctx);
        mLyricsDivider.setBackgroundColor(0x38FFFFFF);
        LinearLayout.LayoutParams divLp = new LinearLayout.LayoutParams(dp(1), dp(68));
        divLp.setMarginStart(dp(8));
        divLp.setMarginEnd(dp(8));
        mMainSplit.addView(mLyricsDivider, divLp);

        // Right Column: REAL Live Synced Lyrics + Mini Dancing Waveform
        mLyricsCol = new LinearLayout(ctx);
        mLyricsCol.setOrientation(LinearLayout.VERTICAL);
        mLyricsCol.setGravity(Gravity.CENTER);
        mLyricsCol.setOnClickListener(v -> { hideToBlankCamera(); openMediaOrMain(); });

        mLyricCurr = new TextView(ctx);
        mLyricCurr.setText("Play music");
        mLyricCurr.setTextColor(Color.WHITE);
        mLyricCurr.setTypeface(Typeface.SANS_SERIF, Typeface.BOLD);
        mLyricCurr.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        mLyricCurr.setGravity(Gravity.CENTER);
        mLyricCurr.setMaxLines(2);
        mLyricCurr.setEllipsize(TextUtils.TruncateAt.END);
        mLyricsCol.addView(mLyricCurr);

        mLyricNext1 = new TextView(ctx);
        mLyricNext1.setText("Synced lyrics...");
        mLyricNext1.setTextColor(0xAAFFFFFF);
        mLyricNext1.setTypeface(Typeface.SANS_SERIF, Typeface.ITALIC);
        mLyricNext1.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9f);
        mLyricNext1.setGravity(Gravity.CENTER);
        mLyricNext1.setMaxLines(1);
        mLyricNext1.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams n1Lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        n1Lp.topMargin = dp(2);
        mLyricsCol.addView(mLyricNext1, n1Lp);

        mLyricNext2 = new TextView(ctx);
        mLyricNext2.setText("");
        mLyricNext2.setTextColor(0x66FFFFFF);
        mLyricNext2.setTypeface(Typeface.SANS_SERIF, Typeface.ITALIC);
        mLyricNext2.setTextSize(TypedValue.COMPLEX_UNIT_SP, 8.5f);
        mLyricNext2.setGravity(Gravity.CENTER);
        mLyricNext2.setMaxLines(1);
        mLyricNext2.setEllipsize(TextUtils.TruncateAt.END);
        mLyricsCol.addView(mLyricNext2);

        mMiniWave = new DancingWaveView(ctx, DancingWaveView.MODE_MINI_WAVE);
        LinearLayout.LayoutParams mwLp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(14));
        mwLp.topMargin = dp(4);
        mLyricsCol.addView(mMiniWave, mwLp);

        mMainSplit.addView(mLyricsCol, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 0.92f));
        mediaBox.addView(mMainSplit, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        scrollInner.addView(mediaBox);

        // 5) REAL iOS-STYLE LIVE MAPS NAVIGATION CARD (Matches Images 7 & 8!)
        mapBox = new LinearLayout(ctx);
        mapBox.setOrientation(LinearLayout.HORIZONTAL);
        mapBox.setGravity(Gravity.CENTER_VERTICAL);
        mapBox.setVisibility(View.GONE);

        LinearLayout mapLeft = new LinearLayout(ctx);
        mapLeft.setOrientation(LinearLayout.VERTICAL);

        LinearLayout mapHdr = new LinearLayout(ctx);
        mapHdr.setOrientation(LinearLayout.HORIZONTAL);
        mapHdr.setGravity(Gravity.CENTER_VERTICAL);
        mapPin = new ImageView(ctx);
        mapPin.setImageResource(R.drawable.ic_lg_location);
        mapPin.setScaleType(ImageView.ScaleType.FIT_CENTER);
        LinearLayout.LayoutParams mpLp = new LinearLayout.LayoutParams(dp(26), dp(26));
        mpLp.setMarginEnd(dp(8));
        mapHdr.addView(mapPin, mpLp);

        LinearLayout mapTxtCol = new LinearLayout(ctx);
        mapTxtCol.setOrientation(LinearLayout.VERTICAL);
        mapTitle = new DotMatrixTextView(ctx);
        mapTitle.setText("LIVE LOCATION");
        mapTitle.setTypeface(Typeface.SANS_SERIF, Typeface.BOLD);
        mapTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        mapTitle.setSingleLine(true);
        mapTitle.setEllipsize(TextUtils.TruncateAt.END);
        mapTxtCol.addView(mapTitle);

        mapSub = new TextView(ctx);
        mapSub.setText("Real GPS · OpenStreetMap");
        mapSub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.8f);
        mapSub.setSingleLine(true);
        mapSub.setEllipsize(TextUtils.TruncateAt.END);
        mapTxtCol.addView(mapSub);
        mapHdr.addView(mapTxtCol, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        mapLeft.addView(mapHdr);

        // Horizontal blue route progress bar (Matches iOS Image 8!)
        mapRouteBar = new ProgressBar(ctx, null, android.R.attr.progressBarStyleHorizontal);
        mapRouteBar.setMax(100);
        mapRouteBar.setProgress(45);
        GradientDrawable mrt = new GradientDrawable();
        mrt.setCornerRadius(dp(4));
        mrt.setColor(0x38FFFFFF);
        GradientDrawable mrf = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                new int[] { Color.parseColor("#2B7BFF"), Color.parseColor("#5FE2FF") });
        mrf.setCornerRadius(dp(4));
        LayerDrawable mrLd = new LayerDrawable(new Drawable[] { mrt, new ClipDrawable(mrf, Gravity.LEFT, ClipDrawable.HORIZONTAL) });
        mrLd.setId(0, android.R.id.background);
        mrLd.setId(1, android.R.id.progress);
        mapRouteBar.setProgressDrawable(mrLd);
        LinearLayout.LayoutParams mrbLp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(5));
        mrbLp.topMargin = dp(7);
        mrbLp.bottomMargin = dp(7);
        mapLeft.addView(mapRouteBar, mrbLp);

        // Action row: Green Distance Pill + Open Maps + Red Exit (Matches iOS Image 7!)
        LinearLayout mapActs = new LinearLayout(ctx);
        mapActs.setOrientation(LinearLayout.HORIZONTAL);
        mapActs.setGravity(Gravity.CENTER_VERTICAL);

        mapPill = makeChip("↑ GPS LIVE");
        GradientDrawable greenPill = new GradientDrawable();
        greenPill.setCornerRadius(dp(14));
        greenPill.setColor(Color.parseColor("#18B857"));
        mapPill.setBackground(greenPill);
        mapPill.setTextColor(Color.WHITE);
        mapPill.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.2f);
        mapPill.setPadding(dp(8), dp(4), dp(8), dp(4));
        mapPill.setOnClickListener(v -> { updateMapGps(); vib(8); });
        mapActs.addView(mapPill, new LinearLayout.LayoutParams(0, dp(28), 1.35f));

        mapOpenBtn = makeChip("Maps");
        mapOpenBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.2f);
        mapOpenBtn.setPadding(dp(6), dp(4), dp(6), dp(4));
        mapOpenBtn.setOnClickListener(v -> { hideToBlankCamera(); openMediaOrMain(); });
        LinearLayout.LayoutParams moLp = new LinearLayout.LayoutParams(0, dp(28), 0.72f);
        moLp.setMarginStart(dp(5));
        mapActs.addView(mapOpenBtn, moLp);

        mapExitBtn = makeChip("Exit");
        GradientDrawable redExit = new GradientDrawable();
        redExit.setCornerRadius(dp(14));
        redExit.setColor(Color.parseColor("#D71921"));
        mapExitBtn.setBackground(redExit);
        mapExitBtn.setTextColor(Color.WHITE);
        mapExitBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.2f);
        mapExitBtn.setPadding(dp(6), dp(4), dp(6), dp(4));
        mapExitBtn.setOnClickListener(v -> hideToBlankCamera());
        LinearLayout.LayoutParams meLp = new LinearLayout.LayoutParams(0, dp(28), 0.65f);
        meLp.setMarginStart(dp(5));
        mapActs.addView(mapExitBtn, meLp);
        mapLeft.addView(mapActs);

        mapBox.addView(mapLeft, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.45f));

        miniMapView = new MiniMapView(ctx);
        LinearLayout.LayoutParams mmLp = new LinearLayout.LayoutParams(dp(82), dp(82));
        mmLp.setMarginStart(dp(10));
        miniMapView.setOnClickListener(v -> { hideToBlankCamera(); openMediaOrMain(); });
        mapBox.addView(miniMapView, mmLp);
        scrollInner.addView(mapBox);

        // 6) iOS 27 LIVE TIMER + DRAGGABLE TICK-RULER SCRUBBER (Matches v2_grid.jpg Frames 2, 3 & Image 6!)
        timerBox = new LinearLayout(ctx);
        timerBox.setOrientation(LinearLayout.VERTICAL);
        timerBox.setVisibility(View.GONE);

        LinearLayout tTopRow = new LinearLayout(ctx);
        tTopRow.setOrientation(LinearLayout.HORIZONTAL);
        tTopRow.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout tLeft = new LinearLayout(ctx);
        tLeft.setOrientation(LinearLayout.VERTICAL);
        timerTitle = new DotMatrixTextView(ctx);
        timerTitle.setText("Timer");
        timerTitle.setTypeface(Typeface.SANS_SERIF, Typeface.BOLD);
        timerTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        tLeft.addView(timerTitle);

        timerSub = new TextView(ctx);
        timerSub.setText("Slide to set · 15:00");
        timerSub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f);
        tLeft.addView(timerSub);

        LinearLayout tBtnRow = new LinearLayout(ctx);
        tBtnRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams tbrLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        tbrLp.topMargin = dp(6);
        timerStartBtn = makeChip("Start");
        timerStartBtn.setOnClickListener(v -> {
            long endMs = Prefs.get(ctx).getLong(Prefs.KEY_TIMER_END_MS, 0L);
            if (endMs > 0L) {
                Prefs.get(ctx).edit().putLong(Prefs.KEY_TIMER_END_MS, 0L).apply();
            } else {
                int sec = Math.max(60, rulerMinutes * 60);
                Prefs.get(ctx).edit()
                        .putLong(Prefs.KEY_TIMER_END_MS, System.currentTimeMillis() + sec * 1000L)
                        .putInt(Prefs.KEY_TIMER_TOTAL_SEC, sec)
                        .apply();
            }
            vib(10);
            updateTimerUi();
        });
        tBtnRow.addView(timerStartBtn, new LinearLayout.LayoutParams(dp(64), dp(26)));

        timerClose = makeChip("×");
        timerClose.setPadding(0, 0, 0, 0);
        timerClose.setOnClickListener(v -> hideToBlankCamera());
        LinearLayout.LayoutParams tcLp = new LinearLayout.LayoutParams(dp(26), dp(26));
        tcLp.setMarginStart(dp(6));
        tBtnRow.addView(timerClose, tcLp);
        tLeft.addView(tBtnRow, tbrLp);
        tTopRow.addView(tLeft, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        ringTimer = new RingTimerView(ctx);
        LinearLayout.LayoutParams rtLp = new LinearLayout.LayoutParams(dp(64), dp(64));
        rtLp.setMarginStart(dp(10));
        tTopRow.addView(ringTimer, rtLp);
        timerBox.addView(tTopRow);

        timerRuler = new TimerRulerView(ctx);
        timerRuler.setMinutes(rulerMinutes);
        timerRuler.setListener(mins -> {
            rulerMinutes = mins;
            vib(4);
            if (timerSub != null) timerSub.setText(mins + ":00");
            if (ringTimer != null) ringTimer.setState(mins / 60f, mins + "m", Color.parseColor("#FF9F0A"), Prefs.isNothingMode(ctx));
        });
        LinearLayout.LayoutParams trlLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(24));
        trlLp.topMargin = dp(6);
        timerBox.addView(timerRuler, trlLp);
        scrollInner.addView(timerBox);

        // 7) TACTILE PHYSICAL FLASHLIGHT SWITCH CARD (Button slides UP + RED LED glows + beam fans out!)
        torchBox = new LinearLayout(ctx);
        torchBox.setOrientation(LinearLayout.VERTICAL);
        torchBox.setGravity(Gravity.CENTER_HORIZONTAL);
        torchBox.setVisibility(View.GONE);

        torchSwitchView = new TorchSwitchView(ctx);
        torchSwitchView.setOnClickListener(v -> toggleTorch());
        torchBox.addView(torchSwitchView, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(66)));

        LinearLayout torchMeta = new LinearLayout(ctx);
        torchMeta.setOrientation(LinearLayout.HORIZONTAL);
        torchMeta.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout torchTxt = new LinearLayout(ctx);
        torchTxt.setOrientation(LinearLayout.VERTICAL);
        torchTitle = new DotMatrixTextView(ctx);
        torchTitle.setText("TORCH OFF");
        torchTitle.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        torchTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        torchTxt.addView(torchTitle);
        torchSub = new TextView(ctx);
        torchSub.setText("Switch DOWN · Flash Off");
        torchSub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f);
        torchTxt.addView(torchSub);
        torchMeta.addView(torchTxt, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        torchToggleBtn = makeChip("TURN ON");
        torchToggleBtn.setOnClickListener(v -> toggleTorch());
        torchMeta.addView(torchToggleBtn, new LinearLayout.LayoutParams(dp(76), dp(28)));

        torchCloseBtn = makeChip("×");
        torchCloseBtn.setPadding(0, 0, 0, 0);
        torchCloseBtn.setOnClickListener(v -> hideToBlankCamera());
        LinearLayout.LayoutParams txLp = new LinearLayout.LayoutParams(dp(26), dp(26));
        txLp.setMarginStart(dp(6));
        torchMeta.addView(torchCloseBtn, txLp);

        LinearLayout.LayoutParams tmLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        tmLp.topMargin = dp(4);
        torchBox.addView(torchMeta, tmLp);
        scrollInner.addView(torchBox);

        // 8) iOS 27 WATER-DROP AI VOICE POP-UP (Gemini Live / OK Google / ChatGPT!)
        aiBox = new LinearLayout(ctx);
        aiBox.setOrientation(LinearLayout.HORIZONTAL);
        aiBox.setGravity(Gravity.CENTER_VERTICAL);
        aiBox.setVisibility(View.GONE);

        siriDropView = new SiriDropView(ctx);
        LinearLayout.LayoutParams sdLp = new LinearLayout.LayoutParams(dp(58), dp(58));
        sdLp.setMarginEnd(dp(10));
        aiBox.addView(siriDropView, sdLp);

        LinearLayout aiTxtCol = new LinearLayout(ctx);
        aiTxtCol.setOrientation(LinearLayout.VERTICAL);
        aiTitle = new DotMatrixTextView(ctx);
        aiTitle.setText("Gemini Live");
        aiTitle.setTypeface(Typeface.SANS_SERIF, Typeface.BOLD);
        aiTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
        aiTxtCol.addView(aiTitle);

        aiSub = new TextView(ctx);
        aiSub.setText("Listening");
        aiSub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        aiTxtCol.addView(aiSub);
        aiBox.addView(aiTxtCol, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        aiCloseBtn = makeChip("×");
        aiCloseBtn.setPadding(0, 0, 0, 0);
        aiCloseBtn.setOnClickListener(v -> hideToBlankCamera());
        aiBox.addView(aiCloseBtn, new LinearLayout.LayoutParams(dp(26), dp(26)));
        scrollInner.addView(aiBox);

        // 9) EARBUDS / BLUETOOTH 3D-STYLE CONNECT PILL
        btBox = new LinearLayout(ctx);
        btBox.setOrientation(LinearLayout.HORIZONTAL);
        btBox.setGravity(Gravity.CENTER_VERTICAL);
        btBox.setVisibility(View.GONE);
        earbudsView = new EarbudsView(ctx);
        LinearLayout.LayoutParams ebLp = new LinearLayout.LayoutParams(dp(56), dp(56));
        ebLp.setMarginEnd(dp(10));
        btBox.addView(earbudsView, ebLp);
        LinearLayout btTxt = new LinearLayout(ctx);
        btTxt.setOrientation(LinearLayout.VERTICAL);
        btTitle = new DotMatrixTextView(ctx);
        btTitle.setText("Wireless Earbuds");
        btTitle.setTypeface(Typeface.SANS_SERIF, Typeface.BOLD);
        btTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        btTitle.setSingleLine(true);
        btTitle.setEllipsize(TextUtils.TruncateAt.END);
        btTxt.addView(btTitle);
        btSub = new TextView(ctx);
        btSub.setText("Connected");
        btSub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        btTxt.addView(btSub);
        btBox.addView(btTxt, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        TextView btX = makeChip("×");
        btX.setPadding(0, 0, 0, 0);
        btX.setOnClickListener(v -> hideToBlankCamera());
        btBox.addView(btX, new LinearLayout.LayoutParams(dp(26), dp(26)));
        scrollInner.addView(btBox);

        // 10) LIVE CHARGING / FAST-CHARGE RIPPLE BAR
        chargeBox = new LinearLayout(ctx);
        chargeBox.setOrientation(LinearLayout.VERTICAL);
        chargeBox.setVisibility(View.GONE);
        LinearLayout chTop = new LinearLayout(ctx);
        chTop.setOrientation(LinearLayout.HORIZONTAL);
        chTop.setGravity(Gravity.CENTER_VERTICAL);
        ImageView chBolt = new ImageView(ctx);
        chBolt.setImageResource(R.drawable.ic_lg_torch);
        chBolt.setColorFilter(Color.parseColor("#38D96C"));
        LinearLayout.LayoutParams cbLp = new LinearLayout.LayoutParams(dp(28), dp(28));
        cbLp.setMarginEnd(dp(10));
        chTop.addView(chBolt, cbLp);
        LinearLayout chTxt = new LinearLayout(ctx);
        chTxt.setOrientation(LinearLayout.VERTICAL);
        chargeTitle = new DotMatrixTextView(ctx);
        chargeTitle.setText("Fast Charging");
        chargeTitle.setTypeface(Typeface.SANS_SERIF, Typeface.BOLD);
        chargeTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        chTxt.addView(chargeTitle);
        chargeSub = new TextView(ctx);
        chargeSub.setText("Power connected");
        chargeSub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        chTxt.addView(chargeSub);
        chTop.addView(chTxt, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        chargeBox.addView(chTop);
        chargeBar = new ProgressBar(ctx, null, android.R.attr.progressBarStyleHorizontal);
        chargeBar.setIndeterminate(true);
        LinearLayout.LayoutParams chbLp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(4));
        chbLp.topMargin = dp(8);
        chargeBox.addView(chargeBar, chbLp);
        scrollInner.addView(chargeBox);

        // 11) QUICK SCREENSHOT ACTION BAR (Real Thumbnail + Share + Delete!)
        shotBox = new LinearLayout(ctx);
        shotBox.setOrientation(LinearLayout.HORIZONTAL);
        shotBox.setGravity(Gravity.CENTER_VERTICAL);
        shotBox.setVisibility(View.GONE);
        shotThumb = new ImageView(ctx);
        shotThumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
        shotThumb.setBackgroundResource(R.drawable.lg_icon_frame);
        shotThumb.setClipToOutline(true);
        shotThumb.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), dp(10));
            }
        });
        LinearLayout.LayoutParams stLp = new LinearLayout.LayoutParams(dp(46), dp(58));
        stLp.setMarginEnd(dp(10));
        shotBox.addView(shotThumb, stLp);
        LinearLayout shotCol = new LinearLayout(ctx);
        shotCol.setOrientation(LinearLayout.VERTICAL);
        shotTitle = new DotMatrixTextView(ctx);
        shotTitle.setText("Screenshot");
        shotTitle.setTypeface(Typeface.SANS_SERIF, Typeface.BOLD);
        shotTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        shotCol.addView(shotTitle);
        LinearLayout shotActs = new LinearLayout(ctx);
        shotActs.setOrientation(LinearLayout.HORIZONTAL);
        shotShareBtn = makeChip("Share");
        shotShareBtn.setOnClickListener(v -> {
            if (lastShotUri != null) {
                try {
                    Intent sh = new Intent(Intent.ACTION_SEND);
                    sh.setType("image/*");
                    sh.putExtra(Intent.EXTRA_STREAM, lastShotUri);
                    sh.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
                    Intent ch = Intent.createChooser(sh, "Share Screenshot");
                    ch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    ctx.startActivity(ch);
                } catch (Throwable ignored) {}
            }
            hideToBlankCamera();
        });
        shotDelBtn = makeChip("Delete");
        shotDelBtn.setOnClickListener(v -> {
            if (lastShotUri != null) {
                try {
                    ctx.getContentResolver().delete(lastShotUri, null, null);
                    android.widget.Toast.makeText(ctx, "Screenshot deleted", android.widget.Toast.LENGTH_SHORT).show();
                } catch (Throwable ignored) {
                    android.widget.Toast.makeText(ctx, "Open Photos to delete", android.widget.Toast.LENGTH_SHORT).show();
                }
            }
            hideToBlankCamera();
        });
        shotCloseBtn = makeChip("×");
        shotCloseBtn.setPadding(0, 0, 0, 0);
        shotCloseBtn.setOnClickListener(v -> hideToBlankCamera());
        shotActs.addView(shotShareBtn, new LinearLayout.LayoutParams(0, dp(28), 1f));
        LinearLayout.LayoutParams sdBtnLp = new LinearLayout.LayoutParams(0, dp(28), 1f);
        sdBtnLp.setMarginStart(dp(6));
        shotActs.addView(shotDelBtn, sdBtnLp);
        LinearLayout.LayoutParams sxLp = new LinearLayout.LayoutParams(dp(28), dp(28));
        sxLp.setMarginStart(dp(6));
        shotActs.addView(shotCloseBtn, sxLp);
        LinearLayout.LayoutParams saWrap = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        saWrap.topMargin = dp(6);
        shotCol.addView(shotActs, saWrap);
        shotBox.addView(shotCol, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        scrollInner.addView(shotBox);

        // Subtle glowing "▾" scroll indicator pill shown ONLY when buttons overflow below!
        scrollHint = new TextView(ctx);
        scrollHint.setText("▾ SCROLL");
        scrollHint.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        scrollHint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 7.5f);
        scrollHint.setTextColor(Color.WHITE);
        scrollHint.setGravity(Gravity.CENTER);
        GradientDrawable shBg = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                new int[] { 0xCC9C4DFF, 0xCC5FE2FF });
        shBg.setCornerRadius(dp(10));
        scrollHint.setBackground(shBg);
        scrollHint.setPadding(dp(8), dp(2), dp(8), dp(2));
        scrollHint.setVisibility(View.GONE);
        scrollHint.setOnClickListener(v -> {
            if (contentScroll != null) contentScroll.post(() -> contentScroll.fullScroll(View.FOCUS_DOWN));
        });
        LinearLayout.LayoutParams shLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        shLp.gravity = Gravity.CENTER_HORIZONTAL;
        shLp.topMargin = dp(2);
        pillRoot.addView(scrollHint, shLp);

        // Background translucent album art layer inside touchWrapper (clipped cleanly to pill corner radius!)
        mArtBg = new ImageView(ctx);
        mArtBg.setScaleType(ImageView.ScaleType.CENTER_CROP);
        mArtBg.setAlpha(0.32f);
        mArtBg.setVisibility(View.GONE);
        mArtBg.setClipToOutline(true);
        mArtBg.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View view, Outline outline) {
                int r = dp(curMode == Mode.POPUP_NOTIF ? Prefs.getPopupRadiusDp(ctx) : Prefs.getRadiusDp(ctx));
                outline.setRoundRect(dp(3), dp(3), view.getWidth() - dp(3), view.getHeight() - dp(3), r);
            }
        });
        touchWrapper.addView(mArtBg, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.CENTER_HORIZONTAL));

        // Neon Liquid Glass dancing wave border wrapping strictly around the bar (sized by onMeasure)!
        auraWave = new DancingWaveView(ctx, DancingWaveView.MODE_AURA);
        auraWave.setVisibility(View.GONE);
        touchWrapper.addView(auraWave, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.CENTER_HORIZONTAL));

        touchWrapper.addView(pillRoot, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.CENTER_HORIZONTAL));

        touchWrapper.setOnTouchListener((v, ev) -> {
            switch (ev.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downX = ev.getRawX();
                    downY = ev.getRawY();
                    downTime = SystemClock.uptimeMillis();
                    longPressed = false;
                    horizDragging = false;
                    handler.postDelayed(longPressRunnable, 550);
                    return true;
                case MotionEvent.ACTION_MOVE: {
                    float dx = ev.getRawX() - downX;
                    float dy = ev.getRawY() - downY;
                    if (Math.abs(dx) > dp(10) || Math.abs(dy) > dp(10)) {
                        handler.removeCallbacks(longPressRunnable);
                    }
                    if (!seekBarTouching && curMode != Mode.HIDDEN && curMode != Mode.ALIGN && Prefs.isSwipeDismiss(ctx)
                            && (horizDragging || (Math.abs(dx) > dp(14) && Math.abs(dx) > Math.abs(dy) * 1.25f))) {
                        horizDragging = true;
                        applyHorizontalDrag(dx);
                        return true;
                    }
                    return true;
                }
                case MotionEvent.ACTION_UP: {
                    handler.removeCallbacks(longPressRunnable);
                    if (longPressed) { resetDragVisuals(); return true; }
                    float dx = ev.getRawX() - downX;
                    float dy = ev.getRawY() - downY;
                    long dt = SystemClock.uptimeMillis() - downTime;
                    if (horizDragging || (Math.abs(dx) > dp(46) && Math.abs(dx) > Math.abs(dy) * 1.25f)) {
                        if (Math.abs(dx) > dp(46) && curMode != Mode.HIDDEN && Prefs.isSwipeDismiss(ctx)) {
                            dismissWithSlide(dx);
                        } else {
                            springBackDrag();
                        }
                        return true;
                    }
                    if (dy < -dp(30) && curMode != Mode.HIDDEN && !canScrollVerticallyAny()) {
                        hideToBlankCamera();
                        return true;
                    }
                    if (dt < 450 && Math.abs(dx) < dp(24) && Math.abs(dy) < dp(24)) {
                        onNotchTapped();
                        return true;
                    }
                    return true;
                }
                case MotionEvent.ACTION_CANCEL:
                    handler.removeCallbacks(longPressRunnable);
                    if (horizDragging) springBackDrag();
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

    private View makeIdleWaveBar(int w, int h) {
        View v = new View(ctx);
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(Color.WHITE);
        gd.setCornerRadius(w * 0.5f);
        v.setBackground(gd);
        return v;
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

    private static String fmtSec(long sec) {
        if (sec < 0) sec = 0;
        long m = sec / 60;
        long s = sec % 60;
        return String.format(Locale.US, "%02d:%02d", m, s);
    }

    private void fetchLyricsForTrack(String title, String artist, long durSec) {
        final String key = (title == null ? "" : title.trim()) + "|" + (artist == null ? "" : artist.trim());
        if (key.equals(lastLyricsKey) || lyricsFetching) return;
        lastLyricsKey = key;
        currentLyrics = null;
        if (mLyricCurr != null) mLyricCurr.setText("Finding lyrics...");
        if (mLyricNext1 != null) mLyricNext1.setText("");
        if (mLyricNext2 != null) mLyricNext2.setText("");
        lyricsFetching = true;
        new Thread(() -> {
            JSONObject res = RealDataFetcher.fetchLyrics(title, artist, durSec);
            lyricsFetching = false;
            handler.post(() -> {
                if (!key.equals(lastLyricsKey)) return;
                currentLyrics = res;
                updateLyricsLines(0L);
            });
        }).start();
    }

    private void updateLyricsLines(long posSec) {
        if (mLyricCurr == null) return;
        JSONObject lrc = currentLyrics;
        if (lrc == null) return;
        if (!lrc.optBoolean("ok", false)) {
            mLyricCurr.setText(lrc.optString("msg", "Lyrics not found"));
            mLyricNext1.setText("No LRC online");
            mLyricNext2.setText("");
            return;
        }
        if (lrc.optBoolean("synced", false)) {
            JSONArray lines = lrc.optJSONArray("lines");
            if (lines == null || lines.length() == 0) return;
            int activeIdx = 0;
            double posD = posSec + 0.35;
            for (int i = 0; i < lines.length(); i++) {
                JSONObject item = lines.optJSONObject(i);
                if (item != null && item.optDouble("t", 0) <= posD) activeIdx = i;
                else break;
            }
            JSONObject cObj = lines.optJSONObject(activeIdx);
            JSONObject n1Obj = lines.optJSONObject(activeIdx + 1);
            JSONObject n2Obj = lines.optJSONObject(activeIdx + 2);
            mLyricCurr.setText(cObj != null ? cObj.optString("text", "") : "");
            mLyricNext1.setText(n1Obj != null ? n1Obj.optString("text", "") : "");
            mLyricNext2.setText(n2Obj != null ? n2Obj.optString("text", "") : "");
        } else {
            JSONArray pl = lrc.optJSONArray("plainLines");
            if (pl == null || pl.length() == 0) return;
            int idx = Math.min(pl.length() - 1, (int) ((posSec / 4L) % pl.length()));
            mLyricCurr.setText(pl.optString(idx, ""));
            mLyricNext1.setText(idx + 1 < pl.length() ? pl.optString(idx + 1, "") : "");
            mLyricNext2.setText(idx + 2 < pl.length() ? pl.optString(idx + 2, "") : "");
        }
    }

    private void updateMediaUi() {
        JSONObject m = DynamicNotifService.getActiveMediaJson(ctx);
        boolean active = m.optBoolean("active", false);
        boolean playing = active && m.optBoolean("playing", false);
        lastMediaPlaying = playing;

        if (mSpectrum != null) mSpectrum.setPlaying(playing);
        if (mMiniWave != null) mMiniWave.setPlaying(playing);
        if (auraWave != null) auraWave.setPlaying(playing || curMode == Mode.POPUP_NOTIF);

        if (active) {
            activePkg = m.optString("pkg", "");
            String tStr = m.optString("title", "Music");
            String aStr = m.optString("artist", "");
            long dur = m.optLong("durationSec", 0L);
            long pos = m.optLong("positionSec", 0L);

            mTitle.setText(tStr);
            mArtist.setText(aStr.isEmpty() ? activePkg : aStr);
            mProgress.setProgress(dur > 0 ? (int) Math.min(100, (pos * 100) / dur) : 0);
            if (mTimeCur != null) mTimeCur.setText(fmtSec(pos));
            if (mTimeTot != null) mTimeTot.setText(dur > 0 ? fmtSec(dur) : "--:--");
            mPlay.setText(playing ? "❚❚" : "▶");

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
                    musicCol2 = Color.parseColor("#9C4DFF");
                }
                if (mSpectrum != null) mSpectrum.setPalette(musicCol1, Color.parseColor("#9C4DFF"), musicCol2);
                if (auraWave != null) auraWave.setPalette(musicCol1, Color.parseColor("#9C4DFF"), musicCol2);
                if (mMiniWave != null) mMiniWave.setPalette(musicCol1, Color.parseColor("#9C4DFF"), musicCol2);
                fetchLyricsForTrack(tStr, aStr, dur);
                refreshColors(false);
            } else {
                updateLyricsLines(pos);
            }
        } else {
            lastArtTitle = "";
            lastLyricsKey = "";
            currentLyrics = null;
            mTitle.setText("No active media");
            mArtist.setText("Play any music app");
            mProgress.setProgress(0);
            if (mTimeCur != null) mTimeCur.setText("00:00");
            if (mTimeTot != null) mTimeTot.setText("00:00");
            mPlay.setText("▶");
            mArtThumb.setImageResource(R.drawable.ic_lg_music);
            mArtBg.setImageDrawable(null);
            if (mLyricCurr != null) mLyricCurr.setText("Play music");
            if (mLyricNext1 != null) mLyricNext1.setText("Synced lyrics");
            if (mLyricNext2 != null) mLyricNext2.setText("");
        }
    }

    private boolean canScrollVerticallyAny() {
        if (contentScroll == null || contentScroll.getVisibility() != View.VISIBLE || !Prefs.isPopupScroll(ctx)) {
            return false;
        }
        return contentScroll.canScrollVertically(1) || contentScroll.canScrollVertically(-1);
    }

    private void updateScrollHint() {
        if (scrollHint == null || contentScroll == null) return;
        boolean show = Prefs.isPopupScroll(ctx)
                && (curMode == Mode.POPUP_NOTIF || curMode == Mode.CONTROLS || curMode == Mode.MEDIA || curMode == Mode.MAP || curMode == Mode.TIMER || curMode == Mode.TORCH || curMode == Mode.AI_VOICE || curMode == Mode.BT_DEVICE || curMode == Mode.CHARGE || curMode == Mode.SCREENSHOT)
                && contentScroll.getVisibility() == View.VISIBLE
                && contentScroll.canScrollVertically(1);
        scrollHint.setVisibility(show ? View.VISIBLE : View.GONE);
    }

    private void hideToBlankCamera() {
        hideAtMs = 0L;
        switchMode(Mode.HIDDEN, true);
    }

    private void switchMode(Mode next, boolean animate) {
        if (touchWrapper == null || lp == null) return;
        resetDragVisuals();
        curMode = next;
        boolean showScroll = (next == Mode.POPUP_NOTIF || next == Mode.CONTROLS || next == Mode.MEDIA || next == Mode.MAP || next == Mode.TIMER || next == Mode.TORCH || next == Mode.AI_VOICE || next == Mode.BT_DEVICE || next == Mode.CHARGE || next == Mode.SCREENSHOT);
        if (contentScroll != null) {
            contentScroll.setVisibility(showScroll ? View.VISIBLE : View.GONE);
            contentScroll.scrollTo(0, 0);
        }
        if (scrollHint != null) scrollHint.setVisibility(View.GONE);
        notifBox.setVisibility(next == Mode.POPUP_NOTIF ? View.VISIBLE : View.GONE);
        controlsBox.setVisibility(next == Mode.CONTROLS ? View.VISIBLE : View.GONE);
        mediaBox.setVisibility(next == Mode.MEDIA ? View.VISIBLE : View.GONE);
        if (mapBox != null) mapBox.setVisibility(next == Mode.MAP ? View.VISIBLE : View.GONE);
        if (timerBox != null) timerBox.setVisibility(next == Mode.TIMER ? View.VISIBLE : View.GONE);
        if (torchBox != null) torchBox.setVisibility(next == Mode.TORCH ? View.VISIBLE : View.GONE);
        if (aiBox != null) aiBox.setVisibility(next == Mode.AI_VOICE ? View.VISIBLE : View.GONE);
        if (btBox != null) btBox.setVisibility(next == Mode.BT_DEVICE ? View.VISIBLE : View.GONE);
        if (chargeBox != null) chargeBox.setVisibility(next == Mode.CHARGE ? View.VISIBLE : View.GONE);
        if (shotBox != null) shotBox.setVisibility(next == Mode.SCREENSHOT ? View.VISIBLE : View.GONE);
        if (siriDropView != null && next != Mode.AI_VOICE) siriDropView.stopAnim();
        if (earbudsView != null && next != Mode.BT_DEVICE) earbudsView.stopSpin();
        if (mArtBg != null) mArtBg.setVisibility(!Prefs.isNothingMode(ctx) && !Prefs.isIphoneMode(ctx) && next == Mode.MEDIA && mArtBg.getDrawable() != null ? View.VISIBLE : View.GONE);
        alignBox.setVisibility(next == Mode.ALIGN ? View.VISIBLE : View.GONE);
        if (idlePillBox != null) idlePillBox.setVisibility(next == Mode.HIDDEN && Prefs.isAlwaysPill(ctx) ? View.VISIBLE : View.GONE);
        faceBox.setVisibility(next == Mode.FACE_UNLOCK ? View.VISIBLE : View.GONE);

        boolean nothingMode = Prefs.isNothingMode(ctx);
        boolean iphoneMode = !nothingMode && Prefs.isIphoneMode(ctx);
        boolean neonMode = !nothingMode && !iphoneMode && "neon_liquid".equals(Prefs.getBorderStyle(ctx));
        boolean showAura = !nothingMode && !iphoneMode && Prefs.isGlyphEnabled(ctx) && (next == Mode.MEDIA || (neonMode && next != Mode.HIDDEN && next != Mode.ALIGN));
        if (auraWave != null) {
            auraWave.setVisibility(showAura ? View.VISIBLE : View.GONE);
            auraWave.setNeonTheme(neonMode || !lastArtTitle.isEmpty());
            if (showAura) { auraWave.setPlaying(next == Mode.MEDIA ? lastMediaPlaying : true); auraWave.resumeLoop(); }
            else auraWave.pauseLoop();
        }
        if (mSpectrum != null) {
            if (next == Mode.MEDIA) mSpectrum.resumeLoop(); else mSpectrum.pauseLoop();
        }
        if (mMiniWave != null) {
            if (next == Mode.MEDIA) mMiniWave.resumeLoop(); else mMiniWave.pauseLoop();
        }

        refreshColors(next == Mode.ALIGN);

        if (widthAnim != null) widthAnim.cancel();
        if (!animate) { updateWindowBounds(); return; }
        int fromW = lp.width <= 0 ? dp(74) : lp.width;
        updateWindowBounds();
        int toW = lp.width;

        // Apply user's chosen Pop-up Animation Style (iPhone / Android / Bottom Rise / Liquid Bloom / Side Glide / Nothing Flip)!
        String animStyle = Prefs.getPopupAnim(ctx);
        if (next == Mode.POPUP_NOTIF || next == Mode.FACE_UNLOCK || next == Mode.CONTROLS || next == Mode.MEDIA || next == Mode.MAP || next == Mode.TIMER || next == Mode.TORCH || next == Mode.AI_VOICE || next == Mode.BT_DEVICE || next == Mode.CHARGE || next == Mode.SCREENSHOT) {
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
            boolean alwaysPill = Prefs.isAlwaysPill(ctx);
            if (alwaysPill) {
                int wDp = Math.max(64, Math.min(240, Prefs.getWidthDp(ctx)));
                int hDp = Math.max(24, Math.min(54, Prefs.getHeightDp(ctx)));
                int hPad = dp(Math.max(8, Math.round(hDp * 0.30f)));
                pillRoot.setPadding(hPad, 0, hPad, 0);
                pillRoot.setAlpha(1f);
                lp.width = dp(wDp);
                lp.height = dp(hDp);
                lp.y = dp(Prefs.getTopOffsetDp(ctx));
                FrameLayout.LayoutParams fp = (FrameLayout.LayoutParams) pillRoot.getLayoutParams();
                fp.width = FrameLayout.LayoutParams.MATCH_PARENT;
                fp.height = FrameLayout.LayoutParams.MATCH_PARENT;
                fp.gravity = Gravity.CENTER;
                pillRoot.setLayoutParams(fp);
                if (idlePillBox != null) {
                    idlePillBox.setVisibility(View.VISIBLE);
                    boolean iphoneMode = !Prefs.isNothingMode(ctx) && !Prefs.isNothing2Mode(ctx) && Prefs.isIphoneMode(ctx);
                    boolean showRedDot = !iphoneMode && Prefs.isPillRedDot(ctx);
                    boolean showFace = !iphoneMode && Prefs.isPillFaceIcon(ctx);
                    boolean showWave = !iphoneMode && Prefs.isPillWaveLines(ctx);
                    int dotSz = dp(Math.max(8, Math.min(13, Math.round(hDp * 0.30f))));
                    if (idleDot != null && idleDot.getLayoutParams() != null) {
                        idleDot.getLayoutParams().width = dotSz;
                        idleDot.getLayoutParams().height = dotSz;
                        GradientDrawable dBg = new GradientDrawable();
                        dBg.setShape(GradientDrawable.OVAL);
                        dBg.setColor((Prefs.isNothingMode(ctx) || Prefs.isNothing2Mode(ctx)) ? Color.parseColor("#D71921") : Color.parseColor("#5FE2FF"));
                        idleDot.setBackground(dBg);
                        idleDot.setVisibility(!idleUnlockActive && showRedDot ? View.VISIBLE : View.GONE);
                    }
                    if (idleFaceView != null && idleFaceView.getLayoutParams() != null) {
                        int fSz = dp(Math.max(16, Math.min(30, Math.round(hDp * 0.64f))));
                        LinearLayout.LayoutParams flp = (LinearLayout.LayoutParams) idleFaceView.getLayoutParams();
                        flp.width = fSz;
                        flp.height = fSz;
                        flp.setMarginStart((showRedDot && !idleUnlockActive) ? dp(5) : 0);
                        idleFaceView.setLayoutParams(flp);
                        idleFaceView.setVisibility((idleUnlockActive || showFace) ? View.VISIBLE : View.GONE);
                        if (!idleUnlockActive) {
                            idleFaceView.setStyle((Prefs.isNothingMode(ctx) || Prefs.isNothing2Mode(ctx)) ? "nothing_red" : "rgb_ring");
                            idleFaceView.setIdleStatic(true);
                        }
                    }
                    int barW = dp(Math.max(2, Math.min(4, Math.round(hDp * 0.085f))));
                    int barShort = dp(Math.max(5, Math.min(11, Math.round(hDp * 0.22f))));
                    int barTall = dp(Math.max(10, Math.min(20, Math.round(hDp * 0.42f))));
                    int waveVis = showWave ? View.VISIBLE : View.INVISIBLE;
                    if (idleBar1 != null) { idleBar1.getLayoutParams().width = barW; idleBar1.getLayoutParams().height = barShort; idleBar1.setVisibility(waveVis); }
                    if (idleBar2 != null) { idleBar2.getLayoutParams().width = barW; idleBar2.getLayoutParams().height = barTall; idleBar2.setVisibility(waveVis); }
                    if (idleBar3 != null) { idleBar3.getLayoutParams().width = barW; idleBar3.getLayoutParams().height = barShort; idleBar3.setVisibility(waveVis); }
                    idlePillBox.requestLayout();
                }
            } else {
                if (idlePillBox != null) idlePillBox.setVisibility(View.GONE);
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
            }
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
            int hDp = Prefs.getPopupHeightDp(ctx);
            int padH = (hDp > 0 && hDp <= 94) ? dp(10) : dp(14);
            int padV = (hDp > 0 && hDp <= 82) ? dp(6) : ((hDp > 0 && hDp <= 102) ? dp(8) : dp(12));
            pillRoot.setPadding(padH, padV, padH, padV);
            pillRoot.setAlpha(1f);
            int pct = Math.max(60, Math.min(100, Prefs.getPopupWidthPct(ctx)));
            lp.width = Math.round(screenWidthPx() * (pct / 100f));
            lp.height = hDp > 0 ? dp(hDp) : WindowManager.LayoutParams.WRAP_CONTENT;
            pillRoot.setMinimumHeight(hDp > 0 ? dp(hDp) : 0);
            FrameLayout.LayoutParams fp = (FrameLayout.LayoutParams) pillRoot.getLayoutParams();
            fp.width = FrameLayout.LayoutParams.MATCH_PARENT;
            fp.height = hDp > 0 ? dp(hDp) : FrameLayout.LayoutParams.WRAP_CONTENT;
            fp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
            pillRoot.setLayoutParams(fp);
            if (contentScroll != null && contentScroll.getLayoutParams() instanceof LinearLayout.LayoutParams) {
                LinearLayout.LayoutParams cslp = (LinearLayout.LayoutParams) contentScroll.getLayoutParams();
                if (hDp > 0) {
                    cslp.height = 0;
                    cslp.weight = 1f;
                } else {
                    cslp.height = LinearLayout.LayoutParams.WRAP_CONTENT;
                    cslp.weight = 0f;
                }
                contentScroll.setLayoutParams(cslp);
                contentScroll.setVerticalScrollBarEnabled(Prefs.isPopupScroll(ctx));
                contentScroll.post(this::updateScrollHint);
            }
        }
        try { wm.updateViewLayout(touchWrapper, lp); } catch (Throwable ignored) {}
    }

    private void refreshColors(boolean alignGuide) {
        if (pillRoot == null) return;
        boolean nothing2Mode = Prefs.isNothing2Mode(ctx);
        boolean nothingMode = !nothing2Mode && Prefs.isNothingMode(ctx);
        boolean iphoneMode = !nothing2Mode && !nothingMode && Prefs.isIphoneMode(ctx);
        boolean dark = (nothing2Mode && curMode != Mode.HIDDEN) ? false : ((nothingMode || iphoneMode || nothing2Mode) ? true : Prefs.isDarkPill(ctx));
        boolean glow = !iphoneMode && !nothing2Mode && Prefs.isGlyphEnabled(ctx);
        String bs = Prefs.getBorderStyle(ctx);
        boolean neonTheme = !nothing2Mode && !nothingMode && !iphoneMode && "neon_liquid".equals(bs);
        int radDp = curMode == Mode.POPUP_NOTIF || curMode == Mode.MEDIA || curMode == Mode.CONTROLS || curMode == Mode.MAP || curMode == Mode.TIMER || curMode == Mode.TORCH || curMode == Mode.AI_VOICE || curMode == Mode.BT_DEVICE || curMode == Mode.CHARGE || curMode == Mode.SCREENSHOT
                ? (iphoneMode ? Math.max(28, Prefs.getPopupRadiusDp(ctx)) : Prefs.getPopupRadiusDp(ctx)) : Prefs.getRadiusDp(ctx);
        int rad = dp(radDp);
        outerGlow.setCornerRadius(rad + dp(4));
        glassBody.setCornerRadius(rad);
        shimmerLayer.setCornerRadius(rad);
        sheenLayer.setCornerRadius(rad);

        int alpha = Math.round((Math.max(35, Math.min(95, Prefs.getGlassOpacityPct(ctx))) / 100f) * 255f);
        if (nothing2Mode && curMode != Mode.HIDDEN && nothingBgDrawable != null) {
            // NOTHING 2 (CLEAN NOTHING OS 2.5/3.0 CHALK-WHITE DOT-GRID POPUP!)
            nothingBgDrawable.setCornerRadius(rad);
            nothingBgDrawable.setAlphaPct(Math.max(235, alpha));
            nothingBgDrawable.setShowRedDot(true);
            pillRoot.setBackground(nothingBgDrawable);
            if (mArtBg != null) mArtBg.setVisibility(View.GONE);
        } else if (nothing2Mode && curMode == Mode.HIDDEN && glassLayer != null) {
            // Matte black seamless camera pill for Nothing 2 idle state
            pillRoot.setBackground(glassLayer);
            outerGlow.setColors(new int[] { 0x00000000, 0x00000000, 0x00000000 });
            shimmerLayer.setColors(new int[] { 0x00000000, 0x00000000, 0x00000000 });
            sheenLayer.setColors(new int[] { 0x18FFFFFF, 0x00FFFFFF });
            glassBody.setColors(new int[] { 0xFF0D0E12, 0xFF060709 });
            glassBody.setStroke(dp(1), 0x44FFFFFF);
            if (mArtBg != null) mArtBg.setVisibility(View.GONE);
        } else if (nothingMode && glassLayer != null) {
            // SIGNATURE NOTHING OS DARK OBSIDIAN GLASS + GLOWING RED GLYPH BORDER!
            pillRoot.setBackground(glassLayer);
            outerGlow.setColors(new int[] { 0x00D71921, 0xA8D71921, 0x00D71921 });
            shimmerLayer.setColors(new int[] { 0x24D71921, 0x06FFFFFF, 0x18D71921 });
            sheenLayer.setColors(new int[] { 0x36FFFFFF, 0x00FFFFFF });
            glassBody.setColors(new int[] { Color.argb(Math.max(225, alpha), 20, 22, 28), Color.argb(Math.max(232, alpha), 6, 7, 10) });
            glassBody.setStroke(dp(1.6f > 1f ? 2 : 1), Color.parseColor("#D71921"));
            if (mArtBg != null) mArtBg.setVisibility(curMode == Mode.MEDIA && mArtBg.getDrawable() != null ? View.VISIBLE : View.GONE);
        } else if (iphoneMode && glassLayer != null) {
            // PURE PITCH-BLACK iPHONE DYNAMIC ISLAND CAPSULE!
            pillRoot.setBackground(glassLayer);
            outerGlow.setColors(new int[] { 0x00000000, 0x00000000, 0x00000000 });
            shimmerLayer.setColors(new int[] { 0x00000000, 0x00000000, 0x00000000 });
            sheenLayer.setColors(new int[] { 0x16FFFFFF, 0x00FFFFFF });
            glassBody.setColors(new int[] { 0xFF000000, 0xFF000000 });
            glassBody.setStroke(dp(1), 0x33FFFFFF);
            if (mArtBg != null) mArtBg.setVisibility(View.GONE);
        } else if (glassLayer != null) {
            pillRoot.setBackground(glassLayer);
            if (mArtBg != null && curMode == Mode.MEDIA && mArtBg.getDrawable() != null) mArtBg.setVisibility(View.VISIBLE);
        }

        if (auraWave != null) {
            auraWave.setCornerRadiusPx(rad + dp(2));
            auraWave.setNeonTheme(neonTheme);
            if (nothingMode) {
                auraWave.setPalette(0xFFD71921, 0xFFFFFFFF, 0xFFFF4550);
            } else {
                auraWave.resetNeonPalette();
            }
            boolean showAura = !iphoneMode && (nothingMode ? (curMode == Mode.MEDIA || curMode == Mode.POPUP_NOTIF || curMode == Mode.SCREENSHOT) : (glow && (curMode == Mode.MEDIA || (neonTheme && curMode != Mode.HIDDEN && curMode != Mode.ALIGN))));
            auraWave.setVisibility(showAura ? View.VISIBLE : View.GONE);
        }

        // Apply authentic 5x7 LED dot-matrix typography when NOTHING mode is ON!
        DotMatrixTextView[] dotViews = { faceTitle, nKicker, nTitle, mKick, mTitle, cLbl, mapTitle, timerTitle, torchTitle, aiTitle, btTitle, chargeTitle, shotTitle };
        for (DotMatrixTextView dtv : dotViews) {
            if (dtv != null) dtv.setDotMode(nothingMode || nothing2Mode);
        }
        if (miniMapView != null) miniMapView.setNothingMode(nothingMode);
        if (torchSwitchView != null) torchSwitchView.setNothingMode(nothingMode);
        if (siriDropView != null) siriDropView.setNothingMode(nothingMode);
        if (earbudsView != null) earbudsView.setNothingMode(nothingMode);
        int baseBg;
        if (neonTheme && dark) {
            baseBg = 0xFF100A24;
        } else {
            try { baseBg = Color.parseColor(Prefs.getBgHex(ctx)); } catch (Throwable ignored) { baseBg = 0xFF06080D; }
        }
        int topBg = neonTheme && dark
                ? Color.argb(Math.min(248, alpha + 22), 34, 20, 68)
                : Color.argb(Math.min(250, alpha + 18), Math.min(255, Color.red(baseBg) + 28), Math.min(255, Color.green(baseBg) + 34), Math.min(255, Color.blue(baseBg) + 46));
        int botBg = Color.argb(alpha, Color.red(baseBg), Color.green(baseBg), Color.blue(baseBg));

        if (iphoneMode) {
            glassBody.setColors(new int[] { 0xFF000000, 0xFF000000 });
            glassBody.setStroke(dp(1), 0x38FFFFFF);
            sheenLayer.setColors(new int[] { 0x16FFFFFF, 0x00FFFFFF });
        } else if (nothingMode) {
            glassBody.setColors(new int[] { Color.argb(Math.max(225, alpha), 20, 22, 28), Color.argb(Math.max(232, alpha), 6, 7, 10) });
            glassBody.setStroke(dp(2), alignGuide ? Color.parseColor("#FFFFFF") : Color.parseColor("#D71921"));
            sheenLayer.setColors(new int[] { 0x36FFFFFF, 0x00FFFFFF });
        } else if (alignGuide) {
            glassBody.setColors(new int[] { topBg, botBg });
            glassBody.setStroke(dp(2), Color.parseColor("#5FE2FF"));
        } else if (dark) {
            glassBody.setColors(new int[] { topBg, botBg });
            glassBody.setStroke(dp(neonTheme ? 2 : 1), neonTheme ? 0xCC9C4DFF : (glow ? 0xCCFFFFFF : 0x44FFFFFF));
            sheenLayer.setColors(neonTheme
                    ? new int[] { 0x429C4DFF, 0x005FE2FF }
                    : new int[] { 0x48FFFFFF, 0x00FFFFFF });
        } else if (!nothingMode) {
            glassBody.setColors(new int[] { Color.argb(alpha, 255, 255, 255), Color.argb(Math.max(70, alpha - 14), 226, 236, 248) });
            glassBody.setStroke(dp(1), glow ? (neonTheme ? 0xCC9C4DFF : 0xBB5FE2FF) : 0x33000000);
            sheenLayer.setColors(new int[] { 0x6EFFFFFF, 0x00FFFFFF });
        }

        if (!glow || "off".equals(bs)) {
            outerGlow.setColors(new int[] { 0, 0, 0 });
        }

        // === BULLETPROOF RESPONSIVE AUTO-SCALING FOR ALL POP-UPS (NOTIF, MUSIC, CONTROLS) ===
        int pct = Math.max(60, Math.min(100, Prefs.getPopupWidthPct(ctx)));
        float availWidthDp = (screenWidthPx() * (pct / 100f)) / ctx.getResources().getDisplayMetrics().density;
        float wScale = Math.max(0.68f, Math.min(1.16f, pct / 96f));
        int hCustom = Prefs.getPopupHeightDp(ctx);
        float hScale = hCustom > 0 ? Math.max(0.62f, Math.min(1.22f, hCustom / 128f)) : 1.0f;
        float uiScale = Math.min(wScale, hScale);
        boolean shortMode = hCustom > 0 && hCustom <= 98;
        boolean ultraShort = hCustom > 0 && hCustom <= 80;

        int fg = dark ? Color.WHITE : Color.parseColor("#10141C");
        int muted = dark ? Color.parseColor("#C8CFE0") : Color.parseColor("#475160");

        // 1) Notification / Call Box Responsive Scale
        nKicker.setTextSize(TypedValue.COMPLEX_UNIT_SP, Math.max(7f, 9.5f * uiScale));
        nTitle.setTextColor(fg);
        nTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, Math.max(9.5f, Prefs.getTitleSp(ctx) * uiScale));
        nText.setTextColor(muted);
        nText.setTextSize(TypedValue.COMPLEX_UNIT_SP, Math.max(8f, Prefs.getSubSp(ctx) * uiScale));
        nText.setMaxLines(ultraShort ? 1 : 2);
        if (nAppIcon != null && nAppIcon.getLayoutParams() != null) {
            int icSz = dp(Math.round(Math.max(24, Math.min(46, 42 * uiScale))));
            nAppIcon.getLayoutParams().width = icSz;
            nAppIcon.getLayoutParams().height = icSz;
            nAppIcon.requestLayout();
        }
        int btnH = dp(Math.round(Math.max(22, Math.min(34, 31 * uiScale))));
        float btnSp = Math.max(8f, Math.min(11.5f, 10.5f * uiScale));
        if (nActsRow != null && nActsRow.getLayoutParams() instanceof LinearLayout.LayoutParams) {
            ((LinearLayout.LayoutParams) nActsRow.getLayoutParams()).topMargin = dp(ultraShort ? 3 : (shortMode ? 5 : 8));
        }
        if (nBtnOpen != null && nBtnOpen.getLayoutParams() != null) {
            nBtnOpen.getLayoutParams().height = btnH;
            nBtnOpen.setTextSize(TypedValue.COMPLEX_UNIT_SP, btnSp);
            nBtnOpen.setPadding(dp(4), 0, dp(4), 0);
        }
        if (nBtnClear != null && nBtnClear.getLayoutParams() != null) {
            nBtnClear.getLayoutParams().height = btnH;
            nBtnClear.setTextSize(TypedValue.COMPLEX_UNIT_SP, btnSp);
            nBtnClear.setPadding(dp(4), 0, dp(4), 0);
        }
        if (nBtnClose != null && nBtnClose.getLayoutParams() != null) {
            int cSz = dp(Math.round(Math.max(20, Math.min(32, 30 * uiScale))));
            nBtnClose.getLayoutParams().width = cSz;
            nBtnClose.getLayoutParams().height = cSz;
            nBtnClose.setPadding(0, 0, 0, 0);
        }

        // 2) Music Player Box Responsive Reflow (Play/Pause/Prev/Next NEVER clipped!)
        if (mTitle != null && mBtnRow != null) {
            boolean showSpec = !shortMode;
            boolean showTimes = !ultraShort;
            boolean showLyrics = Prefs.isShowLyrics(ctx) && availWidthDp >= 285f && !shortMode;
            boolean showSeek10 = Prefs.isMusicFf(ctx) && availWidthDp >= (showLyrics ? 345f : 265f);

            if (mSpectrum != null) {
                mSpectrum.setVisibility(showSpec ? View.VISIBLE : View.GONE);
                mSpectrum.setNeonTheme(neonTheme);
                LinearLayout.LayoutParams slp = (LinearLayout.LayoutParams) mSpectrum.getLayoutParams();
                if (slp != null) {
                    slp.height = dp(hCustom > 0 ? Math.max(12, Math.min(24, Math.round((hCustom - 92) * 0.45f))) : 22);
                    slp.bottomMargin = dp(shortMode ? 1 : 4);
                }
            }
            if (mLyricsCol != null) mLyricsCol.setVisibility(showLyrics ? View.VISIBLE : View.GONE);
            if (mLyricsDivider != null) mLyricsDivider.setVisibility(showLyrics ? View.VISIBLE : View.GONE);
            if (mMiniWave != null) mMiniWave.setNeonTheme(neonTheme);
            if (mTimeRow != null) mTimeRow.setVisibility(showTimes ? View.VISIBLE : View.GONE);
            if (mKick != null) mKick.setVisibility(ultraShort ? View.GONE : View.VISIBLE);
            if (mArtist != null) mArtist.setVisibility(ultraShort ? View.GONE : View.VISIBLE);

            if (mRw10 != null) mRw10.setVisibility(showSeek10 ? View.VISIBLE : View.GONE);
            if (mFf10 != null) mFf10.setVisibility(showSeek10 ? View.VISIBLE : View.GONE);
            if (mOpen != null) mOpen.setVisibility(availWidthDp >= 225f && !ultraShort ? View.VISIBLE : View.GONE);
            if (mLrcBtn != null) {
                mLrcBtn.setVisibility(availWidthDp >= 265f && !shortMode ? View.VISIBLE : View.GONE);
                mLrcBtn.setAlpha(Prefs.isShowLyrics(ctx) ? 1f : 0.48f);
            }

            // Album art thumbnail scales cleanly down to 28dp without pushing buttons off!
            if (mArtThumb != null && mArtThumb.getLayoutParams() instanceof LinearLayout.LayoutParams) {
                LinearLayout.LayoutParams at = (LinearLayout.LayoutParams) mArtThumb.getLayoutParams();
                int thumbDp = ultraShort ? 34 : (shortMode ? 44 : Math.round(Math.max(46, Math.min(68, 62 * uiScale))));
                at.width = dp(thumbDp);
                at.height = dp(thumbDp);
                at.setMarginEnd(dp(shortMode ? 6 : 9));
            }
            if (mKick != null) {
                mKick.setTextSize(TypedValue.COMPLEX_UNIT_SP, Math.max(6.8f, 8.2f * uiScale));
                mKick.setTextColor(neonTheme ? Color.parseColor("#FF7AE6") : Color.parseColor("#5FE2FF"));
            }
            mTitle.setTextColor(fg);
            mTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, ultraShort ? 10.5f : (shortMode ? 11.8f : Math.max(10.5f, 13.8f * Math.min(1.08f, wScale))));
            mArtist.setTextColor(muted);
            mArtist.setTextSize(TypedValue.COMPLEX_UNIT_SP, shortMode ? 9f : Math.max(8.5f, 10.5f * Math.min(1.05f, wScale)));
            if (mTimeCur != null) { mTimeCur.setTextColor(muted); mTimeCur.setTextSize(TypedValue.COMPLEX_UNIT_SP, Math.max(7f, 8.2f * uiScale)); }
            if (mTimeTot != null) { mTimeTot.setTextColor(muted); mTimeTot.setTextSize(TypedValue.COMPLEX_UNIT_SP, Math.max(7f, 8.2f * uiScale)); }
            if (mProgress != null && mProgress.getLayoutParams() instanceof LinearLayout.LayoutParams) {
                LinearLayout.LayoutParams pblp = (LinearLayout.LayoutParams) mProgress.getLayoutParams();
                pblp.height = dp(ultraShort ? 2 : (shortMode ? 3 : 4));
                pblp.topMargin = dp(ultraShort ? 2 : 4);
                pblp.bottomMargin = dp(showTimes ? 0 : (ultraShort ? 2 : 3));
            }
            if (mBtnRow != null && mBtnRow.getLayoutParams() != null) {
                mBtnRow.getLayoutParams().height = dp(ultraShort ? 24 : (shortMode ? 28 : Math.round(Math.max(28, Math.min(38, 34 * uiScale)))));
            }
            if (mClose != null && mClose.getLayoutParams() != null) {
                int mcSz = dp(ultraShort ? 20 : (shortMode ? 22 : 24));
                mClose.getLayoutParams().width = mcSz;
                mClose.getLayoutParams().height = mcSz;
            }
            float mBtnSp = ultraShort ? 8.5f : (shortMode ? 9.5f : Math.max(8.5f, Math.min(11.5f, 10.5f * uiScale)));
            TextView[] mBtnsArr = { mRw10, mPrev, mPlay, mNext, mFf10, mOpen };
            for (TextView tv : mBtnsArr) {
                if (tv != null) tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, mBtnSp);
            }
            if (mLyricsCol != null) {
                mLyricCurr.setTextColor(fg);
                mLyricCurr.setTextSize(TypedValue.COMPLEX_UNIT_SP, Math.max(8.5f, 10.5f * wScale));
                mLyricNext1.setTextColor(dark ? 0xBBFFFFFF : 0xAA334155);
                mLyricNext1.setTextSize(TypedValue.COMPLEX_UNIT_SP, Math.max(7.5f, 8.8f * wScale));
                mLyricNext2.setTextColor(dark ? 0x6EFFFFFF : 0x6E475569);
                mLyricNext2.setTextSize(TypedValue.COMPLEX_UNIT_SP, Math.max(7f, 8.2f * wScale));
            }
        }

        // 3) Quick Controls Box Responsive Scale (prevents tile clipping when user adjusts height/width)
        if (cTileRows[0] != null) {
            int tileH = hCustom > 0 ? Math.max(28, Math.min(56, (hCustom - 92) / 3)) : Math.round(Math.max(42, Math.min(56, 54 * wScale)));
            for (LinearLayout row : cTileRows) {
                if (row != null && row.getLayoutParams() instanceof LinearLayout.LayoutParams) {
                    LinearLayout.LayoutParams rlp = (LinearLayout.LayoutParams) row.getLayoutParams();
                    rlp.height = dp(tileH);
                    rlp.topMargin = dp(shortMode ? 3 : 5);
                }
            }
            if (cVolSeek != null && cVolSeek.getLayoutParams() instanceof LinearLayout.LayoutParams) {
                LinearLayout.LayoutParams slp = (LinearLayout.LayoutParams) cVolSeek.getLayoutParams();
                slp.height = dp(shortMode ? 20 : 26);
                slp.topMargin = dp(shortMode ? 3 : 6);
            }
            if (cRow3 != null && cRow3.getLayoutParams() instanceof LinearLayout.LayoutParams) {
                LinearLayout.LayoutParams r3lp = (LinearLayout.LayoutParams) cRow3.getLayoutParams();
                r3lp.height = dp(shortMode ? 26 : 32);
                r3lp.topMargin = dp(shortMode ? 3 : 5);
            }
        }

        // Apply crisp glossy Liquid Glass style to ALL pill action buttons
        TextView[] chips = { nBtnOpen, nBtnClear, nBtnClose, cMusicBtn, cOpenApp, cClose, mRw10, mPrev, mNext, mFf10, mOpen, mLrcBtn, mClose };
        for (TextView tv : chips) {
            if (tv == null) continue;
            GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                    nothingMode ? new int[] { 0xFF1F222A, 0xFF111318 }
                            : (neonTheme && dark ? new int[] { 0x429C4DFF, 0x225FE2FF }
                            : (dark ? new int[] { 0x3AFFFFFF, 0x1AFFFFFF } : new int[] { 0x28000000, 0x12000000 })));
            bg.setCornerRadius(dp(14));
            bg.setStroke(dp(1), nothingMode ? 0x66D71921 : (neonTheme ? 0x66C77DFF : (dark ? 0x45FFFFFF : 0x22000000)));
            tv.setBackground(bg);
            tv.setTextColor(fg);
        }
        // Special glowing circular ring for Play/Pause button (Red Glyph in NOTHING mode, Neon in Liquid!)
        if (mPlay != null) {
            GradientDrawable playRing = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                    nothingMode ? new int[] { 0xFFD71921, 0xFF8E0F15 } : new int[] { 0x559C4DFF, 0x44FF4FD8 });
            playRing.setCornerRadius(dp(24));
            playRing.setStroke(dp(2), nothingMode ? 0xFFFFFFFF : Color.parseColor("#5FE2FF"));
            mPlay.setBackground(playRing);
            mPlay.setTextColor(Color.WHITE);
        }
        if (mapBox != null) {
            mapTitle.setTextColor(fg);
            mapSub.setTextColor(muted);
            if (mapOpenBtn != null) {
                GradientDrawable moBg = new GradientDrawable();
                moBg.setCornerRadius(dp(14));
                moBg.setColor(nothingMode ? 0xFFD71921 : 0x33FFFFFF);
                moBg.setStroke(dp(1), nothingMode ? 0x88FFFFFF : 0x45FFFFFF);
                mapOpenBtn.setBackground(moBg);
                mapOpenBtn.setTextColor(Color.WHITE);
            }
            if (miniMapView != null && miniMapView.getLayoutParams() instanceof LinearLayout.LayoutParams) {
                int ms = dp(ultraShort ? 48 : (shortMode ? 62 : Math.round(Math.max(66, Math.min(92, 82 * wScale)))));
                miniMapView.getLayoutParams().width = ms;
                miniMapView.getLayoutParams().height = ms;
            }
        }
        if (timerBox != null) {
            timerTitle.setTextColor(fg);
            timerSub.setTextColor(muted);
            if (timerStartBtn != null) {
                GradientDrawable tsBg = new GradientDrawable();
                tsBg.setCornerRadius(dp(14));
                tsBg.setColor(nothingMode ? Color.parseColor("#D71921") : Color.parseColor("#FF9F0A"));
                timerStartBtn.setBackground(tsBg);
                timerStartBtn.setTextColor(nothingMode ? Color.WHITE : Color.BLACK);
            }
            if (timerClose != null) {
                GradientDrawable tcBg = new GradientDrawable();
                tcBg.setCornerRadius(dp(14));
                tcBg.setColor(nothingMode ? 0xFF1F222A : 0x33FFFFFF);
                timerClose.setBackground(tcBg);
                timerClose.setTextColor(Color.WHITE);
            }
            updateTimerUi();
        }
        if (aiBox != null) {
            aiTitle.setTextColor(fg);
            aiSub.setTextColor(nothingMode ? Color.parseColor("#FF4550") : (iphoneMode ? 0xFF9AC8FF : muted));
            if (aiCloseBtn != null) {
                GradientDrawable acBg = new GradientDrawable();
                acBg.setCornerRadius(dp(14));
                acBg.setColor(nothingMode ? 0xFF1F222A : 0x2EFFFFFF);
                acBg.setStroke(dp(1), nothingMode ? 0x55D71921 : 0x33FFFFFF);
                aiCloseBtn.setBackground(acBg);
                aiCloseBtn.setTextColor(Color.WHITE);
            }
        }
        if (btBox != null) {
            btTitle.setTextColor(fg);
            btSub.setTextColor(nothingMode ? Color.parseColor("#FF4550") : Color.parseColor("#52A8FF"));
        }
        if (chargeBox != null) {
            chargeTitle.setTextColor(fg);
            chargeSub.setTextColor(nothingMode ? Color.parseColor("#FF4550") : Color.parseColor("#38D96C"));
        }
        if (shotBox != null) {
            shotTitle.setTextColor(fg);
            GradientDrawable sb = new GradientDrawable();
            sb.setCornerRadius(dp(14));
            sb.setColor(nothingMode ? 0xFF1F222A : 0x3352A8FF);
            if (nothingMode) sb.setStroke(dp(1), 0x88FFFFFF);
            shotShareBtn.setBackground(sb);
            shotShareBtn.setTextColor(Color.WHITE);
            GradientDrawable db = new GradientDrawable();
            db.setCornerRadius(dp(14));
            db.setColor(Color.parseColor("#D71921"));
            shotDelBtn.setBackground(db);
            shotDelBtn.setTextColor(Color.WHITE);
        }
        if (torchBox != null) {
            torchTitle.setTextColor(fg);
            torchSub.setTextColor(muted);
            if (torchToggleBtn != null) {
                GradientDrawable tbBg = new GradientDrawable();
                tbBg.setCornerRadius(dp(16));
                tbBg.setColor(torchOn ? Color.parseColor("#D71921") : (nothingMode ? 0xFF1F222A : 0x33FFFFFF));
                if (nothingMode && !torchOn) tbBg.setStroke(dp(1), 0x66FFFFFF);
                torchToggleBtn.setBackground(tbBg);
                torchToggleBtn.setTextColor(Color.WHITE);
            }
            if (torchCloseBtn != null) {
                GradientDrawable txBg = new GradientDrawable();
                txBg.setCornerRadius(dp(14));
                txBg.setColor(nothingMode ? 0xFF1F222A : 0x2EFFFFFF);
                torchCloseBtn.setBackground(txBg);
                torchCloseBtn.setTextColor(Color.WHITE);
            }
        }
        // Razor-sharp Quick Controls icon tinting & sizing (Obsidian Smoked Glass + Red Glyph active!)
        int tileIconSz = dp(shortMode ? 18 : 22);
        for (int i = 0; i < tileIconViews.size(); i++) {
            ImageView iv = tileIconViews.get(i);
            TextView tv = i < tileLabelViews.size() ? tileLabelViews.get(i) : null;
            FrameLayout tf = i < tileFrames.size() ? tileFrames.get(i) : null;
            boolean isActiveTile = (tf == tileTorch && torchOn);
            if (iv != null) {
                if (iv.getLayoutParams() != null) {
                    iv.getLayoutParams().width = tileIconSz;
                    iv.getLayoutParams().height = tileIconSz;
                }
                iv.setColorFilter(Color.WHITE);
            }
            if (tv != null) {
                tv.setTextColor(Color.WHITE);
                tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, shortMode ? 7.8f : 9f);
            }
            if (tf != null) {
                if (nothingMode) {
                    GradientDrawable nt = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                            isActiveTile ? new int[] { 0xFFD71921, 0xFF8C0E14 } : new int[] { 0xFF1B1D24, 0xFF0E1014 });
                    nt.setCornerRadius(dp(16));
                    nt.setStroke(dp(1), isActiveTile ? 0xFFFFFFFF : 0x38FFFFFF);
                    tf.setBackground(nt);
                } else if (iphoneMode) {
                    GradientDrawable it = new GradientDrawable();
                    it.setCornerRadius(dp(16));
                    it.setColor(isActiveTile ? Color.parseColor("#FF9F0A") : 0xFF1C1C1E);
                    it.setStroke(dp(1), isActiveTile ? 0x88FFFFFF : 0x24FFFFFF);
                    tf.setBackground(it);
                } else {
                    tf.setBackgroundResource(isActiveTile ? R.drawable.lg_tile_active_bg : R.drawable.lg_tile_bg);
                }
            }
        }
        if (nothingMode) {
            if (nKicker != null) nKicker.setTextColor(Color.parseColor("#D71921"));
            if (cLbl != null) cLbl.setTextColor(Color.parseColor("#D71921"));
            if (mKick != null) mKick.setTextColor(Color.parseColor("#D71921"));
            if (mPlay != null) {
                GradientDrawable np = new GradientDrawable();
                np.setCornerRadius(dp(24));
                np.setColor(Color.parseColor("#111111"));
                np.setStroke(dp(2), Color.parseColor("#D71921"));
                mPlay.setBackground(np);
                mPlay.setTextColor(Color.WHITE);
            }
        } else if (iphoneMode) {
            if (mPlay != null) {
                GradientDrawable ip = new GradientDrawable();
                ip.setCornerRadius(dp(24));
                ip.setColor(Color.WHITE);
                mPlay.setBackground(ip);
                mPlay.setTextColor(Color.BLACK);
            }
            if (mSpectrum != null) mSpectrum.setPalette(Color.WHITE, 0xFFCCCCCC, 0xFF999999);
        }
        if (isCallPopup) applyCallButtonColors();
        if (contentScroll != null) contentScroll.post(this::updateScrollHint);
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
            if (outerGlow == null || !Prefs.isGlyphEnabled(ctx) || Prefs.isIphoneMode(ctx) || Prefs.isNothingMode(ctx) || Prefs.isNothing2Mode(ctx)) return;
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
            } else if ("neon_liquid".equals(bs)) {
                // Electric purple -> cyan -> magenta flowing liquid glass wave across ALL pop-ups!
                float beat = (float) Math.pow(0.5f + 0.5f * Math.sin(shimmerPhase * Math.PI * 4.0), 1.5);
                int nAl = Math.round(135 + 115 * beat);
                int cP = Color.argb(nAl, 156, 77, 255);   // Violet #9C4DFF
                int cC = Color.argb(nAl, 95, 226, 255);   // Cyan #5FE2FF
                int cM = Color.argb(nAl, 255, 79, 216);   // Pink #FF4FD8
                outerGlow.setColors(wave > 0.66f ? new int[] {cP, cC, cM} : (wave > 0.33f ? new int[] {cC, cM, cP} : new int[] {cM, cP, cC}));
                if (shimmerLayer != null) {
                    int ms = Math.round(30 + 48 * beat);
                    shimmerLayer.setColors(wave > 0.5f
                            ? new int[] { Color.argb(ms, 156, 77, 255), Color.argb(ms/2, 95, 226, 255), Color.argb(ms, 255, 79, 216) }
                            : new int[] { Color.argb(ms, 95, 226, 255), Color.argb(ms/2, 255, 79, 216), Color.argb(ms, 156, 77, 255) });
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
                    showTorchAnimPopup(torchOn);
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
