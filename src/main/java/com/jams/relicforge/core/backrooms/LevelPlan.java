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

    /** Whether {@link #foldAt} can ever find one (audit 2026-10-25, P3: levels without folds skip the scan for them). */
    default boolean hasFolds() {
        return false;
    }

    /** Somewhere open to arrive (feet x, y, z), picked by {@code salt}, anywhere on the level. */
    default int[] arrival(long salt, Epochs epochs) {
        return arrival(salt, epochs, null);
    }

    /**
     * Somewhere open to arrive (feet x, y, z), picked by {@code salt}, inside {@code near} ({@link Arrivals#pick}; null:
     * anywhere on the level). With nowhere open in it, anywhere.
     */
    int[] arrival(long salt, Epochs epochs, Arrivals.Area near);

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

    /**
     * rf282: a Department Head's lair in a region at an epoch (Backrooms bosses): its arena as a world box
     * {x0, y0, z0, x1, y1, z1}, inclusive, y0 the floor block and y1 the ceiling, or null if the region holds none.
     */
    default int[] lairArena(int rx, int rz, int epoch) {
        return null;
    }

    /**
     * Whether a region is its group's lair region and open at an epoch: one region in each {@code group} by
     * {@code group} block of regions is the group's, open at {@code open} of its epochs. Seeded by the level's seed.
     */
    static boolean lairRegion(long levelSeed, int rx, int rz, int epoch, int group, double open) {
        int gx = Math.floorDiv(rx, group), gz = Math.floorDiv(rz, group);
        com.jams.relicforge.core.random.SeededRandom g = new com.jams.relicforge.core.random.SeededRandom(
                com.jams.relicforge.core.random.Seeds.combine(com.jams.relicforge.core.random.Seeds.combine(levelSeed,
                        com.jams.relicforge.core.random.Seeds.ofString("lair")), com.jams.relicforge.core.random.Seeds.combine(gx, gz)));
        int pick = g.nextInt(group * group);
        if (rx != gx * group + pick % group || rz != gz * group + pick / group) return false;
        long e = com.jams.relicforge.core.random.Seeds.combine(com.jams.relicforge.core.random.Seeds.combine(levelSeed,
                com.jams.relicforge.core.random.Seeds.ofString("lair_open")), com.jams.relicforge.core.random.Seeds.combine(com.jams.relicforge.core.random.Seeds.combine(rx, rz), epoch));
        return new com.jams.relicforge.core.random.SeededRandom(e).chance(open);
    }

    default int regionOf(int v) {
        return Math.floorDiv(v, span());
    }
}
