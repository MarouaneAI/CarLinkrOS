package com.stradaos.launcher;

import android.annotation.TargetApi;
import android.app.Activity;
import android.os.Handler;
import android.os.IBinder;
import android.window.TrustedPresentationThresholds;

import java.util.concurrent.Executor;
import java.util.function.Consumer;

/**
 * Android 15+: cuánto de CarLinkrOS se ve de verdad, descontando las ventanas de otras apps que lo tapan. Sirve para saber si la
 * ventana de Waze o Maps quedó escondida donde las ventanas flotan siempre encima. Va aparte: esas clases no existen antes.
 */
@TargetApi(35)
final class MapSeen implements Consumer<Boolean> {
    private final Activity a;
    private final Runnable onChange;
    private boolean on;
    /** 1 se ve casi todo, 0 algo lo tapa, -1 todavía no se sabe. */
    int seen = -1;

    MapSeen(Activity a, Runnable onChange) { this.a = a; this.onChange = onChange; }

    boolean start(IBinder token, final Handler h) {
        if (on || token == null) return on;
        try {
            // la ventana de la app tapa cerca de la mitad; la barra de estado y la de navegación no llegan al 15 %
            a.getWindowManager().registerTrustedPresentationListener(token, new TrustedPresentationThresholds(1f, 0.75f, 50),
                new Executor() { public void execute(Runnable r) { h.post(r); } }, this);
            on = true;
        } catch (Throwable e) { Guard.log("Ventana del mapa: no se puede medir si se ve: " + e); }
        return on;
    }

    void stop() {
        if (!on) return;
        on = false;
        try { a.getWindowManager().unregisterTrustedPresentationListener(this); } catch (Throwable ignored) { }
    }

    @Override public void accept(Boolean b) {
        seen = b != null && b ? 1 : 0;
        onChange.run();
    }
}
