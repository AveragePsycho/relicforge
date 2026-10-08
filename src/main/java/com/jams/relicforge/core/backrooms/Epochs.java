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
}
