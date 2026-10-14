package com.jams.relicforge.core.artifact;

/**
 * The Rebreather's arithmetic (Abyss step 3, artifact.utility.Rebreather does the rest): what a breath leaves you with,
 * and when a held one gives a point of air back. Vanilla takes a point of air a tick under water; giving one back every
 * other tick halves how fast you drown.
 */
public final class RebreatherRules {
    private RebreatherRules() {}

    /** Air after a breath of {@code air}: from where it is (below zero, drowning, counts as empty), never past {@code max}. */
    public static int breathe(int now, int max, int air) {
        return Math.min(max, Math.max(0, now) + Math.max(0, air));
    }

    /** Whether a held Rebreather gives back a point of air this tick: under water, short of full, every other tick. */
    public static boolean seeps(boolean underWater, int air, int max, long tick) {
        return underWater && air < max && tick % 2 == 0;
    }
}
