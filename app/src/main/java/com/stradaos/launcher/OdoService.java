package com.stradaos.launcher;

import android.app.Notification;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.IBinder;

/**
 * CarLinkr 1.3.0: houdt de kilometerteller ({@link Odo}) aan achter andere apps. Android geeft een app op de
 * achtergrond maar een paar keer per uur een GPS-plek; een voorgronddienst krijgt ze allemaal. Start met het scherm
 * mee ({@link BootReceiver}) en Android start hem opnieuw als hij wordt afgesloten.
 */
public class OdoService extends Service implements Obd.Listener {
    private static final int ID = 7313;
    private static boolean on;
    private static long failedAt = -60000;

    /** Zet de dienst aan of uit, naar wat er nu nodig is. */
    static void sync(Context c) { sync(c, false); }

    /**
     * Met het startscherm in beeld opnieuw starten, ook als hij al loopt: Android 11+ geeft een dienst die vanaf het
     * aanzetten draait geen GPS als de locatie op "alleen tijdens gebruik" staat, tot hij vanuit een zichtbare app start.
     */
    static void renew(Context c) { sync(c, true); }

    private static void sync(Context c, boolean visible) {
        boolean want = Odo.needed(Odo.prefs(c)) && Odo.allowed(c);
        if ((want == on && !(want && visible)) || (want && android.os.SystemClock.elapsedRealtime() - failedAt < 60000)) return;
        try {
            Intent i = new Intent(c, OdoService.class);
            if (!want) c.stopService(i);
            else if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i);
            else c.startService(i);
        } catch (Throwable e) { Guard.log("odo-dienst: " + e); }
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        I18n.init(this, Odo.prefs(this));
        startForeground(ID, note());
        if (!Odo.needed(Odo.prefs(this)) || !Odo.allowed(this) || !Odo.listen(this)) { failedAt = android.os.SystemClock.elapsedRealtime(); stopSelf(); return START_NOT_STICKY; }
        on = true;
        Obd.addListener(this);
        return START_STICKY;
    }

    @Override public void onDestroy() {
        on = false;
        Obd.removeListener(this);
        Odo.unlisten(this);
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent intent) { return null; }

    @Override public void onObd() { try { Odo.obd(this); } catch (Throwable ignored) { } }

    @SuppressWarnings("deprecation")
    private Notification note() {
        String title = I18n.t("Kilometraje"), text = I18n.t("CarLinkrOS cuenta los kilómetros que recorres");
        if (Build.VERSION.SDK_INT >= 26) return FgNote.build(this, "odo", title, title, text);
        return new Notification.Builder(this).setSmallIcon(R.drawable.ic_launcher).setContentTitle(title)
            .setContentText(text).setOngoing(true).setPriority(Notification.PRIORITY_MIN).build();
    }
}
