package com.jams.relicforge.core.stats;

/**
 * Who a kill's Assimilation XP goes to (audit 2026-10-25, Q3 A). An ordinary kill is split evenly among the players who
 * struck it; a boss pays each of them in full (as a Hegemon already pays everyone in its Crucible). A player well below
 * their Crew's level earns more from every kill, so a late joiner catches up with the friends they play with.
 */
public final class KillXp {
    private KillXp() {}

    /** Levels behind the Crew before the catch-up starts. */
    public static final int CATCH_UP_FROM = 5;
    /** Extra share per level behind, past {@link #CATCH_UP_FROM}: +50% per ten levels. */
    public static final double CATCH_UP_PER_LEVEL = 0.05;
    /** The most a catch-up multiplies by. */
    public static final double CATCH_UP_MAX = 2.5;
    /** A farmed chunk (rf374 budget) never pays less than this share of an ordinary kill's XP. */
    public static final double FARMED_FLOOR = 0.25;

    /** One striker's share of an ordinary kill worth {@code xp}, split {@code strikers} ways (rounded up, so a share is never 0). */
    public static long share(long xp, int strikers) {
        if (xp <= 0) return 0;
        int n = Math.max(1, strikers);
        return (xp + n - 1) / n;
    }

    /**
     * The catch-up multiplier for a player at {@code level} in a Crew whose other members online average
     * {@code crewLevel} (NaN or below theirs: none).
     */
    public static double catchUp(int level, double crewLevel) {
        if (Double.isNaN(crewLevel)) return 1;
        double behind = crewLevel - level - CATCH_UP_FROM;
        if (behind <= 0) return 1;
        return Math.min(CATCH_UP_MAX, 1 + behind * CATCH_UP_PER_LEVEL);
    }

    /** An ordinary kill's XP in a chunk giving {@code share} of its usual loot (rf374), never under {@link #FARMED_FLOOR}. */
    public static long farmed(long xp, double share) {
        return Math.round(xp * Math.max(FARMED_FLOOR, Math.min(1, share)));
    }
}
