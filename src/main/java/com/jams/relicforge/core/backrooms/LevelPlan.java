package com.jams.relicforge.core.backrooms;

/**
 * One level of the Backrooms (the Lobby, the Parkade, the Boiler Rooms, the Pool Rooms): a pure function
 * from the world seed, a region's {@link Epochs epoch} and a block position to a {@link Tile}. Each level
 * lives in its own dimension, drawn by the same chunk generator.
 *
 * <p>Every level is cut into square regions {@link #span()} blocks across: the unit that shuffles. Inside
 * a region anything may change from one epoch to the next; what a region shows its neighbours (the
 * doorways in its border walls) never does, so every level stays connected however it shuffles.
 */
public interface LevelPlan {
    /** The level's id, as the dimension's generator names it ("lobby", "parkade", ...). */
    String id();

    /** Blocks from y 0 to the top of the level (the dimension's height). */
    int height();

    /** Blocks per region side. */
    int span();

    /** Receives tiles. */
    @FunctionalInterface
    interface Out {
        void set(int x, int y, int z, int tile);
    }

    /**
     * Draws a box of whole columns (y 0 to {@link #height()} - 1, air included) into {@code out}. One chunk
     * at a time is the intended use; safe to call from several threads at once.
     */
    void fill(int x0, int z0, int sizeX, int sizeZ, Epochs epochs, Out out);

    /** The tile at one block. Slow; for tests, previews and spot checks. */
    default int tile(int x, int y, int z, Epochs epochs) {
        if (y < 0 || y >= height()) return Tile.FILLER;
        int[] got = {Tile.FILLER};
        fill(x, z, 1, 1, epochs, (bx, by, bz, t) -> { if (by == y) got[0] = t; });
        return got[0];
    }

    /** The fold whose trigger holds this feet position, or null. */
    default Piece.Fold foldAt(double x, double y, double z, Epochs epochs) {
        return null;
    }

    /** Somewhere open to arrive (feet x, y, z), picked by {@code salt}. */
    int[] arrival(long salt, Epochs epochs);

    /**
     * Whether a live shift (a wall opening, a doorway closing, a light dying) may touch the block column
     * at (x, z) on the storey holding y: not inside or beside a set piece, whose folds need it to look
     * exactly as drawn.
     */
    default boolean shiftable(int x, int y, int z, Epochs epochs) {
        return true;
    }

    /** A line for the F3 screen. */
    default String describe(int x, int y, int z, Epochs epochs) {
        return id();
    }

    default int regionOf(int v) {
        return Math.floorDiv(v, span());
    }
}
