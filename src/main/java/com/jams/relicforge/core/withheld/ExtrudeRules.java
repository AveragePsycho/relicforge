package com.jams.relicforge.core.withheld;

/**
 * The Extrude suite's numbers (Withheld Index S8, the Unfiled Drawer): no cornerstone, a headline delivery for close
 * quarters. The walls near a target punch out at it, so it's brutal in a corridor and nothing in a field. Also where the
 * Unfiled Drawer is: an Off-Plan floor in the Redacted stratum the missing-floor Fact names. Pure.
 */
public final class ExtrudeRules {
    private ExtrudeRules() {}

    /** How far from the target walls punch, and how many at most. */
    public static final int REACH = 4, PUNCHES = 6;
    /** Ticks an extruded block stays out. */
    public static final int OUT = 8;
    /** Damage share per wall that punches. */
    public static final double PER_PUNCH = 0.12;
    /** The first Redacted floor; floors per boss floor (the drawer is never on one). */
    public static final int REDACTED = 30, BOSS_EVERY = 5;
    /** The Unfiled Drawer's fight: ticks it must be lived through, and ticks between its punches. */
    public static final int FIGHT = 900, BEAT = 40;

    /** The extra share for {@code walls} walls punching (capped at {@link #PUNCHES}). */
    public static double punch(int walls) {
        return PER_PUNCH * Math.max(0, Math.min(PUNCHES, walls));
    }

    /** The Off-Plan floor the drawer is on for a missing-floor digit (0-7): B30+digit, skipping boss floors. */
    public static int depth(int digit) {
        int d = REDACTED + Math.max(0, Math.min(9, digit));
        return d % BOSS_EVERY == 0 ? d + 1 : d;
    }

    /** close_quarters: the share for {@code solid} solid blocks within 3 of the caster (of the 342 round them). */
    public static double closeQuarters(double share, int solid) {
        return share * Math.min(1, solid / 120.0);
    }

    /** paper_cuts: the share for {@code paper} paper-like blocks near it (books, shelves, cabinets), capped at eight. */
    public static double paper(double share, int paper) {
        return share * Math.min(8, Math.max(0, paper)) / 8.0;
    }
}
