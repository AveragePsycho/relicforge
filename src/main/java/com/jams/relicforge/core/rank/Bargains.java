package com.jams.relicforge.core.rank;

import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.relic.Rarity;

import java.util.List;

/**
 * Bargains (rf124, the book's whole premise): a Fabled or Mythic relic may come with a price, paid while
 * it sits in the core, in exchange for more power than its rank gives ({@link RankRules#BARGAIN_POWER}).
 * The price is part of the relic, rolled from its seed and saved with it; forging can carry one over.
 */
public final class Bargains {
    private Bargains() {}

    /** A fifth of your max health is held by the relic while it's equipped. */
    public static final String FLESH = "flesh";
    /** Facsimiles nearby always know where you are, and come. */
    public static final String HUNTED = "hunted";
    /** You hunger as if you never stopped sprinting. */
    public static final String STARVING = "starving";
    /** Healing on you is halved. */
    public static final String UNMENDED = "unmended";
    /** The core slot after it can't be cast. */
    public static final String SEALED = "sealed";
    /** It wants a kill every few minutes; without one it sulks at half power until it's fed. */
    public static final String HUNGERING = "hungering";

    public static final List<String> ALL = List.of(FLESH, HUNTED, STARVING, UNMENDED, SEALED, HUNGERING);

    /** Share of max health {@link #FLESH} holds. */
    public static final double FLESH_SHARE = 0.2;
    /** How far {@link #HUNTED} reaches, in blocks. */
    public static final double HUNTED_RANGE = 48;
    /** Exhaustion a second {@link #STARVING} adds (sprinting costs 0.1 a block, about 0.55 a second). */
    public static final double STARVING_EXHAUSTION = 0.5;
    /** What healing on you is worth under {@link #UNMENDED}. */
    public static final double UNMENDED_HEALING = 0.5;
    /** Seconds {@link #HUNGERING} waits for a kill before it sulks. */
    public static final int HUNGER_SECONDS = 240;
    /** Its power while it sulks. */
    public static final double SULK_POWER = 0.5;

    public static boolean known(String id) {
        return ALL.contains(id);
    }

    /** The price a freshly made relic of this rank rolls ("" for none), on its own seed fork. */
    public static String roll(long seed, Rarity rarity) {
        double chance = RankRules.bargainChance(rarity);
        if (chance <= 0) return "";
        SeededRandom rng = new SeededRandom(seed).fork("bargain");
        return rng.chance(chance) ? rng.fork("price").pick(ALL) : "";
    }
}
