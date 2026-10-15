package com.jams.relicforge.core.drop;

/**
 * rf374: how much relic loot a chunk still has to give, so mob farms can't farm relics, shards
 * and artifacts. Each chunk starts with a full budget of points; a bearer a player kills there,
 * and every relic, shard or artifact a creature drops there, spends some. The budget creeps back
 * over game time. Bearer spawns and all those drop chances are scaled by how full it is, so a
 * spent chunk gives almost nothing until it has rested.
 */
public final class ChunkBudget {
    private ChunkBudget() {}

    /** A relic bearer slain by a player (whether or not its relics drop). */
    public static final double BEARER_KILL = 1.0;
    /** A whole relic or an artifact dropped by a creature. */
    public static final double RELIC = 1.0;
    public static final double ARTIFACT = 1.0;
    /** A relic shard dropped by a creature. */
    public static final double SHARD = 0.25;

    /**
     * What a budget left at {@code stored} has grown back to after {@code ticks} of game time,
     * at {@code perTick} points a tick, never past {@code size}.
     */
    public static double regrown(double stored, long ticks, double size, double perTick) {
        if (ticks <= 0 || perTick <= 0) return Math.min(size, stored);
        return Math.min(size, stored + ticks * perTick);
    }

    /** The share of the full odds a chunk still gives: its budget over its size, 0 to 1. */
    public static double share(double budget, double size) {
        if (size <= 0) return 1;
        return Math.max(0, Math.min(1, budget / size));
    }

    /** The budget after spending {@code cost}; it never goes below empty. */
    public static double spend(double budget, double cost) {
        return Math.max(0, budget - Math.max(0, cost));
    }

    /** Points regained per tick when one point comes back every {@code minutes} of game time. */
    public static double perTick(double minutes) {
        return minutes <= 0 ? Double.POSITIVE_INFINITY : 1.0 / (minutes * 60 * 20);
    }
}
