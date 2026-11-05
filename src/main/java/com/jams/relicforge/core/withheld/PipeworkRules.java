package com.jams.relicforge.core.withheld;

/**
 * The Pipework suite's numbers (Withheld Index S3, behind the Blind Main): a run of Main-style pipe laid joint by joint,
 * an inlet at its first joint, outlets at its last (and at tees from Fabled). A cast fed in comes out of every outlet;
 * a run left capped builds pressure, and the next feed vents that much harder. Pure.
 */
public final class PipeworkRules {
    private PipeworkRules() {}

    /** Joints a run can have by tier (Rare, Fabled, Mythic), more standing alone. */
    public static int joints(int tierFromRare, boolean alone) {
        int[] by = {6, 20, 20};
        return by[Math.max(0, Math.min(2, tierFromRare))] + (alone ? 2 : 0);
    }

    /** Outlets a run can have by tier: one at Rare; from Fabled a tee at every fourth joint as well. */
    public static int outlets(int tierFromRare, int joints) {
        if (tierFromRare <= 0) return 1;
        return 1 + Math.max(0, (joints - 1) / 4);
    }

    /** Whether joint {@code i} of a run of {@code n} joints is an outlet (the last, and from Fabled every fourth). */
    public static boolean outlet(int i, int n, boolean tees) {
        if (i == n - 1 && n > 1) return true;
        return tees && i > 0 && i % 4 == 0;
    }

    /** Pressure in a capped run after {@code ticks}: from 1 up to {@code max}, full in 10 s (faster on a tapped Main). */
    public static double pressure(long ticks, double max, boolean tapped) {
        double per = (max - 1) / (tapped ? 50.0 : 200.0);
        return Math.min(max, 1 + Math.max(0, ticks) * per);
    }

    /** The highest pressure a run holds: doubled; three times on a tapped Main (Mythic). */
    public static double maxPressure(boolean tapped) {
        return tapped ? 3 : 2;
    }

    /** Longest a run's single joint-to-joint length can be (blocks), and how near a Main must be to tap it. */
    public static final double REACH = 16, TAP = 4;
    /** A run comes down after this many ticks with no feed. */
    public static final int IDLE = 6000;
    /** A pipe_run delivery's pipe stays this many ticks. */
    public static final int PIPE_RUN_TICKS = 200;
    /** An outlet's spray radius. */
    public static final double SPRAY = 2.5;
    /** Water hammer: a second hit of the same relic within this many ticks (and at least 3 after) slams. */
    public static final int HAMMER = 20;
}
