package com.stradaos.launcher;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.FrameLayout;

import java.util.ArrayList;
import java.util.List;

/**
 * Avenue (CarLinkr 1.4.0): eigen thema in de stijl van een ingebouwde autoradio van rond 2012-2016: neutraal
 * bijna-zwart, rechte vlakken, dunne lijnen en een knoppenbalk onderaan met een lijn in de accentkleur.
 * Hoort bij de Faro-familie (kaart, speler, weer en meldingen komen daarvandaan); alleen vorm en indeling zijn eigen.
 */
final class Avenue {
    private Avenue() { }
    static final String ID = "avenue";
    /** Hoekstraal van alle vlakken (ontwerpeenheden): bijna recht. */
    static final int R = 2;

    static int base(boolean l) { return l ? 0xFFE6E8EA : 0xFF0B0C0E; }
    static int glass(boolean l) { return l ? 0xFFF7F8F9 : 0xFF16181B; }
    static int glassEdge(boolean l) { return l ? 0x29000000 : 0x2BFFFFFF; }
    static int pill(boolean l) { return l ? 0xFFF3F4F5 : 0xFF121417; }
    static int pillEdge(boolean l) { return l ? 0x1F000000 : 0x1FFFFFFF; }
    static int pillIcon(boolean l) { return l ? 0xFF23262A : 0xFFF1F2F4; }
    static int soft(boolean l) { return l ? 0xFFDDE0E3 : 0xFF202327; }
    static int tile(boolean l) { return l ? 0xFFFFFFFF : 0xFF1B1D21; }
    static int track(boolean l) { return l ? 0x2E000000 : 0x33FFFFFF; }
    static int line(boolean l) { return l ? 0x4D000000 : 0x66FFFFFF; }

    static int a(int c, int alpha) { return (c & 0xFFFFFF) | (alpha << 24); }

    /** Accent dat ook op een licht vlak leesbaar blijft (geel en zilver worden donkerder). */
    static int ink(int accent, boolean light) {
        if (!light) return accent;
        int r = (accent >> 16) & 255, g = (accent >> 8) & 255, b = accent & 255;
        float lum = (0.299f * r + 0.587f * g + 0.114f * b) / 255f;
        if (lum <= 0.52f) return accent;
        float f = 0.52f / lum;
        return 0xFF000000 | ((int) (r * f) << 16) | ((int) (g * f) << 8) | (int) (b * f);
    }

    static void paint(Canvas c, float w, float h, boolean light, int accent) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
        int[] col = light ? new int[]{0xFFF4F5F6, 0xFFE9EBED, 0xFFDADDE0} : new int[]{0xFF1A1C1F, 0xFF0F1012, 0xFF08090A};
        p.setShader(new LinearGradient(0, 0, 0, h, col, new float[]{0, 0.45f, 1}, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, p);
    }

    /** Vlak met rechte hoeken en een dunne rand. */
    static GradientDrawable box(int fill, int edge, float s) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        d.setCornerRadius(R * s);
        if (edge != 0) d.setStroke(Math.max(1, Math.round(s)), edge);
        return d;
    }

    /** Knopvlak: licht verloop van boven naar beneden; ingedrukt kleurt het naar het accent. */
    static Drawable key(boolean l, int accent, float s) {
        GradientDrawable n = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
            l ? new int[]{0xFFFFFFFF, 0xFFEBEDEF} : new int[]{0xFF2A2D31, 0xFF191B1E});
        GradientDrawable d = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{a(accent, 0x59), a(accent, 0xB3)});
        for (GradientDrawable g : new GradientDrawable[]{n, d}) {
            g.setCornerRadius(R * s);
            g.setStroke(Math.max(1, Math.round(s)), g == d ? accent : glassEdge(l));
        }
        return states(d, n);
    }

    /** Cel van de onderbalk: niets in rust, een accentgloed van onderen als je drukt. */
    static Drawable cell(int accent) {
        return states(new GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP, new int[]{a(accent, 0x80), a(accent, 0x14)}), new ColorDrawable(0));
    }

    private static Drawable states(Drawable pressed, Drawable normal) {
        StateListDrawable sl = new StateListDrawable();
        sl.addState(new int[]{android.R.attr.state_pressed}, pressed);
        sl.addState(new int[]{}, normal);
        return sl;
    }

    /** Dunne lijn die aan de uiteinden wegloopt. */
    static final class Rule extends View {
        private final int color;
        private final Paint p = new Paint();
        Rule(Context c, int color) { super(c); this.color = color; }
        @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
            boolean v = h > w;
            p.setShader(new LinearGradient(0, 0, v ? 0 : w, v ? h : 0, new int[]{color & 0xFFFFFF, color, color, color & 0xFFFFFF},
                new float[]{0, 0.12f, 0.88f, 1}, Shader.TileMode.CLAMP));
        }
        @Override protected void onDraw(Canvas c) { c.drawRect(0, 0, getWidth(), getHeight(), p); }
    }

    /** Achtergrond van de onderbalk: vlak, accentlijn bovenaan en scheidingen tussen de cellen. */
    static final class Bar extends View {
        private final int cells, accent;
        private final boolean light;
        private final float k;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
        Bar(Context c, float scale, int cells, int accent, boolean light) {
            super(c);
            k = scale; this.cells = Math.max(1, cells); this.accent = accent; this.light = light;
        }
        @Override protected void onDraw(Canvas c) { bar(c, p, 0, 0, getWidth(), getHeight(), cells, accent, light, k); }
    }

    static void bar(Canvas c, Paint p, float x, float y, float w, float h, int cells, int accent, boolean light, float k) {
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xFFFFFFFF);
        p.setShader(new LinearGradient(0, y, 0, y + h, light ? new int[]{0xFFFBFBFC, 0xFFE3E5E8} : new int[]{0xFF202327, 0xFF0C0D0F}, null, Shader.TileMode.CLAMP));
        c.drawRect(x, y, x + w, y + h, p);
        float t = Math.max(1, Math.round(1.5f * k)), d = Math.max(1, Math.round(k));
        p.setShader(new LinearGradient(0, y + t, 0, y + h * 0.94f, new int[]{a(accent, 0xC0), a(accent, 0x55), a(accent, 0)}, new float[]{0, 0.55f, 1}, Shader.TileMode.CLAMP));
        for (int i = 1; i < cells; i++) {
            float dx = Math.round(x + w * i / cells);
            c.drawRect(dx, y, dx + d, y + h * 0.94f, p);
        }
        p.setShader(new LinearGradient(x, 0, x + w, 0, new int[]{a(accent, 0x30), accent, accent, a(accent, 0x30)}, new float[]{0, 0.14f, 0.86f, 1}, Shader.TileMode.CLAMP));
        c.drawRect(x, y, x + w, y + t, p);
        p.setShader(null);
    }

    /** Hoekige pijl van de bladzijdetitel. */
    static final class Chevron extends View {
        private final boolean left;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        Chevron(Context c, boolean left, int color, float s) {
            super(c);
            this.left = left;
            p.setColor(color);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(2.4f * s);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeJoin(Paint.Join.MITER);
        }
        @Override protected void onDraw(Canvas c) {
            float cx = getWidth() / 2f, cy = getHeight() / 2f, h = getHeight() * 0.21f, w = h * 0.62f * (left ? -1 : 1);
            path.reset();
            path.moveTo(cx - w, cy - h);
            path.lineTo(cx + w, cy);
            path.lineTo(cx - w, cy + h);
            c.drawPath(path, p);
        }
        @Override protected void drawableStateChanged() { super.drawableStateChanged(); setAlpha(isPressed() ? 0.45f : 1f); }
    }

    interface OnPage { void page(int i); }

    /** Bladzijden naast elkaar: vegen of de pijlen in de titel; de lijst loopt rond. */
    static final class Pager extends FrameLayout {
        final List<View> pages = new ArrayList<View>();
        OnPage listener;
        private int cur;
        private final int slop;
        private float x0, y0;
        Pager(Context c) { super(c); slop = ViewConfiguration.get(c).getScaledTouchSlop(); }
        void add(View v) { v.setVisibility(pages.isEmpty() ? VISIBLE : GONE); pages.add(v); addView(v, new LayoutParams(-1, -1)); }
        int page() { return cur; }
        void show(int i, final int dir) {
            int n = pages.size();
            if (n == 0) return;
            i = ((i % n) + n) % n;
            final View in = pages.get(i), out = pages.get(cur);
            for (View v : pages) {
                v.animate().setListener(null).cancel();
                v.setTranslationX(0); v.setAlpha(1f);
                v.setVisibility(v == out || v == in ? VISIBLE : GONE);
            }
            cur = i;
            if (in != out) {
                if (dir == 0) out.setVisibility(GONE);
                else {
                    float d = getWidth() * 0.35f * dir;
                    in.setTranslationX(d); in.setAlpha(0f);
                    in.animate().translationX(0).alpha(1f).setDuration(200);
                    out.animate().translationX(-d).alpha(0f).setDuration(200).setListener(new AnimatorListenerAdapter() {
                        @Override public void onAnimationEnd(Animator a) { if (pages.get(cur) != out) out.setVisibility(GONE); out.setAlpha(1f); out.setTranslationX(0); }
                    });
                }
            }
            if (listener != null) listener.page(cur);
        }
        void step(int d) { show(cur + d, d); }
        @Override public boolean onInterceptTouchEvent(MotionEvent e) {
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN) { x0 = e.getX(); y0 = e.getY(); }
            else if (e.getActionMasked() == MotionEvent.ACTION_MOVE && pages.size() > 1) {
                float dx = Math.abs(e.getX() - x0), dy = Math.abs(e.getY() - y0);
                return dx > slop * 1.5f && dx > dy * 1.6f;
            }
            return false;
        }
        @Override public boolean onTouchEvent(MotionEvent e) {
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN) return pages.size() > 1;
            if (e.getActionMasked() == MotionEvent.ACTION_UP) {
                float dx = e.getX() - x0;
                if (Math.abs(dx) > slop * 3 && Math.abs(dx) > Math.abs(e.getY() - y0)) step(dx < 0 ? 1 : -1);
            }
            return true;
        }
    }

    private static final float A0 = 135, SW = 270;
    private static final RectF RF = new RectF();

    /**
     * Snelheidsring van streepjes. mode 1 = met wijzer en schaalcijfers, 2 = groot getal in het midden.
     * De streepjes tot de huidige snelheid krijgen de accentkleur.
     */
    static void gauge(Canvas c, Paint p, float cx, float cy, float r, float frac, float max, String num, String unit,
                      int mode, int accent, int text, int muted, boolean light) {
        frac = Math.max(0, Math.min(1, frac));
        int acc = ink(accent, light), steps = Math.round(max / 20f) * 4;   // een streepje per 5, een lange per 20
        p.setShader(null);
        p.setStrokeCap(Paint.Cap.BUTT);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Math.max(1, r * 0.010f));
        p.setColor(light ? 0x40000000 : 0x40FFFFFF);
        RF.set(cx - r, cy - r, cx + r, cy + r);
        c.drawArc(RF, A0, SW, false, p);
        if (frac > 0.002f) {
            p.setStrokeWidth(Math.max(2, r * 0.026f));
            p.setColor(acc);
            c.drawArc(RF, A0, SW * frac, false, p);
        }
        for (int i = 0; i <= steps; i++) {
            float f = i / (float) steps;
            boolean big = i % 4 == 0, on = frac > 0.002f && f <= frac + 0.0005f;
            double an = Math.toRadians(A0 + SW * f);
            float cs = (float) Math.cos(an), sn = (float) Math.sin(an), r1 = r * 0.955f, r0 = r * (big ? 0.835f : 0.895f);
            p.setStrokeWidth(Math.max(1, r * (big ? 0.020f : 0.011f)));
            p.setColor(on ? acc : big ? (light ? 0xA6000000 : 0xCCFFFFFF) : (light ? 0x59000000 : 0x66FFFFFF));
            c.drawLine(cx + cs * r0, cy + sn * r0, cx + cs * r1, cy + sn * r1, p);
        }
        p.setStyle(Paint.Style.FILL);
        p.setTextAlign(Paint.Align.CENTER);
        if (mode == 1) {
            p.setTypeface(Typeface.DEFAULT);
            p.setTextSize(r * 0.115f);
            p.setColor(muted);
            int marks = Math.round(max / 20f), every = marks > 8 ? 2 : 1;
            for (int i = 0; i <= marks; i += every) {
                double an = Math.toRadians(A0 + SW * i / marks);
                c.drawText(String.valueOf(i * 20), cx + (float) Math.cos(an) * r * 0.69f, cy + (float) Math.sin(an) * r * 0.69f + r * 0.04f, p);
            }
            double an = Math.toRadians(A0 + SW * frac);
            float cs = (float) Math.cos(an), sn = (float) Math.sin(an);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Math.max(2, r * 0.028f));
            p.setColor(acc);
            c.drawLine(cx + cs * r * 0.44f, cy + sn * r * 0.44f, cx + cs * r * 0.94f, cy + sn * r * 0.94f, p);
            p.setStyle(Paint.Style.FILL);
        }
        boolean small = mode == 1;
        p.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        p.setTextSize(r * (small ? 0.42f : 0.66f));
        p.setColor(text);
        c.drawText(num, cx, cy + r * (small ? 0.12f : 0.19f), p);
        p.setTypeface(Typeface.DEFAULT);
        p.setTextSize(r * 0.135f);
        p.setColor(muted);
        c.drawText(unit, cx, cy + r * (small ? 0.32f : 0.42f), p);
    }

    /** Voorbeeld voor de themakiezer: een getekende miniatuur van het scherm. */
    static final class Thumb extends View {
        boolean selected;
        private final boolean portrait, light;
        private final float k;
        private final int accent;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
        Thumb(Context c, float scale, boolean portrait, boolean light, int accent) { super(c); k = scale; this.portrait = portrait; this.light = light; this.accent = accent; }

        private void rect(Canvas c, float x, float y, float w, float h, int col) { p.setShader(null); p.setStyle(Paint.Style.FILL); p.setColor(col); c.drawRect(x, y, x + w, y + h, p); }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight(), rad = 10 * k;
            Path clip = new Path();
            clip.addRoundRect(new RectF(0, 0, w, h), rad, rad, Path.Direction.CW);
            c.save();
            try { c.clipPath(clip); } catch (UnsupportedOperationException e) { /* oude GPU-tekenlaag: dan rechte hoeken */ }
            paint(c, w, h, light, accent);
            int text = light ? 0xFF23262A : 0xFFF1F2F4, muted = light ? 0x73000000 : 0x80FFFFFF;
            float u = Math.min(w, h) / 100f, m = 3 * u, th = 9 * u, dh = 13 * u;
            rect(c, w / 2 - 6 * u, 3.4f * u, 12 * u, 2.6f * u, text);
            rect(c, m, 3.6f * u, 3 * u, 2 * u, muted); rect(c, m + 5 * u, 3.6f * u, 3 * u, 2 * u, muted);
            rect(c, w - m - 7 * u, 3.6f * u, 7 * u, 2 * u, muted);
            rect(c, 0, th - 0.4f * u, w, Math.max(1, 0.4f * u), light ? 0x33000000 : 0x40FFFFFF);
            float top = th + m, bot = h - dh - m, mx = m, my, mw, mh, px, py, pw, ph;
            if (portrait) { px = m; py = top; pw = w - 2 * m; ph = (bot - top) * 0.44f; my = py + ph + m; mw = pw; mh = bot - my; }
            else { my = top; mw = w * 0.52f; mh = bot - top; px = mx + mw + m; py = top; pw = w - m - px; ph = mh; }
            rect(c, mx, my, mw, mh, light ? 0xFFDCE3DE : 0xFF1C2126);
            c.save();
            c.clipRect(mx, my, mx + mw, my + mh);
            p.setStyle(Paint.Style.STROKE);
            p.setColor(light ? 0xFFFFFFFF : 0xFF3A424A);
            p.setStrokeWidth(1.6f * u);
            c.drawLine(mx, my + mh * 0.72f, mx + mw, my + mh * 0.38f, p);
            c.drawLine(mx + mw * 0.24f, my, mx + mw * 0.42f, my + mh, p);
            p.setColor(accent);
            p.setStrokeWidth(2.2f * u);
            c.drawLine(mx + mw * 0.36f, my + mh, mx + mw * 0.31f, my + mh * 0.60f, p);
            c.drawLine(mx + mw * 0.31f, my + mh * 0.60f, mx + mw, my + mh * 0.38f, p);
            c.restore();
            boolean side = pw > ph * 1.5f;
            float r = side ? Math.min(ph * 0.42f, pw * 0.22f) : Math.min(pw * 0.40f, ph * 0.29f), gx = side ? px + pw * 0.25f : px + pw / 2, gy = side ? py + ph * 0.52f : py + r + 3 * u;
            gauge(c, p, gx, gy, r, 0.36f, 200, "72", "km/h", 2, accent, text, muted, light);
            float bx = side ? px + pw * 0.54f : px, bw = side ? pw * 0.46f : pw, by = side ? py + ph * 0.30f : gy + r + 1 * u;
            rect(c, bx + bw * 0.25f, by, bw * 0.5f, 2.6f * u, text);
            rect(c, bx + bw * 0.33f, by + 4.6f * u, bw * 0.34f, 1.8f * u, muted);
            float kw = (bw - 2 * 1.5f * u) / 3, ky = by + 10 * u;
            for (int i = 0; i < 3; i++) rect(c, bx + i * (kw + 1.5f * u), ky, kw, 8 * u, light ? 0xFFF7F8F9 : 0xFF26292D);
            bar(c, p, 0, h - dh, w, dh, 6, accent, light, Math.max(1, u * 0.7f));
            for (int i = 0; i < 6; i++) { p.setStyle(Paint.Style.FILL); p.setColor(text); float s = 3.6f * u, x = w * (i + 0.5f) / 6; c.drawRect(x - s / 2, h - dh / 2 - s / 2, x + s / 2, h - dh / 2 + s / 2, p); }
            c.restore();
            p.setShader(null);
            p.setStyle(Paint.Style.STROKE);
            float sw = (selected ? 2.5f : 1) * k;
            p.setStrokeWidth(sw);
            p.setColor(selected ? accent : glassEdge(light));
            c.drawRoundRect(new RectF(sw / 2, sw / 2, w - sw / 2, h - sw / 2), rad, rad, p);
            p.setStyle(Paint.Style.FILL);
        }
    }
}
