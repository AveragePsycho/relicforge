package com.jams.relicforge.core.workshop;

import com.jams.relicforge.core.relic.Rarity;

/**
 * rf750 (forging rework): a workshop station's level, 1 to 5. A station's level is the lower of two things: the grade
 * of what it's built from (its structure: 1 stone and brick, 3 Nether blocks, 5 obsidian and the like, each a block tag)
 * and the fixtures placed within {@link #FIXTURE_REACH} blocks of its core (each level needs its own fixture and every
 * lower one). Level 0 is a station whose structure doesn't hold (a kiln with a hole in it).
 *
 * <p>Each station spends its level on its own knobs (the kiln's heat ceiling, the anvil's swings, the font's rarity
 * cap); every one widens its games' windows a little, from 1.0 at level 1 to 1.5 at level 5 (today's Crude to
 * Resonant spread). Old works and the relic path read a level as the old tiers: 1-2 Crude, 3-4 Tempered, 5 Resonant.
 */
public final class StationLevel {
    private StationLevel() {}

    public static final int MIN = 1, MAX = 5;
    /** How far from its core a fixture may stand and still count. */
    public static final int FIXTURE_REACH = 4;

    /** The structure grade a level needs: 1 for levels 1-2, 3 for 3-4, 5 for 5. */
    public static int gradeFor(int level) {
        return level <= 2 ? 1 : level <= 4 ? 3 : 5;
    }

    /**
     * The level a station stands at: the highest level whose grade the structure meets and whose fixtures (and every
     * lower level's) are all present. {@code fixtures[i]} is whether level {@code i + 2}'s fixture is there.
     */
    public static int level(int grade, boolean... fixtures) {
        if (grade <= 0) return 0;
        int level = 1;
        for (int i = 0; i < fixtures.length && level < MAX; i++) {
            int next = i + 2;
            if (!fixtures[i] || grade < gradeFor(next)) break;
            level = next;
        }
        return level;
    }

    /** How much wider a station's timing windows are at {@code level}: 1.0 at 1, 1.5 at 5. */
    public static double window(int level) {
        return 1.0 + 0.125 * (clamp(level) - 1);
    }

    /** The old tier a level reads as, for works and stations still on the old rules. */
    public static WorkshopTier tier(int level) {
        int l = clamp(level);
        return l <= 2 ? WorkshopTier.CRUDE : l <= 4 ? WorkshopTier.TEMPERED : WorkshopTier.RESONANT;
    }

    /** The Soul Font's rarity cap: level 1 Uncommon, 2 Rare, 3 and 4 Fabled, 5 Mythic. */
    public static Rarity fontCap(int level) {
        return switch (clamp(level)) {
            case 1 -> Rarity.UNCOMMON;
            case 2 -> Rarity.RARE;
            case 3, 4 -> Rarity.FABLED;
            default -> Rarity.MYTHIC;
        };
    }

    /**
     * Relic forging rework (R2 A): the highest relic rank a kiln of {@code level} melts and casts: level 1 Uncommon,
     * 2 Rare, 3 and 4 Fabled, 5 Mythic (the font's caps, on the kiln).
     */
    public static Rarity relicCap(int level) {
        return fontCap(level);
    }

    /** The font passes the sacrifice's echo on from this level (Jams, answer 11). */
    public static final int ECHO_LEVEL = 4;

    /** The anvil's swings per heat: 10 at level 1, 16 at level 5. */
    public static int swings(int level) {
        return 10 + (int) Math.round(1.5 * (clamp(level) - 1));
    }

    /** Whether the anvil can reheat a work itself (its brazier, from level 2). */
    public static boolean anvilReheats(int level) {
        return level >= 2;
    }

    /** The highest material melt level a kiln of {@code level} can melt (its heat ceiling). */
    public static boolean melts(int kilnLevel, int meltLevel) {
        return clamp(kilnLevel) >= meltLevel;
    }

    /**
     * A material's melt level from its old rank and mining tier: plain metals 1, diamond and other Uncommon stuff 2,
     * netherite and Rare stuff 3, the Rare top-tier spoils (regalia, Leviathan parts) 4, Fabled stuff (Lattice) 5.
     */
    public static int meltLevel(Rarity rank, int tier) {
        if (rank == null) return 1;
        return switch (rank) {
            case COMMON -> 1;
            case UNCOMMON -> 2;
            case RARE -> tier >= 5 ? 4 : 3;
            case FABLED, MYTHIC -> 5;
        };
    }

    public static int clamp(int level) {
        return Math.max(MIN, Math.min(MAX, level));
    }
}
