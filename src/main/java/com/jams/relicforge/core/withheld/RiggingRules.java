package com.jams.relicforge.core.withheld;

/**
 * The Rigging suite's numbers (Withheld Index S1, Vault V1): lines dropped from the sky or the ceiling as from a fly loft.
 * Every hoist keeps the counterweight rule: something of equal weight comes down. A creature's weight is its body's
 * volume, heavier for its health; whatever outweighs the one hauling on the line takes them up instead. Pure.
 */
public final class RiggingRules {
    private RiggingRules() {}

    /** How high above the aim a line hangs from in the open: the loft. Under a roof it hangs from the roof. */
    public static final int LOFT = 24;
    /** Blocks a hoist lifts, and ticks it hangs there. */
    public static final double HOIST_HEIGHT = 6;
    public static final int HOIST_HANG = 40;
    /** Blocks a flown-out creature is hauled along its track, over this many ticks. */
    public static final double FLOWN_DISTANCE = 10;
    public static final int FLOWN_TICKS = 20;
    /** Dead weight: falls at least this fast (blocks a tick) and takes fall damage from this many blocks. */
    public static final double DEAD_FALL = 0.9, DEAD_FROM = 2;
    /** The weight a dropped sandbag adds to its owner's side of the line, and how long a sandbag stays down (ticks). */
    public static final double SANDBAG_WEIGHT = 2;
    public static final int SANDBAG_LIFE = 600;
    /** Counterweight (the motif): the bearer moves this share of what their cast moved, the other way. */
    public static final double COUNTER_SHARE = 0.5;

    /** A body's weight on a line: its volume (width squared by height), heavier by its health (a player weighs about 1.3). */
    public static double weight(double width, double height, double maxHealth) {
        return width * width * height * (1 + Math.max(0, maxHealth) / 20);
    }

    /**
     * Who goes up when {@code hauler} hoists {@code load}: true if the load does (it weighs no more than the hauler with
     * their sandbags, half again); false if the hauler is taken up instead.
     */
    public static boolean loadRises(double hauler, double load, int sandbags) {
        return load <= (hauler + sandbags * SANDBAG_WEIGHT) * 1.5;
    }

    /** How far the hauler sinks (blocks) when the load rises: lighter loads hardly move them. */
    public static double sink(double hauler, double load, int sandbags) {
        double side = hauler + sandbags * SANDBAG_WEIGHT;
        return side <= 0 ? 0 : Math.min(2, HOIST_HEIGHT * 0.25 * load / side);
    }

    /** A sandbag's hit for its drop: twice as hard from the full loft, as hard as a plain hit from nothing. */
    public static double sandbagPower(double drop) {
        return 1 + Math.max(0, Math.min(drop, LOFT)) / LOFT;
    }

    /** Ticks a sandbag takes to fall {@code drop} blocks (as a falling block falls, at least 4, at most 24). */
    public static int fallTicks(double drop) {
        return (int) Math.max(4, Math.min(24, Math.round(Math.sqrt(2 * Math.max(0, drop) / 0.08))));
    }

    /** Lines a Rigging relic can keep up at once by tier (Rare, Fabled, Mythic), one more standing alone. */
    public static int lines(int tierFromRare, boolean alone) {
        int[] by = {1, 3, 3};
        return by[Math.max(0, Math.min(2, tierFromRare))] + (alone ? 1 : 0);
    }

    /** Ticks a rigging line holds its load before it pays out by itself. */
    public static final int LINE_HOLD = 200;
    /** The Mythic Flown Set: the cuboid of ground lifted (half-width, depth), how high and how long it hangs. */
    public static final int FLOWN_HALF = 1, FLOWN_DEPTH = 2, FLOWN_LIFT = 8, FLOWN_HANG = 40;
}
