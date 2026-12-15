package com.jams.relicforge.core.infected;

/**
 * How far the Bloom has got through a body, by how deep into the city it was taken (core rules: stage by depth, not by
 * season time). Near the city's edge they are newly Turned; past {@link #ROOTED_FROM} blocks in they have Rooted; past
 * {@link #FRUITING_FROM} they are Fruiting. A few at every depth are a stage either side, so no line on the map is sharp.
 */
public final class BloomStage {
    private BloomStage() {}

    public static final double ROOTED_FROM = 48, FRUITING_FROM = 128;

    /** The stage for a body {@code edge} blocks in from the city's edge; {@code roll} in [0, 1). */
    public static int at(double edge, double roll) {
        int base = edge < ROOTED_FROM ? 1 : edge < FRUITING_FROM ? 2 : 3;
        if (roll < 0.12) return Math.max(1, base - 1);
        if (roll > 0.92) return Math.min(3, base + 1);
        return base;
    }
}
