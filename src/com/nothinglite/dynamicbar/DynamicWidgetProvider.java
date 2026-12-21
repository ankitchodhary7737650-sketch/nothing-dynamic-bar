package com.nothinglite.dynamicbar;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.os.BatteryManager;
import android.widget.RemoteViews;

import org.json.JSONObject;

public class DynamicWidgetProvider extends AppWidgetProvider {

    public static final String ACTION_REFRESH = "com.nothinglite.dynamicbar.ACTION_WIDGET_REFRESH";

    @Override
    public void onUpdate(Context context, AppWidgetManager manager, int[] appWidgetIds) {
        for (int id : appWidgetIds) updateOne(context, manager, id);
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        super.onReceive(context, intent);
        if (ACTION_REFRESH.equals(intent.getAction())) refreshAll(context);
    }

    public static void refreshAll(Context context) {
        AppWidgetManager mgr = AppWidgetManager.getInstance(context);
        ComponentName cn = new ComponentName(context, DynamicWidgetProvider.class);
        int[] ids = mgr.getAppWidgetIds(cn);
        for (int id : ids) updateOne(context, mgr, id);
    }

    private static void updateOne(Context context, AppWidgetManager manager, int widgetId) {
        RemoteViews views = new RemoteViews(context.getPackageName(), R.layout.widget_dynamic);
        int pct = getBatteryPct(context);
        boolean chg = isCharging(context);
        views.setTextViewText(R.id.widget_battery, pct + "%" + (chg ? "+" : ""));

        SharedPreferences p = Prefs.get(context);
        String status = "";
        // Priority: active delivery -> nav -> recent notif -> weather -> charging
        try {
            String del = p.getString(Prefs.KEY_LAST_DELIVERY, "");
            if (!del.isEmpty()) status = new JSONObject(del).optString("app", "ORDER");
        } catch (Throwable ignored) {}
        if (status.isEmpty()) {
            try {
                String nav = p.getString(Prefs.KEY_LAST_NAV, "");
                if (!nav.isEmpty()) status = "MAPS";
            } catch (Throwable ignored) {}
        }
        if (status.isEmpty()) {
            long t = p.getLong(Prefs.KEY_LAST_SHORT_TIME, 0L);
            if (System.currentTimeMillis() - t < 15 * 60 * 1000L) {
                status = p.getString(Prefs.KEY_LAST_SHORT_STATUS, "");
            }
        }
        if (status.isEmpty()) {
            try {
                String w = p.getString(Prefs.KEY_WEATHER_JSON, "");
                if (!w.isEmpty()) {
                    JSONObject wo = new JSONObject(w);
                    status = wo.optInt("temp") + "°C";
                }
            } catch (Throwable ignored) {}
        }
        if (status.isEmpty()) status = chg ? "CHARGING" : "LIVE";
        if (status.length() > 14) status = status.substring(0, 14);
        views.setTextViewText(R.id.widget_status, status);

        Intent launch = new Intent(context, MainActivity.class);
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent pi = PendingIntent.getActivity(
                context, 0, launch, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        views.setOnClickPendingIntent(R.id.widget_pill, pi);
        manager.updateAppWidget(widgetId, views);
    }

    public static JSONObject getBatteryDetails(Context ctx) {
        JSONObject o = new JSONObject();
        try {
            IntentFilter f = new IntentFilter(Intent.ACTION_BATTERY_CHANGED);
            Intent i = ctx.registerReceiver(null, f);
            if (i != null) {
                int lvl = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
                int scale = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
                int pct = (lvl >= 0 && scale > 0) ? Math.round((lvl * 100f) / scale) : 0;
                int st = i.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
                boolean chg = st == BatteryManager.BATTERY_STATUS_CHARGING || st == BatteryManager.BATTERY_STATUS_FULL;
                int plugged = i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0);
                String plugType = "Battery";
                if (plugged == BatteryManager.BATTERY_PLUGGED_AC) plugType = "AC Fast";
                else if (plugged == BatteryManager.BATTERY_PLUGGED_USB) plugType = "USB";
                else if (plugged == BatteryManager.BATTERY_PLUGGED_WIRELESS) plugType = "Wireless";
                int tempTenths = i.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0);
                int volt = i.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0);
                int health = i.getIntExtra(BatteryManager.EXTRA_HEALTH, 0);
                String hTxt = health == BatteryManager.BATTERY_HEALTH_GOOD ? "Good" :
                        health == BatteryManager.BATTERY_HEALTH_OVERHEAT ? "Warm" : "Normal";
                o.put("pct", pct);
                o.put("charging", chg);
                o.put("plugged", plugType);
                o.put("tempC", Math.round(tempTenths / 10.0 * 10.0) / 10.0);
                o.put("voltageMv", volt);
                o.put("health", hTxt);
            }
        } catch (Throwable ignored) {}
        return o;
    }

    public static int getBatteryPct(Context ctx) { return getBatteryDetails(ctx).optInt("pct", 0); }
    public static boolean isCharging(Context ctx) { return getBatteryDetails(ctx).optBoolean("charging", false); }
}
