package com.stradaos.launcher;

import android.annotation.TargetApi;
import android.app.Activity;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.SystemClock;
import android.view.FrameMetrics;
import android.view.View;
import android.view.ViewTreeObserver;
import android.view.Window;

/**
 * CarLinkr: snelheidsmeting voor de diagnose. Meet hoe lang het duurt tot het startscherm er staat en hoeveel beelden
 * te laat komen. De meting stopt zelf na MAX beelden en begint opnieuw als het scherm opnieuw wordt opgebouwd (ander thema).
 */
final class Perf {
    private static final int MAX = 3000, MIN = 60;
    private static final long SKIP = 5000;   // het opbouwen zelf telt niet mee als hapering

    private static long t0;
    static long startMs = -1;
    static volatile int frames, late;
    private static Object meter;   // Meter, alleen vanaf Android 7

    private Perf() { }

    static void begin() { t0 = SystemClock.elapsedRealtime(); startMs = -1; }

    /** Aanroepen als het startscherm is opgebouwd: bij het eerste beeld daarna staat de starttijd vast. */
    static void built(final Activity a, final View root) {
        if (startMs < 0 && t0 > 0) {
            root.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
                public boolean onPreDraw() {
                    root.getViewTreeObserver().removeOnPreDrawListener(this);
                    if (startMs < 0) startMs = SystemClock.elapsedRealtime() - t0;
                    return true;
                }
            });
        }
        if (Build.VERSION.SDK_INT < 24) return;
        try { stop(); frames = late = 0; meter = Meter.start(a); } catch (Throwable ignored) { }
    }

    static void stop() {
        if (Build.VERSION.SDK_INT < 24 || meter == null) return;
        try { ((Meter) meter).end(); } catch (Throwable ignored) { }
        meter = null;
    }

    static boolean known() { return frames >= MIN; }
    /** Te late beelden in tienden van een procent. */
    static int lateTenths() { int n = frames; return n == 0 ? 0 : Math.round(late * 1000f / n); }

    @TargetApi(24)
    private static final class Meter implements Window.OnFrameMetricsAvailableListener {
        private Window w;
        private HandlerThread t;
        private final Handler ui = new Handler();
        private final long from = SystemClock.elapsedRealtime() + SKIP;
        private long limitNs;
        private volatile boolean done;

        static Meter start(Activity a) {
            Meter m = new Meter();
            float hz = a.getWindowManager().getDefaultDisplay().getRefreshRate();
            m.limitNs = (long) (2e9 / (hz < 20 ? 60 : hz));   // meer dan twee beelden lang = zichtbaar te laat
            m.w = a.getWindow();
            m.t = new HandlerThread("perf", android.os.Process.THREAD_PRIORITY_BACKGROUND);
            m.t.start();
            m.w.addOnFrameMetricsAvailableListener(m, new Handler(m.t.getLooper()));
            return m;
        }

        @Override public void onFrameMetricsAvailable(Window win, FrameMetrics f, int dropped) {
            if (done || SystemClock.elapsedRealtime() < from) return;
            if (f.getMetric(FrameMetrics.FIRST_DRAW_FRAME) == 1) return;
            frames++;
            if (f.getMetric(FrameMetrics.TOTAL_DURATION) > limitNs) late++;
            if (frames >= MAX) {
                done = true;
                ui.post(new Runnable() { public void run() { end(); } });
            }
        }

        void end() {
            done = true;
            if (w != null) try { w.removeOnFrameMetricsAvailableListener(this); } catch (Throwable ignored) { }
            w = null;
            if (t != null) t.quit();
            t = null;
        }
    }
}
