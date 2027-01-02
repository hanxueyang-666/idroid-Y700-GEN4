// SPDX-License-Identifier: GPL-3.0-or-later

package dev.idroid.panel;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;

/**
 * Distinct minimalist boot animation for the unofficial Legion Y700 Gen 4 fork (dev.idroid.y700):
 * a 16:10 tablet silhouette framing a crisp Y7 emblem with a gentle breathing accent ring.
 */
final class BootAnimation {
    /** Seconds after which the intro finishes; from then on the emblem idles smoothly. */
    static final float INTRO = 2.0f;
    /** Coordinate bounds matching PanelView's splash framing. */
    static final float WIDTH = 232, TOP = -150, BOTTOM = 74;

    private static final int WHITE = 0xFFF8FAFC;
    private static final int CYAN = 0xFF38BDF8;
    private static final int FILL = 0xFF0F172A;
    private static final float TAU = (float) (2 * Math.PI);

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path yGlyph = new Path();
    private final Path sevenGlyph = new Path();
    private final RectF frame = new RectF(-104, -104, 104, 26);
    private final RectF inner = new RectF(-92, -92, 92, 14);
    private final RectF ring = new RectF(-112, -112, 112, 34);

    BootAnimation() {
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeCap(Paint.Cap.ROUND);
        stroke.setStrokeJoin(Paint.Join.ROUND);

        // "Y" centered left of center
        yGlyph.moveTo(-54, -66);
        yGlyph.lineTo(-28, -36);
        yGlyph.lineTo(-2, -66);
        yGlyph.moveTo(-28, -36);
        yGlyph.lineTo(-28, -8);

        // "7" centered right of center
        sevenGlyph.moveTo(14, -66);
        sevenGlyph.lineTo(56, -66);
        sevenGlyph.lineTo(28, -8);
    }

    /** Draws the boot splash at `t` seconds, origin at (cx, cy), `unit` pixels per unit. */
    void draw(Canvas c, float cx, float cy, float unit, float t) {
        c.save();
        c.translate(cx, cy);
        c.scale(unit, unit);

        float in = cubicOut(seg(t, 0f, 0.55f));
        float glyphIn = cubicOut(seg(t, 0.35f, 1.05f));
        float breath = t < INTRO ? 0f : 0.5f - 0.5f * (float) Math.cos(TAU * (t - INTRO) / 2.6f);
        float scale = 0.90f + 0.10f * in;
        c.scale(scale, scale, 0f, -39f);

        // Subtle outer glow pulse while booting
        if (t >= 0.4f) {
            float glow = seg(t, 0.4f, 1.2f) * (0.28f + 0.22f * breath);
            stroke.setColor(CYAN);
            stroke.setAlpha((int) (255 * glow));
            stroke.setStrokeWidth(4.5f);
            c.drawRoundRect(ring, 24f, 24f, stroke);
        }

        // Tablet body
        fill.setColor(FILL);
        fill.setAlpha((int) (240 * in));
        c.drawRoundRect(frame, 18f, 18f, fill);

        stroke.setColor(CYAN);
        stroke.setAlpha((int) (255 * in));
        stroke.setStrokeWidth(6.5f);
        c.drawRoundRect(frame, 18f, 18f, stroke);

        stroke.setColor(CYAN);
        stroke.setAlpha((int) (72 * in));
        stroke.setStrokeWidth(2.2f);
        c.drawRoundRect(inner, 11f, 11f, stroke);

        // Y7 monogram
        if (glyphIn > 0f) {
            float dim = 1f - 0.14f * breath;
            stroke.setStrokeWidth(11f);
            stroke.setColor(WHITE);
            stroke.setAlpha((int) (255 * glyphIn * dim));
            c.drawPath(yGlyph, stroke);

            stroke.setColor(CYAN);
            stroke.setAlpha((int) (255 * glyphIn * dim));
            c.drawPath(sevenGlyph, stroke);
        }

        c.restore();
    }

    private static float seg(float t, float from, float to) {
        return Math.max(0f, Math.min(1f, (t - from) / (to - from)));
    }

    private static float cubicOut(float u) {
        float v = 1f - u;
        return 1f - v * v * v;
    }
}
