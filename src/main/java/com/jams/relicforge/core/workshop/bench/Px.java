package com.jams.relicforge.core.workshop.bench;

import com.jams.relicforge.core.guide.Canvas;

/**
 * The bench's raster (minigame visual pass, 2026-11-07): shapes the forge games draw with that the plain {@link Canvas}
 * fill can't, built out of one-pixel rows so the screen, the guide and the offline previews draw the same pixels.
 * Turned shapes (a swinging hammer, tipped tongs, a tilted crucible) are polygons; light is a soft {@link #glow}.
 */
public final class Px {
    private Px() {}

    /** A polygon (any shape, even-odd), filled row by row. {@code xs}/{@code ys} are its corners in order. */
    public static void poly(Canvas c, double[] xs, double[] ys, int argb) {
        int n = xs.length;
        if (n < 3) return;
        double minY = Double.MAX_VALUE, maxY = -Double.MAX_VALUE;
        for (double y : ys) {
            minY = Math.min(minY, y);
            maxY = Math.max(maxY, y);
        }
        double[] cross = new double[n];
        for (int y = (int) Math.floor(minY); y < (int) Math.ceil(maxY); y++) {
            double sy = y + 0.5;
            int k = 0;
            for (int i = 0, j = n - 1; i < n; j = i++) {
                double yi = ys[i], yj = ys[j];
                if ((yi > sy) != (yj > sy)) cross[k++] = xs[i] + (sy - yi) / (yj - yi) * (xs[j] - xs[i]);
            }
            java.util.Arrays.sort(cross, 0, k);
            for (int i = 0; i + 1 < k; i += 2) {
                int x0 = (int) Math.round(cross[i]), x1 = (int) Math.round(cross[i + 1]);
                if (x1 > x0) c.fill(x0, y, x1, y + 1, argb);
            }
        }
    }

    /**
     * A box turned {@code angle} radians about ({@code cx, cy}): {@code along} runs from {@code a0} to {@code a1} on its
     * own axis and {@code half} is half its thickness. The shape every tool is made of.
     */
    public static void bar(Canvas c, double cx, double cy, double angle, double a0, double a1, double half, int argb) {
        bar(c, cx, cy, angle, a0, a1, -half, half, argb);
    }

    /** {@link #bar} with its two sides at {@code s0} and {@code s1} across the axis (for a lit or shaded edge). */
    public static void bar(Canvas c, double cx, double cy, double angle, double a0, double a1, double s0, double s1, int argb) {
        double ux = Math.cos(angle), uy = Math.sin(angle), vx = -uy, vy = ux;
        poly(c, new double[] {cx + ux * a0 + vx * s0, cx + ux * a1 + vx * s0, cx + ux * a1 + vx * s1, cx + ux * a0 + vx * s1},
                new double[] {cy + uy * a0 + vy * s0, cy + uy * a1 + vy * s0, cy + uy * a1 + vy * s1, cy + uy * a0 + vy * s1}, argb);
    }

    /** A thick line with round ends. */
    public static void capsule(Canvas c, double x0, double y0, double x1, double y1, double r, int argb) {
        double a = Math.atan2(y1 - y0, x1 - x0), len = Math.hypot(x1 - x0, y1 - y0);
        if (len > 0.01) bar(c, x0, y0, a, 0, len, r, argb);
        disc(c, x0, y0, r, argb);
        disc(c, x1, y1, r, argb);
    }

    /** A filled disc. */
    public static void disc(Canvas c, double cx, double cy, double r, int argb) {
        ellipse(c, cx, cy, r, r, argb);
    }

    /** A filled ellipse. */
    public static void ellipse(Canvas c, double cx, double cy, double rx, double ry, int argb) {
        if (rx <= 0 || ry <= 0) return;
        for (int y = (int) Math.floor(cy - ry); y < (int) Math.ceil(cy + ry); y++) {
            double dy = (y + 0.5 - cy) / ry;
            if (Math.abs(dy) >= 1) continue;
            double half = rx * Math.sqrt(1 - dy * dy);
            int x0 = (int) Math.round(cx - half), x1 = (int) Math.round(cx + half);
            if (x1 > x0) c.fill(x0, y, x1, y + 1, argb);
        }
    }

    /** A ring between radii {@code r0} and {@code r1}, filled row by row (no gaps at any size). */
    public static void annulus(Canvas c, double cx, double cy, double r0, double r1, int argb) {
        for (int y = (int) Math.floor(cy - r1); y < (int) Math.ceil(cy + r1); y++) {
            double dy = y + 0.5 - cy;
            if (Math.abs(dy) >= r1) continue;
            double out = Math.sqrt(r1 * r1 - dy * dy), in = Math.abs(dy) < r0 ? Math.sqrt(r0 * r0 - dy * dy) : 0;
            if (in <= 0) {
                c.fill((int) Math.round(cx - out), y, (int) Math.round(cx + out), y + 1, argb);
            } else {
                c.fill((int) Math.round(cx - out), y, (int) Math.round(cx - in), y + 1, argb);
                c.fill((int) Math.round(cx + in), y, (int) Math.round(cx + out), y + 1, argb);
            }
        }
    }

    /** A slice of a ring from angle {@code a0} to {@code a1} (radians, clockwise on screen from +x). */
    public static void arc(Canvas c, double cx, double cy, double r0, double r1, double a0, double a1, int argb) {
        int steps = Math.max(3, (int) Math.ceil(Math.abs(a1 - a0) * r1 / 2.5));
        double[] xs = new double[(steps + 1) * 2], ys = new double[(steps + 1) * 2];
        for (int i = 0; i <= steps; i++) {
            double a = a0 + (a1 - a0) * i / steps;
            xs[i] = cx + Math.cos(a) * r1;
            ys[i] = cy + Math.sin(a) * r1;
            xs[xs.length - 1 - i] = cx + Math.cos(a) * r0;
            ys[ys.length - 1 - i] = cy + Math.sin(a) * r0;
        }
        poly(c, xs, ys, argb);
    }

    /**
     * Soft light: discs of falling alpha out to {@code r}, brightest in the middle. {@code argb}'s alpha is the
     * brightness at the heart.
     */
    public static void glow(Canvas c, double cx, double cy, double r, int argb) {
        glow(c, cx, cy, r, r, argb);
    }

    /** An oval {@link #glow}. */
    public static void glow(Canvas c, double cx, double cy, double rx, double ry, int argb) {
        int a = argb >>> 24;
        if (a == 0 || rx < 1 || ry < 1) return;
        int rings = Math.max(3, Math.min(7, (int) (Math.max(rx, ry) / 4)));
        int step = Math.max(1, a / (rings + 1));
        for (int i = 0; i < rings; i++) {
            double t = 1 - i / (double) rings;
            ellipse(c, cx, cy, rx * t, ry * t, step << 24 | argb & 0xFFFFFF);
        }
    }

    /** A box lit along its top and left and shaded along its bottom and right: a raised plate. */
    public static void raised(Canvas c, int x, int y, int w, int h, int face) {
        c.fill(x, y, x + w, y + h, face);
        c.fill(x, y, x + w, y + 1, lighter(face, 0.35));
        c.fill(x, y + 1, x + 1, y + h, lighter(face, 0.2));
        c.fill(x, y + h - 1, x + w, y + h, darker(face, 0.45));
        c.fill(x + w - 1, y, x + w, y + h - 1, darker(face, 0.3));
    }

    /** A box sunk into its surface: shadow along the top and left, a lit lip along the bottom and right. */
    public static void sunk(Canvas c, int x, int y, int w, int h, int face) {
        c.fill(x, y, x + w, y + h, face);
        c.fill(x, y, x + w, y + 1, 0xC0000000);
        c.fill(x, y + 1, x + 1, y + h, 0x90000000);
        c.fill(x + 1, y + 1, x + w, y + 2, 0x40000000);
        c.fill(x, y + h - 1, x + w, y + h, 0x30FFE6C0);
        c.fill(x + w - 1, y + 1, x + w, y + h - 1, 0x20FFE6C0);
    }

    /** Darkens the edges of a box (light falling off toward its walls): {@code depth} pixels deep. */
    public static void vignette(Canvas c, int x, int y, int w, int h, int depth, int strength) {
        for (int i = 0; i < depth; i++) {
            int a = strength * (depth - i) / depth / 3;
            if (a <= 0) continue;
            int col = a << 24;
            c.fill(x + i, y + i, x + w - i, y + i + 1, col);
            c.fill(x + i, y + h - i - 1, x + w - i, y + h - i, col);
            c.fill(x + i, y + i + 1, x + i + 1, y + h - i - 1, col);
            c.fill(x + w - i - 1, y + i + 1, x + w - i, y + h - i - 1, col);
        }
    }

    // --- colour -------------------------------------------------------------------------------------

    public static int lighter(int argb, double t) {
        return mix(argb, argb & 0xFF000000 | 0xFFFFFF, t);
    }

    public static int darker(int argb, double t) {
        return mix(argb, argb & 0xFF000000, t);
    }

    public static int alpha(int argb, double a) {
        return (int) Math.round(Math.max(0, Math.min(1, a)) * 255) << 24 | argb & 0xFFFFFF;
    }

    /** Blends two ARGB colours, alpha included. */
    public static int mix(int a, int b, double t) {
        t = Math.max(0, Math.min(1, t));
        int out = 0;
        for (int s = 0; s <= 24; s += 8) {
            int ca = a >>> s & 255, cb = b >>> s & 255;
            out |= (int) Math.round(ca + (cb - ca) * t) << s;
        }
        return out;
    }

    /** A colour ramp through {@code stops} (ARGB) at {@code t} 0 to 1. */
    public static int ramp(double t, int... stops) {
        double x = Math.max(0, Math.min(1, t)) * (stops.length - 1);
        int i = Math.min(stops.length - 2, (int) x);
        return mix(stops[i], stops[i + 1], x - i);
    }

    /** A small, stable hash for pixel texture (no randomness that differs between machines). */
    public static int hash(int x, int y, int seed) {
        int h = x * 374761393 + y * 668265263 + seed * 1442695041;
        h = (h ^ h >>> 13) * 1274126177;
        return h ^ h >>> 16;
    }

    /** {@link #hash} as 0 to 1. */
    public static double noise(int x, int y, int seed) {
        return (hash(x, y, seed) & 0xFFFF) / 65535.0;
    }
}
