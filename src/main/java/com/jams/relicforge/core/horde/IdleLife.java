package com.jams.relicforge.core.horde;

/**
 * What a Bloomed body does while it hunts nothing (Jams I1-I6 A, 2026-12-16, doc "Bloom crowd: idle, wandering and
 * turning"): one activity at a time, picked from its seed and the clock, changed every half minute to two minutes. The
 * far crowd ({@link Horde}), the full Bloomed (entity.BloomedFacsimile's idle goal) and the far body's drawing all read
 * the same answer, so a body keeps doing what it was doing when it changes tier. Pure.
 */
public final class IdleLife {
    private IdleLife() {}

    /** Sways and shifts its weight; a few steps, a stop, a few back; walks to a spot; drifts with a group; leans on a wall (or slumps). */
    public static final byte STAND = 0, SHUFFLE = 1, WANDER = 2, MILL = 3, LEAN = 4;
    public static final int COUNT = 5;

    /** Weights by day (sleepers) and by night (streets), STAND..LEAN. */
    private static final int[] DAY = {55, 20, 5, 0, 20}, NIGHT = {15, 15, 30, 35, 5};
    /** A group's region (blocks): bodies milling in the same region share a heading and draw together. */
    public static final int REGION = 24;

    /** Window (ticks) one activity lasts for this body: 30 s to 2 min. */
    public static int window(long seed) {
        return 600 + (int) (mix(seed * 3 + 11) >>> 40) % 1800;
    }

    /** Which window {@code time} falls in for this body (each body's windows start at its own offset). */
    public static long windowAt(long seed, long time) {
        int w = window(seed);
        return Math.floorDiv(time + (mix(seed) >>> 44), w);
    }

    /** The activity of a body at {@code time}; {@code stage} 1..3 (older bodies stand more). */
    public static byte activity(long seed, long time, boolean night, int stage) {
        int[] w = night ? NIGHT : DAY;
        long h = mix(seed ^ windowAt(seed, time) * 0x9E3779B97F4A7C15L);
        double standMul = 1 + 0.5 * (Math.max(1, stage) - 1);
        double total = 0;
        for (int k = 0; k < COUNT; k++) total += k == STAND ? w[k] * standMul : w[k];
        double pick = ((h >>> 11) * 0x1.0p-53) * total;
        for (int k = 0; k < COUNT; k++) {
            pick -= k == STAND ? w[k] * standMul : w[k];
            if (pick <= 0) return (byte) k;
        }
        return STAND;
    }

    /** How restless a body is, 0..1: how often it moves, how far it strays, whether it steps toward what it hears. */
    public static double restless(long seed) {
        return (mix(seed * 7 + 3) >>> 11) * 0x1.0p-53;
    }

    /** A spot to wander to this window: offset (dx, dz) from where it stood, 6 to 20 blocks. */
    public static double[] goal(long seed, long window) {
        long h = mix(seed * 31 + window);
        double a = ((h >>> 11) * 0x1.0p-53) * Math.PI * 2;
        double d = 6 + ((h & 0xFFFF) / 65536.0) * 14;
        return new double[]{Math.cos(a) * d, Math.sin(a) * d};
    }

    /** The heading (radians) a milling group in region (rx, rz) drifts along this stretch of time (changes every ~90 s). */
    public static double groupHeading(int rx, int rz, long time) {
        long h = mix(((long) rx * 73856093L) ^ ((long) rz * 19349663L) ^ (Math.floorDiv(time, 1800) * 83492791L));
        return ((h >>> 11) * 0x1.0p-53) * Math.PI * 2;
    }

    /** Shuffling: a few steps (+1 or -1 along its heading), or a stop (0), by the clock. */
    public static int shuffleStep(long seed, long time) {
        long h = mix(seed + Math.floorDiv(time + (seed & 63), 50));
        int r = (int) ((h >>> 33) % 3);
        return r - 1;
    }

    public static long mix(long z) {
        z = (z ^ (z >>> 33)) * 0xff51afd7ed558ccdL;
        z = (z ^ (z >>> 33)) * 0xc4ceb9fe1a85ec53L;
        return z ^ (z >>> 33);
    }
}
