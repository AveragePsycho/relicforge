package com.jams.relicforge.core.infected;

import java.util.Random;

/**
 * Sprinters and shamblers (Jams 2026-12-15): by day about three in four of the Bloomed shamble and one in four sprints; at
 * night every one of them sprints. Which ones sprint by day is fixed by the body's seed, so a horde agent and the entity
 * it becomes agree.
 */
public final class BloomPace {
    private BloomPace() {}

    /** The share that sprints by day. */
    public static final double DAY_SPRINTERS = 0.25;
    /** A shambler's speed, as a share of its sprint (its kind's speed). */
    public static final double SHAMBLE = 0.5;

    /** Whether a body sprints by day. (The first draw of {@code new Random(seed)}: the horde's agents read it so too.) */
    public static boolean sprinter(long seed) {
        return new Random(seed).nextDouble() < DAY_SPRINTERS;
    }

    /** Whether it sprints now. */
    public static boolean sprints(long seed, boolean night) {
        return night || sprinter(seed);
    }
}
