package com.jams.relicforge.core.withheld.dungeon;

/**
 * Create-tier plan 03 phase C: a wing wears a little more every time it regrows. Each growth after the first puts out
 * more of its hung lights and strings more cobwebs under its ceilings, so a wing players keep coming back to looks
 * longer abandoned each week. Pure rules; {@code WingBuilder.wear} applies them.
 */
public final class WingWear {
    private WingWear() {}

    /** The most of a room's hung lights that are ever out (arenas half that, so a fight is never in the dark). */
    public static final double MOST_OUT = 0.4;
    /** The most cobwebs a room gains. */
    public static final int MOST_WEBS = 4;

    /** The share of hung lights out in growth {@code growth} (the first growth is fresh). */
    public static double lightsOut(int growth, boolean arena) {
        double f = Math.min(MOST_OUT, 0.06 * Math.max(0, growth - 1));
        return arena ? f / 2 : f;
    }

    /** How many cobwebs a room gains in growth {@code growth}: one more every second growth. */
    public static int webs(int growth) {
        return Math.min(MOST_WEBS, Math.max(0, growth - 1) / 2);
    }

    /** Whether the light at {@code (x, y, z)} of room {@code room} is out this growth: the same answer every time asked. */
    public static boolean out(long seed, int room, int x, int y, int z, int growth, boolean arena) {
        long h = seed * 0x9E3779B97F4A7C15L + room * 0xC2B2AE3D27D4EB4FL + ((long) x * 73856093 ^ (long) y * 19349663 ^ (long) z * 83492791);
        h ^= h >>> 31;
        h *= 0xBF58476D1CE4E5B9L;
        h ^= h >>> 29;
        // The same light stays out as the wing wears further: its draw doesn't depend on the growth, only the bar does.
        return ((h >>> 11) & ((1L << 53) - 1)) / (double) (1L << 53) < lightsOut(growth, arena);
    }
}
