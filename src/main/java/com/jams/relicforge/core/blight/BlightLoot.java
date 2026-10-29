package com.jams.relicforge.core.blight;

import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.relic.Rarity;

/**
 * What the Blight pays (step 5 of project files blight/blight-design.md): clearing it should be the best farming at
 * your level. Assimilation XP per kill, relics carried and artifacts dropped by rank against strain, and ichor. No
 * Blight relics of their own (Jams's answer 7A).
 *
 * <p>Loot rebalance (Jams, 2026-10-29, all A; project files blight/blight-loot-rebalance): an ordinary blighted kill
 * never pays above Rare, like every other creature. Fabled comes from the Blight's named prizes (Lord, Heart, Warden,
 * Ossuary, Sovereign, contracts, the Bargainer) on {@link #prizeRarity}; Mythic past strain 110 there, capped. Hegemons
 * keep the old, richer curve ({@link #hegemonRarity}). Ranks read strain up to {@link #RANK_CAP}.
 */
public final class BlightLoot {
    private BlightLoot() {}

    /** Assimilation XP for killing a blighted creature: 15, plus 3 a strain (a Facsimile's 120 at about strain 35). */
    public static long xp(int strain) {
        return 15 + 3L * Math.max(0, strain);
    }

    /** Assimilation XP for breaking a Heart. */
    public static long heartXp(int strain) {
        return 600 + 60L * Math.max(0, strain); // XP balancing pass (X7): was 300 + 40 a strain
    }

    /** Chance a creature turning carries relics: 15%, rising to 60% at strain 54 (was always from 51; rebalance Q4). */
    public static double bearerChance(int strain) {
        return Math.min(0.6, 0.15 + Math.max(0, strain) / 120.0);
    }

    /** How many relics it carries: 1, 2 from strain 40 (was up to 3; rebalance Q4). */
    public static int relics(int strain) {
        return Math.min(2, 1 + Math.max(0, strain) / 40);
    }

    /** The relics' level: 1, one more every 20 strain, up to 8. */
    public static int level(int strain) {
        return Math.min(8, 1 + Math.max(0, strain) / 20);
    }

    /** The most strain a rank roll reads: past it Paragon levels and old Hives stop raising the odds (rebalance Q5). */
    public static final int RANK_CAP = 160;

    /** An ordinary kill's relic or artifact rank: mostly Common at first, Rare grows with strain, Common gone by 60; never above Rare. */
    public static Rarity rarity(int strain, SeededRandom rng) {
        return roll(weights(strain), rng);
    }

    /** The weights {@link #rarity} rolls from, in {@link Rarity} order. */
    public static double[] weights(int strain) {
        double s = Math.min(RANK_CAP, Math.max(0, strain));
        return new double[]{Math.max(0, 60 - s), 30, 5 + s * 0.5, 0, 0};
    }

    /**
     * A named prize's rank (a Lord's, a Heart's, a Warden's, an Ossuary's, a Sovereign's, a contract's, the Bargainer's):
     * never Common, Fabled from strain 40 up to under a third, Mythic from 110 at a few percent.
     */
    public static Rarity prizeRarity(int strain, SeededRandom rng) {
        return roll(prizeWeights(strain), rng);
    }

    /** The weights {@link #prizeRarity} rolls from, in {@link Rarity} order. */
    public static double[] prizeWeights(int strain) {
        double s = Math.min(RANK_CAP, Math.max(0, strain));
        return new double[]{0, 30, 60, Math.min(35, Math.max(0, (s - 40) * 0.45)), s >= 110 ? (s - 110) * 0.1 : 0};
    }

    /** A Hegemon's prize rank: the Blight's old curve, uncapped (Fabled from 30, Mythic from 75; Common gone by 60). */
    public static Rarity hegemonRarity(int strain, SeededRandom rng) {
        return roll(hegemonWeights(strain), rng);
    }

    /** The weights {@link #hegemonRarity} rolls from, in {@link Rarity} order. */
    public static double[] hegemonWeights(int strain) {
        double s = Math.max(0, strain);
        return new double[]{Math.max(0, 60 - s), 30, 5 + s * 0.5, s >= 30 ? (s - 30) * 0.4 : 0, s >= 75 ? (s - 75) * 0.15 : 0};
    }

    private static Rarity roll(double[] w, SeededRandom rng) {
        double total = 0;
        for (double x : w) total += x;
        double roll = rng.nextDouble() * total;
        for (int i = 0; i < w.length; i++) {
            roll -= w[i];
            if (roll < 0) return Rarity.values()[i];
        }
        return Rarity.UNCOMMON;
    }

    /** Ichor dropped: 1, one more every 50 strain (looting adds one a level); toned down 2026-10-28, was every 25. */
    public static int ichor(int strain) {
        return 1 + Math.max(0, strain) / 50;
    }

    /** Chance an ordinary blighted kill bleeds ichor at all (2026-10-28: was every kill). */
    public static final double ICHOR_CHANCE = 0.5;

    /** Chance of an artifact (made of ichor): 4%, rising to 50%. */
    public static double artifactChance(int strain) {
        return Math.min(0.5, 0.04 + Math.max(0, strain) / 400.0);
    }

    /** A Heart's prize: a relic and an artifact ranked as if the strain were this much higher. */
    public static final int HEART_BONUS = 30;
}
