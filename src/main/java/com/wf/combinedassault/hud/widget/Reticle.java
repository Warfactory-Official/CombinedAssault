package com.wf.combinedassault.hud.widget;

import com.wf.gemrender.ui.Canvas;

/** Thin aiming marks, each over a soft dark edge: readable on sky, snow and night alike. */
final class Reticle {
    private static final int EDGE = 0x101210;
    private static final float EDGE_ALPHA = 0.45f;
    private static final float EDGE_WIDTH = 0.35f;
    private static final float THIN = 0.5f;
    private static final float ARM = 9;
    private static final float ARM_WIDTH = 0.7f;

    private Reticle() {
    }

    /** Alpha of {@code argb} times {@link #EDGE_ALPHA}. */
    private static int edge(int argb) {
        return Math.round((argb >>> 24) * EDGE_ALPHA) << 24 | EDGE;
    }

    static void dot(Canvas c, float x, float y, float r, int argb) {
        c.disc(x, y, r + EDGE_WIDTH, edge(argb));
        c.disc(x, y, r, argb);
    }

    static void ring(Canvas c, float x, float y, float r, int argb) {
        c.ring(x, y, r, THIN + 2 * EDGE_WIDTH, edge(argb));
        c.ring(x, y, r, THIN, argb);
    }

    /** Four arcs, open up / down / left / right. */
    static void brokenRing(Canvas c, float x, float y, float r, int argb) {
        float sweep = Canvas.TAU * 0.15f;
        for (int i = 0; i < 4; i++) {
            float start = Canvas.TAU * (0.25f * i + 0.125f) - sweep / 2;
            c.arc(x, y, r, THIN + 2 * EDGE_WIDTH, start, sweep, edge(argb));
            c.arc(x, y, r, THIN, start, sweep, argb);
        }
    }

    static void line(Canvas c, float x0, float y0, float x1, float y1, float width, int argb) {
        c.line(x0, y0, x1, y1, width + 2 * EDGE_WIDTH, edge(argb));
        c.line(x0, y0, x1, y1, width, argb);
    }

    static void square(Canvas c, float x, float y, float half, int argb) {
        c.frame(x - half - EDGE_WIDTH, y - half - EDGE_WIDTH, x + half + EDGE_WIDTH, y + half + EDGE_WIDTH,
                THIN + 2 * EDGE_WIDTH, edge(argb));
        c.frame(x - half, y - half, x + half, y + half, THIN, argb);
    }

    /** Diagonal arms from {@code from} to {@code to} around a dot. */
    static void diagonal(Canvas c, float x, float y, float from, float to, int argb) {
        float d = (float) Math.sqrt(0.5);
        for (int i = 0; i < 4; i++) {
            float sx = (i & 1) == 0 ? d : -d;
            float sy = (i & 2) == 0 ? d : -d;
            line(c, x + sx * from, y + sy * from, x + sx * to, y + sy * to, THIN, argb);
        }
        dot(c, x, y, 0.6f, argb);
    }

    /** Small circle + four short arms from {@code gap}. */
    static void sight(Canvas c, float x, float y, float gap, int argb) {
        float end = gap + ARM;
        line(c, x - end, y, x - gap, y, ARM_WIDTH, argb);
        line(c, x + gap, y, x + end, y, ARM_WIDTH, argb);
        line(c, x, y - end, x, y - gap, ARM_WIDTH, argb);
        line(c, x, y + gap, x, y + end, ARM_WIDTH, argb);
        ring(c, x, y, 2, argb);
    }
}
