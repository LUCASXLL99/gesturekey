package com.gesturekey;

import android.content.Context;
import android.content.SharedPreferences;

public final class GestureKeySettings {
    private GestureKeySettings() {}

    private static final String PREFS      = "gesturekey_settings_v1";

    private static final String KEY_NUM_HANDS          = "num_hands";
    private static final String KEY_DWELL_DELAY_MS     = "dwell_delay_ms";
    private static final String KEY_SHOW_SKELETON      = "show_skeleton";
    private static final String KEY_HAPTIC             = "haptic_enabled";

    private static final String KEY_USE_PALM_KEYBOARD  = "use_palm_keyboard";
    private static final String KEY_PALM_FLEX_ENABLED  = "palm_flex_enabled";

    public static final int     DEFAULT_NUM_HANDS          = 1;
    public static final int     DEFAULT_DWELL_DELAY_MS     = 700;
    public static final boolean DEFAULT_SHOW_SKELETON      = true;
    public static final boolean DEFAULT_HAPTIC             = true;
    public static final boolean DEFAULT_USE_PALM_KEYBOARD  = false;
    public static final boolean DEFAULT_PALM_FLEX_ENABLED  = false;

    public static int getNumHands(Context ctx) {
        return prefs(ctx).getInt(KEY_NUM_HANDS, DEFAULT_NUM_HANDS);
    }

    public static void setNumHands(Context ctx, int n) {
        prefs(ctx).edit().putInt(KEY_NUM_HANDS, n == 2 ? 2 : 1).apply();
    }

    public static int getDwellDelayMs(Context ctx) {
        return prefs(ctx).getInt(KEY_DWELL_DELAY_MS, DEFAULT_DWELL_DELAY_MS);
    }

    public static void setDwellDelayMs(Context ctx, int ms) {
        prefs(ctx).edit().putInt(KEY_DWELL_DELAY_MS, Math.max(200, Math.min(2000, ms))).apply();
    }

    public static boolean isShowSkeleton(Context ctx) {
        return prefs(ctx).getBoolean(KEY_SHOW_SKELETON, DEFAULT_SHOW_SKELETON);
    }

    public static void setShowSkeleton(Context ctx, boolean v) {
        prefs(ctx).edit().putBoolean(KEY_SHOW_SKELETON, v).apply();
    }

    public static boolean isHapticEnabled(Context ctx) {
        return prefs(ctx).getBoolean(KEY_HAPTIC, DEFAULT_HAPTIC);
    }

    public static void setHapticEnabled(Context ctx, boolean v) {
        prefs(ctx).edit().putBoolean(KEY_HAPTIC, v).apply();
    }

    public static boolean isUsePalmKeyboard(Context ctx) {
        return prefs(ctx).getBoolean(KEY_USE_PALM_KEYBOARD, DEFAULT_USE_PALM_KEYBOARD);
    }

    public static void setUsePalmKeyboard(Context ctx, boolean v) {
        prefs(ctx).edit().putBoolean(KEY_USE_PALM_KEYBOARD, v).apply();
    }

    public static boolean isPalmFlexEnabled(Context ctx) {
        return prefs(ctx).getBoolean(KEY_PALM_FLEX_ENABLED, DEFAULT_PALM_FLEX_ENABLED);
    }

    public static void setPalmFlexEnabled(Context ctx, boolean v) {
        prefs(ctx).edit().putBoolean(KEY_PALM_FLEX_ENABLED, v).apply();
    }

    private static SharedPreferences prefs(Context ctx) {
        return ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
