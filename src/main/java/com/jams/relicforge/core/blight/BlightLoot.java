package com.jams.relicforge.core.blight;

import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.relic.Rarity;

/**
 * What the Blight pays (step 5 of project files blight/blight-design.md): clearing it should be the best farming at
 * your level. Assimilation XP per kill, relics carried and artifacts dropped by rank against strain (high strain is
 * where Fabled and Mythic come from), and ichor. No Blight relics of their own (Jams's answer 7A).
 */
public final class BlightLoot {
    private BlightLoot() {}

    /** Assimilation XP for killing a blighted creature: 15, plus 3 a strain (a Facsimile's 120 at about strain 35). */
    public static long xp(int strain) {
        return 15 + 3L * Math.max(0, strain);
    }

    /** Assimilation XP for breaking a Heart. */
    public static long heartXp(int strain) {
        return 300 + 40L * Math.max(0, strain);
    }

    /** Chance a creature turning carries relics: 15%, always from strain 51. */
    public static double bearerChance(int strain) {
        return Math.min(1, 0.15 + Math.max(0, strain) / 60.0);
    }

    /** How many relics it carries: 1, one more every 40 strain, up to 3. */
    public static int relics(int strain) {
        return Math.min(3, 1 + Math.max(0, strain) / 40);
    }

    /** The relics' level: 1, one more every 20 strain, up to 8. */
    public static int level(int strain) {
        return Math.min(8, 1 + Math.max(0, strain) / 20);
    }

    /**
     * A relic or artifact's rank at {@code strain}: mostly Common at first; Rare grows with strain, Fabled from 30, Mythic
     * from 75; Common is gone by 60.
     */
    public static Rarity rarity(int strain, SeededRandom rng) {
        double[] w = weights(strain);
        double total = 0;
        for (double x : w) total += x;
        double roll = rng.nextDouble() * total;
        for (int i = 0; i < w.length; i++) {
            roll -= w[i];
            if (roll < 0) return Rarity.values()[i];
        }
        return Rarity.UNCOMMON;
    }

    /** The weights {@link #rarity} rolls from, in {@link Rarity} order. */
    public static double[] weights(int strain) {
        double s = Math.max(0, strain);
        return new double[]{Math.max(0, 60 - s), 30, 5 + s * 0.5, s >= 30 ? (s - 30) * 0.4 : 0, s >= 75 ? (s - 75) * 0.15 : 0};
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
