package com.jams.relicforge.core.alchemy;

/**
 * The Blight in alchemy (step 5 of project files blight/blight-design.md): Hive Ichor corrupts a brew, and Hive Comb
 * makes a draught against the Blight.
 * <ul>
 *   <li><b>Corrupt infusion</b> ({@link Aspects#CORRUPT}, from ichor): a corrupt brew gets one more effect slot and is
 *   stronger (its potency cap rises from {@link Brewing#MAX_POTENCY} to {@link #CORRUPT_CAP}), but it is more toxic and
 *   leaves its drinker tainted ({@link Aspects#TAINT}) for as long as it lasts: the Blight senses you from farther off
 *   and hits you harder.</li>
 *   <li><b>Blightward</b> ({@link Aspects#BLIGHTWARD}, from comb, or a fermented eye turning a corrupt brew): the Blight
 *   hits you less, its resin doesn't slow or burn you, its threads pull you half as hard, and it only notices you up
 *   close. Splashed, it cures a creature still turning and sears a blighted one.</li>
 * </ul>
 */
public final class BlightBrews {
    private BlightBrews() {}

    /** A corrupt brew's potency cap, extra slots, potency per weight of corruption (and its most), and toxicity. */
    public static final double CORRUPT_CAP = 1.6;
    public static final int CORRUPT_SLOTS = 1;
    public static final double CORRUPT_PER_WEIGHT = 0.12, CORRUPT_MOST = 0.36, CORRUPT_TOXIC = 1.5;

    /** How much more potent corruption of {@code weight} makes a brew. */
    public static double corruptPotency(double weight) {
        return 1 + Math.min(CORRUPT_MOST, Math.max(0, weight) * CORRUPT_PER_WEIGHT);
    }

    /** Tainted: the Blight senses you this many times as far, and you take this many times its damage. */
    public static final double TAINT_SENSE = 1.5, TAINT_HURT = 1.2;

    /** Blightward: the share of the Blight's damage taken off, by rank (Common to Mythic). */
    public static final double[] WARD = {0.25, 0.32, 0.4, 0.48, 0.55};
    /** Blightward: how far (a share of its usual range) the Blight notices you, and how hard its threads pull. */
    public static final double WARD_SENSE = 0.4, WARD_PULL = 0.5;
    /** A splash of Blightward on a blighted creature: damage by rank. */
    public static final double[] SEAR = {6, 10, 16, 26, 40};

    public static double ward(int tier) {
        return WARD[Math.max(0, Math.min(WARD.length - 1, tier))];
    }

    public static double sear(int tier) {
        return SEAR[Math.max(0, Math.min(SEAR.length - 1, tier))];
    }

    /** What the Blight does to you, times this: tainted and warded together roughly cancel out. */
    public static double hurt(boolean tainted, int wardTier) {
        double m = tainted ? TAINT_HURT : 1;
        if (wardTier >= 0) m *= 1 - ward(wardTier);
        return m;
    }

    /** How far the Blight notices you, times this. */
    public static double sense(boolean tainted, boolean warded) {
        return (tainted ? TAINT_SENSE : 1) * (warded ? WARD_SENSE : 1);
    }
}
