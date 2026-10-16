package com.jams.relicforge.core.research;

/**
 * Research (rf398): repeats are worth less. Each signature has a heat; a deed is worth half per point of heat, and doing
 * it adds a point. Heat fades by one point a day, so a halving is gone again in three days at most.
 */
public final class Novelty {
    private Novelty() {}

    /** Game ticks for one point of heat to fade (an in-game day). */
    public static final long FADE = 24000;

    /** Heat left after {@code ticks}. */
    public static double cooled(double heat, long ticks) {
        if (ticks <= 0) return Math.max(0, heat);
        return Math.max(0, heat - ticks / (double) FADE);
    }

    /** What a deed is worth at this heat: 1, 0.5, 0.25... */
    public static double factor(double heat) {
        return Math.pow(0.5, Math.max(0, heat));
    }
}
