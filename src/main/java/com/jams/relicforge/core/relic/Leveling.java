package com.jams.relicforge.core.relic;

import java.util.Collection;

/** Level rules straight from the book. */
public final class Leveling {
    private Leveling() {}

    public static final int FIRST_SHIFT = 5;
    public static final int SECOND_SHIFT = 10;
    /** Not from the book; keeps damage scaling (+10% per level) in a sane range. 170 sacrifices from 1. */
    public static final int MAX_LEVEL = 15;

    /** Where a relic stands: its level and how many sacrifices it has absorbed towards the next. */
    public record Progress(int level, int sacrificed) {
        public Progress {
            if (level < 1) throw new IllegalArgumentException("levels start at 1");
            if (sacrificed < 0) throw new IllegalArgumentException("negative progress");
        }

        public boolean maxed() {
            return level >= MAX_LEVEL;
        }

        /** Sacrifices still needed for the next level, 0 at the cap. */
        public int needed() {
            return maxed() ? 0 : sacrificesToAdvance(level);
        }
    }

    /**
     * Feeds {@code count} sacrifices into a relic, rolling over as many levels as they pay for.
     * Anything beyond the cap is refused, so callers should check {@link Progress#maxed()} first
     * and only consume what was accepted (see {@link #accepted}).
     */
    public static Progress sacrifice(Progress from, int count) {
        int level = from.level(), have = from.sacrificed() + Math.max(0, count);
        while (level < MAX_LEVEL && have >= sacrificesToAdvance(level)) {
            have -= sacrificesToAdvance(level);
            level++;
        }
        return new Progress(level, level >= MAX_LEVEL ? 0 : have);
    }

    /** How many of {@code offered} sacrifices a relic can still take before it hits the cap. */
    public static int accepted(Progress from, int offered) {
        if (from.maxed()) return 0;
        int room = -from.sacrificed();
        for (int l = from.level(); l < MAX_LEVEL; l++) room += sacrificesToAdvance(l);
        return Math.max(0, Math.min(offered, room));
    }

    /** Total sacrifices from level 1 to reach {@code level}. */
    public static int totalToReach(int level) {
        int total = 0;
        for (int l = 1; l < Math.min(level, MAX_LEVEL); l++) total += sacrificesToAdvance(l);
        return total;
    }

    /**
     * Relics sacrificed to go from {@code currentLevel} to {@code currentLevel + 1}:
     * five below level 5, ten from level 5, twenty from level 10.
     */
    public static int sacrificesToAdvance(int currentLevel) {
        if (currentLevel < 1) throw new IllegalArgumentException("levels start at 1");
        if (currentLevel < FIRST_SHIFT) return 5;
        if (currentLevel < SECOND_SHIFT) return 10;
        return 20;
    }

    /**
     * P13 (Q7 A): what a relic of {@code rank} is worth fed at the altar before what was poured into it: Common 1,
     * Uncommon 2, Rare 4, Fabled 8, Mythic 16. A stray Rare is no longer wasted next to ten Common shards.
     */
    public static int fodderWorth(Rarity rank) {
        if (rank == null) return 1;
        return switch (rank) {
            case COMMON -> 1;
            case UNCOMMON -> 2;
            case RARE -> 4;
            case FABLED -> 8;
            case MYTHIC -> 16;
        };
    }

    /** Fused relics start at the average of their inputs' levels, rounded down. */
    public static int fusedLevel(Collection<Integer> inputLevels) {
        if (inputLevels.isEmpty()) throw new IllegalArgumentException("no inputs");
        int sum = 0;
        for (int l : inputLevels) sum += l;
        return Math.max(1, sum / inputLevels.size());
    }

    public static boolean isShiftLevel(int level) {
        return level == FIRST_SHIFT || level == SECOND_SHIFT;
    }
}
