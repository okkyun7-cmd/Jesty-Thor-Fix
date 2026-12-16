/*
 * GPL-3.0-or-later
 * Foreground service used ONLY when "re-apply lower OFF after wake" is active.
 * Listens for ACTION_SCREEN_ON, waits 1 s after upper display is ON, and re-applies power-off.
 */
package com.duo.displaypower;

import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;

public class WakeGuardService extends Service {
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final BroadcastReceiver screenOnReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (!Intent.ACTION_SCREEN_ON.equals(intent.getAction())) return;
            if (!DuoPrefs.isEnabled(context) || !DuoPrefs.isDesiredOff(context)) return;
            if (!ShizukuBridge.shouldReapplyOnWake(context)) return;

            // Verify upper screen is interactive, then wait 1 second before re-applying lower power-off.
            PowerManager pm = context.getSystemService(PowerManager.class);
            if (pm != null && !pm.isInteractive()) return;
            handler.removeCallbacksAndMessages(null);
            handler.postDelayed(() -> new Thread(() -> {
                PowerManager pm2 = context.getSystemService(PowerManager.class);
                if (pm2 != null && !pm2.isInteractive()) return;
                if (ShizukuBridge.isConnected() && DuoPrefs.isDesiredOff(context)) {
                    ShizukuBridge.setLowerPower(context, true, "wake_reapply");
                }
            }).start(), 1000L);
        }
    };

    @Override
    public void onCreate() {
        super.onCreate();
        startForeground(DuoNotification.NOTIF_ID_WAKE_FGS,
                DuoNotification.buildLowerOffNotification(this));
        registerReceiver(screenOnReceiver, new IntentFilter(Intent.ACTION_SCREEN_ON));
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        try { unregisterReceiver(screenOnReceiver); } catch (Exception ignored) {}
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
