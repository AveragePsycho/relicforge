package com.jams.relicforge.core.backrooms;

/**
 * How many times each region of a level has shuffled. A level's layout is a pure function of the world
 * seed, the block position and the epoch of the region the block is in: the same epoch always draws the
 * same rooms, a new one draws new ones. The borders between regions never depend on the epoch, so a
 * shuffled region still meets its neighbours wherever they are.
 *
 * <p>Implementations must be safe to read from world generation threads.
 */
@FunctionalInterface
public interface Epochs {
    /** The epoch of region (rx, rz); 0 is the region as first generated. */
    int epoch(int rx, int rz);

    /** Nothing ever shuffled. */
    Epochs NONE = (rx, rz) -> 0;

    /**
     * The flag on an epoch drawn with this generation (rf570): set on every epoch a region reaches after the world first
     * ran it, and on every epoch of a world made with it. Rooms already built at an older epoch keep being drawn (and
     * read: pieces, folds, arrivals) the old way, so the plan never disagrees with the blocks standing there; a region
     * only gets the new generation (G5 rooms, G6 zones, F set pieces, grid pillars) when it shuffles (GQ4 A).
     * BackroomsShuffle sets it; epoch 0 is always the old generation in game.
     */
    int MODERN = 1 << 24;

    /** Whether an epoch is drawn with this generation. */
    static boolean modern(int epoch) {
        return (epoch & MODERN) != 0;
    }

    /** Every region on its first new-generation epoch (tests and previews). */
    Epochs FRESH = (rx, rz) -> MODERN;
}
