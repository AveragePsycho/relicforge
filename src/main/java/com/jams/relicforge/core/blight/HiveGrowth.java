package com.jams.relicforge.core.blight;

import com.jams.relicforge.core.stats.Assimilation;

/**
 * A Hive's life (step 4 of project files blight/blight-design.md): how strong it starts, how it grows with age and
 * what it eats, how far its territory reaches, when it seeds another Hive and when the world grows one on its own.
 */
public final class HiveGrowth {
    private HiveGrowth() {}

    /** Ticks in a Minecraft day. */
    public static final long DAY = 24000;

    // --- strain ------------------------------------------------------------------------------------------

    /**
     * A player's level for the Blight: their Assimilation level, then Paragon levels past 60 (one per 40,000 XP
     * beyond level 60, no cap; Jams's answer 4A), so strain keeps pace with them.
     */
    public static int level(long xp) {
        int level = Assimilation.levelFor(xp);
        if (level < Assimilation.MAX_LEVEL) return level;
        return Assimilation.MAX_LEVEL + (int) ((xp - Assimilation.totalFor(Assimilation.MAX_LEVEL)) / 40_000);
    }

    /** The level a Hive meets: the highest nearby, nudged a third of the way toward the average. */
    public static int meets(int[] levels) {
        if (levels.length == 0) return 1;
        int max = 0;
        double sum = 0;
        for (int l : levels) {
            max = Math.max(max, l);
            sum += l;
        }
        return (int) Math.round(max - (max - sum / levels.length) / 3);
    }

    /** The strain a new Hive starts at for players of {@code level}: 0 at level 20, rising 1.5 a level. */
    public static int startStrain(int level) {
        return Math.max(0, (int) Math.round((level - 20) * 1.5));
    }

    /** A Hive's strain now: what it started at, plus 2 a day it has lived, plus one per four victims it has eaten. */
    public static int strain(int start, long ageTicks, int food) {
        return Math.max(0, start) + (int) (Math.max(0, ageTicks) * 2 / DAY) + Math.max(0, food) / 4;
    }

    // --- territory ---------------------------------------------------------------------------------------

    /** Territory radius in blocks: 24, one more per victim eaten, up to 96. */
    public static int radius(int food) {
        return Math.min(96, 24 + Math.max(0, food));
    }

    /** Blocks above and below the Heart the territory reaches. */
    public static final int HEIGHT = 32;

    /** Whether ({@code dx}, {@code dy}, {@code dz}) from the Heart is inside a territory of {@code radius}. */
    public static boolean inside(double dx, double dy, double dz, int radius) {
        return dx * dx + dz * dz <= (double) radius * radius && Math.abs(dy) <= HEIGHT;
    }

    /** How many vein patches a territory of {@code radius} holds (they creep out from the Heart over time). */
    public static int veins(int radius) {
        return radius * radius / 6;
    }

    /** Vein patches a Hive grows each time it ticks. */
    public static final int VEINS_PER_TICK = 3;

    /** Ticks a creature must spend in a territory before it is inducted (it catches the Blight). */
    public static final int INDUCTION = 600;

    /** How far past its territory a blighted creature may stray before it weakens, cut off from the Hive. */
    public static final int STRAY = 16;

    /** Within this share of the radius, creatures fight hardest (near the Heart). */
    public static final double CORE_SHARE = 0.35;

    // --- victims -----------------------------------------------------------------------------------------

    /** Food a victim feeds its Hive: 1, or 3 for a big one (more than 20 max health). */
    public static int food(double maxHealth) {
        return maxHealth > 20 ? 3 : 1;
    }

    /** Ticks a cocoon holds its victim before it re-emerges blighted. */
    public static final int HATCH = 1200;

    // --- spreading and seeding ----------------------------------------------------------------------------

    /** Food a Hive needs (and spends) to seed another, and how old it must be. */
    public static final int SPREAD_FOOD = 20, SPREAD_COST = 15;
    public static final long SPREAD_AGE = DAY;

    /** How far a new Hive is seeded from the one that sends it. */
    public static final int SPREAD_MIN = 128, SPREAD_MAX = 224;

    public static boolean readyToSpread(int food, long ageTicks) {
        return food >= SPREAD_FOOD && ageTicks >= SPREAD_AGE;
    }

    /** No Hive seeds itself within this many blocks of world spawn (spread can't land there either). */
    public static final int SPAWN_CLEAR = 512;
    /** No Hive is seeded within this many blocks of another. */
    public static final int APART = 80;
    /** At most this many Hives within {@link #REGION} blocks of one another (game rule default). */
    public static final int MAX_PER_REGION = 3, REGION = 512;
    /** The player level from which the Blight can appear without a Mutant having died (Jams's answer 5). */
    public static final int UNLOCK_LEVEL = 20;

    /** Chance, each seeding check, that the world grows a Hive somewhere near a player far enough out. */
    public static final double SEED_CHANCE = 1 / 40.0;
    /** Ticks between seeding checks. */
    public static final int SEED_EVERY = 1200;
    /** How far from a player the world seeds a Hive (48-96: inside a usual view distance, so the ground is loaded). */
    public static final int SEED_MIN = 48, SEED_MAX = 96;
    /** Columns round that ring a winning seed roll tries before it gives up. */
    public static final int SEED_TRIES = 12;
    /** A seeded Hive's Heart is at least this many blocks under the surface (Jams's answer 2A: far out and deep). */
    public static final int SEED_DEPTH = 12;

    /** How far from a chunk players have settled a Hive never takes root (rf544), in blocks: clear of its inner Works. */
    public static final int SETTLED_CLEAR = 64;
}
