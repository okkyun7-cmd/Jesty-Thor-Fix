/*
 * GPL-3.0-or-later
 * Persistent user settings for Duo Display Power.
 */
package com.duo.displaypower;

import android.content.Context;
import android.content.SharedPreferences;

public final class DuoPrefs {
    public static final String WAKE_STOCK = "stock";
    public static final String WAKE_ALWAYS_OFF = "always_off";
    public static final String WAKE_ALWAYS_ON = "always_on";

    private static final String PREF = "duo_display_power";
    private static final String KEY_ENABLED = "enabled";
    private static final String KEY_WAKE_POLICY = "wake_policy";
    private static final String KEY_DESIRED_OFF = "desired_off";
    private static final String KEY_SHOW_NOTIF = "show_notif";

    private DuoPrefs() {}

    private static SharedPreferences sp(Context ctx) {
        return ctx.getApplicationContext().getSharedPreferences(PREF, Context.MODE_PRIVATE);
    }

    public static boolean isEnabled(Context ctx) {
        return sp(ctx).getBoolean(KEY_ENABLED, true);
    }

    public static void setEnabled(Context ctx, boolean v) {
        sp(ctx).edit().putBoolean(KEY_ENABLED, v).apply();
    }

    public static String getWakePolicy(Context ctx) {
        return sp(ctx).getString(KEY_WAKE_POLICY, WAKE_STOCK);
    }

    public static void setWakePolicy(Context ctx, String policy) {
        sp(ctx).edit().putString(KEY_WAKE_POLICY, policy).apply();
    }

    public static boolean isDesiredOff(Context ctx) {
        return sp(ctx).getBoolean(KEY_DESIRED_OFF, false);
    }

    public static void setDesiredOff(Context ctx, boolean off) {
        sp(ctx).edit().putBoolean(KEY_DESIRED_OFF, off).apply();
    }

    public static boolean isShowNotif(Context ctx) {
        return sp(ctx).getBoolean(KEY_SHOW_NOTIF, false);
    }

    public static void setShowNotif(Context ctx, boolean show) {
        sp(ctx).edit().putBoolean(KEY_SHOW_NOTIF, show).apply();
    }
}
