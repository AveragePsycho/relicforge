package com.jams.relicforge.core.backrooms;

/**
 * Which copies (rf151) a level's regions hold: the game side decides (mostly near the player whose haunt it
 * is) and always for an epoch a region hasn't been drawn at yet, so a region's rooms never change under
 * anyone. Read from generation threads: implementations must be safe to call from any thread.
 */
@FunctionalInterface
public interface Mimics {
    /** The copy region (rx, rz) holds at {@code epoch}, or null. */
    Mimic at(int rx, int rz, int epoch);

    /**
     * Secrets step 2 (dealt in sight): the storey a dealt copy or lair goes on in region (rx, rz) at {@code epoch}, so it
     * stands on the storey of whoever watches it come; -1 for anywhere.
     */
    default int floor(int rx, int rz, int epoch) {
        return -1;
    }

    /** Secrets step 2: whether a Department Head's lair was dealt to region (rx, rz) at {@code epoch}. */
    default boolean lair(int rx, int rz, int epoch) {
        return false;
    }

    Mimics NONE = (rx, rz, epoch) -> null;
}
