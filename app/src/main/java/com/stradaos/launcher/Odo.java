package com.stradaos.launcher;

import android.content.Context;
import android.content.SharedPreferences;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;

/**
 * CarLinkr 1.3.0: kilometerteller. Stond eerst in {@link Main} en telde alleen met een km-herinnering aan en met het
 * startscherm vooraan. Nu telt hij zodra er een kilometerstand is ingevuld, en {@link OdoService} houdt hem in leven
 * achter andere apps (CarPlay, Waze). Alles draait op de hoofdthread; de stand staat maar op één plek, dus wat het
 * scherm en de service samen doorgeven telt nooit dubbel.
 */
final class Odo {
    private Odo() { }

    /** Meters die nog niet zijn opgeslagen. */
    private static float pending;
    private static Location last;
    private static long savedAt;
    private static boolean running;
    /** Debug: ook de nagebootste scanner telt mee. */
    static boolean demoCounts;
    /** Het startscherm: ververst wat het van de stand laat zien. */
    static Runnable onChange;

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences("launcher", 0); }

    static float km(SharedPreferences p) { return p.getFloat("odo_base_km", 0) + (p.getFloat("odo_gps_m", 0) + pending) / 1000f; }

    /** Tellen zodra er een stand is ingevuld; een km-herinnering zonder stand telt ook, zoals altijd. */
    static boolean needed(SharedPreferences p) {
        if (p.contains("odo_base_km") || p.getBoolean("oil_on", false)) return true;
        try {
            org.json.JSONArray a = new org.json.JSONArray(p.getString("maint", "[]"));
            for (int i = 0; i < a.length(); i++) if (a.getJSONObject(i).optDouble("km", 0) > 0) return true;
        } catch (Throwable ignored) { }
        return false;
    }

    static boolean allowed(Context c) {
        return Build.VERSION.SDK_INT < 23
            || c.checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION) == android.content.pm.PackageManager.PERMISSION_GRANTED;
    }

    /** Alleen door {@link OdoService}: begint naar de GPS te luisteren. */
    static boolean listen(Context c) {
        if (running) return true;
        try {
            lm(c).requestLocationUpdates(LocationManager.GPS_PROVIDER, 2000, 10, listener(c.getApplicationContext()), android.os.Looper.getMainLooper());
            running = true;
        } catch (Throwable e) { Guard.log("odo: " + e); }
        last = null;
        return running;
    }

    static void unlisten(Context c) {
        try { if (gps != null) lm(c).removeUpdates(gps); } catch (Throwable ignored) { }
        running = false;
        last = null;
        flush(prefs(c));
    }

    private static LocationManager lm(Context c) { return (LocationManager) c.getSystemService(Context.LOCATION_SERVICE); }

    private static LocationListener gps;
    private static LocationListener listener(final Context app) {
        if (gps == null) gps = new LocationListener() {
            public void onLocationChanged(Location l) { try { step(app, l); } catch (Throwable ignored) { } }
            public void onStatusChanged(String p, int st, Bundle e) { }
            public void onProviderEnabled(String p) { }
            public void onProviderDisabled(String p) { }
        };
        return gps;
    }

    static void step(Context c, Location l) {
        if (!Main.validLoc(l)) return;
        SharedPreferences p = prefs(c);
        if (!needed(p)) return;
        // Geeft de OBD-scanner de snelheid door, dan telt de scanner (#52). De GPS volgt alleen de plek, zodat het
        // stuk van de scanner er niet nog eens bij komt als die wegvalt.
        if (obdDistOn(c)) { last = l; return; }
        if (l.hasAccuracy() && l.getAccuracy() > 40) return;
        if (last == null) { last = l; return; }
        float d = last.distanceTo(l);
        float dt = Math.max(1, secs(last, l));
        if (d < 20) return;                              // ruis van de GPS terwijl de auto stilstaat
        if (d / dt > 70) { last = l; return; }           // onmogelijke sprong (> 250 km/u)
        last = l;
        add(p, d);
    }

    /** Seconden tussen twee plekken, los van de klok: die verspringt als het scherm hem na het starten gelijkzet. */
    private static float secs(Location a, Location b) {
        if (Build.VERSION.SDK_INT >= 17 && a.getElapsedRealtimeNanos() > 0 && b.getElapsedRealtimeNanos() > 0)
            return (b.getElapsedRealtimeNanos() - a.getElapsedRealtimeNanos()) / 1e9f;
        return (b.getTime() - a.getTime()) / 1000f;
    }

    /** Telt meters op; opslaan om de 100 m of 30 s, want bij contact uit valt de stroom zomaar weg. */
    private static void add(SharedPreferences p, float d) {
        pending += d;
        if (pending >= 100 || SystemClock.elapsedRealtime() - savedAt > 30000) flush(p);
    }

    static void flush(SharedPreferences p) {
        if (pending <= 0) return;
        p.edit().putFloat("odo_gps_m", p.getFloat("odo_gps_m", 0) + pending).apply();
        pending = 0;
        savedAt = SystemClock.elapsedRealtime();
        changed();
    }

    /** De stand is met de hand (of uit een kopie) gezet: wat nog openstond hoort bij de oude stand. */
    static void drop() { pending = 0; }
    /** Debug: vergeet de laatste plek. */
    static void forget() { last = null; }

    private static void changed() {
        Runnable r = onChange;
        if (r != null) try { r.run(); } catch (Throwable ignored) { }
    }

    private static boolean obdOn(SharedPreferences p) { return p.getBoolean("obd_on", false); }

    /** De nagebootste auto telt niet mee (behalve in de test). */
    static boolean demoAddr(Context c) {
        SharedPreferences p = prefs(c);
        return "demo".equals(p.getString("obd_addr", "demo")) && !demoCounts
            && !(c.getPackageName().endsWith(".debug") && p.getBoolean("obd_speed_demo", false));
    }

    /** De scanner geeft nu de snelheid door (laatste meting binnen Obd.DIST_GAP_MS, #120). */
    private static boolean obdDistOn(Context c) {
        return obdOn(prefs(c)) && Obd.status == Obd.LIVE && Obd.SPEED.has()
            && SystemClock.elapsedRealtime() - Obd.SPEED.at <= Obd.DIST_GAP_MS && !demoAddr(c);
    }

    /** De auto gaf pas nog zijn eigen kilometerstand door (PID A6). */
    static boolean fromCar(Context c) {
        return obdOn(prefs(c)) && Obd.ODO.has() && Obd.ODO.value > 0
            && SystemClock.elapsedRealtime() - Obd.ODO.at < 120000 && !demoAddr(c);
    }

    /**
     * #52: kilometers van de OBD-scanner. Geeft de auto zijn eigen stand (PID A6), dan geldt die; anders telt de
     * afgelegde afstand volgens de snelheid van de scanner. Bij elke meting van de scanner.
     */
    static void obd(Context c) {
        double m = Obd.takeDistance();
        SharedPreferences p = prefs(c);
        if (!obdOn(p) || demoAddr(c)) return;
        if (fromCar(c)) {
            float km = Obd.ODO.value;
            if (Math.abs(km - p.getFloat("odo_base_km", -1)) >= 0.1f || p.getFloat("odo_gps_m", 0) != 0 || pending != 0) {
                pending = 0;
                p.edit().putFloat("odo_base_km", km).putFloat("odo_gps_m", 0).apply();
                changed();
            }
            return;
        }
        if (m > 0 && needed(p)) add(p, (float) m);
    }
}
