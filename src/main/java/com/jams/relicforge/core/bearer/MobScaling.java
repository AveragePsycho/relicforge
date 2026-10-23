package com.jams.relicforge.core.bearer;

import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.relic.Rarity;

/**
 * rf382: hostile mobs grow with the players near where they spawn (Jams 2026-10-15: "scale their health and resistances to
 * nearby players along with relics up to uncommon", artifact armour on zombies and skeletons "capping out at uncommon",
 * keeping the power fantasy).
 *
 * <p>The power fantasy is the rule behind every number here. Mobs are measured against the players within
 * {@link #RANGE} blocks, weighted toward the nearest ({@link #meets}, rf396: a Hive's highest-level blend made a level 1
 * beside a level 60 veteran meet level 36 mobs), then they <em>trail</em> that: a mob's level is only {@link #LAG} of the players' levels past the first, and
 * stops at {@link #MAX_LEVEL}, the trail of a level 60 player, so Paragon levels pull players away for good. Only health
 * and how much damage gets through grow; mob damage, speed and casting power stay as they were. A level 60 player meets
 * mobs with about 2.1x health, 6.5 more armour and a 13% damage cut (about 2.4x as hard to kill), while their own points,
 * relic levels and artifacts multiply their damage several times over, so fights still get shorter as they level, only
 * not trivially so. Relics and artifact armour grow with the same level but never past Uncommon.
 */
public final class MobScaling {
    private MobScaling() {}

    /** Players within this many blocks of a spawning mob are the ones it measures itself against. */
    public static final double RANGE = 128;
    /** Mobs keep pace with this share of the players' growth. */
    public static final double LAG = 0.75;
    /** The highest mob level: what a level 60 player draws (Paragon levels past that only widen the gap). */
    public static final int MAX_LEVEL = 44; // floor(59 x 0.75)
    /** The highest any mob's body and relics scale to: only the Backrooms' late shifts go past {@link #MAX_LEVEL} (rf473, core.backrooms.Overtime). */
    public static final int CEILING = MAX_LEVEL + 8;

    /** Nearer than this, a player counts as this near (mobs never spawn closer than 24 blocks anyway). */
    public static final double NEAREST = 8;

    /**
     * The level the players near a spawning mob meet as: their levels averaged by one over the square of each one's
     * distance, so the nearest player sets it and a veteran across town barely moves it. Two players side by side meet
     * halfway; a level 1 at 16 blocks with a level 60 at 64 meets about level 4. Never past the highest nor under the lowest.
     */
    public static int meets(int[] levels, double[] distances) {
        if (levels.length == 0) return 1;
        double sum = 0, weights = 0;
        for (int i = 0; i < levels.length; i++) {
            double d = Math.max(NEAREST, distances[i]);
            double w = 1 / (d * d);
            sum += w * levels[i];
            weights += w;
        }
        return (int) Math.round(sum / weights);
    }

    /** The level mobs spawn at for players who meet as {@code met} (see {@link #meets}); 0 for a new player. */
    public static int level(int met) {
        return Math.max(0, Math.min(MAX_LEVEL, (int) Math.floor((Math.max(1, met) - 1) * LAG)));
    }

    /** {@link #level(int)} scaled by the server's dial (0 turns scaling off, 0.5 halves it; never past {@link #MAX_LEVEL}). */
    public static int level(int met, double strength) {
        if (strength <= 0) return 0;
        return Math.max(0, Math.min(MAX_LEVEL, (int) Math.round(level(met) * strength)));
    }

    // --- body ----------------------------------------------------------------------------------------------

    /** Max health multiplier: +2.5% a level (x2.1 at the top). */
    public static double health(int level) {
        return 1 + 0.025 * clamp(level);
    }

    /**
     * rf511: a boss's (a Mutant's, so a Department Head's) max health multiplier: a fifth more at level 0, then +4.5% a
     * level (x3.2 at the top), in place of {@link #health}. Jams 2026-10-23: bosses still went down a little too fast.
     */
    public static double bossHealth(int level) {
        return 1.2 + 0.045 * clamp(level);
    }

    /** Armour added: 0.15 a level, at most 8. */
    public static double armour(int level) {
        return Math.min(8, 0.15 * clamp(level));
    }

    /** Armour toughness added: 0.05 a level. */
    public static double toughness(int level) {
        return 0.05 * clamp(level);
    }

    /** Knockback resistance added: 0.004 a level. */
    public static double knockback(int level) {
        return 0.004 * clamp(level);
    }

    /** Share of incoming damage shrugged off: 0.3% a level (13% at the top). */
    public static double resistance(int level) {
        return 0.003 * clamp(level);
    }

    // --- relics --------------------------------------------------------------------------------------------

    /** Multiplier on the odds a spawning mob bears relics: up to a third more at the top. */
    public static double bearerOdds(int level) {
        return 1 + clamp(level) / 132.0;
    }

    /** Chance a bearer's Common relic comes Uncommon instead: up to a half at the top. Never past Uncommon. */
    public static double uncommonChance(int level) {
        return Math.min(0.5, clamp(level) / 88.0);
    }

    /** Relic levels added to a bearer's relics: one per 15 mob levels (at most 2). */
    public static int relicLevels(int level) {
        return clamp(level) / 15;
    }

    /** Caster levels added (the cap in {@link BearerRules#MAX_CASTER_LEVEL} still holds, half a player's top level). */
    public static int casterLevels(int level) {
        return clamp(level) / 4;
    }

    /** A bearer's relic rarity after scaling: a Common may come Uncommon; anything else is left as rolled. */
    public static Rarity relic(SeededRandom rng, Rarity rolled, int level) {
        if (rolled != Rarity.COMMON || level <= 0) return rolled;
        return rng.chance(uncommonChance(level)) ? Rarity.UNCOMMON : rolled;
    }

    // --- artifact armour -----------------------------------------------------------------------------------

    /** Chance a mob that can wear armour spawns in artifact armour: 2%, rising to 20% at the top. */
    public static double armourChance(int level) {
        return Math.min(0.2, 0.02 + 0.004 * clamp(level));
    }

    /** How many artifact pieces it wears: one, and each of up to three more by the level. */
    public static int armourPieces(SeededRandom rng, int level) {
        int n = 1;
        double more = Math.min(0.6, clamp(level) / 70.0);
        for (int i = 0; i < 3; i++) if (rng.chance(more)) n++;
        return n;
    }

    /** One piece's rank: Common, or Uncommon by the level (up to a half). Never past Uncommon. */
    public static Rarity armourRarity(SeededRandom rng, int level) {
        return rng.chance(uncommonChance(level)) ? Rarity.UNCOMMON : Rarity.COMMON;
    }

    /** Chance a worn piece drops on a player's kill (vanilla armour's). */
    public static final float ARMOUR_DROP = 0.085f;

    private static int clamp(int level) {
        return Math.max(0, Math.min(CEILING, level));
    }
}
