package com.stradaos.launcher;

import android.graphics.Bitmap;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * CarLinkr: kaart zonder namen voor de privacymodus. Gewone kaarttegels zijn plaatjes waar de straatnamen al in
 * staan; hier halen we de vectortegels van OpenStreetMap (Shortbread) op en tekenen we ze zelf, met dezelfde kleuren
 * als de offline kaart. De namen, huisnummers en winkels zitten in aparte lagen, en die worden nooit gelezen.
 */
final class VecMap {
    private static final String URL = "https://vector.openstreetmap.org/shortbread_v1/{z}/{x}/{y}.mvt";
    private static final int MAX = 14;   // dieper bestaat niet: verder inzoomen gebeurt met dezelfde gegevens

    /** Eén vlak (met gaten) of lijn, in tegelcoördinaten 0..1. */
    private static final class Item {
        int kind, layer;
        boolean tunnel;
        float[][] pts;
        float minx = 9, miny = 9, maxx = -9, maxy = -9;
    }

    private static final Map<String, ArrayList<Item>> CACHE = new LinkedHashMap<String, ArrayList<Item>>(8, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, ArrayList<Item>> e) { return size() > 4; }
    };
    // per tegel één slot: anders halen meerdere draden tegelijk dezelfde grote tegel op
    private static final Object[] LOCKS = new Object[16];
    static { for (int i = 0; i < LOCKS.length; i++) LOCKS[i] = new Object(); }

    private VecMap() { }

    static Bitmap render(File dir, int z, int x, int y, int size, boolean light, int bright, int style) throws Exception {
        int d = Math.max(0, z - MAX), px = x >> d, py = y >> d;
        ArrayList<Item> items = load(dir, z - d, px, py);
        float n = 1 << d, ox = x - (px << d), oy = y - (py << d);
        float m = 0.06f;   // rand, zodat dikke wegen niet op de tegelgrens worden afgesneden
        float x0 = (ox - m) / n, y0 = (oy - m) / n, x1 = (ox + 1 + m) / n, y1 = (oy + 1 + m) / n;
        float tiny = 0.6f / (size * n);
        OfflineMap.Data data = new OfflineMap.Data();
        for (Item it : items) {
            if (it.maxx < x0 || it.minx > x1 || it.maxy < y0 || it.miny > y1) continue;
            if (it.kind == OfflineMap.ROAD && z < 15) continue;   // voet- en fietspaden pas van dichtbij
            if (it.kind < OfflineMap.RIVER && it.maxx - it.minx < tiny && it.maxy - it.miny < tiny) continue;
            OfflineMap.W w = new OfflineMap.W();
            w.kind = it.kind;
            w.layer = it.layer;
            w.tunnel = it.tunnel;
            w.pts = new float[it.pts.length][];
            for (int i = 0; i < w.pts.length; i++) {
                float[] p = it.pts[i], q = new float[p.length];
                for (int j = 0; j < p.length; j += 2) {
                    q[j] = (p[j] * n - ox) * size;
                    q[j + 1] = (p[j + 1] * n - oy) * size;
                }
                w.pts[i] = q;
            }
            data.ways.add(w);
        }
        return OfflineMap.renderGeometry(data, z, size, OfflineMap.palette(light, bright, style));
    }

    private static ArrayList<Item> load(File dir, int z, int x, int y) throws Exception {
        String id = z + "_" + x + "_" + y;
        synchronized (LOCKS[(x * 5 + y) & 15]) {
            synchronized (CACHE) {
                ArrayList<Item> c = CACHE.get(id);
                if (c != null) return c;
            }
            File f = new File(dir, "v_" + id + ".mvt");
            ArrayList<Item> out = null;
            if (f.exists()) {
                try { out = decode(read(f)); } catch (Exception e) { f.delete(); }
            }
            if (out == null) {
                byte[] b = Net.get(URL.replace("{z}", "" + z).replace("{x}", "" + x).replace("{y}", "" + y), 15000);
                out = decode(b);
                FileOutputStream os = new FileOutputStream(f);
                try { os.write(b); } finally { os.close(); }
            }
            synchronized (CACHE) { CACHE.put(id, out); }
            return out;
        }
    }

    private static byte[] read(File f) throws IOException {
        byte[] b = new byte[(int) f.length()];
        FileInputStream in = new FileInputStream(f);
        try {
            int n = 0, r;
            while (n < b.length && (r = in.read(b, n, b.length - n)) > 0) n += r;
        } finally { in.close(); }
        return b;
    }

    // ── lezen van het tegelformaat (Mapbox Vector Tile, protobuf) ──

    private static final class Buf {
        final byte[] b;
        int p, end;
        Buf(byte[] b, int p, int end) { this.b = b; this.p = p; this.end = end; }
        boolean more() { return p < end; }
        int num() {
            long r = 0;
            for (int s = 0; ; s += 7) {
                int c = b[p++];
                if (s < 64) r |= (long) (c & 127) << s;
                if (c >= 0) return (int) r;
            }
        }
        Buf sub() throws IOException {
            int n = num();
            if (n < 0 || n > end - p) throw new IOException("mvt");
            Buf s = new Buf(b, p, p + n);
            p += n;
            return s;
        }
        void skip(int tag) throws IOException {
            int w = tag & 7;
            if (w == 0) num();
            else if (w == 1) p += 8;
            else if (w == 2) sub();
            else if (w == 5) p += 4;
            else throw new IOException("mvt");
        }
        String str() throws IOException { return new String(b, p, end - p, "UTF-8"); }
    }

    private static final int F_KIND = 0, F_RAIL = 1, F_TUNNEL = 2, F_BRIDGE = 3;

    private static ArrayList<Item> decode(byte[] raw) throws IOException {
        ArrayList<Item> out = new ArrayList<Item>();
        Buf t = new Buf(raw, 0, raw.length);
        while (t.more()) {
            int tag = t.num();
            if (tag != 26) { t.skip(tag); continue; }
            layer(t.sub(), out);
        }
        return out;
    }

    private static void layer(Buf l, ArrayList<Item> out) throws IOException {
        String name = "";
        int ext = 4096;
        ArrayList<Buf> feats = new ArrayList<Buf>(), vals = new ArrayList<Buf>();
        ArrayList<String> keys = new ArrayList<String>();
        while (l.more()) {
            int tag = l.num();
            if (tag == 10) {
                name = l.sub().str();
                // alleen deze lagen; alles met namen erin (…_labels, addresses, pois…) wordt niet eens gelezen
                if (!("ocean".equals(name) || "water_polygons".equals(name) || "water_lines".equals(name) || "land".equals(name)
                        || "buildings".equals(name) || "streets".equals(name))) return;
            }
            else if (tag == 18) feats.add(l.sub());
            else if (tag == 26) keys.add(l.sub().str());
            else if (tag == 34) vals.add(l.sub());
            else if (tag == 40) ext = l.num();
            else l.skip(tag);
        }
        String[] sv = new String[vals.size()];
        boolean[] bv = new boolean[vals.size()];
        for (int i = 0; i < sv.length; i++) {
            Buf v = vals.get(i);
            while (v.more()) {
                int tag = v.num();
                if (tag == 10) sv[i] = v.sub().str();
                else if (tag == 56) bv[i] = v.num() != 0;
                else v.skip(tag);
            }
        }
        for (Buf f : feats) {
            String kind = "";
            boolean[] fl = new boolean[4];
            int type = 0;
            Buf geom = null;
            while (f.more()) {
                int tag = f.num();
                if (tag == 18) {
                    Buf a = f.sub();
                    while (a.more()) {
                        String k = keys.get(a.num());
                        int v = a.num();
                        if ("kind".equals(k)) kind = sv[v] == null ? "" : sv[v];
                        else if ("rail".equals(k)) fl[F_RAIL] = bv[v];
                        else if ("tunnel".equals(k)) fl[F_TUNNEL] = bv[v];
                        else if ("bridge".equals(k)) fl[F_BRIDGE] = bv[v];
                    }
                }
                else if (tag == 24) type = f.num();
                else if (tag == 34) geom = f.sub();
                else f.skip(tag);
            }
            int k = kindOf(name, kind, fl[F_RAIL]);
            if (k < 0 || geom == null || type < 2) continue;
            geometry(geom, ext, type == 3, k, fl[F_TUNNEL] ? -1 : fl[F_BRIDGE] ? 1 : 0, fl[F_TUNNEL], out);
        }
    }

    private static int kindOf(String layer, String k, boolean rail) {
        if ("ocean".equals(layer)) return OfflineMap.SEA;
        if ("water_polygons".equals(layer)) return "glacier".equals(k) ? -1 : OfflineMap.WATER;
        if ("water_lines".equals(layer)) return "river".equals(k) || "canal".equals(k) ? OfflineMap.RIVER : OfflineMap.STREAM;
        if ("buildings".equals(layer)) return OfflineMap.BUILDING;
        if ("land".equals(layer)) {
            if ("forest".equals(k)) return OfflineMap.FOREST;
            if ("residential".equals(k) || "commercial".equals(k) || "industrial".equals(k) || "retail".equals(k)
                    || "garages".equals(k) || "railway".equals(k)) return OfflineMap.URBAN;
            if ("park".equals(k) || "garden".equals(k) || "grass".equals(k) || "meadow".equals(k) || "wet_meadow".equals(k)
                    || "grassland".equals(k) || "recreation_ground".equals(k) || "village_green".equals(k) || "playground".equals(k)
                    || "golf_course".equals(k) || "miniature_golf".equals(k) || "cemetery".equals(k) || "grave_yard".equals(k)
                    || "allotments".equals(k) || "scrub".equals(k) || "heath".equals(k) || "orchard".equals(k) || "vineyard".equals(k)
                    || "swamp".equals(k) || "marsh".equals(k) || "bog".equals(k)) return OfflineMap.GREEN;
            return -1;   // akkers, zand, bouwgrond…: gewone ondergrond
        }
        if (rail) return OfflineMap.RAIL;
        if ("footway".equals(k) || "path".equals(k) || "cycleway".equals(k) || "steps".equals(k) || "bridleway".equals(k)
                || "track".equals(k)) return OfflineMap.ROAD;
        if ("busway".equals(k) || "bus_guideway".equals(k)) return OfflineMap.ROAD + 1;
        int rc = OfflineMap.roadClass(k);
        return rc < 0 ? -1 : OfflineMap.ROAD + rc;
    }

    private static void geometry(Buf g, int ext, boolean area, int kind, int layer, boolean tunnel, ArrayList<Item> out) {
        float e = 1f / ext;
        int x = 0, y = 0;
        float[] cur = new float[64];
        int n = 0;
        ArrayList<float[]> parts = new ArrayList<float[]>();
        while (g.more()) {
            int c = g.num(), cmd = c & 7, cnt = c >>> 3;
            if (cmd == 7) continue;
            for (int i = 0; i < cnt; i++) {
                int a = g.num(), b = g.num();
                x += (a >>> 1) ^ -(a & 1);
                y += (b >>> 1) ^ -(b & 1);
                if (cmd == 1) {
                    if (n >= 4) parts.add(java.util.Arrays.copyOf(cur, n));
                    n = 0;
                }
                if (n + 2 > cur.length) cur = java.util.Arrays.copyOf(cur, cur.length * 2);
                cur[n++] = x * e;
                cur[n++] = y * e;
            }
        }
        if (n >= 4) parts.add(java.util.Arrays.copyOf(cur, n));
        // één object bevat soms álle gebouwen van de tegel: opdelen per vlak (buitenrand + zijn gaten)
        ArrayList<float[]> group = new ArrayList<float[]>();
        for (float[] p : parts) {
            if (group.size() > 0 && (!area || signed(p) > 0)) { add(group, kind, layer, tunnel, out); group.clear(); }
            group.add(p);
        }
        if (group.size() > 0) add(group, kind, layer, tunnel, out);
    }

    private static double signed(float[] p) {
        double s = 0;
        for (int i = 0, j = p.length - 2; i < p.length; j = i, i += 2) s += (double) p[j] * p[i + 1] - (double) p[i] * p[j + 1];
        return s;
    }

    private static void add(ArrayList<float[]> group, int kind, int layer, boolean tunnel, ArrayList<Item> out) {
        Item it = new Item();
        it.kind = kind;
        it.layer = layer;
        it.tunnel = tunnel;
        it.pts = group.toArray(new float[0][]);
        float[] p = it.pts[0];   // de buitenrand omvat de gaten
        for (int i = 0; i < p.length; i += 2) {
            it.minx = Math.min(it.minx, p[i]); it.maxx = Math.max(it.maxx, p[i]);
            it.miny = Math.min(it.miny, p[i + 1]); it.maxy = Math.max(it.maxy, p[i + 1]);
        }
        out.add(it);
    }
}
