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

    Mimics NONE = (rx, rz, epoch) -> null;
}
