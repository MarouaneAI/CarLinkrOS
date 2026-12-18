package com.stradaos.launcher;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * 2.52 (#115, shadowline-dot): unidades de los datos del escáner OBD-II. Por dentro todo se guarda y se compara en
 * métricas (°C, km/h, kPa, L/100 km…), como lo entrega el auto; solo al mostrarlo se pasa a la unidad elegida.
 *
 * Ajuste «obd_units»: auto (como el resto de CarLinkrOS: la velocidad de «Velocidad» y la temperatura del clima),
 * metric, us (°F, mph, psi, mpg y galones de EE. UU.) o uk (°C, mph, psi, mpg y galones imperiales).
 */
final class Units {
    private Units() { }

    static final double MI = 1.609344, GAL_US = 3.785411784, GAL_UK = 4.54609, PSI = 6.894757;

    private static volatile boolean loaded;
    /** Lo que se usa ahora. cons: 0 = L/100 km, 1 = mpg de EE. UU., 2 = mpg imperial. */
    static volatile boolean tempF, miles, psi;
    static volatile int cons;
    static volatile String mode = "auto";

    /** Lee el ajuste (cada vez que cambia algo de unidades en Ajustes, al iniciar el escáner y al armar el inicio). */
    static void load(Context c) {
        if (c == null) return;
        load(c.getSharedPreferences("launcher", Context.MODE_PRIVATE));
    }

    static void load(SharedPreferences p) {
        String m = p.getString("obd_units", "auto");
        int[] f = flags(p, m);
        mode = m;
        tempF = f[0] == 1; miles = f[1] == 1; psi = f[2] == 1; cons = f[3];
        loaded = true;
    }

    /** {°F, millas, psi, consumo} para un modo, sin cambiar lo que se usa ahora. */
    private static int[] flags(SharedPreferences p, String m) {
        if ("metric".equals(m)) return new int[]{0, 0, 0, 0};
        if ("us".equals(m)) return new int[]{1, 1, 1, 1};
        if ("uk".equals(m)) return new int[]{0, 1, 1, 2};
        // como el resto de CarLinkrOS: mph si la velocidad va en mph (o el país las usa), °F si el clima va en °F
        String u = p.getString("speed_unit", "auto");
        String country = java.util.Locale.getDefault().getCountry();
        boolean mph = "mph".equals(u) || (!"kmh".equals(u)
            && ("US".equals(country) || "GB".equals(country) || "LR".equals(country) || "MM".equals(country)));
        return new int[]{"F".equals(p.getString("temp_unit", "C")) ? 1 : 0, mph ? 1 : 0, mph ? 1 : 0, mph ? ("GB".equals(country) ? 2 : 1) : 0};
    }

    /** «°F · mph · psi · mpg (US)» de un modo (para la lista de Ajustes). */
    static String summaryFor(SharedPreferences p, String m) { return summary(flags(p, m)); }

    private static void ensure() {
        if (loaded) return;
        Context c = Obd.ctx();
        if (c != null) load(c);
    }

    /** ¿Esta unidad (la métrica, como la tiene el dato) cambia con el ajuste? */
    static boolean converts(String unit) {
        ensure();
        if ("°C".equals(unit)) return tempF;
        if ("km/h".equals(unit) || "km".equals(unit)) return miles;
        if ("kPa".equals(unit)) return psi;
        if ("L/100 km".equals(unit) || "L/h".equals(unit)) return cons != 0;
        return false;
    }

    /** La unidad que se ve para un dato que llega en «unit». */
    static String unit(String unit) {
        if (!converts(unit)) return unit;
        if ("°C".equals(unit)) return "°F";
        if ("km/h".equals(unit)) return "mph";
        if ("km".equals(unit)) return "mi";
        if ("kPa".equals(unit)) return "psi";
        if ("L/100 km".equals(unit)) return "mpg";
        if ("L/h".equals(unit)) return "gal/h";
        return unit;
    }

    /** El valor en la unidad que se ve. mpg tiene tope 99,9 (rodando sin acelerar el consumo es casi 0 L/100 km). */
    static float to(String unit, float v) {
        if (Float.isNaN(v) || !converts(unit)) return v;
        if ("°C".equals(unit)) return v * 9f / 5f + 32f;
        if ("km/h".equals(unit) || "km".equals(unit)) return (float) (v / MI);
        if ("kPa".equals(unit)) return (float) (v / PSI);
        double gal = cons == 2 ? GAL_UK : GAL_US;
        if ("L/100 km".equals(unit)) {
            if (v <= 0.01f) return 99.9f;
            return (float) Math.min(99.9, 100.0 / v * gal / MI);
        }
        if ("L/h".equals(unit)) return (float) (v / gal);
        return v;
    }

    /** Al revés: lo que escribe el usuario (en la unidad que ve) a la métrica que se guarda. */
    static float from(String unit, float v) {
        if (Float.isNaN(v) || !converts(unit)) return v;
        if ("°C".equals(unit)) return (v - 32f) * 5f / 9f;
        if ("km/h".equals(unit) || "km".equals(unit)) return (float) (v * MI);
        if ("kPa".equals(unit)) return (float) (v * PSI);
        double gal = cons == 2 ? GAL_UK : GAL_US;
        if ("L/100 km".equals(unit)) return v <= 0.01f ? 0 : (float) (100.0 * gal / MI / v);
        if ("L/h".equals(unit)) return (float) (v * gal);
        return v;
    }

    /** Una diferencia (por ejemplo «4 °C por minuto»): sin el +32 de los °F. */
    static float delta(String unit, float v) {
        if ("°C".equals(unit) && converts(unit)) return v * 9f / 5f;
        return to(unit, v);
    }

    /** psi y mpg se leen mejor con un decimal; °F, mph y millas, enteros. */
    static boolean oneDecimal(String unit) {
        if (!converts(unit)) return false;
        return "kPa".equals(unit) || "L/100 km".equals(unit) || "L/h".equals(unit);
    }

    /**
     * Textos ya armados como «88 °C», «45 kPa», «1200 km» o «2,5 L/h» (informe completo, datos guardados al registrar
     * el código): se pasa el número a la unidad elegida. Si no reconoce el formato, lo deja igual.
     */
    static String text(String s) {
        if (s == null) return null;
        ensure();
        String[] units = {" °C", " km/h", " kPa", " km", " L/h"};
        for (String u : units) {
            if (!s.endsWith(u)) continue;
            String unit = u.substring(1);
            if (!converts(unit)) return s;
            String num = s.substring(0, s.length() - u.length()).trim();
            try {
                float v = Float.parseFloat(num.replace(',', '.'));
                float d = to(unit, v);
                String out = oneDecimal(unit) ? String.format(I18n.num, "%.1f", d) : I18n.integer(Math.round(d));
                return out + " " + unit(unit);
            } catch (Throwable e) { return s; }
        }
        return s;
    }

    /** Lo que se ve en Ajustes: «°C · km/h · kPa · L/100 km». */
    static String summary() {
        ensure();
        return summary(new int[]{tempF ? 1 : 0, miles ? 1 : 0, psi ? 1 : 0, cons});
    }

    private static String summary(int[] f) {
        return (f[0] == 1 ? "°F" : "°C") + " · " + (f[1] == 1 ? "mph" : "km/h") + " · " + (f[2] == 1 ? "psi" : "kPa") + " · "
            + (f[3] == 0 ? "L/100 km" : f[3] == 1 ? "mpg (US)" : "mpg (UK)");
    }
}
