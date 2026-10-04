package com.jams.relicforge.core.facsimile;

/**
 * Whether something is on the move, judged over the last few ticks rather than one: a player's
 * position reaches the server in fits and starts (some ticks bring no news at all), so a single
 * tick's change says nothing about whether they've stopped.
 */
public final class Trail {
    /** How many ticks back it looks, and how far counts as moving over that stretch (blocks). */
    public static final int TICKS = 8;
    public static final double MOVED = 0.25;

    private final double[][] at = new double[TICKS][];
    private int count;

    /** Starts over (a new quarry, or none). */
    public void clear() {
        count = 0;
    }

    /** Where it is this tick; then whether it has moved more than a little over the stretch. */
    public boolean push(double x, double y, double z) {
        at[count % TICKS] = new double[]{x, y, z};
        count++;
        if (count < TICKS) return true; // not enough seen yet: assume it is
        double[] newest = at[(count - 1) % TICKS], oldest = at[count % TICKS];
        double dx = newest[0] - oldest[0], dy = newest[1] - oldest[1], dz = newest[2] - oldest[2];
        return dx * dx + dy * dy + dz * dz > MOVED * MOVED;
    }
}
