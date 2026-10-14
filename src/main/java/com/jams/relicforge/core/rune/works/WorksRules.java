package com.jams.relicforge.core.rune.works;

import java.util.List;
import java.util.Random;

/**
 * The numbers of the works (Runeworks): how fast a module goes for its size and tier, what each item costs in Mana,
 * how much a Cistern holds, what the Anchor drains, how much a long conduit loses, and the ore chain's yields.
 */
public final class WorksRules {
    private WorksRules() {}

    /** A module works once a second. */
    public static final int CYCLE_TICKS = 20;
    /** A module's shape is looked over again this many cycles apart (and whenever it's carved). */
    public static final int RESHAPE_CYCLES = 5;
    /** Items a module's intake and output buffers hold. */
    public static final int BUFFER = 64;
    /** Items one channel network carries at once; the rest wait in their buffers. */
    public static final int MAX_TRANSIT = 64;
    /** Ticks an item takes to slide over one face of a channel. */
    public static final int HOP_TICKS = 4;
    /** Faces a route search looks through before giving up. */
    public static final int ROUTE_LIMIT = 512;
    /** Speed by tier: Crude, Tempered, Resonant. */
    public static final double[] TIER_SPEED = {1, 1.5, 2};

    /** Items a second a module works through. */
    public static double rate(ModuleKind kind, int size, int tier) {
        double base = switch (kind) {
            // A wheel 3, 5 or 7 across.
            case CRUSH -> 0.25 * Math.max(1, (size - 1) / 2);
            // Per block of water, up to 12 of them.
            case WASH -> 0.1 * Math.min(12, size);
            // Per grate.
            case SIFT -> 0.15 * size;
            // A flue 3 tall smelts twice a furnace's pace; each block more adds one furnace.
            case KILN -> 0.1 * (size - 1);
            case CISTERN, ANCHOR -> 0;
        };
        return base * TIER_SPEED[Math.max(0, Math.min(2, tier))];
    }

    /** Mana each item worked costs (a Kiln smelting without fuel's heat pays {@link #KILN_MANA_SMELT} instead). */
    public static double manaPerItem(ModuleKind kind) {
        return switch (kind) {
            case CRUSH -> 1;
            case WASH, SIFT -> 0.5;
            case KILN, CISTERN, ANCHOR -> 0;
        };
    }

    /** Mana a Kiln spends smelting one item when it has no fuel's heat. */
    public static final double KILN_MANA_SMELT = 1.5;
    /** Mana a Kiln keeps back from its conduit network (and draws from Cisterns), to smelt on when it has no heat. */
    public static final double KILN_KEEP = 48;
    /** Heat one smelting takes, in a furnace's burn ticks (a coal is 1600: eight items). */
    public static final int SMELT_HEAT = 200;
    /** Most heat a Kiln banks. */
    public static final int MAX_HEAT = 20000;

    /** Mana a Cistern holds per block of its hollow. */
    public static final double CISTERN_PER_BLOCK = 400;
    /** Mana an ordinary keystone holds, by awl rank (the slate's charge). */
    public static double keystoneCap(ModuleKind kind, int hollow, double slateMax) {
        return kind == ModuleKind.CISTERN ? hollow * CISTERN_PER_BLOCK : kind == ModuleKind.ANCHOR ? Math.max(slateMax, 4000) : slateMax;
    }

    /** Conduit faces a network carries Mana over without loss; past that each face loses this share of what crosses. */
    public static final int FREE_CONDUITS = 16;
    public static final double LOSS_PER_CONDUIT = 0.01, MAX_LOSS = 0.5;

    /** The share of Mana that arrives across a network of {@code conduits} faces. */
    public static double efficiency(int conduits) {
        return 1 - Math.min(MAX_LOSS, LOSS_PER_CONDUIT * Math.max(0, conduits - FREE_CONDUITS));
    }

    /** Carved conduit faces an Anchor's outer walls need. */
    public static final int ANCHOR_RING = 16;
    /** Chunks an Anchor keeps loaded: its own and the 8 round it. */
    public static final int ANCHOR_CHUNKS = 9;

    /** Mana a Kiln makes from a relic shard, by rarity (common to mythic). */
    public static final double[] SHARD_MANA = {20, 60, 180, 540, 1620};
    /** A relic burns for this share of the ten shards it's worth. */
    public static final double RELIC_SHARE = 0.8;

    public static double relicMana(int rarity) {
        return SHARD_MANA[Math.max(0, Math.min(4, rarity))] * 10 * RELIC_SHARE;
    }

    // --- the ore chain -------------------------------------------------------------------------------

    /** Grit from one raw ore crushed. */
    public static final double CRUSH_YIELD = 1.5;
    /** Washed grit from one grit: crush and wash come to 2 per raw ore. */
    public static final double WASH_YIELD = 2.0 / CRUSH_YIELD;
    /** Chance each grit washed leaves a slurry, which a Sifter sorts into byproducts. */
    public static final double SLURRY_CHANCE = 0.25;

    /** A fractional count rolled: 1.5 is one, and a second half the time. */
    public static int roll(double count, Random rng) {
        int whole = (int) Math.floor(count);
        return whole + (rng.nextDouble() < count - whole ? 1 : 0);
    }

    /** One possible output of a process. */
    public record Output(String item, int count, double chance) {}

    /** {@code outs} rolled. */
    public static List<Output> rolled(List<Output> outs, Random rng) {
        return outs.stream().filter(o -> o.chance() >= 1 || rng.nextDouble() < o.chance()).toList();
    }
}
