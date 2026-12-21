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
        SharedPreferences p = Prefs.get(context);

        String title = "DYNAMIC BAR";
        String badge = "LIVE";

        // No clock, no battery % — strictly live activity state!
        JSONObject media = DynamicNotifService.getActiveMediaJson(context);
        if (media.optBoolean("active", false) && media.optBoolean("playing", false)) {
            title = media.optString("title", "Music Playing");
            badge = "PLAY";
        } else {
            try {
                String call = p.getString(Prefs.KEY_LAST_CALL, "");
                if (!call.isEmpty()) {
                    title = new JSONObject(call).optString("title", "Call");
                    badge = "CALL";
                } else {
                    String del = p.getString(Prefs.KEY_LAST_DELIVERY, "");
                    if (!del.isEmpty()) {
                        JSONObject d = new JSONObject(del);
                        title = d.optString("app", "Order");
                        badge = d.optInt("progress", -1) >= 0 ? d.optInt("progress") + "%" : "ORDER";
                    } else {
                        String nav = p.getString(Prefs.KEY_LAST_NAV, "");
                        if (!nav.isEmpty()) {
                            title = new JSONObject(nav).optString("title", "Maps");
                            badge = "NAV";
                        } else {
                            long t = p.getLong(Prefs.KEY_LAST_SHORT_TIME, 0L);
                            if (System.currentTimeMillis() - t < 15 * 60 * 1000L) {
                                String s = p.getString(Prefs.KEY_LAST_SHORT_STATUS, "");
                                if (!s.isEmpty()) { title = s; badge = "NEW"; }
                            } else {
                                String w = p.getString(Prefs.KEY_WEATHER_JSON, "");
                                if (!w.isEmpty()) {
                                    JSONObject wo = new JSONObject(w);
                                    title = wo.optString("city", "Weather");
                                    badge = wo.optInt("temp") + "°C";
                                }
                            }
                        }
                    }
                }
            } catch (Throwable ignored) {}
        }

        if (title.length() > 20) title = title.substring(0, 20) + "…";
        views.setTextViewText(R.id.widget_status, title);
        views.setTextViewText(R.id.widget_battery, badge);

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
