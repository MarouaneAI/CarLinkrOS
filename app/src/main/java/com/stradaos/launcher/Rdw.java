package com.stradaos.launcher;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;

/**
 * CarLinkr: voertuiggegevens bij de RDW (open data, gratis, zonder sleutel) op basis van het Nederlandse kenteken.
 * Een headunit is meestal offline (alleen af en toe een hotspot): alles wordt direct in de prefs bewaard en
 * werkt daarna zonder internet. Bij elke nieuwe internetverbinding gaat er hoogstens één verzoek naar de RDW
 * (minstens 10 minuten ertussen), zodat bijvoorbeeld een nieuwe APK-datum vanzelf binnenkomt.
 *
 * Prefs: plate (kenteken zonder streepjes), plate_cc ("nl" of "be"), rdw_plate (kenteken van de opgeslagen
 * gegevens), rdw_merk, rdw_model, rdw_year, rdw_apk (yyyyMMdd), rdw_color, rdw_ok (laatste geslaagde ophaling, ms),
 * rdw_try (laatste poging, ms), rdw_err (laatste fout, leeg = goed).
 */
final class Rdw {
    private Rdw() { }

    interface Done { void on(boolean changed, String err); }

    private static final String URL = "https://opendata.rdw.nl/resource/m9d7-ebf2.json?kenteken=";
    private static volatile boolean busy;

    /** Hoofdletters, alleen letters en cijfers (streepjes en spaties eruit). */
    static String norm(String s) {
        if (s == null) return "";
        StringBuilder b = new StringBuilder();
        for (char c : s.toUpperCase(java.util.Locale.ROOT).toCharArray())
            if ((c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9')) b.append(c);
        return b.toString();
    }

    /**
     * Streepjes zoals op de plaat (NL-sidecodes): een streepje waar letters en cijfers wisselen
     * (KL743G → KL-743-G, 1ABC23 → 1-ABC-23); bij maar twee groepen wordt de groep van vier in 2 + 2 gesplitst
     * (AB1234 → AB-12-34, 12ABCD → 12-AB-CD). Belgisch: 1ABC123 → 1-ABC-123.
     */
    static String fmt(String plate) {
        String s = norm(plate);
        if (s.length() < 4) return s;
        java.util.List<String> g = new java.util.ArrayList<String>();
        int st = 0;
        for (int i = 1; i <= s.length(); i++)
            if (i == s.length() || Character.isDigit(s.charAt(i)) != Character.isDigit(s.charAt(i - 1))) { g.add(s.substring(st, i)); st = i; }
        if (g.size() == 2) {
            for (int i = 0; i < 2; i++) if (g.get(i).length() == 4) { String x = g.remove(i); g.add(i, x.substring(2)); g.add(i, x.substring(0, 2)); break; }
        } else if (g.size() == 1 && s.length() == 6) {
            g.clear(); g.add(s.substring(0, 2)); g.add(s.substring(2, 4)); g.add(s.substring(4));
        }
        if (g.size() > 3) return s;
        StringBuilder b = new StringBuilder();
        for (String x : g) b.append(b.length() > 0 ? "-" : "").append(x);
        return b.toString();
    }

    static boolean isNl(SharedPreferences p) { return !"be".equals(p.getString("plate_cc", "nl")); }

    static boolean online(Context c) {
        try {
            ConnectivityManager cm = (ConnectivityManager) c.getSystemService(Context.CONNECTIVITY_SERVICE);
            NetworkInfo ni = cm.getActiveNetworkInfo();
            return ni != null && ni.isConnected();
        } catch (Throwable t) { return false; }
    }

    /** Opgeslagen gegevens horen bij het huidige kenteken. */
    static boolean hasData(SharedPreferences p) {
        String pl = p.getString("plate", "");
        return pl.length() > 0 && pl.equals(p.getString("rdw_plate", "")) && p.getString("rdw_merk", "").length() > 0;
    }

    /** "Toyota Aygo 2019" uit de opgeslagen gegevens. */
    static String carName(SharedPreferences p) {
        String merk = cap(p.getString("rdw_merk", "")), model = cap(p.getString("rdw_model", ""));
        if (model.toUpperCase(java.util.Locale.ROOT).startsWith(merk.toUpperCase(java.util.Locale.ROOT) + " ")) model = model.substring(merk.length() + 1);
        String y = p.getString("rdw_year", "");
        return (merk + " " + model + (y.length() > 0 ? " " + y : "")).trim().replaceAll(" +", " ");
    }

    /** APK-vervaldatum in ms (lokale middernacht), of 0 als die er niet is. */
    static long apkMs(SharedPreferences p) {
        String d = p.getString("rdw_apk", "");
        if (d.length() != 8) return 0;
        try {
            java.util.Calendar c = java.util.Calendar.getInstance();
            c.clear();
            c.set(Integer.parseInt(d.substring(0, 4)), Integer.parseInt(d.substring(4, 6)) - 1, Integer.parseInt(d.substring(6, 8)));
            return c.getTimeInMillis();
        } catch (Throwable t) { return 0; }
    }

    /** "TOYOTA" → "Toyota", "B-MAX" blijft "B-MAX", "AYGO X" → "Aygo X". */
    static String cap(String s) {
        s = s == null ? "" : s.trim();
        StringBuilder b = new StringBuilder();
        for (String w : s.split(" ")) {
            if (w.length() == 0) continue;
            boolean letters = w.matches("[A-Za-zÀ-ÿ]+");
            b.append(b.length() > 0 ? " " : "").append(letters && w.length() > 2
                    ? w.substring(0, 1).toUpperCase(java.util.Locale.ROOT) + w.substring(1).toLowerCase(java.util.Locale.ROOT) : w);
        }
        return b.toString();
    }

    /**
     * Na een nieuwe verbinding (of bij het openen): één verzoek als er een NL-kenteken is en de laatste poging
     * minstens 10 minuten geleden was. force = de gebruiker tikte zelf op "Nu ophalen".
     */
    static void sync(final Context c, final boolean force, final Done done) {
        final SharedPreferences p = c.getSharedPreferences("launcher", Context.MODE_PRIVATE);
        final String plate = p.getString("plate", "");
        if (plate.length() < 4 || !isNl(p) || busy) return;
        long now = System.currentTimeMillis();
        if (!force && now - p.getLong("rdw_try", 0) < 10 * 60000L && plate.equals(p.getString("rdw_plate", ""))) return;
        if (!online(c)) { if (force && done != null) done.on(false, "offline"); return; }
        busy = true;
        p.edit().putLong("rdw_try", now).apply();
        new Thread(new Runnable() { public void run() {
            boolean changed = false;
            String err = "";
            try {
                Net.init(c);
                String body = new String(Net.get(URL + plate, 15000), "UTF-8");
                org.json.JSONArray a = new org.json.JSONArray(body);
                if (a.length() == 0) err = "notfound";
                else {
                    org.json.JSONObject o = a.getJSONObject(0);
                    String first = o.optString("datum_eerste_toelating", "");
                    String[] v = {o.optString("merk", ""), o.optString("handelsbenaming", ""),
                            first.length() >= 4 ? first.substring(0, 4) : "", o.optString("vervaldatum_apk", ""), o.optString("eerste_kleur", "")};
                    String[] k = {"rdw_merk", "rdw_model", "rdw_year", "rdw_apk", "rdw_color"};
                    SharedPreferences.Editor e = p.edit();
                    changed = !plate.equals(p.getString("rdw_plate", ""));
                    for (int i = 0; i < k.length; i++) {
                        if (!v[i].equals(p.getString(k[i], ""))) changed = true;
                        e.putString(k[i], v[i]);
                    }
                    e.putString("rdw_plate", plate).putLong("rdw_ok", System.currentTimeMillis());
                    e.apply();
                }
            } catch (Throwable t) { err = "net"; }
            p.edit().putString("rdw_err", err).apply();
            busy = false;
            if (done != null) done.on(changed, err.length() == 0 ? null : err);
        }}).start();
    }
}
