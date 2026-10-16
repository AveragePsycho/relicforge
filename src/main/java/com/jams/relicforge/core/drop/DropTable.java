package com.jams.relicforge.core.drop;

import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.relic.Rarity;

import java.util.Optional;

/**
 * What a slain creature leaves behind. Tougher creatures drop more often and better: chances
 * grow with the square root of the creature's strength, and the rarity weights tilt towards
 * Uncommon and Rare. Fabled and Mythic never drop; they are only forged.
 */
public final class DropTable {
    private DropTable() {}

    /**
     * Tuning, read from the loot modifier JSON.
     *
     * @param relicChance  chance of a whole relic from a 20 HP creature with no Looting
     * @param shardChance  chance of a shard when no relic dropped
     * @param lootingBonus fractional increase per Looting level (0.25 = +25% per level)
     */
    public record Settings(double relicChance, double shardChance, double lootingBonus) {
        public static final Settings DEFAULT = new Settings(0.02, 0.12, 0.25);
    }

    public enum Kind { RELIC, SHARD }

    public record Drop(Kind kind, Rarity rarity, int count) {}

    /** Shards stop at Rare wherever they come from (rf395): Fabled is forged at a Tempered station, never fused by hand. */
    public static final Rarity SHARD_MAX = Rarity.RARE;

    /** A shard's rank: {@code r}, or {@link #SHARD_MAX} for anything above it. */
    public static Rarity shardRank(Rarity r) {
        return r.atLeast(SHARD_MAX) ? SHARD_MAX : r;
    }

    public static final double MAX_RELIC_CHANCE = 0.5;
    public static final double MAX_SHARD_CHANCE = 0.9;

    private static final double[] BASE_WEIGHTS = {70, 25, 5}; // Common, Uncommon, Rare

    /** A zombie (20 HP) is 1; clamped so silverfish still count a little and bosses don't run away. */
    public static double strength(double maxHealth) {
        return Math.max(0.25, Math.min(10, maxHealth / 20.0));
    }

    public static double relicChance(Settings s, double maxHealth, int looting) {
        return Math.min(MAX_RELIC_CHANCE, s.relicChance() * Math.sqrt(strength(maxHealth)) * lootingFactor(s, looting));
    }

    public static double shardChance(Settings s, double maxHealth, int looting) {
        return Math.min(MAX_SHARD_CHANCE, s.shardChance() * Math.sqrt(strength(maxHealth)) * lootingFactor(s, looting));
    }

    private static double lootingFactor(Settings s, int looting) {
        return 1 + s.lootingBonus() * Math.max(0, looting);
    }

    /** Weights for Common, Uncommon, Rare: Uncommon scales with strength, Rare with strength^1.5. */
    public static double[] rarityWeights(double maxHealth) {
        double st = strength(maxHealth);
        return new double[]{BASE_WEIGHTS[0], BASE_WEIGHTS[1] * st, BASE_WEIGHTS[2] * Math.pow(st, 1.5)};
    }

    public static Rarity rollRarity(SeededRandom rng, double maxHealth) {
        double[] w = rarityWeights(maxHealth);
        double r = rng.nextDouble() * (w[0] + w[1] + w[2]);
        if (r < w[0]) return Rarity.COMMON;
        if (r < w[0] + w[1]) return Rarity.UNCOMMON;
        return Rarity.RARE;
    }

    /** At most one drop per kill: a relic, or failing that some shards, or nothing. */
    public static Optional<Drop> roll(SeededRandom rng, Settings s, double maxHealth, int looting) {
        if (rng.chance(relicChance(s, maxHealth, looting))) {
            return Optional.of(new Drop(Kind.RELIC, rollRarity(rng, maxHealth), 1));
        }
        if (rng.chance(shardChance(s, maxHealth, looting))) {
            int extra = looting > 0 ? rng.nextInt(looting + 1) : 0;
            return Optional.of(new Drop(Kind.SHARD, rollRarity(rng, maxHealth), 1 + extra));
        }
        return Optional.empty();
    }
}
