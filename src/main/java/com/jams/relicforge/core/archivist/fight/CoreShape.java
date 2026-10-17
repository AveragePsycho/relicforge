package com.jams.relicforge.core.archivist.fight;

/**
 * A core of ground one of the Archivist's arms takes (Act 1, "Taking"): a ragged bowl {@link #radius} blocks round its
 * middle and up to {@link #depth} deep under the surface, everything above the surface in it going too (trees, a
 * fence, a hill's top). The edge wanders and the bottom is torn, so the crater left behind reads as ripped out, not cut.
 * Pure, so the server takes it and the client draws the same core lifting away.
 */
public record CoreShape(int cx, int cz, int radius, int depth, int seed) {
    /** How big the arms' bites run. */
    public static final int MIN_RADIUS = 14, MAX_RADIUS = 28, MIN_DEPTH = 22, MAX_DEPTH = 40;

    /** A core picked by {@code seed} at (cx, cz), bigger the stronger the arm ({@code scale} 0 to 1). */
    public static CoreShape pick(int cx, int cz, long seed, double scale) {
        int s = (int) seed;
        double k = Math.max(0, Math.min(1, scale));
        float h = Noise.hash(s, 1, 2);
        int radius = MIN_RADIUS + (int) Math.round((MAX_RADIUS - MIN_RADIUS) * (0.35 * h + 0.65 * k));
        int depth = MIN_DEPTH + (int) Math.round((MAX_DEPTH - MIN_DEPTH) * (0.4 * Noise.hash(s, 3, 4) + 0.6 * k));
        return new CoreShape(cx, cz, radius, depth, s);
    }

    /** How far out the ragged edge reaches in a direction, as a share of {@link #radius} (about 0.8 to 1.15). */
    float edge(double angle) {
        double turn = (angle + Math.PI) / (2 * Math.PI);
        return 0.8f + 0.28f * lobe(turn, 12, 7) + 0.07f * lobe(turn, 40, 8);
    }

    /** Smooth noise round a circle in {@code n} lobes, 0 to 1. */
    private float lobe(double turn, int n, int salt) {
        double at = turn * n;
        int a = (int) Math.floor(at);
        float f = (float) (at - a);
        float p = Noise.hash(Math.floorMod(a, n), salt, seed), q = Noise.hash(Math.floorMod(a + 1, n), salt, seed);
        return p + (q - p) * (f * f * (3 - 2 * f));
    }

    /** How many blocks below the surface the core goes in column (x, z): 0 means the column isn't taken. */
    public int depthAt(int x, int z) {
        double dx = x + 0.5 - cx, dz = z + 0.5 - cz;
        double d = Math.sqrt(dx * dx + dz * dz) / radius;
        float e = edge(Math.atan2(dz, dx));
        if (d >= e) return 0;
        double t = d / e;
        double bowl = Math.sqrt(Math.max(0, 1 - t * t));
        // the torn bottom: lumps hanging lower here and there, like roots ripped out with it
        double torn = 0.75 + 0.5 * Noise.value(x, z, 5, seed + 31);
        return Math.max(2, (int) Math.round(depth * bowl * torn));
    }

    /** The box round it, {x0, z0, x1, z1} inclusive. */
    public int[] box() {
        int r = (int) Math.ceil(radius * 1.16) + 1;
        return new int[]{cx - r, cz - r, cx + r, cz + r};
    }

    /** Roughly how many columns it covers. */
    public int columns() {
        return (int) (Math.PI * radius * radius * 0.95);
    }
}
