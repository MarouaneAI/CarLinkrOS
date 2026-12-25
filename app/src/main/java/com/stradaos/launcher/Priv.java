package com.stradaos.launcher;

import android.content.Context;

/**
 * CarLinkr: verborgen privacymodus voor foto's en video's (7x tikken op «Versión» in Ajustes → Acerca de).
 * Verbergt alleen wat er in beeld komt en wat de navigatie uitspreekt; de opgeslagen gegevens blijven zoals ze zijn.
 */
final class Priv {
    static final String KEY = "priv_mode";
    static volatile boolean on;
    /** Voorbeeldplek op de kaart: de Dam in Amsterdam. */
    static final double LAT = 52.3731, LON = 4.8926;

    private Priv() { }

    static void load(Context c) { on = c.getSharedPreferences("launcher", 0).getBoolean(KEY, false); }

    /** Plaatsnaam van het weer om te tonen: null = verborgen of onbekend. */
    static String city(Weather.Now n) {
        return on || n == null || n.city == null || n.city.length() == 0 ? null : n.city;
    }

    /** Melding van de scanner: in de privacymodus zonder Bluetooth- of netwerkadres. */
    static String msg(String m) {
        return !on || m == null ? m : m.replaceAll("(?i)[0-9a-f]{2}([:-][0-9a-f]{2}){5}|/?\\d{1,3}(\\.\\d{1,3}){3}(:\\d+)?", "•••");
    }

    /** Kenteken om te tonen: in de privacymodus een voorbeeld in de vorm van het gekozen land. */
    static String plate(String pl, boolean be) { return !on ? Rdw.fmt(pl) : be ? "1-ABC-123" : "AB-123-C"; }

    /** Naam van een bestand, map of apparaat om te tonen; in de privacymodus alleen de soort met een nummer. */
    static String name(String real, String kind, int n) { return on ? I18n.t(kind) + " " + n : real; }

    /** APK-datum om te tonen: in de privacymodus een voorbeeld, acht maanden vooruit. */
    static long apk(long ad) { return on && ad > 0 ? System.currentTimeMillis() + 240L * 86400000L : ad; }

    /** Weggetikt voor een foto; komt terug na opnieuw inschakelen of opnieuw starten. */
    static boolean badgeHidden;
    private static final String BADGE = "priv_badge";

    /** Klein oogje op de rand van het scherm zolang de modus aan is. Ligt boven alles in het venster, ook na rebuild(). */
    static void badge(android.app.Activity a) {
        final android.view.ViewGroup box = (android.view.ViewGroup) a.findViewById(android.R.id.content);
        if (box == null) return;
        android.view.View old = box.findViewWithTag(BADGE);
        boolean show = on && !badgeHidden;
        if (old != null) box.removeView(old);
        if (!show) return;
        final float d = a.getResources().getDisplayMetrics().density;
        android.view.View v = new android.view.View(a) {
            private final android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
            @Override protected void onDraw(android.graphics.Canvas c) {
                float cx = getWidth() - 14 * d, cy = getHeight() / 2f, w = 8 * d, h = 5 * d;
                p.setStyle(android.graphics.Paint.Style.FILL);
                p.setColor(0x80000000);
                c.drawCircle(cx, cy, 12 * d, p);
                p.setColor(0xD9FFFFFF);
                p.setStyle(android.graphics.Paint.Style.STROKE);
                p.setStrokeWidth(1.5f * d);
                android.graphics.Path e = new android.graphics.Path();
                e.moveTo(cx - w, cy);
                e.quadTo(cx, cy - 2 * h, cx + w, cy);
                e.quadTo(cx, cy + 2 * h, cx - w, cy);
                c.drawPath(e, p);
                c.drawCircle(cx, cy, 2 * d, p);
                c.drawLine(cx - 6 * d, cy + 6 * d, cx + 6 * d, cy - 6 * d, p);
            }
        };
        v.setTag(BADGE);
        v.setContentDescription(I18n.t("Modo privacidad activado"));
        v.setOnClickListener(new android.view.View.OnClickListener() { public void onClick(android.view.View x) {
            badgeHidden = true;
            box.removeView(x);
        }});
        box.addView(v, new android.widget.FrameLayout.LayoutParams((int) (40 * d), (int) (40 * d), android.view.Gravity.RIGHT | android.view.Gravity.CENTER_VERTICAL));
    }
}
