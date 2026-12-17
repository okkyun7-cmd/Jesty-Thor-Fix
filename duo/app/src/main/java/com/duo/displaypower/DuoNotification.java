/*
 * GPL-3.0-or-later
 * Shows a low-priority notification ONLY while the lower display is True OFF,
 * with the recovery hint ("복구: 전원 버튼으로 잠자기→깨우기").
 */
package com.duo.displaypower;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;

public final class DuoNotification {
    public static final String CHANNEL_ID = "duo_lower_off";
    public static final int NOTIF_ID_LOWER_OFF = 2001;
    public static final int NOTIF_ID_WAKE_FGS = 2002;

    private DuoNotification() {}

    public static void ensureChannel(Context ctx) {
        NotificationManager nm = ctx.getSystemService(NotificationManager.class);
        if (nm == null) return;
        NotificationChannel ch = new NotificationChannel(
                CHANNEL_ID, "하단 화면 전원 상태", NotificationManager.IMPORTANCE_LOW);
        ch.setDescription("하단 화면이 진짜 꺼져 있는 동안 복구 안내를 표시합니다.");
        nm.createNotificationChannel(ch);
    }

    public static Notification buildLowerOffNotification(Context ctx) {
        ensureChannel(ctx);
        Intent openIntent = new Intent(ctx, MainActivity.class);
        PendingIntent pi = PendingIntent.getActivity(
                ctx, 0, openIntent, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        return new Notification.Builder(ctx, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.ic_lock_power_off)
                .setContentTitle("하단 화면 진짜 꺼짐 (True OFF)")
                .setContentText("복구: 전원 버튼으로 잠자기→깨우기")
                .setOngoing(true)
                .setContentIntent(pi)
                .build();
    }

    public static void updateLowerOffNotification(Context ctx, boolean lowerIsTrueOff) {
        NotificationManager nm = ctx.getSystemService(NotificationManager.class);
        if (nm == null) return;
        if (lowerIsTrueOff && DuoPrefs.isShowNotif(ctx)) {
            nm.notify(NOTIF_ID_LOWER_OFF, buildLowerOffNotification(ctx));
        } else {
            nm.cancel(NOTIF_ID_LOWER_OFF);
        }
    }
}
