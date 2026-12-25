package com.nothinglite.dynamicbar;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;

import java.net.HttpURLConnection;
import java.net.URL;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Lightweight, privacy-safe anonymous install & daily-active-user counter.
 * Sends ONLY anonymous "+1" integer pings (no device ID, no name, no email, no location).
 */
final class UsageCounter {

    private static final String PREFS = "ndb_usage_stats";
    private static final String BASE_HIT = "https://countapi.mileshilliard.com/api/v1/hit/";
    private static final String PREFIX = "abstudio_ndb_9f4e2a_";

    private static final AtomicBoolean IN_FLIGHT = new AtomicBoolean(false);
    private static volatile String lastCompletedDay = "";

    private UsageCounter() {}

    static void ping(Context ctx) {
        if (ctx == null) return;
        final Context appCtx = ctx.getApplicationContext();
        final String today = todayIst();

        // Fast-path: if today's active ping & install ping are already done, skip spawning a thread
        SharedPreferences sp = appCtx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String verKey = getSafeVersionKey(appCtx);
        boolean needInstallTotal = !sp.getBoolean("install_total_done", false);
        boolean needInstallDay = !sp.getBoolean("install_day_done", false);
        boolean needDau = !today.equals(sp.getString("dau_day", ""));
        boolean needVer = !verKey.isEmpty() && !verKey.equals(sp.getString("ver_done", ""));

        if (!needInstallTotal && !needInstallDay && !needDau && !needVer) {
            lastCompletedDay = today;
            return;
        }
        if (today.equals(lastCompletedDay) && !needInstallTotal && !needInstallDay && !needVer) {
            return;
        }
        if (!IN_FLIGHT.compareAndSet(false, true)) {
            return;
        }

        Thread t = new Thread(() -> {
            try {
                SharedPreferences prefs = appCtx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
                SharedPreferences.Editor ed = prefs.edit();
                boolean changed = false;

                boolean doneTotal = prefs.getBoolean("install_total_done", false);
                boolean doneDay = prefs.getBoolean("install_day_done", false);
                boolean doneDau = today.equals(prefs.getString("dau_day", ""));
                boolean doneVer = verKey.isEmpty() || verKey.equals(prefs.getString("ver_done", ""));

                if (!doneTotal) {
                    if (hitKey(PREFIX + "installs_total")) {
                        ed.putBoolean("install_total_done", true);
                        doneTotal = true;
                        changed = true;
                    }
                }
                if (!doneDay) {
                    if (hitKey(PREFIX + "installs_" + today)) {
                        ed.putBoolean("install_day_done", true);
                        doneDay = true;
                        changed = true;
                    }
                }
                if (!doneDau) {
                    if (hitKey(PREFIX + "dau_" + today)) {
                        ed.putString("dau_day", today);
                        doneDau = true;
                        changed = true;
                    }
                }
                if (!doneVer) {
                    if (hitKey(PREFIX + "ver_" + verKey)) {
                        ed.putString("ver_done", verKey);
                        doneVer = true;
                        changed = true;
                    }
                }

                if (changed) {
                    ed.apply();
                }
                if (doneTotal && doneDay && doneDau && doneVer) {
                    lastCompletedDay = today;
                }
            } catch (Throwable ignored) {
                // Never affect app UX or crash
            } finally {
                IN_FLIGHT.set(false);
            }
        }, "ndb-usage-ping");
        t.setPriority(Thread.MIN_PRIORITY);
        t.setDaemon(true);
        t.start();
    }

    private static String todayIst() {
        SimpleDateFormat sdf = new SimpleDateFormat("yyyyMMdd", Locale.US);
        sdf.setTimeZone(TimeZone.getTimeZone("Asia/Kolkata"));
        return sdf.format(new Date());
    }

    private static String getSafeVersionKey(Context ctx) {
        try {
            PackageInfo pi = ctx.getPackageManager().getPackageInfo(ctx.getPackageName(), 0);
            String v = pi != null && pi.versionName != null ? pi.versionName : "";
            return v.replaceAll("[^0-9A-Za-z]", "_");
        } catch (Throwable ignored) {
            return "";
        }
    }

    private static boolean hitKey(String key) {
        HttpURLConnection conn = null;
        try {
            URL url = new URL(BASE_HIT + key);
            conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(5000);
            conn.setReadTimeout(5000);
            conn.setUseCaches(false);
            conn.setRequestProperty("User-Agent", "NothingDynamicBar/1.11");
            int code = conn.getResponseCode();
            return code >= 200 && code < 300;
        } catch (Throwable ignored) {
            return false;
        } finally {
            if (conn != null) {
                try { conn.disconnect(); } catch (Throwable ignored) {}
            }
        }
    }
}
