package com.jams.relicforge.core.archivist.fight;

/**
 * A crack through the dome's wall (Act 1: "the wall cracks open at a few points round the 15,000 line: the way out").
 * Laid out on the wall's face like {@code dome/WallFace}: {@code u} along the wall in blocks of arc, {@code v} up from
 * the apron. It is a jagged split, widest at its foot and closing to a hairline at its top, running the wall's whole
 * thickness; at its far end the dark outside shows (the veil the server puts there, which takes you through).
 */
public record CrackShape(int u, int height, int width, int seed) {
    public static final int MIN_HEIGHT = 70, MAX_HEIGHT = 180, MIN_WIDTH = 7, MAX_WIDTH = 11;

    public static CrackShape pick(int u, long seed) {
        int s = (int) seed;
        int height = MIN_HEIGHT + (int) ((MAX_HEIGHT - MIN_HEIGHT) * Noise.hash(s, 1, 11));
        int width = MIN_WIDTH + (int) ((MAX_WIDTH - MIN_WIDTH + 1) * Noise.hash(s, 2, 11));
        return new CrackShape(u, height, Math.min(MAX_WIDTH, width), s);
    }

    /** Where the split's middle is, along the wall, at height {@code v}: a jag every few blocks. */
    public double middle(int v) {
        int step = 6;
        int k = Math.floorDiv(v, step);
        double f = (v - k * step) / (double) step;
        double a = jag(k), b = jag(k + 1);
        return u + 0.5 + a + (b - a) * f;
    }

    private double jag(int k) {
        if (k <= 0) return 0;
        return (Noise.hash(k, 5, seed) - 0.5) * 2 * width * 0.9 + (Noise.hash(k / 4, 6, seed) - 0.5) * width * 2;
    }

    /** The half-width at height {@code v}. */
    public double half(int v) {
        if (v < 0 || v >= height) return 0;
        double t = v / (double) height;
        return Math.max(0.5, width * 0.5 * Math.pow(1 - t, 1.4) + 0.5);
    }

    /** Whether the crack splits the wall at {@code u} along it, {@code v} up. */
    public boolean covers(int u, int v) {
        double h = half(v);
        if (h <= 0) return false;
        return Math.abs(u + 0.5 - middle(v)) < h;
    }

    /** Whether (u, v) is open enough to walk through: the crack's foot, two blocks tall, wide enough for a body. */
    public boolean passage(int u, int v) {
        return v >= 0 && v < 3 && Math.abs(u + 0.5 - middle(v)) < half(v) - 0.4;
    }

    /** The span along the wall the crack can touch, {u0, u1}. */
    public int[] span() {
        int r = width * 3 + 2;
        return new int[]{u - r, u + r};
    }
}
