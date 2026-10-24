package com.jams.relicforge.core.visual;

/**
 * The Trial's rift (Transcendent, Jams 2026-10-24: "a rift in the air being torn open, showing a starry void"): a tall
 * upright tear hanging in the open air, its two edges ragged and different, opening from a slit, with torn flaps of air
 * peeling back off its edges. Pure shape, shared by the client's renderer (client.rune.TranscendRifts) and the offline
 * preview (tools/rift_preview.py, which mirrors this). Coordinates are local to the rift's plane: u across (blocks), v up
 * (blocks, 0 at its middle), and the plane's normal out of it.
 */
public final class RiftShape {
    private RiftShape() {}

    /** Half its height, and the most half-width an edge reaches when fully open (blocks). */
    public static final double HALF_HEIGHT = 4.5, HALF_WIDTH = 2.2;
    /** Torn flaps along each edge. */
    public static final int FLAPS = 7;

    /** A triangle wave in -1..1. */
    static double tri(double x) {
        double f = x / (2 * Math.PI);
        f -= Math.floor(f);
        return 4 * Math.abs(f - 0.5) - 1;
    }

    /**
     * How far edge {@code side} (-1 left, +1 right) stands from the middle line at height {@code t} (-1 bottom to 1 top),
     * {@code open} (0 a slit, 1 fully torn) and {@code seed}: an almond, bitten ragged.
     */
    public static double edge(double t, int side, double open, long seed) {
        if (t <= -1 || t >= 1 || open <= 0) return 0;
        double p1 = (seed % 97) * 0.37 + (side > 0 ? 1.9 : 0), p2 = (seed % 89) * 0.53 + (side > 0 ? 4.1 : 0);
        double jag = 0.55 * Math.sin(13 * t + p1) + 0.45 * tri(23 * t + p2);
        double body = Math.pow(1 - t * t, 0.9);
        return HALF_WIDTH * Math.pow(open, 0.8) * body * (1 + 0.22 * jag);
    }

    /** The middle line's sway (the tear isn't straight): u at height t. */
    public static double spine(double t, long seed) {
        return 0.25 * Math.sin(2.3 * t + (seed % 31) * 0.2);
    }

    /**
     * Flap {@code i} of edge {@code side}: its base's two ends and its tip, as {u, v, out-of-plane} each (9 numbers). It
     * peels back off the edge as the rift opens: out from the edge and bending towards the normal.
     */
    public static double[] flap(int i, int side, double open, long seed) {
        double t = -0.8 + 1.6 * (i + 0.5) / FLAPS + 0.04 * Math.sin(i * 7.3 + seed % 13);
        double dt = 0.09;
        double mid = spine(t, seed);
        double ua = mid + side * edge(t - dt, side, open, seed), ub = mid + side * edge(t + dt, side, open, seed);
        double ut = mid + side * edge(t, side, open, seed);
        double len = 0.9 * Math.pow(open, 0.7) * (1 - t * t) * (0.7 + 0.3 * Math.abs(Math.sin(i * 3.1 + seed % 7)));
        double curl = open * Math.toRadians(70);
        double tipU = ut + side * len * Math.cos(curl), tipN = len * Math.sin(curl);
        double tipV = t * HALF_HEIGHT + 0.15 * Math.sin(i * 5.7);
        return new double[] {ua, (t - dt) * HALF_HEIGHT, 0, ub, (t + dt) * HALF_HEIGHT, 0, tipU, tipV, tipN};
    }

    /** Whether local point (u, v) lies inside the rift. */
    public static boolean inside(double u, double v, double open, long seed) {
        double t = v / HALF_HEIGHT;
        if (t <= -1 || t >= 1) return false;
        double d = u - spine(t, seed);
        return d < 0 ? -d < edge(t, -1, open, seed) : d < edge(t, 1, open, seed);
    }

    /** How open it is {@code age} ticks after it began to tear: a slit, then the rest torn wide over three seconds. */
    public static double opening(double age) {
        if (age <= 0) return 0;
        double x = Math.min(1, age / 60.0);
        return 0.08 + 0.92 * (1 - Math.pow(1 - x, 3));
    }

    /**
     * Fixed star {@code i} of the void behind it, a direction away from the plane (into it, on the far side from whoever
     * looks), spread over a cone: {u, v, depth} at a distance. Deterministic by index and seed.
     */
    public static double[] star(int i, long seed) {
        long h = seed * 0x9E3779B97F4A7C15L + i * 0xC2B2AE3D27D4EB4FL;
        h ^= h >>> 31;
        double a = ((h & 0xFFFF) / 65535.0) * 2 * Math.PI, r = Math.sqrt(((h >>> 16) & 0xFFFF) / 65535.0);
        double depth = 40 + 40 * (((h >>> 32) & 0xFFFF) / 65535.0);
        double size = 0.5 + 1.5 * Math.pow(((h >>> 48) & 0xFFFF) / 65535.0, 3);
        return new double[] {Math.cos(a) * r * depth * 0.9, Math.sin(a) * r * depth * 0.9, depth, size};
    }
}
