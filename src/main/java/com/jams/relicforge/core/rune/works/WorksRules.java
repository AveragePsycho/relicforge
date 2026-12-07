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

    /** Items (or castings, or batches of fluid) a second a module works through. */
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
            // A millstone 3 or 5 across.
            case MILL -> size >= 5 ? 0.4 : 0.2;
            // Per block of ram: one stroke compacts a whole recipe.
            case PRESS -> 0.05 * size;
            // One casting a second and a half.
            case MOULD -> 0.66;
            // Colder cores freeze faster.
            case CHILL -> 0.15 * size;
            // Per block of column past the first.
            case STILL -> 0.1 * (size - 1);
            // Per cell of bowl.
            case CAULDRON -> 0.1 * Math.min(Shapes.MAX_BOWL, size);
            // An etching every seven seconds with three sides stood, five with four.
            case ETCHER -> 0.05 * size;
            // Per block of the shortest pillar.
            case RELIQUARY -> 0.1 * size;
            // A block a second over a 1-wide hole, three over a 3-wide.
            case BORE -> size;
            // Per cell of field: a 9 by 9 field reaps four plots a second.
            case REAPER -> 0.05 * Math.min(Shapes.MAX_FIELD, size);
            case CISTERN, ANCHOR, CONCORD, TAP, TENDER, TICKER, CONSERVATOR, GOVERNOR -> 0;
            // Grand works don't work items through a queue (a Gatehouse passes them on at once).
            case GATEHOUSE, LODESTAR, ORRERY, WELLSPRING, REACTOR, SPIRE, WARD, QUICKENING, GARDEN, DEMESNE, CHOIR, BREACH, APOTHEOSIS, WITNESS -> 0;
        };
        return base * TIER_SPEED[Math.max(0, Math.min(2, tier))];
    }

    /** Mana each item worked costs (a Kiln smelting without fuel's heat pays {@link #KILN_MANA_SMELT} instead). */
    public static double manaPerItem(ModuleKind kind) {
        return switch (kind) {
            case CRUSH -> 1;
            case WASH, SIFT, MILL -> 0.5;
            case PRESS, MOULD, CHILL -> 1;
            case STILL, BORE -> 2;
            case REAPER -> 0.5;
            case CAULDRON -> 1.5;
            // An etching's Mana is its own (core.rune.works.Etching.cost); a Reliquary's by what it does.
            case KILN, CISTERN, ANCHOR, ETCHER, RELIQUARY, CONCORD, TAP, TENDER, TICKER, CONSERVATOR, GOVERNOR -> 0;
            case GATEHOUSE, LODESTAR, ORRERY, WELLSPRING, REACTOR, SPIRE, WARD, QUICKENING, GARDEN, DEMESNE, CHOIR, BREACH, APOTHEOSIS, WITNESS -> 0;
        };
    }

    /** How far round its face a Gather reaches for dropped items. */
    public static final double GATHER_REACH = 4;
    /** Mana a Reliquary spends condensing ten shards into a relic, Common to Mythic, and feeding one relic to another. */
    public static final int[] CONDENSE_MANA = {20, 40, 80, 160, 320};
    public static final double FEED_MANA = 10;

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
    /** Fluid a Cistern holds per block of its hollow instead, when a fluid is fed in (mB). */
    public static final int CISTERN_FLUID_PER_BLOCK = 1000;
    /** Mana an ordinary keystone holds, by awl rank (the slate's charge). */
    public static double keystoneCap(ModuleKind kind, int hollow, double slateMax) {
        if (kind.grand()) return Math.max(slateMax, GrandRules.cap(kind));
        return kind == ModuleKind.CISTERN ? hollow * CISTERN_PER_BLOCK : kind == ModuleKind.ANCHOR ? Math.max(slateMax, 4000)
                : kind == ModuleKind.CONCORD ? Math.max(slateMax, CONCORD_MANA_PER_STEP * 5 * 6) : slateMax;
    }

    /** Mana a Concord spends binding an Emblem, per rank step of each relic (Common 1 ... Mythic 5): six Mythics take 6,000. */
    public static final double CONCORD_MANA_PER_STEP = 200;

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

    // --- fluids ----------------------------------------------------------------------------------------

    /** Fluid each of a module's two tanks holds (mB). */
    public static final int TANK = 4000;
    /** Fluid one port moves a cycle (mB), by its module's tier (Crude, Tempered, Resonant); a container's port moves the first. */
    public static final int[] PORT_FLUID = {250, 500, 1000};
    /** Fluid in one ingot, one nugget, one storage block and one flask (mB). */
    public static final int INGOT_MB = 144, NUGGET_MB = 16, BLOCK_MB = 1296, FLASK_MB = 250;
    /** Fluid an emblem's blank takes: four ingots (Emblems step 3). */
    public static final int BLANK_MB = 4 * INGOT_MB;
    /** Fluid one freezing takes (mB): a bucket of lava to an obsidian, of water to an ice. */
    public static final int FREEZE_MB = 1000;
    /** A Still takes this much brew to make half as much of its heart, and the heart's toxicity is this share of the brew's. */
    public static final int STILL_MB = 500;
    public static final double HEART_TOXICITY = 0.6;

    // --- the ore chain -------------------------------------------------------------------------------

    /** Grit from one raw ore crushed. */
    public static final double CRUSH_YIELD = 1.5;
    /** Washed grit from one grit: crush and wash come to 2 per raw ore. */
    public static final double WASH_YIELD = 2.0 / CRUSH_YIELD;
    /** Chance each grit washed leaves a slurry, which a Sifter sorts into byproducts. */
    public static final double SLURRY_CHANCE = 0.25;
    /**
     * Great glyphs (design automation/writ-language, "Great glyphs need room"): the chance each item a great deed works
     * turns up a byproduct the plain deed doesn't. A Crusher's shakes a second metal out of ore, a Press's leaves flint in
     * sand or gravel, a Washer's more slurry, a Mill's a little more dust, a Sifter's sifts its slurry's byproducts again
     * at this times their chance.
     */
    public static final double GREAT_CRUSH = 0.15, GREAT_PRESS = 0.2, GREAT_WASH = SLURRY_CHANCE, GREAT_MILL = 0.1, GREAT_SIFT = 0.5;
    /**
     * The Tender (design automation/writ-language): how far it tends (Resonant further), Mana each fix costs, fixes a relic
     * shard buys, and the cycles a cooled glyph stays cooled.
     */
    public static final int TENDER_REACH = 8, TENDER_REACH_RESONANT = 16, TENDER_SHARD_FIXES = 8, TENDER_COOL_CYCLES = 5;
    public static final double TENDER_MANA = 1;
    /** Byproducts leave by the Outflow numbered IV; a module holds this many waiting before more are lost. */
    public static final int GREAT_PORT = 4, GREAT_HOLD = 16;

    /** Dust from one washed grit at a Millstone, by tier: a Resonant one comes to 2.25 per raw ore. */
    public static final double[] MILL_YIELD = {1, 1.0625, 1.125};
    /** Purified dust from one washed grit or dust at a Cauldron with a purifier in it: 2.5 per raw ore from washed grit. */
    public static final double PURIFY_YIELD = 1.25;
    /** Grit one purifying reagent (a blight ichor, an earth essence) purifies. */
    public static final int PURIFY_CHARGES = 8;
    /** Reagents of each kind one Cauldron brew takes, and bottles of brew it makes by tier (the Athanor's). */
    public static final int[] CAULDRON_FLASKS = {3, 4, 6};

    // --- neighbours ----------------------------------------------------------------------------------

    /** Modules side by side whose foci synergise both run this much faster. */
    public static final double SYNERGY_SPEED = 1.15;
    /** Clashing foci make steam: faster, dearer, and the keystones crack after this many cycles of it. */
    public static final double STEAM_SPEED = 1.25, STEAM_MANA = 2;
    public static final int CRACK_CYCLES = 3000;

    /** A fractional count rolled: 1.5 is one, and a second half the time. */
    public static int roll(double count, Random rng) {
        int whole = (int) Math.floor(count);
        return whole + (rng.nextDouble() < count - whole ? 1 : 0);
    }

    /**
     * How a Split Outflow at ratio {@code k} (rf391) shares {@code count} items between {@code ways} Intakes, nearest
     * first: the nearest takes one for every {@code k} each of the others takes. Items go round a fixed pattern from
     * {@code turn} (the port's count so far), so one or two a cycle still keep the ratio over time.
     */
    public static int[] ratioShares(int ways, int k, int count, long turn) {
        int[] out = new int[Math.max(1, ways)];
        if (ways <= 1) {
            out[0] = count;
            return out;
        }
        int period = 1 + k * (ways - 1);
        for (int i = 0; i < count; i++) {
            int at = (int) Math.floorMod(turn + i, (long) period);
            out[at == 0 ? 0 : 1 + (at - 1) % (ways - 1)]++;
        }
        return out;
    }

    /** The same for {@code amount} mB of fluid: shared by weight at once, the odd mB going round by {@code turn}. */
    public static int[] ratioAmounts(int ways, int k, int amount, long turn) {
        int[] out = new int[Math.max(1, ways)];
        if (ways <= 1) {
            out[0] = amount;
            return out;
        }
        int weight = 1 + k * (ways - 1), given = 0;
        for (int i = 0; i < ways; i++) {
            out[i] = (int) ((long) amount * (i == 0 ? 1 : k) / weight);
            given += out[i];
        }
        out[(int) Math.floorMod(turn, (long) ways)] += amount - given;
        return out;
    }

    /** One possible output of a process. */
    public record Output(String item, int count, double chance) {}

    /** {@code outs} rolled. */
    public static List<Output> rolled(List<Output> outs, Random rng) {
        return outs.stream().filter(o -> o.chance() >= 1 || rng.nextDouble() < o.chance()).toList();
    }
}
