package com.stradaos.launcher;

import android.annotation.TargetApi;
import android.graphics.BlendMode;
import android.graphics.Canvas;
import android.graphics.RecordingCanvas;
import android.graphics.RenderEffect;
import android.graphics.RenderNode;
import android.graphics.RuntimeShader;
import android.graphics.Shader;
import android.os.Build;
import android.view.View;

/**
 * El vidrio en vivo de «Cristal» (solo Android 12+). Va en una clase aparte porque RenderNode, RenderEffect y
 * RuntimeShader no existen antes: {@link Cristal} la llama solo después de mirar SDK_INT.
 *
 * El mapa se graba en un RenderNode (la grabación es una lista de órdenes: casi no cuesta). Cada vidrio tiene el suyo, a
 * la mitad del tamaño, que dibuja el trozo del mapa que le toca y la tarjeta gráfica lo desenfoca. En Android 13+ se suma
 * una refracción leve en el borde, como un lente: ahí el mapa se ve doblado hacia adentro y más nítido.
 */
@TargetApi(31)
final class CristalLive {
    private CristalLive() { }

    /** Graba lo que dibuja el mapa. */
    static Object record(Cristal.Stage v, Object old) {
        RenderNode n = old instanceof RenderNode ? (RenderNode) old : new RenderNode("mapa");
        n.setPosition(0, 0, v.getWidth(), v.getHeight());
        RecordingCanvas c = n.beginRecording();
        try { v.kids(c); } finally { n.endRecording(); }
        return n;
    }

    static void draw(Canvas c, Object node) { c.drawRenderNode((RenderNode) node); }

    private static final float Q = 0.5f;      // el vidrio se calcula a la mitad del tamaño

    /** Lo que guarda cada vidrio: su nodo y el efecto, que solo se rehace si cambia de tamaño. */
    private static final class Holder {
        final RenderNode n = new RenderNode("vidrio");
        int w = -1, h = -1;
        boolean light;
    }

    /** Dibuja en c (ya recortado a la forma del vidrio) el mapa desenfocado; (dx, dy) es dónde empieza el mapa visto desde el vidrio. */
    static Object glass(Canvas c, Object old, Object stage, float dx, float dy, int w, int h, float radius, float s, boolean light) {
        Holder o = old instanceof Holder ? (Holder) old : new Holder();
        int pad = Math.round(20 * s), nw = Math.round((w + 2 * pad) * Q), nh = Math.round((h + 2 * pad) * Q);
        if (o.w != w || o.h != h || o.light != light) {
            o.w = w; o.h = h; o.light = light;
            o.n.setPosition(0, 0, nw, nh);
            o.n.setRenderEffect(effect(nw, nh, pad * Q, radius * Q, s * Q));
        }
        RecordingCanvas r = o.n.beginRecording();
        try {
            r.scale(Q, Q);
            r.translate(pad + dx, pad + dy);
            r.drawRenderNode((RenderNode) stage);
        } finally { o.n.endRecording(); }
        c.save();
        c.translate(-pad, -pad);
        c.scale(1 / Q, 1 / Q);
        c.drawRenderNode(o.n);
        c.restore();
        return o;
    }

    private static RenderEffect effect(int w, int h, float pad, float radius, float k) {
        RenderEffect blur = RenderEffect.createBlurEffect(20 * k, 20 * k, Shader.TileMode.CLAMP);
        RenderEffect body = RenderEffect.createColorFilterEffect(Cristal.vivid(), blur);
        if (Build.VERSION.SDK_INT < 33) return body;
        try {
            return RenderEffect.createBlendModeEffect(body, lens(w, h, pad, radius, k), BlendMode.SRC_OVER);
        } catch (Throwable e) {
            Guard.log("Cristal: lente: " + e);
            return body;
        }
    }

    /** El lente del borde: una franja donde el mapa se toma de más adentro, cada vez más hacia la orilla. */
    private static final String LENS =
        "uniform shader content;\n"
        + "uniform float2 size;\n"
        + "uniform float pad;\n"
        + "uniform float rad;\n"
        + "uniform float band;\n"
        + "float sd(float2 p) {\n"
        + "  float2 q = abs(p) - (size * 0.5 - pad) + rad;\n"
        + "  return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - rad;\n"
        + "}\n"
        + "half4 main(float2 xy) {\n"
        + "  float2 p = xy - size * 0.5;\n"
        + "  float d = -sd(p);\n"
        + "  if (d < 0.0 || d > band) return half4(0.0);\n"
        + "  float2 n = float2(sd(p + float2(1.0, 0.0)) - sd(p - float2(1.0, 0.0)), sd(p + float2(0.0, 1.0)) - sd(p - float2(0.0, 1.0)));\n"
        + "  n = n / max(length(n), 0.001);\n"
        + "  float t = 1.0 - d / band;\n"
        + "  float bend = 1.0 - sqrt(max(0.0, 1.0 - t * t));\n"
        + "  half4 c = content.eval(xy - n * bend * band * 2.2);\n"
        + "  float a = t * t * 0.62;\n"
        + "  return half4(c.rgb * a, a);\n"
        + "}\n";

    @TargetApi(33)
    private static RenderEffect lens(int w, int h, float pad, float radius, float k) {
        RuntimeShader sh = new RuntimeShader(LENS);
        sh.setFloatUniform("size", (float) w, (float) h);
        sh.setFloatUniform("pad", pad);
        sh.setFloatUniform("rad", Math.min(radius, Math.min(w, h) * 0.5f - pad));
        sh.setFloatUniform("band", Math.min(16 * k, Math.min(w, h) * 0.25f));
        return RenderEffect.createRuntimeShaderEffect(sh, "content");
    }

    /** Desenfoque de una pestaña mientras cambia (0 = nítida). */
    static void fog(View v, float px) {
        v.setRenderEffect(px < 0.5f ? null : RenderEffect.createBlurEffect(px, px, Shader.TileMode.DECAL));
    }
}
