package com.stradaos.launcher;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** «Abrir CarLinkrOS al encender»: para pantallas que siempre arrancan en su menú de fábrica (funciona en Android 4 a 9). */
public class BootReceiver extends BroadcastReceiver {
    /** CarLinkr: CarLinkrOS heeft sinds het starten al een andere app geopend (bijv. CarPlay). Een laat opstartsein haalt die niet weg. */
    static volatile boolean appOpened;

    @Override public void onReceive(Context c, Intent i) {
        OdoService.sync(c);   // CarLinkr: de kilometerteller loopt vanaf het aanzetten, ook als eerst CarPlay opent
        if (!c.getSharedPreferences("launcher", 0).getBoolean("boot_open", false)) return;
        if (appOpened && i != null && Intent.ACTION_BOOT_COMPLETED.equals(i.getAction())) return;
        open(c);
    }

    static void open(Context c) {
        try {
            c.startActivity(new Intent(c, Main.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT));
        } catch (Throwable ignored) { }
    }
}
