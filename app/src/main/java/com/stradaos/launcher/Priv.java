package com.stradaos.launcher;

import android.content.Context;

/**
 * CarLinkr: verborgen privacymodus voor foto's en video's (7x tikken op «Versión» in Ajustes → Acerca de).
 * Verbergt alleen wat er in beeld komt en wat de navigatie uitspreekt; de opgeslagen gegevens blijven zoals ze zijn.
 */
final class Priv {
    static final String KEY = "priv_mode";
    /** Staat op de kentekenplaat zolang de modus aan is. */
    static final String PLATE = "CARLINKR";
    static volatile boolean on;

    private Priv() { }

    static void load(Context c) { on = c.getSharedPreferences("launcher", 0).getBoolean(KEY, false); }

    /** Plaatsnaam van het weer om te tonen: null = verborgen of onbekend. */
    static String city(Weather.Now n) {
        return on || n == null || n.city == null || n.city.length() == 0 ? null : n.city;
    }

    static String plate(String pl) { return on ? PLATE : Rdw.fmt(pl); }
}
