package com.jams.relicforge.core.workshop.bench;

import com.jams.relicforge.core.guide.Canvas;

/**
 * Liquids on the bench (minigame visual pass): molten metal and quench water. A {@link Pool} is a surface of springy
 * columns, so a pour landing in it or a blade plunged into it sends ripples across; a {@link Stream} is a falling
 * pour that leaves its lip, speeds up as it falls (thinning as it goes, never running backwards) and wavers with the
 * flow. Molten metal glows by its heat; water takes the light.
 */
public final class Liquid {
    private Liquid() {}

    /** Molten metal by heat, 0 (a dull skin) to 1 (white-hot), as an opaque colour. */
    public static int molten(double heat) {
        return Px.ramp(heat, 0xFF3A0E06, 0xFF8A1A08, 0xFFD8420C, 0xFFFF8A1A, 0xFFFFCC48, 0xFFFFF6C8);
    }

    /** A molten colour tinted toward a metal's own (gold runs yellower, copper redder); {@code tint} 0xRRGGBB or -1. */
    public static int molten(double heat, int tint) {
        int base = molten(heat);
        return tint < 0 ? base : Px.mix(base, 0xFF000000 | tint, 0.25 * (1 - heat * 0.6));
    }

    /** A pool's surface: {@code n} columns that spring back to level and pass their motion to their neighbours. */
    public static final class Pool {
        private final double[] h, v;
        private int flow;

        public Pool(int n) {
            h = new double[Math.max(2, n)];
            v = new double[h.length];
        }

        public int size() {
            return h.length;
        }

        /** Pushes the surface down (or up, negative) at column share {@code at} 0 to 1. */
        public void disturb(double at, double amount) {
            int i = (int) Math.round(Math.max(0, Math.min(1, at)) * (h.length - 1));
            v[i] += amount;
            if (i > 0) v[i - 1] += amount * 0.5;
            if (i < h.length - 1) v[i + 1] += amount * 0.5;
        }

        /** A pour falling in at {@code at}: keeps the surface stirred there while it lasts. */
        public void pouring(double at, double strength) {
            disturb(at, strength * (0.6 + 0.4 * Math.sin(flow++ * 1.7)));
        }

        public void tick() {
            for (int i = 0; i < h.length; i++) {
                v[i] += -h[i] * 0.06;
                v[i] *= 0.93;
            }
            double[] lift = new double[h.length];
            for (int pass = 0; pass < 2; pass++) {
                for (int i = 0; i < h.length; i++) {
                    if (i > 0) lift[i] += (h[i - 1] - h[i]) * 0.12;
                    if (i < h.length - 1) lift[i] += (h[i + 1] - h[i]) * 0.12;
                }
            }
            for (int i = 0; i < h.length; i++) {
                v[i] += lift[i];
                h[i] += v[i];
                h[i] = Math.max(-4, Math.min(4, h[i]));
            }
        }

        /** The surface's offset (pixels, down positive) at share {@code t}. */
        public double at(double t) {
            double x = Math.max(0, Math.min(1, t)) * (h.length - 1);
            int i = Math.min(h.length - 2, (int) x);
            return h[i] + (h[i + 1] - h[i]) * (x - i);
        }

        /**
         * Draws the pool filling the box ({@code x, top, w}) down to {@code bottom}: the body shaded from {@code surface} to
         * {@code deep}, the moving surface lit, and (for metal) a glow above it. {@code shine} adds a bright crest line.
         */
        public void draw(Canvas c, int x, int top, int w, int bottom, int surface, int deep, boolean glows) {
            if (bottom <= top || w <= 0) return;
            for (int i = 0; i < w; i++) {
                double off = at(i / (double) Math.max(1, w - 1));
                int sy = (int) Math.round(top + off);
                if (sy >= bottom) continue;
                int depth = bottom - sy;
                // The body in a few bands, lighter at the surface.
                int bands = Math.min(4, Math.max(1, depth / 3));
                for (int b = 0; b < bands; b++) {
                    int y0 = sy + depth * b / bands, y1 = sy + depth * (b + 1) / bands;
                    c.fill(x + i, y0, x + i + 1, y1, Px.mix(surface, deep, b / (double) Math.max(1, bands - 1)));
                }
                // A lit crest where the surface faces up toward the light.
                double slope = at((i + 1) / (double) Math.max(1, w - 1)) - off;
                int crest = slope < -0.15 ? Px.lighter(surface, 0.55) : Px.lighter(surface, 0.25);
                c.fill(x + i, sy, x + i + 1, sy + 1, crest);
            }
            if (glows) Px.glow(c, x + w / 2.0, top, w * 0.6, 6, Px.alpha(surface, 0.35));
        }
    }

    /**
     * A falling pour from a lip ({@code x0, y0}) down to where it lands ({@code y1}). {@code flow} 0 to 1 sets its
     * width (a trickle is a thread that breaks into drops); {@code time} moves the bright strands down it, so the eye
     * reads it falling.
     */
    public static void stream(Canvas c, double x0, double y0, double y1, double flow, int colour, float time, boolean glows) {
        if (flow <= 0.01 || y1 <= y0) return;
        double len = y1 - y0;
        double wTop = 1 + flow * 5;
        for (int y = (int) Math.floor(y0); y < (int) Math.ceil(y1); y++) {
            double t = (y - y0) / len;
            // Falling speeds it up, so it thins downward; it wavers a little with the flow.
            double half = Math.max(0.5, wTop / Math.sqrt(1 + t * 3)) / 2;
            double sway = Math.sin(time * 0.9 + t * 9) * 0.5 * (1 - flow) * t;
            if (flow < 0.25) {
                // A trickle breaks into beads as it falls.
                double phase = (y - time * 3.5) * 0.4;
                if (t > 0.35 && Math.sin(phase) < 0.1) continue;
            }
            int col = Px.mix(colour, Px.lighter(colour, 0.5), 0.5 + 0.5 * Math.sin((y - time * 6) * 0.45));
            int xa = (int) Math.round(x0 + sway - half), xb = (int) Math.round(x0 + sway + half);
            if (xb <= xa) xb = xa + 1;
            c.fill(xa, y, xb, y + 1, col);
        }
        if (glows) Px.glow(c, x0, (y0 + y1) / 2, 4 + flow * 6, len / 2 + 4, Px.alpha(colour, 0.22));
    }

    /** A lip's bead: the liquid gathering at the edge it pours from, swelling just before it goes. */
    public static void lip(Canvas c, double x, double y, double swell, int colour) {
        if (swell <= 0) return;
        Px.ellipse(c, x, y + swell, 1 + swell * 1.2, 0.8 + swell, colour);
        c.fill((int) Math.round(x - 0.5), (int) Math.round(y), (int) Math.round(x + 0.5), (int) Math.round(y + 1), Px.lighter(colour, 0.5));
    }
}
