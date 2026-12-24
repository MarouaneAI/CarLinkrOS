package com.stradaos.launcher;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Context;

/** 2.49: notificación silenciosa para un servicio que Android 8+ obliga a poner en primer plano (solo API 26+). */
final class FgNote {
    private FgNote() { }
    private static final String CHANNEL = "pantalla";

    static Notification build(Context c, String title, String text) {
        return build(c, CHANNEL, I18n.t("Música de la pantalla"), title, text);
    }

    static Notification build(Context c, String id, String name, String title, String text) {
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm.getNotificationChannel(id) == null) {
            NotificationChannel ch = new NotificationChannel(id, name, NotificationManager.IMPORTANCE_MIN);
            ch.setShowBadge(false);
            nm.createNotificationChannel(ch);
        }
        return new Notification.Builder(c, id).setSmallIcon(R.drawable.ic_launcher)
            .setContentTitle(title).setContentText(text).setOngoing(true).build();
    }
}
