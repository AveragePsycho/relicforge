package com.jams.relicforge.core.archivist.fight;

/**
 * The damage journal's rules (archivist finale, section 7): every block the fight changes is written down once, with
 * what stood there before it and what the fight left, and the Godbox plays that back. Undo the fight, not the server:
 * a block goes back only while it is still the fight's work, or something has merely washed over it (air, water, a
 * snow layer); whatever a player has built there since stays.
 *
 * <p>A block's place in its chunk packs into one int: x and z 0 to 15, y anywhere from -2048 to 2047.
 */
public final class Rewind {
    private Rewind() {}

    public static int key(int lx, int y, int lz) {
        return ((y + 2048) << 8) | ((lz & 15) << 4) | (lx & 15);
    }

    public static int x(int key) {
        return key & 15;
    }

    public static int z(int key) {
        return (key >> 4) & 15;
    }

    public static int y(int key) {
        return (key >>> 8) - 2048;
    }

    /**
     * Whether the Godbox puts a journaled block back. {@code fights}: the block there now is the one the fight left.
     * {@code replaceable}: what is there now is air, a fluid or anything else a placed block would replace. Either way
     * nobody has built on that spot since; otherwise a player has, and their block stays.
     */
    public static boolean restore(boolean fights, boolean replaceable) {
        return fights || replaceable;
    }

    /** Orders a chunk's journal for playback: bottom up, so what stands on something goes back after it. */
    public static int compare(int a, int b) {
        int ya = y(a), yb = y(b);
        if (ya != yb) return Integer.compare(ya, yb);
        return Integer.compare(a, b);
    }
}
