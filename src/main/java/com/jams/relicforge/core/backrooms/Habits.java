package com.jams.relicforge.core.backrooms;

import com.jams.relicforge.core.fight.FightRead;

import java.util.Map;

/**
 * rf485: the Backrooms read how each player fights, as the Department Heads do (Jams 2026-10-22: "apply this same
 * approach to the backrooms difficulty scaling"; difficulty/build-aware-difficulty.md). Nothing reads what a player
 * carries.
 *
 * <ul>
 *   <li><b>Heat</b> is how far ahead of pace a player kills the Facsimiles that come for them, 0 to 1, a running
 *       average over their last several kills ({@link #heat}). Slower than {@link #killTicks} never warms it, so a new or
 *       struggling player stays at 0 and meets the Backrooms as they were.</li>
 *   <li><b>The clock.</b> A hot player's Overtime runs up to twice as fast ({@link #clockRate}): the place notices.</li>
 *   <li><b>Adaptation.</b> Facsimiles made for a hot player come hardened against the element doing most of that
 *       player's recent harm ({@link #cut}), and from {@link #SHRUG_HEAT} shake off control chains
 *       ({@link com.jams.relicforge.core.fight.ControlShrug}).</li>
 * </ul>
 * Dying wipes it with the Overtime clock. Pure.
 */
public final class Habits {
    private Habits() {}

    /** A Facsimile's kill should take at least this many seconds per point of its max health, never under {@link #KILL_MIN} s; an elite half as long again. */
    public static final double KILL_SECONDS_PER_HEALTH = 0.1, KILL_MIN = 3, ELITE_KILL = 1.5;
    /** Each kill's weight in the running heat. */
    public static final double KILL_WEIGHT = 0.15;
    /** Under this heat nothing is adapted to them. */
    public static final double HEAT_FLOOR = 0.15;
    /** The most a Facsimile made for them cuts their habitual element (at heat 1). */
    public static final double CUT_MAX = 0.3;
    /** From this heat their Facsimiles shrug off control chains. */
    public static final double SHRUG_HEAT = 0.4;
    /** A player's recent harm halves every this many ticks. */
    public static final double SHARE_HALF_LIFE = 1200;
    /** Recent harm a player needs before one element counts as their habit. */
    public static final double SHARE_MIN = 40;

    /** The shortest kill of a Facsimile with {@code maxHealth} that isn't ahead of pace, ticks. */
    public static double killTicks(double maxHealth, boolean elite) {
        return 20 * Math.max(KILL_MIN, maxHealth * KILL_SECONDS_PER_HEALTH) * (elite ? ELITE_KILL : 1);
    }

    /** Heat after a kill that took {@code took} ticks from the player's first blow, against {@link #killTicks}. */
    public static double heat(double heat, double took, double pace) {
        double ahead = pace <= 0 ? 0 : Math.max(0, Math.min(1, 1 - took / pace));
        return Math.max(0, Math.min(1, heat * (1 - KILL_WEIGHT) + ahead * KILL_WEIGHT));
    }

    /** Overtime counted per tick inside at this heat: 1 cold, 2 at full heat. */
    public static double clockRate(double heat) {
        return 1 + Math.max(0, Math.min(1, heat));
    }

    /** What's left of recent harm after {@code ticks}. */
    public static double fade(double ticks) {
        return Math.pow(0.5, Math.max(0, ticks) / SHARE_HALF_LIFE);
    }

    /** Their habitual element ("physical" for plain harm), or "" for none yet. */
    public static String habit(Map<String, Double> shares) {
        double total = 0;
        for (double v : shares.values()) total += v;
        return total < SHARE_MIN ? "" : FightRead.dominant(shares, FightRead.DOMINANT);
    }

    /** What a Facsimile made for a player at {@code heat} cuts of their habit: none under {@link #HEAT_FLOOR}. */
    public static double cut(double heat) {
        return heat < HEAT_FLOOR ? 0 : CUT_MAX * Math.min(1, heat);
    }

    public static boolean shrugs(double heat) {
        return heat >= SHRUG_HEAT;
    }
}
