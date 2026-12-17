/*
 * GPL-3.0-or-later
 * Receives lower-display state updates from the shell/root UserService when the app UI
 * is closed so the status notification stays accurate without background FGS restrictions.
 */
package com.duo.displaypower;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public class DuoNotifReceiver extends BroadcastReceiver {
    public static final String EXTRA_LOWER_OFF = "lower_off";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null) return;
        boolean lowerOff = intent.getBooleanExtra(EXTRA_LOWER_OFF, false);
        DuoPrefs.setDesiredOff(context, lowerOff);
        DuoNotification.updateLowerOffNotification(context, lowerOff);
    }
}
