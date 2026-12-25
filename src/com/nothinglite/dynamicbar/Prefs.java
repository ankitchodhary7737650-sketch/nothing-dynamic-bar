package com.nothinglite.dynamicbar;

import android.content.Context;
import android.content.SharedPreferences;

public final class Prefs {
    public static final String NAME = "nothing_dynamic_prefs_v4";

    public static final String KEY_WIDTH = "bar_width_dp";
    public static final String KEY_HEIGHT = "bar_height_dp";
    public static final String KEY_POPUP_WIDTH = "bar_popup_width_pct";
    public static final String KEY_RADIUS = "bar_radius_dp";
    public static final String KEY_TOP_OFFSET = "bar_top_dp";
    public static final String KEY_POPUP_DROP_DP = "bar_popup_drop_dp";
    public static final String KEY_POPUP_POS = "bar_popup_pos";         // top | bottom | center
    public static final String KEY_POPUP_ANIM = "bar_popup_anim";       // iphone_island | android_drop | bottom_rise | liquid_bloom | side_glide | nothing_flip
    public static final String KEY_POPUP_X_DP = "bar_popup_x_dp";
    public static final String KEY_POPUP_HEIGHT_DP = "bar_popup_height_dp";
    public static final String KEY_POPUP_RADIUS_DP = "bar_popup_rad_dp";
    public static final String KEY_IDLE_GLOW_PCT = "bar_idle_glow_pct";       // 0 = completely hidden, 100 = bright glow
    public static final String KEY_GLASS_OPACITY_PCT = "bar_glass_opacity";   // 35..95 (default 68% = soft see-through glass!)
    public static final String KEY_FACE_UNLOCK_ANIM = "bar_face_unlock_anim";
    public static final String KEY_UNLOCK_STYLE = "bar_unlock_style"; // rgb_ring | blue_glow | check_glow | padlock_unlock | pill_unlocked | nothing_red
    public static final String KEY_LOCK_STYLE = "bar_lock_style";     // lock_pill | lock_glow | lock_face
    public static final String KEY_X_OFFSET = "bar_x_dp";
    public static final String KEY_DARK_PILL = "bar_dark_pill";
    public static final String KEY_GLYPH = "bar_liquid_glow";
    public static final String KEY_HIDE_IDLE = "bar_hide_idle";
    public static final String KEY_ALWAYS_PILL = "bar_always_pill";
    public static final String KEY_PILL_RED_DOT = "bar_pill_red_dot";
    public static final String KEY_PILL_FACE_ICON = "bar_pill_face_icon";
    public static final String KEY_PILL_WAVE_LINES = "bar_pill_wave_lines";
    public static final String KEY_AUTO_HIDE_SEC = "bar_auto_hide_sec";
    public static final String KEY_LOCK_BAR = "bar_lock_screen";

    // New v4.0 video features
    public static final String KEY_BG_COLOR = "bar_bg_hex";
    public static final String KEY_BORDER_STYLE = "bar_border_style"; // liquid | neon_liquid | rainbow | crimson | emerald | off
    public static final String KEY_NOTIF_STYLE = "bar_notif_style";   // expanded | small
    public static final String KEY_SHOW_LANDSCAPE = "bar_landscape_v42";
    public static final String KEY_SWIPE_DISMISS = "bar_swipe_dismiss";
    public static final String KEY_HIDE_SENSITIVE = "bar_hide_sensitive";
    public static final String KEY_CALL_END_BTN = "bar_call_end_btn";
    public static final String KEY_MUSIC_FF = "bar_music_ff";
    public static final String KEY_SHOW_LYRICS = "bar_show_lyrics";
    public static final String KEY_POPUP_SCROLL = "bar_popup_scroll";
    public static final String KEY_NOTHING_MODE = "bar_nothing_dot_mode";
    public static final String KEY_NOTHING2_MODE = "bar_nothing2_mode";
    public static final String KEY_IPHONE_MODE = "bar_iphone_mode";
    public static final String KEY_BAR_ENABLED = "bar_master_enabled";
    public static final String KEY_SYSTEM_RINGER = "bar_sys_ringer";
    public static final String KEY_BT_POPUP = "bar_bt_popup";
    public static final String KEY_BLOCKED_APPS = "bar_blocked_apps_csv";
    public static final String KEY_TITLE_SP = "bar_title_sp";
    public static final String KEY_SUB_SP = "bar_sub_sp";
    public static final String KEY_CHARGE_ANIM = "bar_charge_anim";

    public static final String KEY_NOTIF_LIST = "real_notif_list_json";
    public static final String KEY_LAST_CALL = "real_active_call_json";
    public static final String KEY_LAST_DELIVERY = "real_active_delivery_json";
    public static final String KEY_LAST_NAV = "real_active_nav_json";
    public static final String KEY_LAST_SPORT_NOTIF = "real_sport_notif_json";
    public static final String KEY_LAST_SHORT_STATUS = "last_short_status";
    public static final String KEY_LAST_SHORT_TIME = "last_short_time";

    public static final String KEY_CITY = "weather_city";
    public static final String KEY_LAT = "weather_lat";
    public static final String KEY_LON = "weather_lon";
    public static final String KEY_WEATHER_JSON = "weather_last_json";

    public static final String KEY_TIMER_END_MS = "timer_end_ms";
    public static final String KEY_TIMER_TOTAL_SEC = "timer_total_sec";

    private Prefs() {}

    public static SharedPreferences get(Context ctx) {
        return ctx.getSharedPreferences(NAME, Context.MODE_PRIVATE);
    }

    public static int getWidthDp(Context ctx) { return get(ctx).getInt(KEY_WIDTH, 118); }
    public static int getHeightDp(Context ctx) { return get(ctx).getInt(KEY_HEIGHT, 34); }
    public static int getPopupWidthPct(Context ctx) { return get(ctx).getInt(KEY_POPUP_WIDTH, 96); }
    public static int getRadiusDp(Context ctx) { return get(ctx).getInt(KEY_RADIUS, 26); }
    public static int getTopOffsetDp(Context ctx) { return get(ctx).getInt(KEY_TOP_OFFSET, 4); }
    public static int getPopupDropDp(Context ctx) { return get(ctx).getInt(KEY_POPUP_DROP_DP, 36); }
    public static String getPopupPos(Context ctx) { return get(ctx).getString(KEY_POPUP_POS, "top"); }
    public static String getPopupAnim(Context ctx) { return get(ctx).getString(KEY_POPUP_ANIM, "iphone_island"); }
    public static int getPopupXdp(Context ctx) { return get(ctx).getInt(KEY_POPUP_X_DP, 0); }
    public static int getPopupHeightDp(Context ctx) { return get(ctx).getInt(KEY_POPUP_HEIGHT_DP, 0); } // 0 = auto
    public static int getPopupRadiusDp(Context ctx) { return get(ctx).getInt(KEY_POPUP_RADIUS_DP, 26); }
    public static int getIdleGlowPct(Context ctx) { return get(ctx).getInt(KEY_IDLE_GLOW_PCT, 0); }
    public static int getGlassOpacityPct(Context ctx) { return get(ctx).getInt(KEY_GLASS_OPACITY_PCT, 68); }
    public static boolean isFaceUnlockAnim(Context ctx) { return get(ctx).getBoolean(KEY_FACE_UNLOCK_ANIM, true); }
    public static String getUnlockStyle(Context ctx) { return get(ctx).getString(KEY_UNLOCK_STYLE, "rgb_ring"); }
    public static String getLockStyle(Context ctx) { return get(ctx).getString(KEY_LOCK_STYLE, "lock_glow"); }
    public static int getXOffsetDp(Context ctx) { return get(ctx).getInt(KEY_X_OFFSET, 0); }
    public static boolean isDarkPill(Context ctx) { return get(ctx).getBoolean(KEY_DARK_PILL, true); }
    public static boolean isGlyphEnabled(Context ctx) { return get(ctx).getBoolean(KEY_GLYPH, true); }
    public static boolean isHideIdle(Context ctx) { return get(ctx).getBoolean(KEY_HIDE_IDLE, true); }
    public static boolean isAlwaysPill(Context ctx) { return get(ctx).getBoolean(KEY_ALWAYS_PILL, false); }
    public static boolean isPillRedDot(Context ctx) { return get(ctx).getBoolean(KEY_PILL_RED_DOT, false); }
    public static boolean isPillFaceIcon(Context ctx) { return get(ctx).getBoolean(KEY_PILL_FACE_ICON, true); }
    public static boolean isPillWaveLines(Context ctx) { return get(ctx).getBoolean(KEY_PILL_WAVE_LINES, true); }
    public static int getAutoHideSec(Context ctx) { return get(ctx).getInt(KEY_AUTO_HIDE_SEC, 3); }
    public static boolean isLockBarEnabled(Context ctx) { return get(ctx).getBoolean(KEY_LOCK_BAR, true); }

    public static String getBgHex(Context ctx) { return get(ctx).getString(KEY_BG_COLOR, "#06080D"); }
    public static String getBorderStyle(Context ctx) { return get(ctx).getString(KEY_BORDER_STYLE, "liquid"); }
    public static String getNotifStyle(Context ctx) { return get(ctx).getString(KEY_NOTIF_STYLE, "expanded"); }
    public static boolean isShowLandscape(Context ctx) { return get(ctx).getBoolean(KEY_SHOW_LANDSCAPE, false); }
    public static boolean isSwipeDismiss(Context ctx) { return get(ctx).getBoolean(KEY_SWIPE_DISMISS, true); }
    public static boolean isHideSensitive(Context ctx) { return get(ctx).getBoolean(KEY_HIDE_SENSITIVE, false); }
    public static boolean isCallEndBtn(Context ctx) { return get(ctx).getBoolean(KEY_CALL_END_BTN, true); }
    public static boolean isMusicFf(Context ctx) { return get(ctx).getBoolean(KEY_MUSIC_FF, true); }
    public static boolean isShowLyrics(Context ctx) { return get(ctx).getBoolean(KEY_SHOW_LYRICS, true); }
    public static boolean isPopupScroll(Context ctx) { return get(ctx).getBoolean(KEY_POPUP_SCROLL, true); }
    public static boolean isNothingMode(Context ctx) { return get(ctx).getBoolean(KEY_NOTHING_MODE, false); }
    public static boolean isNothing2Mode(Context ctx) { return get(ctx).getBoolean(KEY_NOTHING2_MODE, false); }
    public static boolean isIphoneMode(Context ctx) { return get(ctx).getBoolean(KEY_IPHONE_MODE, false); }
    public static boolean isBarEnabled(Context ctx) { return get(ctx).getBoolean(KEY_BAR_ENABLED, true); }
    public static boolean isSysRinger(Context ctx) { return get(ctx).getBoolean(KEY_SYSTEM_RINGER, true); }
    public static boolean isBtPopup(Context ctx) { return get(ctx).getBoolean(KEY_BT_POPUP, true); }
    public static int getTitleSp(Context ctx) { return get(ctx).getInt(KEY_TITLE_SP, 15); }
    public static int getSubSp(Context ctx) { return get(ctx).getInt(KEY_SUB_SP, 11); }
    public static boolean isChargeAnim(Context ctx) { return get(ctx).getBoolean(KEY_CHARGE_ANIM, false); }

    public static boolean isAppBlocked(Context ctx, String pkg) {
        if (pkg == null || pkg.isEmpty()) return false;
        String csv = get(ctx).getString(KEY_BLOCKED_APPS, "");
        if (csv == null || csv.isEmpty()) return false;
        for (String item : csv.split(",")) {
            if (pkg.equalsIgnoreCase(item.trim())) return true;
        }
        return false;
    }
}
