package com.jams.relicforge.core.visual;

/**
 * How conjured blocks (walls, ramparts, pillars, barricades, bridges, domes) arrive and leave (rf82).
 * They don't pop in: each block grinds up out of the ground (or slides out along a bridge, or grows
 * in place for a dome) and only becomes a real block when it has arrived. Before it melts it cracks,
 * then crumbles into chunks of itself. Ticks throughout; distances in blocks.
 */
public final class ConjureMotion {
    private ConjureMotion() {}

    /** How a block arrives: pushed up from below, pushed out along a line, or grown from nothing. */
    public enum Mode { RISE, EXTRUDE, GROW }

    /** Ticks one block takes to travel into place. */
    public static final int ARRIVE_TICKS = 6;
    /** A column's next block up starts this much later, so a column climbs rather than lifting as one slab. */
    public static final int ROW_TICKS = 2;
    /** Columns further from a wall's middle start this much later each: the wall ripples outward. */
    public static final int SPREAD_TICKS = 2;
    /** Blocks along a bridge follow each other out at this pace. */
    public static final int EXTRUDE_TICKS = 2;
    /** Dome shells grow ring by ring, from the ground up. */
    public static final int GROW_TICKS_PER_ROW = 3;
    /** How far above its place a rising block overshoots before it settles (blocks). */
    public static final float OVERSHOOT = 0.08f;
    /** A conjured block cracks over its last this many ticks, through the ten vanilla crack stages. */
    public static final int CRACK_TICKS = 60;
    /** Chunks a block crumbles into when it melts or breaks. */
    public static final int CRUMBLE_CHUNKS = 7;
    /** Shards a crystal block shatters into. */
    public static final int SHATTER_SHARDS = 9;

    /**
     * When the block {@code row} up in the column {@code column} columns from the wall's middle starts
     * to move, in ticks after the cast.
     */
    public static int riseDelay(int column, int row) {
        return Math.abs(column) * SPREAD_TICKS + row * ROW_TICKS;
    }

    public static int extrudeDelay(int index) {
        return index * EXTRUDE_TICKS;
    }

    public static int growDelay(int row) {
        return row * GROW_TICKS_PER_ROW;
    }

    /** When the real block goes in: when its ghost has arrived. */
    public static int placeDelay(int delay) {
        return delay + ARRIVE_TICKS;
    }

    /**
     * How far along its way a block is, {@code age} ticks after its own delay: 0 at the start, 1 in
     * place, overshooting a little just before (an ease-out with a small bump, like stone grinding to a
     * stop). Clamped: 0 before it moves, 1 after.
     */
    public static float progress(float age) {
        if (age <= 0) return 0;
        if (age >= ARRIVE_TICKS) return 1;
        float t = age / ARRIVE_TICKS;
        // Back ease-out: rises fast, passes its mark by OVERSHOOT, settles.
        float s = 1.70158f * OVERSHOOT / 0.1f;
        float u = t - 1;
        return 1 + u * u * ((s + 1) * u + s);
    }

    /**
     * Where a moving block is drawn, as an offset from its place in blocks along its start direction
     * ({@code distance} blocks away at the start): {@code distance * (1 - progress)}.
     */
    public static float offset(float age, float distance) {
        return distance * (1 - progress(age));
    }

    /** A growing block's scale: from a seed to full size, with the same small overshoot. */
    public static float scale(float age) {
        return Math.max(0.05f, progress(age));
    }

    /**
     * The vanilla crack stage (0 to 9) for a block with {@code remaining} ticks before it melts, or -1
     * while it's still whole.
     */
    public static int crackStage(int remaining) {
        if (remaining >= CRACK_TICKS) return -1;
        int stage = (int) ((CRACK_TICKS - Math.max(0, remaining)) * 10L / CRACK_TICKS);
        return Math.min(9, stage);
    }
}
