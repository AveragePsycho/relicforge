package com.jams.relicforge.core.sundry;

import com.jams.relicforge.core.artifact.Quality;
import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;

import java.util.Collection;
import java.util.Map;

/**
 * The numbers of sundries (design v2.1, S1-S16 all A): uses by rank, what happens when they run out, recharge, the forge's
 * rank cap and the Mainspring. Pure, so the item, the Hearth and the tests read the same rules.
 */
public final class SundryRules {
    private SundryRules() {}

    /** What a sundry does with no uses left. */
    public enum Wear {
        /** Common, Uncommon: it breaks (each chassis its own way) and is gone. */
        CRUMBLE,
        /** Rare: it goes dull, and one use comes back each dawn while it's carried. */
        DULL,
        /** Fabled, Mythic: kept; uses come back one at a time while it's carried. */
        RECHARGE
    }

    /** Uses by rank before quality and modifiers: Common 2, Uncommon 3, Rare 3, Fabled 3, Mythic 4. */
    private static final int[] BASE_USES = {2, 3, 3, 3, 4};
    /** The most uses any sundry can hold. */
    public static final int MAX_USES = 8;
    /** S6 A: a forge alone makes nothing above Uncommon; Rare and up are found, or made with a Mainspring. */
    public static final Rarity MADE_CAP = Rarity.UNCOMMON;
    /** S5 A: shards in one batch, and sundries out of it (pressing a relic gives as many). */
    public static final int BATCH_SHARDS = 3, BATCH_SIZE = 3;
    /** A lens (S8 A) spends a use for every this many ticks it is held. */
    public static final int LENS_TICKS_PER_USE = 60;
    /** The least wait between two uses of one sundry, whatever its relic's cooldown says. */
    public static final int MIN_COOLDOWN_TICKS = 20;
    /** S11 A: a Mythic used again before it has every use back risks its calamity, this often. */
    public static final double MYTHIC_HASTE_CALAMITY = 0.25;

    public static Wear wear(Rarity rarity) {
        return switch (rarity) {
            case COMMON, UNCOMMON -> Wear.CRUMBLE;
            case RARE -> Wear.DULL;
            case FABLED, MYTHIC -> Wear.RECHARGE;
        };
    }

    /** Whether it outlives its last use. */
    public static boolean reusable(Rarity rarity) {
        return wear(rarity) != Wear.CRUMBLE;
    }

    /** Extra uses for a forging's (or a loot roll's) quality: Fine +1, Masterwork and Perfect +2. */
    public static int qualityUses(Quality q) {
        return switch (q) {
            case FLAWED, PLAIN -> 0;
            case FINE -> 1;
            case MASTERWORK, PERFECT -> 2;
        };
    }

    /**
     * Uses a sundry holds: its rank's, its quality's, and its modifiers' (a cost cut is a use more, a cost raise one fewer:
     * the roll's own modifiers stand in for "thrifty" affixes).
     */
    public static int uses(RelicGenome relic, Quality quality, AxisPool pool) {
        int n = BASE_USES[relic.rarity().ordinal()] + qualityUses(quality);
        for (String m : relic.modifiers()) {
            var e = pool.get(AxisType.MODIFIER, m).orElse(null);
            if (e == null) continue;
            if (e.provides().contains("cost_down") || e.provides().contains("twin:cheaper")) n++;
            if (e.provides().contains("cost_up") || e.provides().contains("twin:amplified")) n--;
        }
        return Math.max(1, Math.min(MAX_USES, n));
    }

    /** Whether its modifiers make it come back quicker (quick_cast and its twins). */
    public static boolean quick(RelicGenome relic, AxisPool pool) {
        for (String m : relic.modifiers()) {
            var e = pool.get(AxisType.MODIFIER, m).orElse(null);
            if (e != null && e.provides().contains("twin:quick")) return true;
        }
        return false;
    }

    /**
     * Ticks for one use to come back on a recharging sundry: Fabled 3 minutes plus 4 s per point of its relic's cost,
     * Mythic 0.6 of that, and a quick one 0.75 of that again. 0 for one that doesn't recharge.
     */
    public static int rechargeTicks(Rarity rarity, double cost, boolean quick) {
        if (wear(rarity) != Wear.RECHARGE) return 0;
        double s = 180 + 4 * Math.max(0, cost);
        if (rarity == Rarity.MYTHIC) s *= 0.6;
        if (quick) s *= 0.75;
        return (int) Math.round(s * 20);
    }

    /** The wait between two uses: its relic's own cooldown (core.cast.CooldownRules), never under a second. */
    public static int cooldownTicks(int relicCooldownTicks) {
        return Math.max(MIN_COOLDOWN_TICKS, relicCooldownTicks);
    }

    /** The rank a forge-made batch takes from its shards: the lowest of them, capped at {@link #MADE_CAP}. */
    public static Rarity madeRank(Collection<Rarity> shards) {
        Rarity low = Rarity.MYTHIC;
        for (Rarity r : shards) if (!r.atLeast(low)) low = r;
        if (shards.isEmpty()) low = Rarity.COMMON;
        return low.atLeast(MADE_CAP) ? MADE_CAP : low;
    }

    /** The rank pressed sundries take from the relic pressed (S5 A): its own, capped at {@link #MADE_CAP}. */
    public static Rarity pressedRank(Rarity relic) {
        return relic.atLeast(MADE_CAP) ? MADE_CAP : relic;
    }

    // --- the Mainspring (S15 A, S16 A) ----------------------------------------------------------------------

    /** Bosses that drop Mainsprings and how often, per player who fought (S16 A). The Archivist's finale always does. */
    public static final Map<String, Double> MAINSPRING_CHANCE = Map.of(
            "department_head", 0.15,
            "mutant", 0.10,
            "hegemon", 0.10,
            "leviathan", 0.20,
            "archivist", 1.0);

    public static double mainspringChance(String boss) {
        return MAINSPRING_CHANCE.getOrDefault(boss, 0.0);
    }

    /**
     * The rank a Mainspring rolls when it drops: mostly Rare, sometimes Fabled, seldom Mythic (80 : 17 : 3), each step of
     * {@code toughness} (0 for an ordinary boss, up to 3 for the hardest) moving 6 from Rare to Fabled and 2 to Mythic.
     * {@code floor} is the least it may be (the Archivist's finale gives Fabled or better).
     */
    public static Rarity mainspringRank(long seed, int toughness, Rarity floor) {
        int t = Math.max(0, Math.min(3, toughness));
        int fabled = 17 + 6 * t, mythic = 3 + 2 * t;
        int rare = Math.max(0, 100 - fabled - mythic);
        if (floor.atLeast(Rarity.FABLED)) rare = 0;
        if (floor == Rarity.MYTHIC) fabled = 0;
        int roll = new SeededRandom(seed).fork("mainspring").nextInt(rare + fabled + mythic);
        if (roll < rare) return Rarity.RARE;
        return roll < rare + fabled ? Rarity.FABLED : Rarity.MYTHIC;
    }
}
