package com.nothinglite.dynamicbar;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.appwidget.AppWidgetManager;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.location.Location;
import android.location.LocationManager;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.media.MediaRecorder;
import android.media.session.MediaController;
import android.media.session.PlaybackState;
import android.net.TrafficStats;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.provider.Settings;
import android.view.KeyEvent;
import android.webkit.JavascriptInterface;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.util.Base64;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public class MainActivity extends Activity {

    private WebView webView;
    private boolean torchOn = false;
    private MediaRecorder recorder;
    private MediaPlayer player;
    private boolean isRecording = false;
    private long lastNetBytes = -1L;
    private long lastNetMs = 0L;
    private String lastNetText = "0 KB/s";
    private boolean pendingInstallAfterPerm = false;
    private boolean isDownloadingUpdate = false;

    @SuppressLint("SetJavaScriptEnabled")
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        webView = new WebView(this);
        WebSettings ws = webView.getSettings();
        ws.setJavaScriptEnabled(true);
        ws.setDomStorageEnabled(true);
        ws.setAllowFileAccess(true);
        ws.setUseWideViewPort(true);
        ws.setLoadWithOverviewMode(true);
        ws.setTextZoom(100);

        webView.setBackgroundColor(0xFF050505);
        webView.setOverScrollMode(android.view.View.OVER_SCROLL_NEVER);
        webView.setWebViewClient(new WebViewClient());
        webView.addJavascriptInterface(new NativeBridge(), "AndroidBridge");
        webView.loadUrl("file:///android_asset/index.html");
        FrameLayout rootFrame = new FrameLayout(this);
        rootFrame.addView(webView, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));
        setContentView(rootFrame);

        // Reflection-safe Google AdMob SDK bootstrap (auto-active in Gradle/GitHub Actions builds!)
        try {
            Class<?> adCls = Class.forName("com.nothinglite.dynamicbar.AdManager");
            adCls.getMethod("init", Activity.class, FrameLayout.class).invoke(null, this, rootFrame);
        } catch (Throwable ignored) {}

        // Anonymous daily active user / install counter (zero PII, background thread)
        UsageCounter.ping(this);
        syncProLicenseSilently();

        if (Build.VERSION.SDK_INT >= 33) {
            if (checkSelfPermission("android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 101);
            }
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (pendingInstallAfterPerm) {
            if (Build.VERSION.SDK_INT < 26 || getPackageManager().canRequestPackageInstalls()) {
                pendingInstallAfterPerm = false;
                launchApkInstaller();
            }
        }
        if (webView != null) {
            webView.evaluateJavascript("window.syncNativeStatus && window.syncNativeStatus();", null);
        }
        try {
            Class<?> adCls = Class.forName("com.nothinglite.dynamicbar.AdManager");
            adCls.getMethod("onResume", Activity.class).invoke(null, this);
        } catch (Throwable ignored) {}
        UsageCounter.ping(this);
        syncProLicenseSilently();
    }

    private void syncProLicenseSilently() {
        ProManager.syncAsync(this, json -> {
            if (ProManager.isPro(MainActivity.this)) {
                try {
                    Class<?> adCls = Class.forName("com.nothinglite.dynamicbar.AdManager");
                    adCls.getMethod("hideAllAds").invoke(null);
                } catch (Throwable ignored) {}
            }
            evalJs("window.onProStatus && window.onProStatus(" + json + ");");
        });
    }

    @Override
    protected void onPause() {
        try {
            Class<?> adCls = Class.forName("com.nothinglite.dynamicbar.AdManager");
            adCls.getMethod("onPause").invoke(null);
        } catch (Throwable ignored) {}
        super.onPause();
    }

    private String getInstalledVersionName() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (Throwable ignored) {
            return "3.1";
        }
    }

    private void launchApkInstaller() {
        File apk = ApkFileProvider.getUpdateApkFile(this);
        if (!apk.exists()) {
            evalJs("window.onUpdateProgress && window.onUpdateProgress(0, 'APK file nahi mili', true);");
            return;
        }
        if (Build.VERSION.SDK_INT >= 26 && !getPackageManager().canRequestPackageInstalls()) {
            pendingInstallAfterPerm = true;
            try {
                Intent p = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:" + getPackageName()));
                startActivity(p);
                Toast.makeText(this, "Update install karne ke liye 'Allow from this source' ON karo", Toast.LENGTH_LONG).show();
                evalJs("window.onUpdateProgress && window.onUpdateProgress(100, 'Permission allow karke wapas aao', false);");
            } catch (Throwable e) {
                evalJs("window.onUpdateProgress && window.onUpdateProgress(0, 'Settings open nahi hui', true);");
            }
            return;
        }
        try {
            Intent install = new Intent(Intent.ACTION_VIEW);
            install.setDataAndType(ApkFileProvider.getUpdateApkUri(), "application/vnd.android.package-archive");
            install.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(install);
            evalJs("window.onUpdateProgress && window.onUpdateProgress(100, 'Installer open ho gaya!', false);");
        } catch (Throwable e) {
            String msg = String.valueOf(e.getMessage()).replace("\"", "'");
            evalJs("window.onUpdateProgress && window.onUpdateProgress(0, 'Install error: " + msg + "', true);");
        }
    }

    @Override
    protected void onDestroy() {
        try {
            Class<?> adCls = Class.forName("com.nothinglite.dynamicbar.AdManager");
            adCls.getMethod("onDestroy").invoke(null);
        } catch (Throwable ignored) {}
        stopRecInternal();
        if (player != null) { try { player.release(); } catch (Throwable ignored) {} player = null; }
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        if (webView != null && webView.canGoBack()) webView.goBack();
        else super.onBackPressed();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] perms, int[] results) {
        super.onRequestPermissionsResult(requestCode, perms, results);
        if (requestCode == 201 && results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) {
            fetchWeatherByLocationAsync();
            if (Build.VERSION.SDK_INT >= 29
                    && checkSelfPermission("android.permission.ACCESS_BACKGROUND_LOCATION") != PackageManager.PERMISSION_GRANTED) {
                Toast.makeText(this, "Anytime weather ke liye 'Location Always' button dabao → Allow all the time", Toast.LENGTH_LONG).show();
            }
        }
        if (requestCode == 203 && results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) {
            Toast.makeText(this, "Real Call Answer/Decline ON ✓", Toast.LENGTH_SHORT).show();
        }
        if (requestCode == 204 && results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) {
            Toast.makeText(this, "Anytime Background Weather Location ON ✓", Toast.LENGTH_SHORT).show();
        }
        if (requestCode == 205 && results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) {
            Toast.makeText(this, "Screenshot Action Bar ON ✓", Toast.LENGTH_SHORT).show();
        }
        if (webView != null) {
            webView.evaluateJavascript("window.syncNativeStatus && window.syncNativeStatus();", null);
        }
    }

    private File getRecDir() {
        File dir = new File(getExternalFilesDir(null), "Recordings");
        if (!dir.exists()) dir.mkdirs();
        return dir;
    }

    private void stopRecInternal() {
        if (recorder != null) {
            try { recorder.stop(); } catch (Throwable ignored) {}
            try { recorder.release(); } catch (Throwable ignored) {}
            recorder = null;
        }
        isRecording = false;
    }

    public void onAdStatusChanged(String status) {
        if (status == null) return;
        String safe = status.replace("\\", "\\\\").replace("'", "\\'");
        evalJs("window.onAdStatus && window.onAdStatus('" + safe + "');");
    }

    private void evalJs(String js) {
        runOnUiThread(() -> {
            if (webView != null) webView.evaluateJavascript(js, null);
        });
    }

    private void fetchWeatherByLocationAsync() {
        new Thread(() -> {
            try {
                LocationManager lm = (LocationManager) getSystemService(LOCATION_SERVICE);
                Location best = null;
                if (lm != null && (checkSelfPermission("android.permission.ACCESS_COARSE_LOCATION") == PackageManager.PERMISSION_GRANTED
                        || checkSelfPermission("android.permission.ACCESS_FINE_LOCATION") == PackageManager.PERMISSION_GRANTED)) {
                    for (String prov : lm.getProviders(true)) {
                        Location l = lm.getLastKnownLocation(prov);
                        if (l != null && (best == null || l.getTime() > best.getTime())) best = l;
                    }
                }
                if (best != null) {
                    String city = Prefs.get(this).getString(Prefs.KEY_CITY, "Current Location");
                    JSONObject w = RealDataFetcher.fetchWeather(best.getLatitude(), best.getLongitude(), city);
                    Prefs.get(this).edit()
                            .putString(Prefs.KEY_LAT, String.valueOf(best.getLatitude()))
                            .putString(Prefs.KEY_LON, String.valueOf(best.getLongitude()))
                            .putString(Prefs.KEY_WEATHER_JSON, w.toString())
                            .apply();
                    DynamicWidgetProvider.refreshAll(this);
                    evalJs("window.onWeatherData && window.onWeatherData(" + w.toString() + ");");
                } else {
                    String latS = Prefs.get(this).getString(Prefs.KEY_LAT, "");
                    String lonS = Prefs.get(this).getString(Prefs.KEY_LON, "");
                    if (!latS.isEmpty() && !lonS.isEmpty()) {
                        JSONObject w = RealDataFetcher.fetchWeather(
                                Double.parseDouble(latS), Double.parseDouble(lonS),
                                Prefs.get(this).getString(Prefs.KEY_CITY, "Saved City"));
                        Prefs.get(this).edit().putString(Prefs.KEY_WEATHER_JSON, w.toString()).apply();
                        evalJs("window.onWeatherData && window.onWeatherData(" + w.toString() + ");");
                    } else {
                        evalJs("window.onWeatherData && window.onWeatherData({\"ok\":false,\"error\":\"Location abhi available nahi hai. Shehar ka naam search karo.\"});");
                    }
                }
            } catch (Throwable e) {
                String msg = String.valueOf(e.getMessage()).replace("\"", "'");
                evalJs("window.onWeatherData && window.onWeatherData({\"ok\":false,\"error\":\"" + msg + "\"});");
            }
        }).start();
    }

    private boolean isNotifAccessEnabled() {
        String flat = Settings.Secure.getString(getContentResolver(), "enabled_notification_listeners");
        return flat != null && flat.contains(getPackageName());
    }

    public class NativeBridge {

        @JavascriptInterface
        public String getBatteryJson() { return DynamicWidgetProvider.getBatteryDetails(MainActivity.this).toString(); }

        @JavascriptInterface
        public boolean canDrawOverlay() { return Settings.canDrawOverlays(MainActivity.this); }

        @JavascriptInterface
        public boolean isOverlayRunning() { return DynamicOverlayService.isRunning || DynamicAccessibilityService.isConnected; }

        @JavascriptInterface
        public boolean isA11yConnected() { return DynamicAccessibilityService.isConnected; }

        @JavascriptInterface
        public void openAccessibilitySettings() {
            runOnUiThread(() -> {
                try {
                    startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
                    Toast.makeText(MainActivity.this, "Installed apps → Nothing Dynamic Bar Overlay → ON", Toast.LENGTH_LONG).show();
                } catch (Throwable e) {
                    Toast.makeText(MainActivity.this, "Settings → Accessibility kholo", Toast.LENGTH_LONG).show();
                }
            });
        }

        @JavascriptInterface
        public boolean hasNotifAccess() { return isNotifAccessEnabled(); }

        @JavascriptInterface
        public boolean hasLocationPerm() {
            return checkSelfPermission("android.permission.ACCESS_COARSE_LOCATION") == PackageManager.PERMISSION_GRANTED
                    || checkSelfPermission("android.permission.ACCESS_FINE_LOCATION") == PackageManager.PERMISSION_GRANTED;
        }

        @JavascriptInterface
        public boolean hasBgLocationPerm() {
            if (Build.VERSION.SDK_INT < 29) return hasLocationPerm();
            return checkSelfPermission("android.permission.ACCESS_BACKGROUND_LOCATION") == PackageManager.PERMISSION_GRANTED;
        }

        @JavascriptInterface
        public boolean hasCallPerm() {
            return checkSelfPermission("android.permission.ANSWER_PHONE_CALLS") == PackageManager.PERMISSION_GRANTED;
        }

        @JavascriptInterface
        public void requestCallPerm() {
            runOnUiThread(() -> {
                if (Build.VERSION.SDK_INT >= 26) {
                    requestPermissions(new String[]{
                            "android.permission.ANSWER_PHONE_CALLS",
                            "android.permission.READ_PHONE_STATE"
                    }, 203);
                }
            });
        }

        @JavascriptInterface
        public void requestAlwaysLocationPerm() {
            runOnUiThread(() -> {
                if (!hasLocationPerm()) {
                    requestPermissions(new String[]{
                            "android.permission.ACCESS_COARSE_LOCATION",
                            "android.permission.ACCESS_FINE_LOCATION"
                    }, 201);
                    return;
                }
                if (Build.VERSION.SDK_INT >= 29 && !hasBgLocationPerm()) {
                    try {
                        requestPermissions(new String[]{"android.permission.ACCESS_BACKGROUND_LOCATION"}, 204);
                    } catch (Throwable e) {
                        Intent si = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.parse("package:" + getPackageName()));
                        startActivity(si);
                        Toast.makeText(MainActivity.this, "Permissions → Location → Allow all the time", Toast.LENGTH_LONG).show();
                    }
                } else {
                    fetchWeatherByLocationAsync();
                    Toast.makeText(MainActivity.this, "Weather location updated ✓", Toast.LENGTH_SHORT).show();
                }
            });
        }

        @JavascriptInterface
        public boolean hasMicPerm() {
            return checkSelfPermission("android.permission.RECORD_AUDIO") == PackageManager.PERMISSION_GRANTED;
        }

        @JavascriptInterface
        public void requestOverlayPermission() {
            runOnUiThread(() -> {
                try {
                    startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName())));
                } catch (Throwable e) {
                    Toast.makeText(MainActivity.this, "Settings → Display over other apps allow karo", Toast.LENGTH_LONG).show();
                }
            });
        }

        @JavascriptInterface
        public void openNotifSettings() {
            runOnUiThread(() -> {
                try { startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)); }
                catch (Throwable e) { Toast.makeText(MainActivity.this, "Settings → Notification Access kholo", Toast.LENGTH_LONG).show(); }
            });
        }

        @JavascriptInterface
        public void startOverlay() {
            runOnUiThread(() -> {
                if (!Settings.canDrawOverlays(MainActivity.this)) {
                    requestOverlayPermission();
                    Toast.makeText(MainActivity.this, "Pehle 'Display over other apps' allow karo", Toast.LENGTH_LONG).show();
                    return;
                }
                Intent svc = new Intent(MainActivity.this, DynamicOverlayService.class);
                try {
                    if (Build.VERSION.SDK_INT >= 26) startForegroundService(svc);
                    else startService(svc);
                    Toast.makeText(MainActivity.this, "Floating Dynamic Bar ON", Toast.LENGTH_SHORT).show();
                } catch (Throwable e) {
                    Toast.makeText(MainActivity.this, "Error: " + e.getMessage(), Toast.LENGTH_SHORT).show();
                }
            });
        }

        @JavascriptInterface
        public void stopOverlay() {
            runOnUiThread(() -> {
                Intent svc = new Intent(MainActivity.this, DynamicOverlayService.class);
                svc.setAction(DynamicOverlayService.ACTION_STOP);
                startService(svc);
            });
        }

        @JavascriptInterface
        public void updateOverlayStyle(int widthDp, int heightDp, int radiusDp, int topDp, boolean darkPill, boolean glyph) {
            updateOverlayStyleV3(widthDp, heightDp, radiusDp, topDp, darkPill, glyph, Prefs.isHideIdle(MainActivity.this), Prefs.getAutoHideSec(MainActivity.this), Prefs.isLockBarEnabled(MainActivity.this));
        }

        @JavascriptInterface
        public void updateOverlayStyleV3(int widthDp, int heightDp, int radiusDp, int topDp, boolean darkPill, boolean glyph, boolean hideIdle, int autoHideSec, boolean lockBar) {
            updateOverlayStyleV4(widthDp, heightDp, radiusDp, topDp, 0, 96, darkPill, glyph, hideIdle, autoHideSec, lockBar);
        }

        @JavascriptInterface
        public void updateOverlayStyleV4(int widthDp, int heightDp, int radiusDp, int topDp, int xDp, int popupWidthPct, boolean darkPill, boolean glyph, boolean hideIdle, int autoHideSec, boolean lockBar) {
            updateOverlayStyleV5(widthDp, heightDp, radiusDp, topDp, xDp, popupWidthPct, darkPill, glyph, hideIdle, autoHideSec, lockBar,
                    Prefs.getBgHex(MainActivity.this), Prefs.getBorderStyle(MainActivity.this), Prefs.getNotifStyle(MainActivity.this),
                    Prefs.isShowLandscape(MainActivity.this), Prefs.isSwipeDismiss(MainActivity.this), Prefs.isHideSensitive(MainActivity.this),
                    Prefs.isMusicFf(MainActivity.this), Prefs.isSysRinger(MainActivity.this), Prefs.isBtPopup(MainActivity.this),
                    Prefs.isChargeAnim(MainActivity.this), Prefs.getTitleSp(MainActivity.this), Prefs.getSubSp(MainActivity.this));
        }

        @JavascriptInterface
        public String getPopupStudioJson() {
            try {
                JSONObject o = new JSONObject();
                o.put("pos", Prefs.getPopupPos(MainActivity.this));
                o.put("anim", Prefs.getPopupAnim(MainActivity.this));
                o.put("dropDp", Prefs.getPopupDropDp(MainActivity.this));
                o.put("xDp", Prefs.getPopupXdp(MainActivity.this));
                o.put("widthPct", Prefs.getPopupWidthPct(MainActivity.this));
                o.put("heightDp", Prefs.getPopupHeightDp(MainActivity.this));
                o.put("radiusDp", Prefs.getPopupRadiusDp(MainActivity.this));
                o.put("sec", Prefs.getAutoHideSec(MainActivity.this));
                o.put("idleGlowPct", Prefs.getIdleGlowPct(MainActivity.this));
                o.put("glassOpacityPct", Prefs.getGlassOpacityPct(MainActivity.this));
                return o.toString();
            } catch (Throwable ignored) { return "{}"; }
        }

        @JavascriptInterface
        public void savePopupStudioV2(String pos, String anim, int dropDp, int xDp, int widthPct, int heightDp, int radiusDp, int sec, int idleGlowPct, int glassOpacityPct, boolean previewNow) {
            Prefs.get(MainActivity.this).edit()
                    .putString(Prefs.KEY_POPUP_POS, pos == null ? "top" : pos)
                    .putString(Prefs.KEY_POPUP_ANIM, anim == null ? "iphone_island" : anim)
                    .putInt(Prefs.KEY_POPUP_DROP_DP, Math.max(0, Math.min(520, dropDp)))
                    .putInt(Prefs.KEY_POPUP_X_DP, Math.max(-60, Math.min(60, xDp)))
                    .putInt(Prefs.KEY_POPUP_WIDTH, Math.max(60, Math.min(100, widthPct)))
                    .putInt(Prefs.KEY_POPUP_HEIGHT_DP, heightDp <= 0 ? 0 : Math.max(64, Math.min(220, heightDp)))
                    .putInt(Prefs.KEY_POPUP_RADIUS_DP, Math.max(8, Math.min(44, radiusDp)))
                    .putInt(Prefs.KEY_AUTO_HIDE_SEC, Math.max(2, Math.min(10, sec)))
                    .putInt(Prefs.KEY_IDLE_GLOW_PCT, Math.max(0, Math.min(100, idleGlowPct)))
                    .putInt(Prefs.KEY_GLASS_OPACITY_PCT, Math.max(35, Math.min(95, glassOpacityPct)))
                    .apply();
            DynamicNotchController ctrl = DynamicNotchController.active;
            if (ctrl != null) {
                if (previewNow) {
                    ctrl.updatePopupLivePreview(
                            (anim == null ? "iphone_island" : anim.replace("_", " ").toUpperCase()),
                            "Pos: " + (pos == null ? "top" : pos.toUpperCase()) + " · W:" + widthPct + "% · H:" + (heightDp <= 0 ? "Auto" : heightDp + "dp"));
                } else {
                    ctrl.applyInstantStyle(false);
                }
            }
        }

        @JavascriptInterface
        public void savePopupStudio(String pos, String anim, int dropDp, int xDp, int widthPct, int radiusDp, int sec, boolean previewNow) {
            savePopupStudioV2(pos, anim, dropDp, xDp, widthPct, Prefs.getPopupHeightDp(MainActivity.this), radiusDp, sec,
                    Prefs.getIdleGlowPct(MainActivity.this), Prefs.getGlassOpacityPct(MainActivity.this), previewNow);
        }

        @JavascriptInterface
        public void setIdleGlowPct(int pct) {
            Prefs.get(MainActivity.this).edit().putInt(Prefs.KEY_IDLE_GLOW_PCT, Math.max(0, Math.min(100, pct))).apply();
            if (DynamicNotchController.active != null) DynamicNotchController.active.applyInstantStyle(false);
        }

        @JavascriptInterface
        public void setGlassOpacityPct(int pct) {
            Prefs.get(MainActivity.this).edit().putInt(Prefs.KEY_GLASS_OPACITY_PCT, Math.max(35, Math.min(95, pct))).apply();
            if (DynamicNotchController.active != null) DynamicNotchController.active.applyInstantStyle(false);
        }

        @JavascriptInterface
        public void updateOverlayStyleV6(
                int widthDp, int heightDp, int radiusDp, int topDp, int xDp, int popupWidthPct, int popupDropDp,
                boolean darkPill, boolean glyph, boolean hideIdle, int autoHideSec, boolean lockBar, boolean faceUnlockAnim,
                String bgHex, String borderStyle, String notifStyle,
                boolean landscape, boolean swipeDismiss, boolean hideSensitive,
                boolean musicFf, boolean sysRinger, boolean btPopup, boolean chargeAnim,
                int titleSp, int subSp) {
            // DO NOT clobber Pop-up Studio's saved width/drop/radius/height!
            Prefs.get(MainActivity.this).edit()
                    .putBoolean(Prefs.KEY_FACE_UNLOCK_ANIM, faceUnlockAnim)
                    .apply();
            updateOverlayStyleV5(widthDp, heightDp, Prefs.getRadiusDp(MainActivity.this), topDp, xDp, Prefs.getPopupWidthPct(MainActivity.this),
                    darkPill, glyph, hideIdle, autoHideSec, lockBar, bgHex, borderStyle, notifStyle,
                    landscape, swipeDismiss, hideSensitive, musicFf, sysRinger, btPopup, chargeAnim, titleSp, subSp);
        }

        @JavascriptInterface
        public void testFaceUnlock() {
            previewAnimStyle(Prefs.getUnlockStyle(MainActivity.this));
        }

        @JavascriptInterface
        public void testWrongFace() {
            if (DynamicNotchController.active != null) {
                DynamicNotchController.active.showWrongFaceAnim();
            } else {
                Toast.makeText(MainActivity.this, "Pehle Dynamic Bar ON karo", Toast.LENGTH_SHORT).show();
            }
        }

        @JavascriptInterface
        public void setUnlockStyle(String style) {
            Prefs.get(MainActivity.this).edit().putString(Prefs.KEY_UNLOCK_STYLE, style == null ? "rgb_ring" : style).apply();
        }

        @JavascriptInterface
        public void setLockStyle(String style) {
            Prefs.get(MainActivity.this).edit().putString(Prefs.KEY_LOCK_STYLE, style == null ? "lock_glow" : style).apply();
        }

        @JavascriptInterface
        public String getUnlockStyle() { return Prefs.getUnlockStyle(MainActivity.this); }

        @JavascriptInterface
        public String getLockStyle() { return Prefs.getLockStyle(MainActivity.this); }

        @JavascriptInterface
        public void previewAnimStyle(String style) {
            runOnUiThread(() -> {
                if (DynamicNotchController.active != null) {
                    DynamicNotchController.active.showUnlockStyle(style);
                } else {
                    Intent i = new Intent(MainActivity.this, LockBarActivity.class);
                    i.putExtra("mode", "face_scan");
                    i.putExtra("style", style);
                    startActivity(i);
                }
            });
        }

        @JavascriptInterface
        public void updateOverlayStyleV5(
                int widthDp, int heightDp, int radiusDp, int topDp, int xDp, int popupWidthPct,
                boolean darkPill, boolean glyph, boolean hideIdle, int autoHideSec, boolean lockBar,
                String bgHex, String borderStyle, String notifStyle,
                boolean landscape, boolean swipeDismiss, boolean hideSensitive,
                boolean musicFf, boolean sysRinger, boolean btPopup, boolean chargeAnim,
                int titleSp, int subSp) {
            Prefs.get(MainActivity.this).edit()
                    .putInt(Prefs.KEY_WIDTH, Math.max(40, Math.min(340, widthDp)))
                    .putInt(Prefs.KEY_HEIGHT, Math.max(20, Math.min(68, heightDp)))
                    .putInt(Prefs.KEY_RADIUS, Math.max(8, Math.min(44, radiusDp)))
                    .putInt(Prefs.KEY_TOP_OFFSET, Math.max(-20, Math.min(50, topDp)))
                    .putInt(Prefs.KEY_X_OFFSET, Math.max(-60, Math.min(60, xDp)))
                    .putInt(Prefs.KEY_POPUP_WIDTH, Math.max(70, Math.min(100, popupWidthPct)))
                    .putBoolean(Prefs.KEY_DARK_PILL, darkPill)
                    .putBoolean(Prefs.KEY_GLYPH, glyph)
                    .putBoolean(Prefs.KEY_HIDE_IDLE, hideIdle)
                    .putInt(Prefs.KEY_AUTO_HIDE_SEC, Math.max(2, Math.min(10, autoHideSec)))
                    .putBoolean(Prefs.KEY_LOCK_BAR, lockBar)
                    .putString(Prefs.KEY_BG_COLOR, bgHex == null || bgHex.isEmpty() ? "#06080D" : bgHex)
                    .putString(Prefs.KEY_BORDER_STYLE, borderStyle == null ? "liquid" : borderStyle)
                    .putString(Prefs.KEY_NOTIF_STYLE, notifStyle == null ? "expanded" : notifStyle)
                    .putBoolean(Prefs.KEY_SHOW_LANDSCAPE, landscape)
                    .putBoolean(Prefs.KEY_SWIPE_DISMISS, swipeDismiss)
                    .putBoolean(Prefs.KEY_HIDE_SENSITIVE, hideSensitive)
                    .putBoolean(Prefs.KEY_MUSIC_FF, musicFf)
                    .putBoolean(Prefs.KEY_SYSTEM_RINGER, sysRinger)
                    .putBoolean(Prefs.KEY_BT_POPUP, btPopup)
                    .putBoolean(Prefs.KEY_CHARGE_ANIM, chargeAnim)
                    .putInt(Prefs.KEY_TITLE_SP, Math.max(11, Math.min(22, titleSp)))
                    .putInt(Prefs.KEY_SUB_SP, Math.max(9, Math.min(16, subSp)))
                    .apply();
            DynamicNotchController ctrl = DynamicNotchController.active;
            if (ctrl != null) ctrl.applyInstantStyle(true);
            DynamicWidgetProvider.refreshAll(MainActivity.this);
        }

        @JavascriptInterface
        public String getBlockedAppsCsv() { return Prefs.get(MainActivity.this).getString(Prefs.KEY_BLOCKED_APPS, ""); }

        @JavascriptInterface
        public void setBlockedAppsCsv(String csv) {
            Prefs.get(MainActivity.this).edit().putString(Prefs.KEY_BLOCKED_APPS, csv == null ? "" : csv.trim()).apply();
        }

        // Allow direct testing of the Neon Liquid Music bar from inside the app!
        @JavascriptInterface
        public void testMusicOverlay() {
            runOnUiThread(() -> {
                if (DynamicNotchController.active != null) {
                    DynamicNotchController.active.showMusicPopup();
                } else {
                    Toast.makeText(MainActivity.this, "Pehle Floating Bar / Accessibility ON karo", Toast.LENGTH_SHORT).show();
                }
            });
        }

        @JavascriptInterface
        public void testPopup() {
            runOnUiThread(() -> {
                if (DynamicNotchController.active != null) {
                    DynamicNotchController.active.showNotifPopup(
                            getPackageName(),
                            "DYNAMIC BAR", "Notification Pop-up",
                            "Auto-hides behind camera after timer completes.",
                            "", "#5FE2FF");
                    return;
                }
                if (!Settings.canDrawOverlays(MainActivity.this)) {
                    requestOverlayPermission();
                    Toast.makeText(MainActivity.this, "Enable Accessibility OR Overlay permission first", Toast.LENGTH_LONG).show();
                    return;
                }
                Intent svc = new Intent(MainActivity.this, DynamicOverlayService.class);
                svc.setAction(DynamicOverlayService.ACTION_TEST_POPUP);
                try {
                    if (Build.VERSION.SDK_INT >= 26) startForegroundService(svc);
                    else startService(svc);
                } catch (Throwable ignored) {}
            });
        }

        @JavascriptInterface
        public String getNetSpeed() {
            long now = System.currentTimeMillis();
            long rx = TrafficStats.getTotalRxBytes();
            long tx = TrafficStats.getTotalTxBytes();
            if (rx >= 0 && tx >= 0) {
                long total = rx + tx;
                if (lastNetBytes >= 0 && lastNetMs > 0 && now > lastNetMs) {
                    double bps = ((total - lastNetBytes) * 1000.0) / (now - lastNetMs);
                    if (bps >= 1024 * 1024) lastNetText = String.format(Locale.US, "%.1f MB/s", bps / (1024 * 1024));
                    else lastNetText = String.format(Locale.US, "%.0f KB/s", Math.max(0, bps / 1024));
                }
                lastNetBytes = total;
                lastNetMs = now;
            }
            return lastNetText;
        }

        @JavascriptInterface
        public void pinWidget() {
            runOnUiThread(() -> {
                try {
                    AppWidgetManager mgr = AppWidgetManager.getInstance(MainActivity.this);
                    ComponentName provider = new ComponentName(MainActivity.this, DynamicWidgetProvider.class);
                    if (Build.VERSION.SDK_INT >= 26 && mgr.isRequestPinAppWidgetSupported()) {
                        mgr.requestPinAppWidget(provider, null, null);
                    } else {
                        Toast.makeText(MainActivity.this, "Home screen long-press → Widgets → Nothing Dynamic", Toast.LENGTH_LONG).show();
                    }
                } catch (Throwable e) {
                    Toast.makeText(MainActivity.this, "Home screen se Widget add karo", Toast.LENGTH_SHORT).show();
                }
            });
        }

        // REAL Media
        @JavascriptInterface
        public String getActiveMediaJson() { return DynamicNotifService.getActiveMediaJson(MainActivity.this).toString(); }

        @JavascriptInterface
        public boolean isShowLyrics() { return Prefs.isShowLyrics(MainActivity.this); }

        @JavascriptInterface
        public void setShowLyrics(boolean show) {
            Prefs.get(MainActivity.this).edit().putBoolean(Prefs.KEY_SHOW_LYRICS, show).apply();
            if (DynamicNotchController.active != null) DynamicNotchController.active.applyInstantStyle(false);
        }

        @JavascriptInterface
        public boolean isPopupScroll() { return Prefs.isPopupScroll(MainActivity.this); }

        @JavascriptInterface
        public void setPopupScroll(boolean enabled) {
            Prefs.get(MainActivity.this).edit().putBoolean(Prefs.KEY_POPUP_SCROLL, enabled).apply();
            if (DynamicNotchController.active != null) DynamicNotchController.active.applyInstantStyle(false);
        }

        @JavascriptInterface
        public boolean isNothingMode() { return Prefs.isNothingMode(MainActivity.this); }

        @JavascriptInterface
        public boolean isNothing2Mode() { return Prefs.isNothing2Mode(MainActivity.this); }

        @JavascriptInterface
        public void setNothing2Mode(boolean enabled) {
            Prefs.get(MainActivity.this).edit().putBoolean(Prefs.KEY_NOTHING2_MODE, enabled).apply();
            if (DynamicNotchController.active != null) DynamicNotchController.active.applyInstantStyle(false);
        }

        @JavascriptInterface
        public boolean isIdleWaveAnimating() {
            return DynamicNotchController.active != null && DynamicNotchController.active.isIdleWaveActive();
        }

        @JavascriptInterface
        public boolean isAlwaysPill() { return Prefs.isAlwaysPill(MainActivity.this); }

        @JavascriptInterface
        public void setAlwaysPill(boolean enabled) {
            Prefs.get(MainActivity.this).edit().putBoolean(Prefs.KEY_ALWAYS_PILL, enabled).apply();
            if (DynamicNotchController.active != null) DynamicNotchController.active.applyInstantStyle(false);
        }

        @JavascriptInterface
        public boolean isPillRedDot() { return Prefs.isPillRedDot(MainActivity.this); }

        @JavascriptInterface
        public void setPillRedDot(boolean enabled) {
            Prefs.get(MainActivity.this).edit().putBoolean(Prefs.KEY_PILL_RED_DOT, enabled).apply();
            if (DynamicNotchController.active != null) DynamicNotchController.active.applyInstantStyle(false);
        }

        @JavascriptInterface
        public boolean isPillFaceIcon() { return Prefs.isPillFaceIcon(MainActivity.this); }

        @JavascriptInterface
        public void setPillFaceIcon(boolean enabled) {
            Prefs.get(MainActivity.this).edit().putBoolean(Prefs.KEY_PILL_FACE_ICON, enabled).apply();
            if (DynamicNotchController.active != null) DynamicNotchController.active.applyInstantStyle(false);
        }

        @JavascriptInterface
        public boolean isPillWaveLines() { return Prefs.isPillWaveLines(MainActivity.this); }

        @JavascriptInterface
        public void setPillWaveLines(boolean enabled) {
            Prefs.get(MainActivity.this).edit().putBoolean(Prefs.KEY_PILL_WAVE_LINES, enabled).apply();
            if (DynamicNotchController.active != null) DynamicNotchController.active.applyInstantStyle(false);
        }

        @JavascriptInterface
        public void setNothingMode(boolean enabled) {
            Prefs.get(MainActivity.this).edit().putBoolean(Prefs.KEY_NOTHING_MODE, enabled).apply();
            if (DynamicNotchController.active != null) DynamicNotchController.active.applyInstantStyle(false);
        }

        @JavascriptInterface
        public boolean isIphoneMode() { return Prefs.isIphoneMode(MainActivity.this); }

        @JavascriptInterface
        public void setIphoneMode(boolean enabled) {
            Prefs.get(MainActivity.this).edit().putBoolean(Prefs.KEY_IPHONE_MODE, enabled).apply();
            if (DynamicNotchController.active != null) DynamicNotchController.active.applyInstantStyle(false);
        }

        @JavascriptInterface
        public boolean isBarEnabled() { return Prefs.isBarEnabled(MainActivity.this); }

        @JavascriptInterface
        public void setBarEnabled(boolean enabled) {
            Prefs.get(MainActivity.this).edit().putBoolean(Prefs.KEY_BAR_ENABLED, enabled).apply();
            runOnUiThread(() -> {
                if (DynamicNotchController.active != null) {
                    DynamicNotchController.active.setMasterEnabled(enabled);
                }
                if (!enabled) {
                    LockBarActivity.dismissInstant();
                    try {
                        Intent svc = new Intent(MainActivity.this, DynamicOverlayService.class);
                        svc.setAction(DynamicOverlayService.ACTION_STOP);
                        startService(svc);
                    } catch (Throwable ignored) {}
                    Toast.makeText(MainActivity.this, "Dynamic Bar OFF", Toast.LENGTH_SHORT).show();
                } else {
                    if (!DynamicAccessibilityService.isConnected && Settings.canDrawOverlays(MainActivity.this)) {
                        Intent svc = new Intent(MainActivity.this, DynamicOverlayService.class);
                        try {
                            if (Build.VERSION.SDK_INT >= 26) startForegroundService(svc);
                            else startService(svc);
                        } catch (Throwable ignored) {}
                    }
                    Toast.makeText(MainActivity.this, "Dynamic Bar ON", Toast.LENGTH_SHORT).show();
                }
            });
        }

        @JavascriptInterface
        public boolean isSpeakerOn() {
            return DynamicNotifService.isCallSpeakerOn(MainActivity.this);
        }

        @JavascriptInterface
        public boolean toggleSpeakerphone() {
            boolean want = !DynamicNotifService.isCallSpeakerOn(MainActivity.this);
            boolean ok = DynamicNotifService.setCallSpeakerSmart(MainActivity.this, want);
            return ok ? want : DynamicNotifService.isCallSpeakerOn(MainActivity.this);
        }

        @JavascriptInterface
        public void testTorchOverlay() {
            runOnUiThread(() -> {
                if (DynamicNotchController.active != null) {
                    DynamicNotchController.active.showTorchAnimPopup(torchOn);
                } else {
                    Toast.makeText(MainActivity.this, "Enable Dynamic Bar first", Toast.LENGTH_SHORT).show();
                }
            });
        }

        @JavascriptInterface
        public boolean hasMediaPerm() {
            if (Build.VERSION.SDK_INT >= 33) {
                return checkSelfPermission("android.permission.READ_MEDIA_IMAGES") == PackageManager.PERMISSION_GRANTED;
            }
            return checkSelfPermission("android.permission.READ_EXTERNAL_STORAGE") == PackageManager.PERMISSION_GRANTED;
        }

        @JavascriptInterface
        public void requestMediaPerm() {
            runOnUiThread(() -> {
                if (Build.VERSION.SDK_INT >= 33) {
                    requestPermissions(new String[]{"android.permission.READ_MEDIA_IMAGES"}, 205);
                } else {
                    requestPermissions(new String[]{"android.permission.READ_EXTERNAL_STORAGE"}, 205);
                }
            });
        }

        @JavascriptInterface
        public String getInstalledAppsJson() {
            JSONArray arr = new JSONArray();
            try {
                PackageManager pm = getPackageManager();
                Intent main = new Intent(Intent.ACTION_MAIN, null);
                main.addCategory(Intent.CATEGORY_LAUNCHER);
                java.util.List<android.content.pm.ResolveInfo> ris = pm.queryIntentActivities(main, 0);
                java.util.Map<String, String> uniq = new java.util.TreeMap<>(String.CASE_INSENSITIVE_ORDER);
                for (android.content.pm.ResolveInfo ri : ris) {
                    if (ri.activityInfo == null) continue;
                    String pkg = ri.activityInfo.packageName;
                    if (pkg.equals(getPackageName())) continue;
                    CharSequence lbl = ri.loadLabel(pm);
                    String name = (lbl != null && lbl.length() > 0) ? lbl.toString() : pkg;
                    uniq.put(name + "||" + pkg, pkg);
                }
                for (java.util.Map.Entry<String, String> e : uniq.entrySet()) {
                    String name = e.getKey().split("\\|\\|")[0];
                    JSONObject o = new JSONObject();
                    o.put("name", name);
                    o.put("pkg", e.getValue());
                    arr.put(o);
                    if (arr.length() >= 120) break;
                }
            } catch (Throwable ignored) {}
            return arr.toString();
        }

        @JavascriptInterface
        public void testBtOverlay() {
            runOnUiThread(() -> {
                if (DynamicNotchController.active != null) {
                    DynamicNotchController.active.showBtConnectPopup("Wireless Earbuds", -1);
                } else {
                    Toast.makeText(MainActivity.this, "Enable Dynamic Bar first", Toast.LENGTH_SHORT).show();
                }
            });
        }

        @JavascriptInterface
        public void testChargeOverlay() {
            runOnUiThread(() -> {
                if (DynamicNotchController.active != null) {
                    DynamicNotchController.active.showChargingPopup("Fast Charging");
                } else {
                    Toast.makeText(MainActivity.this, "Enable Dynamic Bar first", Toast.LENGTH_SHORT).show();
                }
            });
        }

        @JavascriptInterface
        public void testAiVoiceOverlay(String label) {
            runOnUiThread(() -> {
                if (DynamicNotchController.active != null) {
                    DynamicNotchController.active.showAiVoicePopup(
                            (label == null || label.isEmpty()) ? "Gemini Live" : label,
                            "com.google.android.apps.bard");
                } else {
                    Toast.makeText(MainActivity.this, "Enable Dynamic Bar first", Toast.LENGTH_SHORT).show();
                }
            });
        }

        @JavascriptInterface
        public void testMapOverlay() {
            runOnUiThread(() -> {
                if (DynamicNotchController.active != null) {
                    DynamicNotchController.active.openLiveMapFromApp();
                } else {
                    Toast.makeText(MainActivity.this, "Pehle Floating Bar / Accessibility ON karo", Toast.LENGTH_SHORT).show();
                }
            });
        }

        @JavascriptInterface
        public void testTimerOverlay() {
            runOnUiThread(() -> {
                if (DynamicNotchController.active != null) {
                    DynamicNotchController.active.openLiveTimerFromApp();
                } else {
                    Toast.makeText(MainActivity.this, "Pehle Floating Bar / Accessibility ON karo", Toast.LENGTH_SHORT).show();
                }
            });
        }

        @JavascriptInterface
        public String getLastLocationJson() {
            JSONObject o = new JSONObject();
            try {
                LocationManager lm = (LocationManager) getSystemService(LOCATION_SERVICE);
                Location best = null;
                if (lm != null && hasLocationPerm()) {
                    for (String prov : lm.getProviders(true)) {
                        Location l = lm.getLastKnownLocation(prov);
                        if (l != null && (best == null || l.getTime() > best.getTime())) best = l;
                    }
                }
                if (best != null) {
                    o.put("ok", true);
                    o.put("lat", best.getLatitude());
                    o.put("lon", best.getLongitude());
                    o.put("bearing", best.hasBearing() ? best.getBearing() : 0f);
                    o.put("speedKmh", best.hasSpeed() ? Math.round(best.getSpeed() * 3.6f) : 0);
                } else {
                    String latS = Prefs.get(MainActivity.this).getString(Prefs.KEY_LAT, "");
                    String lonS = Prefs.get(MainActivity.this).getString(Prefs.KEY_LON, "");
                    if (!latS.isEmpty() && !lonS.isEmpty()) {
                        o.put("ok", true);
                        o.put("lat", Double.parseDouble(latS));
                        o.put("lon", Double.parseDouble(lonS));
                        o.put("bearing", 0f);
                        o.put("speedKmh", 0);
                    } else {
                        o.put("ok", false);
                    }
                }
            } catch (Throwable ignored) {
                try { o.put("ok", false); } catch (Throwable ignored2) {}
            }
            return o.toString();
        }

        @JavascriptInterface
        public void fetchLyricsAsync(String title, String artist, long durationSec) {
            new Thread(() -> {
                JSONObject res = RealDataFetcher.fetchLyrics(title, artist, durationSec);
                evalJs("window.onLyricsData && window.onLyricsData(" + res.toString() + ");");
            }).start();
        }

        @JavascriptInterface
        public String getActiveMediaArtDataUrl() {
            try {
                Bitmap bm = DynamicNotifService.getActiveAlbumArt(MainActivity.this);
                if (bm == null) return "";
                Bitmap sm = Bitmap.createScaledBitmap(bm, 140, 140, true);
                ByteArrayOutputStream bos = new ByteArrayOutputStream();
                sm.compress(Bitmap.CompressFormat.JPEG, 78, bos);
                return "data:image/jpeg;base64," + Base64.encodeToString(bos.toByteArray(), Base64.NO_WRAP);
            } catch (Throwable ignored) { return ""; }
        }

        @JavascriptInterface
        public void mediaAction(String act) {
            MediaController mc = DynamicNotifService.getActiveMediaController(MainActivity.this);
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
                if (am != null) {
                    long t = SystemClock.uptimeMillis();
                    am.dispatchMediaKeyEvent(new KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, 0));
                    am.dispatchMediaKeyEvent(new KeyEvent(t, t, KeyEvent.ACTION_UP, code, 0));
                }
            } catch (Throwable ignored) {}
        }

        @JavascriptInterface
        public void openAppByPackage(String pkg) {
            runOnUiThread(() -> {
                try {
                    Intent i = getPackageManager().getLaunchIntentForPackage(pkg);
                    if (i != null) startActivity(i);
                } catch (Throwable ignored) {}
            });
        }

        // REAL Notifications / Delivery / Maps / Calls / Sports Notif
        @JavascriptInterface
        public String getNotificationsJson() { return Prefs.get(MainActivity.this).getString(Prefs.KEY_NOTIF_LIST, "[]"); }

        @JavascriptInterface
        public String getActiveCallJson() { return Prefs.get(MainActivity.this).getString(Prefs.KEY_LAST_CALL, ""); }

        @JavascriptInterface
        public String getActiveDeliveryJson() { return Prefs.get(MainActivity.this).getString(Prefs.KEY_LAST_DELIVERY, ""); }

        @JavascriptInterface
        public String getActiveNavJson() { return Prefs.get(MainActivity.this).getString(Prefs.KEY_LAST_NAV, ""); }

        @JavascriptInterface
        public String getSportNotifJson() { return Prefs.get(MainActivity.this).getString(Prefs.KEY_LAST_SPORT_NOTIF, ""); }

        @JavascriptInterface
        public void clearNotifs() {
            Prefs.get(MainActivity.this).edit().putString(Prefs.KEY_NOTIF_LIST, "[]").apply();
        }

        @JavascriptInterface
        public boolean openNotif(String key) { return DynamicNotifService.openPendingIntent(key); }

        @JavascriptInterface
        public boolean openNotifWithPkg(String key, String pkg) {
            return DynamicNotifService.openNotificationOrApp(MainActivity.this, key, pkg);
        }

        @JavascriptInterface
        public boolean answerCall(String key) {
            return DynamicNotifService.answerCallSmart(MainActivity.this, key, "");
        }

        @JavascriptInterface
        public boolean declineCall(String key) {
            return DynamicNotifService.endOrDeclineCallSmart(MainActivity.this, key);
        }

        // REAL Timer sync to overlay + real alarm notification
        @JavascriptInterface
        public void setTimerEndMs(long endMs, int totalSec) {
            Prefs.get(MainActivity.this).edit()
                    .putLong(Prefs.KEY_TIMER_END_MS, endMs)
                    .putInt(Prefs.KEY_TIMER_TOTAL_SEC, totalSec)
                    .apply();
        }

        @JavascriptInterface
        public void fireTimerDone() {
            runOnUiThread(() -> {
                vibrate(400);
                NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
                if (nm != null) {
                    if (Build.VERSION.SDK_INT >= 26) {
                        nm.createNotificationChannel(new NotificationChannel("timer_ch", "Timer Alerts", NotificationManager.IMPORTANCE_HIGH));
                    }
                    Notification n = new Notification.Builder(MainActivity.this, "timer_ch")
                            .setContentTitle("Timer Finished!")
                            .setContentText("Nothing Dynamic Bar countdown complete")
                            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
                            .setAutoCancel(true)
                            .build();
                    nm.notify(405, n);
                }
            });
        }

        // REAL Weather
        @JavascriptInterface
        public String getCachedWeatherJson() { return Prefs.get(MainActivity.this).getString(Prefs.KEY_WEATHER_JSON, ""); }

        @JavascriptInterface
        public void requestLocationWeather() {
            runOnUiThread(() -> {
                if (!hasLocationPerm()) {
                    requestPermissions(new String[]{"android.permission.ACCESS_COARSE_LOCATION", "android.permission.ACCESS_FINE_LOCATION"}, 201);
                } else {
                    fetchWeatherByLocationAsync();
                }
            });
        }

        @JavascriptInterface
        public void searchCityWeather(String city) {
            if (city == null || city.trim().isEmpty()) return;
            new Thread(() -> {
                try {
                    JSONObject c = RealDataFetcher.searchCity(city);
                    if (c == null) {
                        evalJs("window.onWeatherData && window.onWeatherData({\"ok\":false,\"error\":\"City nahi mila.\"});");
                        return;
                    }
                    String label = c.optString("name") + (c.optString("country").isEmpty() ? "" : ", " + c.optString("country"));
                    JSONObject w = RealDataFetcher.fetchWeather(c.getDouble("lat"), c.getDouble("lon"), label);
                    Prefs.get(MainActivity.this).edit()
                            .putString(Prefs.KEY_CITY, label)
                            .putString(Prefs.KEY_LAT, String.valueOf(c.getDouble("lat")))
                            .putString(Prefs.KEY_LON, String.valueOf(c.getDouble("lon")))
                            .putString(Prefs.KEY_WEATHER_JSON, w.toString())
                            .apply();
                    DynamicWidgetProvider.refreshAll(MainActivity.this);
                    evalJs("window.onWeatherData && window.onWeatherData(" + w.toString() + ");");
                } catch (Throwable e) {
                    String msg = String.valueOf(e.getMessage()).replace("\"", "'");
                    evalJs("window.onWeatherData && window.onWeatherData({\"ok\":false,\"error\":\"" + msg + "\"});");
                }
            }).start();
        }

        // REAL Sports
        @JavascriptInterface
        public void fetchSports(String leagueKey) {
            new Thread(() -> {
                try {
                    JSONObject out = RealDataFetcher.fetchSports(leagueKey);
                    evalJs("window.onSportsData && window.onSportsData(" + out.toString() + ");");
                } catch (Throwable e) {
                    String msg = String.valueOf(e.getMessage()).replace("\"", "'");
                    evalJs("window.onSportsData && window.onSportsData({\"ok\":false,\"error\":\"" + msg + "\"});");
                }
            }).start();
        }

        // REAL Quick Toggles & Volume
        @JavascriptInterface
        public boolean toggleTorch() {
            try {
                CameraManager cm = (CameraManager) getSystemService(CAMERA_SERVICE);
                if (cm == null) return false;
                for (String id : cm.getCameraIdList()) {
                    Boolean has = cm.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE);
                    if (Boolean.TRUE.equals(has)) {
                        torchOn = !torchOn;
                        cm.setTorchMode(id, torchOn);
                        if (DynamicNotchController.active != null) {
                            DynamicNotchController.active.syncAndShowTorch(torchOn);
                        }
                        return torchOn;
                    }
                }
            } catch (Throwable ignored) {}
            return false;
        }

        @JavascriptInterface
        public int getVolumePct() {
            try {
                AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
                if (am == null) return 0;
                int cur = am.getStreamVolume(AudioManager.STREAM_MUSIC);
                int max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
                return max > 0 ? Math.round((cur * 100f) / max) : 0;
            } catch (Throwable ignored) { return 0; }
        }

        @JavascriptInterface
        public void setVolumePct(int pct) {
            try {
                AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
                if (am == null) return;
                int max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
                int val = Math.round((Math.max(0, Math.min(100, pct)) / 100f) * max);
                am.setStreamVolume(AudioManager.STREAM_MUSIC, val, 0);
            } catch (Throwable ignored) {}
        }

        @JavascriptInterface
        public String getRingerMode() {
            try {
                AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
                if (am == null) return "Ring";
                int m = am.getRingerMode();
                if (m == AudioManager.RINGER_MODE_SILENT) return "Silent";
                if (m == AudioManager.RINGER_MODE_VIBRATE) return "Vibrate";
                return "Ring";
            } catch (Throwable ignored) { return "Ring"; }
        }

        @JavascriptInterface
        public String cycleRingerMode() {
            try {
                AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
                if (am == null) return "Ring";
                int cur = am.getRingerMode();
                int next = (cur == AudioManager.RINGER_MODE_NORMAL) ? AudioManager.RINGER_MODE_VIBRATE
                        : (cur == AudioManager.RINGER_MODE_VIBRATE) ? AudioManager.RINGER_MODE_SILENT
                        : AudioManager.RINGER_MODE_NORMAL;
                if (next == AudioManager.RINGER_MODE_SILENT) {
                    NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
                    if (nm != null && !nm.isNotificationPolicyAccessGranted()) {
                        runOnUiThread(() -> {
                            startActivity(new Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS));
                            Toast.makeText(MainActivity.this, "Silent toggle ke liye DND access allow karo", Toast.LENGTH_LONG).show();
                        });
                        return getRingerMode();
                    }
                }
                am.setRingerMode(next);
            } catch (Throwable ignored) {}
            return getRingerMode();
        }

        @JavascriptInterface
        public String getAppIconDataUrl(String pkg) {
            if (pkg == null || pkg.isEmpty()) return "";
            try {
                Drawable d = getPackageManager().getApplicationIcon(pkg);
                int sz = 72;
                Bitmap bm = Bitmap.createBitmap(sz, sz, Bitmap.Config.ARGB_8888);
                Canvas c = new Canvas(bm);
                d.setBounds(0, 0, sz, sz);
                d.draw(c);
                ByteArrayOutputStream bos = new ByteArrayOutputStream();
                bm.compress(Bitmap.CompressFormat.PNG, 85, bos);
                return "data:image/png;base64," + Base64.encodeToString(bos.toByteArray(), Base64.NO_WRAP);
            } catch (Throwable ignored) {
                return "";
            }
        }

        @JavascriptInterface
        public void launchUtility(String which) {
            runOnUiThread(() -> {
                try {
                    Intent i;
                    if ("camera".equals(which)) i = new Intent(android.provider.MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA);
                    else if ("calc".equals(which)) {
                        i = new Intent(Intent.ACTION_MAIN);
                        i.addCategory(Intent.CATEGORY_APP_CALCULATOR);
                    } else if ("airplane".equals(which)) i = new Intent(Settings.ACTION_AIRPLANE_MODE_SETTINGS);
                    else if ("location".equals(which)) i = new Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS);
                    else i = new Intent(Settings.ACTION_SETTINGS);
                    i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    startActivity(i);
                } catch (Throwable ignored) {}
            });
        }

        @JavascriptInterface
        public void openSystemPanel(String which) {
            runOnUiThread(() -> {
                try {
                    Intent i;
                    if ("wifi".equals(which) && Build.VERSION.SDK_INT >= 29) {
                        i = new Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY);
                    } else if ("bt".equals(which)) {
                        i = new Intent(Settings.ACTION_BLUETOOTH_SETTINGS);
                    } else if ("hotspot".equals(which)) {
                        i = new Intent(Settings.ACTION_WIRELESS_SETTINGS);
                    } else if ("dnd".equals(which)) {
                        i = new Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS);
                    } else if ("airplane".equals(which)) {
                        i = new Intent(Settings.ACTION_AIRPLANE_MODE_SETTINGS);
                    } else if ("location".equals(which)) {
                        i = new Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS);
                    } else if ("display".equals(which)) {
                        i = new Intent(Settings.ACTION_DISPLAY_SETTINGS);
                    } else {
                        i = new Intent(Settings.ACTION_SETTINGS);
                    }
                    startActivity(i);
                } catch (Throwable ignored) {}
            });
        }

        // REAL Connected Audio / Bluetooth Output Devices
        @JavascriptInterface
        public String getAudioOutputsJson() {
            JSONArray arr = new JSONArray();
            try {
                AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
                if (am != null) {
                    AudioDeviceInfo[] devs = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS);
                    for (AudioDeviceInfo d : devs) {
                        int t = d.getType();
                        if (t == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP
                                || t == AudioDeviceInfo.TYPE_BLUETOOTH_SCO
                                || t == AudioDeviceInfo.TYPE_WIRED_HEADSET
                                || t == AudioDeviceInfo.TYPE_WIRED_HEADPHONES
                                || t == AudioDeviceInfo.TYPE_USB_HEADSET
                                || t == AudioDeviceInfo.TYPE_BLE_HEADSET) {
                            JSONObject o = new JSONObject();
                            o.put("name", d.getProductName() != null ? d.getProductName().toString() : "Audio Device");
                            o.put("type", (t == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP || t == AudioDeviceInfo.TYPE_BLUETOOTH_SCO || t == AudioDeviceInfo.TYPE_BLE_HEADSET) ? "Bluetooth" : "Wired");
                            arr.put(o);
                        }
                    }
                }
            } catch (Throwable ignored) {}
            return arr.toString();
        }

        // REAL Voice Recorder
        @JavascriptInterface
        public boolean startRecording() {
            if (!hasMicPerm()) {
                runOnUiThread(() -> requestPermissions(new String[]{"android.permission.RECORD_AUDIO"}, 202));
                return false;
            }
            try {
                stopRecInternal();
                String stamp = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date());
                File out = new File(getRecDir(), "Voice_" + stamp + ".m4a");
                recorder = Build.VERSION.SDK_INT >= 31 ? new MediaRecorder(MainActivity.this) : new MediaRecorder();
                recorder.setAudioSource(MediaRecorder.AudioSource.MIC);
                recorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
                recorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
                recorder.setAudioSamplingRate(44100);
                recorder.setAudioEncodingBitRate(128000);
                recorder.setOutputFile(out.getAbsolutePath());
                recorder.prepare();
                recorder.start();
                isRecording = true;
                return true;
            } catch (Throwable e) {
                stopRecInternal();
                return false;
            }
        }

        @JavascriptInterface
        public void stopRecording() { stopRecInternal(); }

        @JavascriptInterface
        public int getRecAmplitude() {
            if (!isRecording || recorder == null) return 0;
            try { return Math.min(100, Math.round(recorder.getMaxAmplitude() / 327.67f)); }
            catch (Throwable ignored) { return 0; }
        }

        @JavascriptInterface
        public String getRecordingsJson() {
            JSONArray arr = new JSONArray();
            try {
                File[] files = getRecDir().listFiles();
                if (files != null) {
                    java.util.Arrays.sort(files, (a, b) -> Long.compare(b.lastModified(), a.lastModified()));
                    for (File f : files) {
                        JSONObject o = new JSONObject();
                        o.put("name", f.getName());
                        o.put("kb", Math.max(1, f.length() / 1024));
                        arr.put(o);
                    }
                }
            } catch (Throwable ignored) {}
            return arr.toString();
        }

        @JavascriptInterface
        public void playRecording(String name) {
            try {
                File f = new File(getRecDir(), name);
                if (!f.exists()) return;
                if (player != null) { try { player.release(); } catch (Throwable ignored) {} }
                player = new MediaPlayer();
                player.setDataSource(f.getAbsolutePath());
                player.prepare();
                player.start();
            } catch (Throwable ignored) {}
        }

        @JavascriptInterface
        public void deleteRecording(String name) {
            try {
                File f = new File(getRecDir(), name);
                if (f.exists()) f.delete();
            } catch (Throwable ignored) {}
        }

        @JavascriptInterface
        public void vibrate(int ms) {
            try {
                Vibrator v = (Vibrator) getSystemService(VIBRATOR_SERVICE);
                if (v == null) return;
                if (Build.VERSION.SDK_INT >= 26) v.vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE));
                else v.vibrate(ms);
            } catch (Throwable ignored) {}
        }

        // REAL IN-APP GITHUB AUTO-UPDATER (NO BROWSER NEEDED!)
        @JavascriptInterface
        public void showInterstitialAd() {
            runOnUiThread(() -> {
                try {
                    Class<?> adCls = Class.forName("com.nothinglite.dynamicbar.AdManager");
                    adCls.getMethod("showInterstitialIfReady", Activity.class).invoke(null, MainActivity.this);
                } catch (Throwable ignored) {}
            });
        }

        @JavascriptInterface
        public void showRewardedAd() {
            runOnUiThread(() -> {
                try {
                    Class<?> adCls = Class.forName("com.nothinglite.dynamicbar.AdManager");
                    adCls.getMethod("showRewardedInterstitial", Activity.class, Runnable.class)
                            .invoke(null, MainActivity.this, (Runnable) () ->
                                    evalJs("window.onAdRewarded && window.onAdRewarded();"));
                } catch (Throwable ignored) {}
            });
        }

        @JavascriptInterface
        public String getAdStatus() {
            try {
                Class<?> adCls = Class.forName("com.nothinglite.dynamicbar.AdManager");
                Object res = adCls.getMethod("getStatus").invoke(null);
                return res == null ? "Unavailable" : String.valueOf(res);
            } catch (Throwable ignored) {
                return "Local build (no AdMob SDK)";
            }
        }

        @JavascriptInterface
        public void reloadAds() {
            runOnUiThread(() -> {
                try {
                    Class<?> adCls = Class.forName("com.nothinglite.dynamicbar.AdManager");
                    adCls.getMethod("reloadAds", Activity.class).invoke(null, MainActivity.this);
                } catch (Throwable ignored) {
                    onAdStatusChanged("Local build (no AdMob SDK)");
                }
            });
        }

        @JavascriptInterface
        public String getAppVersion() {
            return getInstalledVersionName();
        }

        // === LIFETIME PRO LICENSE, PHONEPE QR REQUEST & DIGITAL BILL ===
        @JavascriptInterface
        public boolean isPro() {
            return ProManager.isPro(MainActivity.this);
        }

        @JavascriptInterface
        public String getProStatusJson() {
            return ProManager.getStatusJson(MainActivity.this, false, false, "");
        }

        @JavascriptInterface
        public String activateProKey(String key) {
            String json = ProManager.activateWithKey(MainActivity.this, key);
            if (ProManager.isPro(MainActivity.this)) {
                runOnUiThread(() -> {
                    try {
                        Class<?> adCls = Class.forName("com.nothinglite.dynamicbar.AdManager");
                        adCls.getMethod("hideAllAds").invoke(null);
                    } catch (Throwable ignored) {}
                });
            }
            return json;
        }

        @JavascriptInterface
        public String getClipboardText() {
            try {
                ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                if (cm != null && cm.hasPrimaryClip() && cm.getPrimaryClip() != null && cm.getPrimaryClip().getItemCount() > 0) {
                    CharSequence cs = cm.getPrimaryClip().getItemAt(0).coerceToText(MainActivity.this);
                    return cs == null ? "" : cs.toString().trim();
                }
            } catch (Throwable ignored) {}
            return "";
        }

        @JavascriptInterface
        public void syncProStatus() {
            syncProLicenseSilently();
        }

        @JavascriptInterface
        public void markProBillSeen() {
            ProManager.markBillSeen(MainActivity.this);
        }

        @JavascriptInterface
        public void saveProPending(String phone, String utr) {
            ProManager.savePendingRequest(MainActivity.this, phone, utr);
        }

        @JavascriptInterface
        public void openWhatsAppUrl(String waDigits, String message) {
            runOnUiThread(() -> {
                try {
                    String num = waDigits == null ? "918233485161" : waDigits.replaceAll("[^0-9]", "");
                    String enc = Uri.encode(message == null ? "" : message);
                    Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/" + num + "?text=" + enc));
                    startActivity(i);
                } catch (Throwable e) {
                    Toast.makeText(MainActivity.this, "WhatsApp nahi mila — Request copy karke bhejein", Toast.LENGTH_SHORT).show();
                }
            });
        }

        @JavascriptInterface
        public void openSupportEmail(String subject, String body) {
            runOnUiThread(() -> {
                try {
                    Intent i = new Intent(Intent.ACTION_SENDTO);
                    i.setData(Uri.parse("mailto:ankitchodhary7737650@gmail.com"
                            + "?subject=" + Uri.encode(subject == null ? "Nothing Dynamic Bar PRO" : subject)
                            + "&body=" + Uri.encode(body == null ? "" : body)));
                    startActivity(Intent.createChooser(i, "Send Approval Request"));
                } catch (Throwable ignored) {}
            });
        }

        @JavascriptInterface
        public void copyText(String text) {
            runOnUiThread(() -> {
                try {
                    ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                    if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("Nothing Dynamic Bar", text));
                    Toast.makeText(MainActivity.this, "Copied ✓", Toast.LENGTH_SHORT).show();
                } catch (Throwable ignored) {}
            });
        }

        @JavascriptInterface
        public boolean saveBillImage(String dataUrl, String fileName) {
            boolean ok = ProManager.savePngDataUrlToDownloads(MainActivity.this, dataUrl, fileName);
            runOnUiThread(() -> Toast.makeText(MainActivity.this,
                    ok ? "Bill saved in Downloads ✓" : "Save fail — screenshot le lo",
                    Toast.LENGTH_SHORT).show());
            return ok;
        }

        @JavascriptInterface
        public void shareBillText(String text) {
            runOnUiThread(() -> {
                try {
                    Intent i = new Intent(Intent.ACTION_SEND);
                    i.setType("text/plain");
                    i.putExtra(Intent.EXTRA_SUBJECT, "AB Studio Official Receipt");
                    i.putExtra(Intent.EXTRA_TEXT, text == null ? "" : text);
                    startActivity(Intent.createChooser(i, "Share Official Bill"));
                } catch (Throwable ignored) {}
            });
        }

        @JavascriptInterface
        public void checkForUpdate() {
            new Thread(() -> {
                try {
                    JSONObject res = RealDataFetcher.checkGithubUpdate(getInstalledVersionName());
                    evalJs("window.onUpdateCheck && window.onUpdateCheck(" + res.toString() + ");");
                } catch (Throwable e) {
                    String msg = String.valueOf(e.getMessage()).replace("\"", "'");
                    evalJs("window.onUpdateCheck && window.onUpdateCheck({\"ok\":false,\"current\":\"" + getInstalledVersionName() + "\",\"error\":\"" + msg + "\"});");
                }
            }).start();
        }

        @JavascriptInterface
        public void downloadAndInstallUpdate(String urlStr) {
            if (isDownloadingUpdate) return;
            if (urlStr == null || !urlStr.startsWith("https://")) {
                evalJs("window.onUpdateProgress && window.onUpdateProgress(0, 'Invalid update link', true);");
                return;
            }
            isDownloadingUpdate = true;
            evalJs("window.onUpdateProgress && window.onUpdateProgress(2, 'Connecting to GitHub...', false);");
            new Thread(() -> {
                HttpURLConnection conn = null;
                try {
                    String currentUrl = urlStr;
                    int redirects = 0;
                    while (redirects < 6) {
                        URL u = new URL(currentUrl);
                        conn = (HttpURLConnection) u.openConnection();
                        conn.setInstanceFollowRedirects(false);
                        conn.setConnectTimeout(15000);
                        conn.setReadTimeout(20000);
                        conn.setRequestProperty("User-Agent", "NothingDynamicBar/" + getInstalledVersionName());
                        int code = conn.getResponseCode();
                        if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
                            String loc = conn.getHeaderField("Location");
                            conn.disconnect();
                            if (loc == null || loc.isEmpty()) throw new Exception("Redirect error");
                            currentUrl = loc;
                            redirects++;
                            continue;
                        }
                        if (code < 200 || code >= 300) throw new Exception("HTTP " + code);
                        break;
                    }

                    long total = conn.getContentLengthLong();
                    File out = ApkFileProvider.getUpdateApkFile(MainActivity.this);
                    if (out.exists()) out.delete();

                    InputStream in = conn.getInputStream();
                    FileOutputStream fos = new FileOutputStream(out);
                    byte[] buf = new byte[8192];
                    long readSum = 0L;
                    int lastPct = -1;
                    int n;
                    while ((n = in.read(buf)) != -1) {
                        fos.write(buf, 0, n);
                        readSum += n;
                        int pct = total > 0 ? (int) Math.min(99, (readSum * 100L) / total) : 50;
                        if (pct != lastPct) {
                            lastPct = pct;
                            long kb = readSum / 1024L;
                            evalJs("window.onUpdateProgress && window.onUpdateProgress(" + pct + ", 'Downloading " + kb + " KB (" + pct + "%)', false);");
                        }
                    }
                    fos.flush();
                    fos.close();
                    in.close();
                    isDownloadingUpdate = false;
                    runOnUiThread(() -> launchApkInstaller());
                } catch (Throwable e) {
                    isDownloadingUpdate = false;
                    String msg = String.valueOf(e.getMessage()).replace("\"", "'");
                    evalJs("window.onUpdateProgress && window.onUpdateProgress(0, 'Download error: " + msg + "', true);");
                } finally {
                    if (conn != null) conn.disconnect();
                }
            }).start();
        }
    }
}
