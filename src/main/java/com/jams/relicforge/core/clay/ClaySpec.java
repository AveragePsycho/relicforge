package com.jams.relicforge.core.clay;

import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.rite.Rite;

/**
 * A Clay Art rite's numbers (core.rite.ClayArtRite), read from its parameters.
 *
 * @param pouch      clay it holds
 * @param power      multiplies every blast (alone, fine_clay)
 * @param out        figures out at once (the oldest bursts for a new one)
 * @param tier       0 Rare, 1 Fabled, 2 Mythic: which designs its book has
 * @param fine       fine clay: a clay cheaper a figure, sculpting counts a tenth better, and it stays workable longer
 * @param portraitCd ticks between self-portraits (Mythic)
 */
public record ClaySpec(int pouch, double power, int out, int tier, boolean fine, long portraitCd) {

    /** A game day: the self-portrait's rest. */
    public static final long DAY = 24000;

    public static ClaySpec of(Rite rite) {
        return new ClaySpec(Math.max(4, rite.integer("pouch", 16)), Math.max(0.1, rite.num("power", 1)), Math.max(1, rite.integer("out", 3)),
                Math.max(0, Math.min(2, rite.integer("tier", 0))), rite.flag("fine"), (long) rite.num("portrait_cd", DAY));
    }

    public Rarity rarity() {
        return Rarity.values()[Rarity.RARE.ordinal() + tier];
    }

    public boolean has(ClayDesign d) {
        return d.opensAt(rarity());
    }

    /** Clay design {@code d} takes on this relic. */
    public int cost(ClayDesign d) {
        return Math.max(1, d.cost - (fine ? 1 : 0));
    }

    /**
     * Touches design {@code d}'s clay takes before it sets: the fewest that can shape and line it, half as many again, and
     * {@link #SPARE} besides (a quarter more for fine clay).
     */
    public int wet(ClayDesign d) {
        int least = d.misplaced() + Long.bitCount(d.details());
        int touches = least + (least + 1) / 2 + SPARE;
        return fine ? (int) Math.ceil(touches * 1.25) : touches;
    }

    /** Touches every sculpt has beyond half again its fewest. */
    public static final int SPARE = 2;

    /** A sculpted match turned into the quality it fires at: fine clay counts a tenth better. */
    public double quality(double match) {
        return Math.min(1, match * (fine ? 1.1 : 1));
    }

    /** What quality {@code q} does to a blast: rough work bursts at 70%, flawless at 130%. */
    public static double qualityMult(double q) {
        return 0.7 + 0.6 * Math.max(0, Math.min(1, q));
    }
}
