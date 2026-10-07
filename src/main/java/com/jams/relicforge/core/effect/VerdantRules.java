package com.jams.relicforge.core.effect;

/**
 * What the verdant element does besides its damage (rf96). Its hits sprout vines that root what they
 * hit for a moment (then it can't be rooted again for a while, so a stream of hits can't hold anything
 * forever); where it strikes the ground, crops ripen, saplings grow and grass spreads, as bone meal would.
 * Ticks throughout.
 */
public final class VerdantRules {
    private VerdantRules() {}

    /** Hits weaker than this (a sliver of a pulse) don't root. */
    public static final double ROOT_MIN_INTENSITY = 0.2;
    /** After vines let go, the same creature can't be rooted again for this long. */
    public static final int IMMUNE_TICKS = 60;
    /** Ground growth: how far out (blocks), how many blocks at most per strike, and how often a sustained power grows. */
    public static final double GROW_RADIUS = 3;
    public static final int GROW_LIMIT = 6;
    public static final int SUSTAINED_GROW_EVERY = 40;

    /** How long a hit's vines hold: a sustained pulse briefly, a real cast 1 to 2 seconds by strength. */
    public static int rootTicks(double intensity, boolean sustained) {
        if (sustained) return 12;
        return (int) Math.round(20 + 20 * Math.min(1, Math.max(0, intensity)));
    }

    public static boolean roots(double intensity) {
        return intensity >= ROOT_MIN_INTENSITY;
    }

    public static double growRadius(double radius) {
        return Math.max(1, Math.min(GROW_RADIUS, radius));
    }
}
