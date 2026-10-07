package com.jams.relicforge.core.alchemy;

/**
 * How much a body can drink (rf106). Every draught adds its toxicity; toxicity drains a little each second,
 * faster with Vitality. Past {@link #CAP} the drinker is poisoned: restoratives stop working and the excess
 * sickens them. Pure arithmetic; the game keeps the number as the remaining time of a Toxicity effect
 * ({@link #TICKS_PER_POINT} ticks a point), so it is saved, synced and shown with no code of its own.
 */
public final class Toxicity {
    private Toxicity() {}

    public static final double CAP = 100;
    /** Ticks of the Toxicity effect per point. */
    public static final int TICKS_PER_POINT = 60;
    /** Extra drain per Vitality point, as a share of the base drain. */
    public static final double VITALITY_DRAIN = 0.03;

    public static double fromTicks(int ticks) {
        return ticks / (double) TICKS_PER_POINT;
    }

    public static int toTicks(double toxicity) {
        return (int) Math.round(Math.max(0, toxicity) * TICKS_PER_POINT);
    }

    /** Extra ticks to take off the effect each second for this much Vitality (the effect itself drains 20). */
    public static int extraDrainPerSecond(double vitality) {
        return (int) Math.round(20 * VITALITY_DRAIN * Math.max(0, vitality));
    }

    public static boolean poisoned(double toxicity) {
        return toxicity > CAP;
    }

    /** Share of a restorative that still works at this toxicity: all of it up to the cap, none past it. */
    public static double restorativeShare(double toxicity) {
        return poisoned(toxicity) ? 0 : 1;
    }
}
