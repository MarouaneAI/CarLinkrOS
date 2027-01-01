package com.stradaos.launcher;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONObject;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;

/**
 * CarLinkr: twee bestuurders met een eigen uiterlijk (thema, kleur, naam, foto, balk met apps). Alles van de auto
 * (kilometerstand, onderhoud, garantie, OBD, kaart, taal) blijft gedeeld. Het actieve profiel staat gewoon in de
 * instellingen; het andere ligt als momentopname in prof_snap_<n>. Staat standaard uit.
 */
final class Profiles {
    private Profiles() { }

    static final int COUNT = 2;

    /** Alleen deze instellingen horen bij een bestuurder. Wat hier niet staat, is van de auto en blijft gelijk. */
    private static final Set<String> LOOK = new HashSet<String>(Arrays.asList(
        "user_name", "conn_buttons", "font_size", "nav_btn_size", "nav_btn_side", "ui_scale", "weather_on", "accent", "cobalto_accent",
        "theme", "dark_start", "dark_end", "theme_delay_on", "theme_delay_dark", "theme_delay_light", "auto_sun", "icon_pack", "clock",
        "cr_hidden", "cr_live", "cr_side", "cr_tab", "faro_mapa", "map_gauge", "map_gauge_corner", "map_gauge_size",
        "mg_win", "mg_dim", "mg_glass", "mg_wall", "premium_theme", "prem_map_only", "show_car", "show_player", "speedo", "speedo_rpm",
        "status_icons", "car_speed", "ar_dock", "ar_ms", "ar_mx", "ar_my", "ar_wide", "carb_dock", "rail_side", "player_side",
        "aa_panel_open", "ck_dock", "ck_player", "ck_wide", "cards_dock", "cards_player", "center_card", "center_page",
        "drawer_cols", "drawer_icon", "apps_order"));
    private static final String[] LOOK_PREFIX = {"idle_", "dock_", "cr_app_", "cards_app_"};

    static boolean look(String k) {
        if (k == null) return false;
        if (LOOK.contains(k)) return true;
        for (String p : LOOK_PREFIX) if (k.startsWith(p)) return true;
        return false;
    }

    static boolean on(SharedPreferences p) { return p.getBoolean("prof_on", false); }

    static int current(SharedPreferences p) { return p.getInt("prof_cur", 0) == 1 ? 1 : 0; }

    static String photoFile(int i) { return "prof_" + i + ".png"; }

    /** Het uiterlijk van nu. Een proefthema telt niet mee: dan gaat het thema van vóór de proef erin. */
    private static JSONObject snap(Context c, SharedPreferences p) throws Exception {
        JSONObject out = new JSONObject();
        String trial = Trial.theme(c);
        for (Map.Entry<String, ?> e : p.getAll().entrySet()) {
            if (!look(e.getKey())) continue;
            Object v = e.getValue();
            if (trial != null && "premium_theme".equals(e.getKey()) && trial.equals(v)) {
                v = p.getString("try_prev", "");
                if ("".equals(v)) continue;
            }
            JSONObject o = Backup.pack(v);
            if (o != null) out.put(e.getKey(), o);
        }
        return out;
    }

    /** Zet de profielen aan; de eerste keer begint profiel 2 als kopie van het uiterlijk van nu, zonder naam. */
    static boolean enable(Context c, SharedPreferences p) {
        try {
            SharedPreferences.Editor e = p.edit().putBoolean("prof_on", true);
            int other = 1 - current(p);
            if (read(p, other) == null) {
                JSONObject o = snap(c, p);
                o.remove("user_name");
                e.putString("prof_snap_" + other, o.toString());
            }
            return e.commit();
        } catch (Throwable ex) { Guard.log("Profielen aan: " + ex); return false; }
    }

    private static JSONObject read(SharedPreferences p, int i) {
        String t = p.getString("prof_snap_" + i, null);
        if (t == null) return null;
        try { return new JSONObject(t); } catch (Throwable e) { return null; }
    }

    /** Wisselt naar profiel i, in één keer opgeslagen. False = er is niets veranderd. */
    static boolean use(Context c, SharedPreferences p, int i) {
        int cur = current(p);
        if (i == cur) return true;
        JSONObject to = read(p, i);
        if (to == null) return false;
        try {
            SharedPreferences.Editor e = p.edit();
            e.putString("prof_snap_" + cur, snap(c, p).toString());
            for (String k : p.getAll().keySet()) if (look(k)) e.remove(k);
            Iterator<String> it = to.keys();
            while (it.hasNext()) {
                String k = it.next();
                JSONObject o = to.optJSONObject(k);
                if (o != null && look(k)) Backup.unpack(e, k, o);
            }
            e.putInt("prof_cur", i);
            return e.commit();
        } catch (Throwable ex) { Guard.log("Profiel wisselen: " + ex); return false; }
    }

    /** Naam van een bestuurder, of "" als die niet is ingevuld. */
    static String name(SharedPreferences p, int i) {
        if (i == current(p)) return p.getString("user_name", "").trim();
        JSONObject o = read(p, i);
        o = o == null ? null : o.optJSONObject("user_name");
        return o == null ? "" : o.optString("v", "").trim();
    }

    static void rename(SharedPreferences p, int i, String name) {
        if (i == current(p)) { p.edit().putString("user_name", name).commit(); return; }
        JSONObject o = read(p, i);
        if (o == null) return;
        try {
            o.put("user_name", Backup.pack(name));
            p.edit().putString("prof_snap_" + i, o.toString()).commit();
        } catch (Throwable ex) { Guard.log("Profiel naam: " + ex); }
    }
}
