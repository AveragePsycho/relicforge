package com.jams.relicforge.core.backrooms;

import com.jams.relicforge.core.bearer.MobScaling;
import com.jams.relicforge.core.relic.Rarity;

/**
 * rf473: Overtime, the Backrooms' clock (backrooms/rebalance/backrooms-rebalance-design.md, Jams's answers O1-O12, all A).
 * Each player's time inside any Backrooms level (the Abyss too) moves them through five shifts, and every Facsimile that
 * turns up for them is made on their shift: stronger, more of them, more elites, and late on harder hitting. Nothing is
 * ever said: the place changes round them (the hum, the lights, the fog, their own face on the things).
 *
 * <p>Leaving drains it at twice the rate it builds; dying wipes it. Rewards don't climb with it (O8A): what the Backrooms
 * pays is cut flat, here too ({@link #XP}, {@link #FIRST_DROP} and the rest), whatever the shift.
 */
public final class Overtime {
    private Overtime() {}

    public static final int CLOCKED_IN = 0, LATE = 1, AFTER_HOURS = 2, NIGHT_SHIFT = 3, LIGHTS_OUT = 4;
    public static final int SHIFTS = 5;

    /** When each shift starts, in ticks inside: 10, 20, 35 and 50 minutes (O3A). */
    private static final long[] STARTS = {0, 10 * 1200, 20 * 1200, 35 * 1200, 50 * 1200};
    /** Outside, each tick away takes this many off (O7A). */
    public static final int DRAIN = 2;

    /** The shift {@code ticks} inside puts a player on. */
    public static int shift(long ticks) {
        int s = 0;
        while (s + 1 < SHIFTS && ticks >= STARTS[s + 1]) s++;
        return s;
    }

    /** When {@code shift} starts, in ticks inside. */
    public static long start(int shift) {
        return STARTS[Math.max(0, Math.min(SHIFTS - 1, shift))];
    }

    /** What's left of {@code ticks} after {@code away} ticks outside. */
    public static long drain(long ticks, long away) {
        return Math.max(0, ticks - Math.max(0, away) * DRAIN);
    }

    // --- the Facsimiles ------------------------------------------------------------------------------------

    /** What each shift adds on top of the player's own level (shift 0 and 1 add to the usual trail instead). */
    private static final int[] OVER = {0, 4, 0, 4, 8};

    /**
     * The level a Facsimile made for a player of level {@code met} takes on {@code shift} (O2A, O5A): shift 0 trails them
     * as every mob does (rf382), shift 1 four past that, then the player's own level, four past it, eight past it. The
     * server's scaling dial ({@code strength}) still weighs the player's part; 0 leaves only the shift's own step.
     */
    public static int mobLevel(int shift, int met, double strength) {
        int s = clamp(shift);
        int own = strength <= 0 ? 0 : (int) Math.round((Math.max(1, met) - 1) * Math.min(1, strength));
        int base = s <= LATE ? MobScaling.level(met, strength) : own;
        int level = Math.max(0, Math.min(MobScaling.CEILING, base + OVER[s]));
        // Never easier than the shift before (for a new player the trail's +4 is more than their own level).
        return s == 0 ? level : Math.max(level, mobLevel(s - 1, met, strength));
    }

    /** Facsimiles kept near a player: lit, then where their lights have died (O1A). */
    private static final int[][] NEAR = {{2, 3}, {3, 4}, {3, 4}, {4, 5}, {4, 6}};

    public static int near(int shift, boolean dark) {
        return NEAR[clamp(shift)][dark ? 1 : 0];
    }

    /** How often a player is topped up, ticks (every value a multiple of 20: the spawner looks once a second). */
    private static final int[] EVERY = {200, 160, 120, 100, 80};

    public static int spawnEvery(int shift) {
        return EVERY[clamp(shift)];
    }

    /** How close one turns up: 18-36 blocks off, then 14-28 from After hours. */
    public static double spawnMin(int shift) {
        return clamp(shift) >= AFTER_HOURS ? 14 : 18;
    }

    public static double spawnMax(int shift) {
        return clamp(shift) >= AFTER_HOURS ? 28 : 36;
    }

    /** The chance a Facsimile is an elite: the server's own at first, then 15%, 25%, 35%, 50%. */
    private static final double[] ELITE = {-1, 0.15, 0.25, 0.35, 0.5};

    public static double eliteChance(int shift, double usual) {
        double e = ELITE[clamp(shift)];
        return e < 0 ? usual : Math.max(usual, e);
    }

    /** Its casts' cooldowns times this (Facsimiles cast at player pace, rf472): a little quicker from After hours. */
    public static double cooldownScale(int shift) {
        return clamp(shift) >= AFTER_HOURS ? 0.85 : 1;
    }

    /** Damage it deals, times this: Night shift +15%, Lights out +30% (O4A; rf382 never raises mob damage, this does). */
    public static double damage(int shift) {
        return switch (clamp(shift)) {
            case NIGHT_SHIFT -> 1.15;
            case LIGHTS_OUT -> 1.30;
            default -> 1;
        };
    }

    /** From Night shift, the chance another turns up at its side: they hunt in pairs. */
    public static double pairChance(int shift) {
        return clamp(shift) >= NIGHT_SHIFT ? 0.5 : 0;
    }

    /** From Night shift, the chance one that can climb is put up on the ceiling instead, hanging there till its prey walks under (audit B). */
    public static double ceilingChance(int shift) {
        return switch (clamp(shift)) {
            case NIGHT_SHIFT -> 0.3;
            case LIGHTS_OUT -> 0.45;
            default -> 0;
        };
    }

    /** From Night shift, the chance one comes wearing the player's own face (a borrowed head). */
    public static double faceChance(int shift) {
        return switch (clamp(shift)) {
            case NIGHT_SHIFT -> 0.35;
            case LIGHTS_OUT -> 0.6;
            default -> 0;
        };
    }

    /** At Lights out, the chance a spawn is a Mutant come to stalk them instead (only one near a player at a time, O6A). */
    public static final double MUTANT_CHANCE = 0.03;

    public static double mutantChance(int shift) {
        return clamp(shift) >= LIGHTS_OUT ? MUTANT_CHANCE : 0;
    }

    // --- the lights (O12A) ---------------------------------------------------------------------------------

    /** Lit panels near a player put out each time the lights are looked at (every 2 s): none on shift 0. */
    private static final int[] CUTS = {0, 1, 2, 4, 8};

    public static int cuts(int shift) {
        return CUTS[clamp(shift)];
    }

    /** How long one stays out, ticks: Late a flicker, then seconds, then most of half a minute. */
    public static int darkFor(int shift, double roll) {
        return switch (clamp(shift)) {
            case LATE -> 2 + (int) (roll * 8);
            case AFTER_HOURS -> 40 + (int) (roll * 60);
            case NIGHT_SHIFT -> 60 + (int) (roll * 140);
            case LIGHTS_OUT -> 200 + (int) (roll * 400);
            default -> 0;
        };
    }

    // --- what it pays (section 3, O9A, O10A) ---------------------------------------------------------------

    /** Assimilation XP for a kill inside, times this. */
    public static final double XP = 0.4;
    /** A bearer's first relic drops this often inside (85% outside)... */
    public static final double FIRST_DROP = 0.35;
    /** ...and each other this often (35% outside). */
    public static final double EXTRA_DROP = 0.15;
    /** Each Facsimile part it would have left, kept this often. */
    public static final double PARTS = 0.6;
    // (Lost Property halves where it lives: backrooms.LostProperty.CHANCE 4%, FloorStock.FIND_RARE_CHANCE 10%.)
    /** A Department Head's materials on a rematch (a player's first kill of it still leaves two). */
    public static final int HEAD_MATERIALS_REMATCH = 1;
    /** A rematch's one relic (top damager only) is a rank under the Head's own, its own rank this often. */
    public static final double REMATCH_FULL_RANK = 0.25;

    /** The rank a rematch's relic comes at for a Head whose relics are {@code sheet}, given a roll in [0, 1). */
    public static Rarity rematchRarity(Rarity sheet, double roll) {
        if (roll < REMATCH_FULL_RANK || sheet.ordinal() == 0) return sheet;
        return Rarity.values()[sheet.ordinal() - 1];
    }

    private static int clamp(int shift) {
        return Math.max(0, Math.min(SHIFTS - 1, shift));
    }
}
