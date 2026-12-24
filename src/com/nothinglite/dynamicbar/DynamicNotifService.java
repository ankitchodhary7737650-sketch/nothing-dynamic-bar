package com.nothinglite.dynamicbar;

import android.app.ActivityOptions;
import android.app.KeyguardManager;
import android.app.Notification;
import android.app.PendingIntent;
import android.app.RemoteInput;
import android.os.Build;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.Bundle;
import android.os.PowerManager;
import android.telecom.TelecomManager;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public class DynamicNotifService extends NotificationListenerService {

    public static final String ACTION_NEW_EVENT = "com.nothinglite.dynamicbar.ACTION_REAL_EVENT";

    public static final Map<String, PendingIntent> pendingIntents = new ConcurrentHashMap<>();
    public static final Map<String, PendingIntent> actionAnswer = new ConcurrentHashMap<>();
    public static final Map<String, PendingIntent> actionDecline = new ConcurrentHashMap<>();
    public static final Map<String, Notification.Action> replyActions = new ConcurrentHashMap<>();

    // Deduplication: prevent old/repeated/ongoing notification popup spam!
    private static final Map<String, String> lastSignature = new ConcurrentHashMap<>();
    private static final Map<String, Long> lastPopupTime = new ConcurrentHashMap<>();

    private static final String[] DELIVERY_PKGS = {
        "zomato", "swiggy", "blinkit", "zepto", "bigbasket", "instamart",
        "amazon", "flipkart", "myntra", "meesho", "dominos", "uber", "ola",
        "rapido", "porter", "dunzo", "eatclub", "magicpin", "nykaa", "ajio",
        "fedex", "bluedart", "delhivery", "ekart"
    };
    private static final String[] NAV_PKGS = {
        "com.google.android.apps.maps", "com.waze", "com.mmi.maps", "com.mapmyindia"
    };
    private static final String[] SPORT_PKGS = {
        "cricbuzz", "espncricinfo", "hotstar", "jiocinema", "sofascore",
        "fotmob", "flashscore", "espn", "fancode", "sonyliv"
    };

    private String getAppLabel(String pkg) {
        try {
            PackageManager pm = getPackageManager();
            CharSequence cs = pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0));
            if (cs != null && cs.length() > 0) return cs.toString();
        } catch (Throwable ignored) {}
        int dot = pkg.lastIndexOf('.');
        return (dot >= 0 && dot + 1 < pkg.length()) ? pkg.substring(dot + 1).toUpperCase(Locale.US) : pkg;
    }

    private boolean matchesAny(String text, String[] words) {
        if (text == null) return false;
        String low = text.toLowerCase(Locale.US);
        for (String w : words) if (low.contains(w)) return true;
        return false;
    }

    @Override
    public void onListenerConnected() {
        super.onListenerConnected();
        // Record existing notifications SILENTLY so old alerts NEVER trigger pop-up spam!
        try {
            StatusBarNotification[] active = getActiveNotifications();
            if (active != null) {
                for (StatusBarNotification sbn : active) {
                    processNotification(sbn, true);
                }
            }
        } catch (Throwable ignored) {}
    }

    @Override
    public void onNotificationPosted(StatusBarNotification sbn) {
        processNotification(sbn, false);
    }

    private void processNotification(StatusBarNotification sbn, boolean silentLoad) {
        if (sbn == null) return;
        String pkg = sbn.getPackageName();
        if (pkg == null || pkg.equals(getPackageName())) return;
        Notification n = sbn.getNotification();
        if (n == null || n.extras == null) return;

        // Ignore group summary wrapper notifications (causes double pop-ups!)
        if ((n.flags & Notification.FLAG_GROUP_SUMMARY) != 0) return;

        // Ignore Android system background noise & user-blocked apps
        if ("android".equals(pkg) || "com.android.systemui".equals(pkg)) return;
        if (Prefs.isAppBlocked(this, pkg)) return;

        Bundle ex = n.extras;
        CharSequence tCs = ex.getCharSequence(Notification.EXTRA_TITLE);
        CharSequence xCs = ex.getCharSequence(Notification.EXTRA_TEXT);
        CharSequence bigCs = ex.getCharSequence(Notification.EXTRA_BIG_TEXT);
        String title = tCs != null ? tCs.toString().trim() : "";
        String text = xCs != null ? xCs.toString().trim() : "";
        if (text.isEmpty() && bigCs != null) text = bigCs.toString().trim();
        if (title.isEmpty() && text.isEmpty()) return;

        String key = sbn.getKey();
        String appName = getAppLabel(pkg);
        int prog = ex.getInt(Notification.EXTRA_PROGRESS, -1);
        int progMax = ex.getInt(Notification.EXTRA_PROGRESS_MAX, -1);

        if (n.contentIntent != null) pendingIntents.put(key, n.contentIntent);

        // 1) Android 12+ (API 31+) Official CallStyle Intents (Google Phone, Nothing Dialer, WhatsApp!)
        if (Build.VERSION.SDK_INT >= 31) {
            try {
                PendingIntent ansPi = ex.getParcelable(Notification.EXTRA_ANSWER_INTENT);
                PendingIntent decPi = ex.getParcelable(Notification.EXTRA_DECLINE_INTENT);
                PendingIntent hangPi = ex.getParcelable(Notification.EXTRA_HANG_UP_INTENT);
                if (ansPi != null) actionAnswer.put(key, ansPi);
                if (decPi != null) actionDecline.put(key, decPi);
                if (hangPi != null && decPi == null) actionDecline.put(key, hangPi);
            } catch (Throwable ignored) {}
        }

        // 2) Standard Notification Action Buttons (English + Hindi labels!)
        if (n.actions != null) {
            for (Notification.Action a : n.actions) {
                if (a == null || a.title == null || a.actionIntent == null) continue;
                String lbl = a.title.toString().toLowerCase(Locale.US);
                if (lbl.contains("answer") || lbl.contains("accept") || lbl.contains("pick")
                        || lbl.contains("receive") || lbl.contains("join") || lbl.contains("उठा") || lbl.contains("जवाब")
                        || (!lbl.contains("reply") && lbl.contains("call back"))) {
                    actionAnswer.put(key, a.actionIntent);
                } else if (lbl.contains("decline") || lbl.contains("reject") || lbl.contains("hang")
                        || lbl.contains("end") || lbl.contains("dismiss") || lbl.contains("cut")
                        || lbl.contains("cancel") || lbl.contains("काट") || lbl.contains("बंद")) {
                    actionDecline.put(key, a.actionIntent);
                }
                if (a.getRemoteInputs() != null && a.getRemoteInputs().length > 0) {
                    replyActions.put(key, a);
                }
            }
        }

        // Strict duplicate guard — never pop up identical notification twice!
        String sig = title + "|" + text;
        String prevSig = lastSignature.get(key);
        long now = System.currentTimeMillis();
        long prevTime = lastPopupTime.containsKey(key) ? lastPopupTime.get(key) : 0L;
        boolean isDuplicate = sig.equals(prevSig);
        boolean tooSoon = (now - prevTime) < 2500L;
        lastSignature.put(key, sig);

        try {
            JSONObject obj = new JSONObject();
            obj.put("key", key);
            obj.put("pkg", pkg);
            obj.put("app", appName);
            obj.put("title", title);
            obj.put("text", text);
            obj.put("time", now);
            obj.put("progress", (prog >= 0 && progMax > 0) ? Math.min(100, Math.round((prog * 100f) / progMax)) : -1);

            SharedPreferences prefs = Prefs.get(this);
            String combined = (pkg + " " + title + " " + text).toLowerCase(Locale.US);

            boolean isCall = Notification.CATEGORY_CALL.equals(n.category)
                    || ((combined.contains("incoming call") || combined.contains("voice call")
                        || combined.contains("video call") || combined.contains("ringing"))
                        && (pkg.contains("whatsapp") || pkg.contains("dialer") || pkg.contains("telecom")
                            || pkg.contains("phone") || pkg.contains("telegram") || pkg.contains("truecaller")
                            || pkg.contains("call")));
            boolean isNav = Notification.CATEGORY_NAVIGATION.equals(n.category)
                    || (matchesAny(pkg, NAV_PKGS) && (n.flags & Notification.FLAG_ONGOING_EVENT) != 0);
            boolean isDelivery = matchesAny(pkg, DELIVERY_PKGS)
                    || combined.contains("out for delivery")
                    || combined.contains("arriving in")
                    || combined.contains("rider is")
                    || combined.contains("your order")
                    || combined.contains("delivery partner");
            boolean isSport = matchesAny(pkg, SPORT_PKGS);
            boolean isMedia = ex.containsKey(Notification.EXTRA_MEDIA_SESSION);
            boolean ongoing = (n.flags & Notification.FLAG_ONGOING_EVENT) != 0
                    || (n.flags & Notification.FLAG_FOREGROUND_SERVICE) != 0;

            SharedPreferences.Editor ed = prefs.edit();
            String kind = "notif";
            String accent = "#D71921";

            if (isCall) {
                kind = "call"; accent = "#38D96C";
                ed.putString(Prefs.KEY_LAST_CALL, obj.toString());
            } else if (isNav) {
                kind = "nav"; accent = "#52A8FF";
                ed.putString(Prefs.KEY_LAST_NAV, obj.toString());
            } else if (isDelivery) {
                kind = "delivery"; accent = "#38D96C";
                ed.putString(Prefs.KEY_LAST_DELIVERY, obj.toString());
            } else if (isSport) {
                kind = "sport"; accent = "#5FE2FF";
                ed.putString(Prefs.KEY_LAST_SPORT_NOTIF, obj.toString());
            }

            if ((!ongoing && !isMedia) || isCall || isDelivery || isNav) {
                JSONArray list = new JSONArray(prefs.getString(Prefs.KEY_NOTIF_LIST, "[]"));
                JSONArray updated = new JSONArray();
                updated.put(obj);
                for (int i = 0; i < list.length() && updated.length() < 20; i++) {
                    JSONObject prev = list.optJSONObject(i);
                    if (prev != null && !key.equals(prev.optString("key"))) updated.put(prev);
                }
                ed.putString(Prefs.KEY_NOTIF_LIST, updated.toString());
            }
            ed.apply();

            // ONLY trigger popup when:
            //  - NOT silent initial load
            //  - NOT a media/ongoing/foreground silent notification
            //  - NOT a duplicate text update or rapid repeat within 2.5s
            boolean shouldPopup = !silentLoad && !isMedia && !isDuplicate && !tooSoon
                    && (!ongoing || isCall || isNav);

            if (shouldPopup) {
                lastPopupTime.put(key, now);

                Intent b = new Intent(ACTION_NEW_EVENT);
                b.setPackage(getPackageName());
                b.putExtra("kind", kind);
                b.putExtra("app", appName);
                b.putExtra("title", title);
                b.putExtra("text", text);
                b.putExtra("key", key);
                b.putExtra("accent", accent);
                sendBroadcast(b);

                // MASTER OFF CHECK: If user turned Dynamic Bar OFF in the app, stay 100% silent!
                if (!Prefs.isBarEnabled(this)) {
                    LockBarActivity.dismissInstant();
                    if (DynamicNotchController.active != null) DynamicNotchController.active.hideInstant();
                    return;
                }

                // STRICT SINGLE POP-UP + NEVER WAKE DISPLAY WHEN SCREEN IS OFF!
                PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
                boolean screenOn = pm == null || pm.isInteractive();
                if (!screenOn) {
                    // Display is OFF — keep notification silently in background without turning screen on!
                    DynamicWidgetProvider.refreshAll(this);
                    return;
                }

                KeyguardManager km = (KeyguardManager) getSystemService(KEYGUARD_SERVICE);
                boolean locked = km != null && km.isKeyguardLocked();
                DynamicNotchController ctrl = DynamicNotchController.active;

                if (locked && Prefs.isLockBarEnabled(this)) {
                    if (ctrl != null) ctrl.hideInstant();
                    try {
                        Intent li = new Intent(this, LockBarActivity.class);
                        li.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                        li.putExtra("pkg", pkg);
                        li.putExtra("app", appName);
                        li.putExtra("title", title);
                        li.putExtra("text", text);
                        li.putExtra("key", key);
                        li.putExtra("accent", accent);
                        startActivity(li);
                    } catch (Throwable ignored) {}
                } else {
                    LockBarActivity.dismissInstant();
                    if (ctrl != null) {
                        if ("call".equals(kind)) {
                            boolean isOngoingCall = ongoing && !combined.contains("incoming") && !combined.contains("ringing")
                                    && (combined.contains("ongoing") || combined.contains("call in progress") || combined.contains("active") || combined.contains("speaker") || combined.contains("mute") || !actionAnswer.containsKey(key));
                            if (isOngoingCall && (combined.contains("ongoing") || combined.contains("speaker") || combined.contains("mute") || combined.contains("call"))) {
                                ctrl.showActiveCallPopup(pkg, appName, title, text, key);
                            } else {
                                ctrl.showCallPopup(pkg, appName, title, text, key);
                            }
                        } else if ("nav".equals(kind)) {
                            ctrl.showMapPopup(pkg, appName, title, text, key, (prog >= 0 && progMax > 0) ? Math.min(100, Math.round((prog * 100f) / progMax)) : -1);
                        } else {
                            ctrl.showNotifPopup(pkg, appName, title, text, key, accent);
                        }
                    }
                }
            }

            DynamicWidgetProvider.refreshAll(this);
        } catch (Throwable ignored) {}
    }

    @Override
    public void onNotificationRemoved(StatusBarNotification sbn) {
        if (sbn == null) return;
        String key = sbn.getKey();
        pendingIntents.remove(key);
        actionAnswer.remove(key);
        actionDecline.remove(key);
        replyActions.remove(key);
        lastSignature.remove(key);
        lastPopupTime.remove(key);

        SharedPreferences p = Prefs.get(this);
        SharedPreferences.Editor ed = p.edit();
        clearIfKeyMatches(p, ed, Prefs.KEY_LAST_CALL, key);
        clearIfKeyMatches(p, ed, Prefs.KEY_LAST_DELIVERY, key);
        clearIfKeyMatches(p, ed, Prefs.KEY_LAST_NAV, key);
        ed.apply();
        DynamicWidgetProvider.refreshAll(this);
    }

    private void clearIfKeyMatches(SharedPreferences p, SharedPreferences.Editor ed, String prefKey, String notifKey) {
        String raw = p.getString(prefKey, "");
        if (raw == null || raw.isEmpty()) return;
        try {
            if (notifKey.equals(new JSONObject(raw).optString("key"))) ed.remove(prefKey);
        } catch (Throwable ignored) {}
    }

    public static MediaController getActiveMediaController(Context ctx) {
        try {
            MediaSessionManager msm = (MediaSessionManager) ctx.getSystemService(Context.MEDIA_SESSION_SERVICE);
            if (msm == null) return null;
            ComponentName cn = new ComponentName(ctx, DynamicNotifService.class);
            List<MediaController> list = msm.getActiveSessions(cn);
            if (list == null || list.isEmpty()) return null;
            for (MediaController mc : list) {
                PlaybackState ps = mc.getPlaybackState();
                if (ps != null && ps.getState() == PlaybackState.STATE_PLAYING) return mc;
            }
            return list.get(0);
        } catch (Throwable ignored) { return null; }
    }

    public static Bitmap getActiveAlbumArt(Context ctx) {
        try {
            MediaController mc = getActiveMediaController(ctx);
            if (mc == null) return null;
            MediaMetadata mm = mc.getMetadata();
            if (mm == null) return null;
            Bitmap bm = mm.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART);
            if (bm == null) bm = mm.getBitmap(MediaMetadata.METADATA_KEY_ART);
            if (bm == null) bm = mm.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON);
            return bm;
        } catch (Throwable ignored) { return null; }
    }

    /** Extracts 2 vibrant dominant colors from album art for beat-reactive Liquid Glass glow! */
    public static int[] extractVibrantColors(Bitmap bm) {
        int c1 = Color.parseColor("#5FE2FF"), c2 = Color.parseColor("#D71921");
        if (bm == null || bm.isRecycled()) return new int[] { c1, c2 };
        try {
            Bitmap s = Bitmap.createScaledBitmap(bm, 16, 16, true);
            long r1 = 0, g1 = 0, b1 = 0, n1 = 0;
            long r2 = 0, g2 = 0, b2 = 0, n2 = 0;
            float[] hsv = new float[3];
            for (int y = 0; y < 16; y++) {
                for (int x = 0; x < 16; x++) {
                    int px = s.getPixel(x, y);
                    Color.colorToHSV(px, hsv);
                    if (hsv[2] < 0.18f) continue;
                    if (x < 8) { r1 += Color.red(px); g1 += Color.green(px); b1 += Color.blue(px); n1++; }
                    else { r2 += Color.red(px); g2 += Color.green(px); b2 += Color.blue(px); n2++; }
                }
            }
            if (n1 > 0) c1 = boostSat(Color.rgb((int)(r1/n1), (int)(g1/n1), (int)(b1/n1)));
            if (n2 > 0) c2 = boostSat(Color.rgb((int)(r2/n2), (int)(g2/n2), (int)(b2/n2)));
            else c2 = c1;
        } catch (Throwable ignored) {}
        return new int[] { c1, c2 };
    }

    private static int boostSat(int col) {
        float[] hsv = new float[3];
        Color.colorToHSV(col, hsv);
        hsv[1] = Math.max(0.55f, Math.min(0.95f, hsv[1] * 1.25f));
        hsv[2] = Math.max(0.75f, hsv[2]);
        return Color.HSVToColor(hsv);
    }

    public static JSONObject getActiveMediaJson(Context ctx) {
        JSONObject out = new JSONObject();
        try {
            MediaController mc = getActiveMediaController(ctx);
            if (mc == null) { out.put("active", false); return out; }
            MediaMetadata mm = mc.getMetadata();
            PlaybackState ps = mc.getPlaybackState();
            String title = mm != null ? mm.getString(MediaMetadata.METADATA_KEY_TITLE) : null;
            String artist = mm != null ? mm.getString(MediaMetadata.METADATA_KEY_ARTIST) : null;
            long dur = mm != null ? mm.getLong(MediaMetadata.METADATA_KEY_DURATION) : 0L;
            long pos = ps != null ? ps.getPosition() : 0L;
            boolean playing = ps != null && ps.getState() == PlaybackState.STATE_PLAYING;
            if (title == null || title.trim().isEmpty()) { out.put("active", false); return out; }
            out.put("active", true);
            out.put("pkg", mc.getPackageName());
            out.put("title", title);
            out.put("artist", artist == null ? "" : artist);
            out.put("durationSec", Math.max(0, dur / 1000L));
            out.put("positionSec", Math.max(0, pos / 1000L));
            out.put("playing", playing);
        } catch (Throwable ignored) {}
        return out;
    }

    public static boolean openPendingIntent(String key) {
        PendingIntent pi = pendingIntents.get(key);
        if (pi == null) return false;
        try {
            if (Build.VERSION.SDK_INT >= 34) {
                ActivityOptions ao = ActivityOptions.makeBasic();
                ao.setPendingIntentBackgroundActivityStartMode(
                        ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED);
                pi.send(null, 0, null, null, null, null, ao.toBundle());
            } else {
                pi.send();
            }
            return true;
        } catch (Throwable ignored) {
            try { pi.send(); return true; } catch (Throwable ignored2) { return false; }
        }
    }

    public static boolean openNotificationOrApp(Context ctx, String key, String pkg) {
        if (key != null && !key.isEmpty() && openPendingIntent(key)) return true;
        if (pkg != null && !pkg.isEmpty()) {
            try {
                Intent li = ctx.getPackageManager().getLaunchIntentForPackage(pkg);
                if (li != null) {
                    li.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
                    ctx.startActivity(li);
                    return true;
                }
            } catch (Throwable ignored) {}
        }
        return false;
    }

    public static boolean triggerAction(Map<String, PendingIntent> map, String key) {
        if (key == null || key.isEmpty()) return false;
        PendingIntent pi = map.get(key);
        if (pi == null) return false;
        try {
            if (Build.VERSION.SDK_INT >= 34) {
                ActivityOptions ao = ActivityOptions.makeBasic();
                ao.setPendingIntentBackgroundActivityStartMode(
                        ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED);
                pi.send(null, 0, null, null, null, null, ao.toBundle());
            } else {
                pi.send();
            }
            return true;
        } catch (Throwable ignored) {
            try { pi.send(); return true; } catch (Throwable ignored2) { return false; }
        }
    }

    /** Real smart Call Answer: CallStyle/Action PendingIntent (WhatsApp/Dialer) -> TelecomManager (SIM) -> Fallback. */
    public static boolean answerCallSmart(Context ctx, String key, String pkg) {
        if (triggerAction(actionAnswer, key)) return true;
        if (Build.VERSION.SDK_INT >= 26
                && ctx.checkSelfPermission("android.permission.ANSWER_PHONE_CALLS") == PackageManager.PERMISSION_GRANTED) {
            try {
                TelecomManager tm = (TelecomManager) ctx.getSystemService(Context.TELECOM_SERVICE);
                if (tm != null) {
                    tm.acceptRingingCall();
                    return true;
                }
            } catch (Throwable ignored) {}
        }
        return openNotificationOrApp(ctx, key, pkg);
    }

    /** Real smart Call Decline / End: CallStyle/Action PendingIntent (WhatsApp/Dialer) -> TelecomManager.endCall() (SIM). */
    public static boolean endOrDeclineCallSmart(Context ctx, String key) {
        if (triggerAction(actionDecline, key)) return true;
        if (Build.VERSION.SDK_INT >= 28
                && ctx.checkSelfPermission("android.permission.ANSWER_PHONE_CALLS") == PackageManager.PERMISSION_GRANTED) {
            try {
                TelecomManager tm = (TelecomManager) ctx.getSystemService(Context.TELECOM_SERVICE);
                if (tm != null) return tm.endCall();
            } catch (Throwable ignored) {}
        }
        return false;
    }

    /** Proper Android 12+ (API 31+) Call Speaker routing — only switches active communication device! */
    public static boolean setCallSpeakerSmart(Context ctx, boolean wantSpeaker) {
        try {
            AudioManager am = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
            if (am == null) return false;
            if (Build.VERSION.SDK_INT >= 31) {
                if (wantSpeaker) {
                    for (AudioDeviceInfo dev : am.getAvailableCommunicationDevices()) {
                        if (dev.getType() == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER) {
                            return am.setCommunicationDevice(dev);
                        }
                    }
                    return false;
                } else {
                    am.clearCommunicationDevice();
                    return true;
                }
            } else {
                am.setSpeakerphoneOn(wantSpeaker);
                return am.isSpeakerphoneOn() == wantSpeaker;
            }
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static boolean hasQuickReply(String key) {
        return key != null && !key.isEmpty() && replyActions.containsKey(key);
    }

    /** Sends a real 1-tap RemoteInput Quick Reply directly to WhatsApp/Messages/Telegram without opening the app! */
    public static boolean sendQuickReply(Context ctx, String key, String replyText) {
        if (key == null || key.isEmpty() || replyText == null || replyText.trim().isEmpty()) return false;
        Notification.Action act = replyActions.get(key);
        if (act == null || act.actionIntent == null) return false;
        RemoteInput[] ris = act.getRemoteInputs();
        if (ris == null || ris.length == 0) return false;
        try {
            Intent fill = new Intent();
            Bundle bundle = new Bundle();
            for (RemoteInput ri : ris) {
                bundle.putCharSequence(ri.getResultKey(), replyText.trim());
            }
            RemoteInput.addResultsToIntent(ris, fill, bundle);
            if (Build.VERSION.SDK_INT >= 34) {
                ActivityOptions ao = ActivityOptions.makeBasic();
                ao.setPendingIntentBackgroundActivityStartMode(
                        ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED);
                act.actionIntent.send(ctx, 0, fill, null, null, null, ao.toBundle());
            } else {
                act.actionIntent.send(ctx, 0, fill);
            }
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static boolean isCallSpeakerOn(Context ctx) {
        try {
            AudioManager am = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
            if (am == null) return false;
            if (Build.VERSION.SDK_INT >= 31) {
                AudioDeviceInfo cur = am.getCommunicationDevice();
                return cur != null && cur.getType() == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER;
            }
            return am.isSpeakerphoneOn();
        } catch (Throwable ignored) {
            return false;
        }
    }
}
