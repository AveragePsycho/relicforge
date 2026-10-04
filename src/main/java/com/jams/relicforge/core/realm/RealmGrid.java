package com.jams.relicforge.core.realm;

/**
 * Where each pocket lives in the pocket dimension: cells on a grid, far enough apart that no two
 * realms (or their light) ever meet, numbered from 0. A cell is a square of {@link #SPACING} blocks;
 * its realm sits at the centre, its floor at {@link #FLOOR_Y}.
 */
public final class RealmGrid {
    private RealmGrid() {}

    /** Blocks between cell centres: far more than the biggest realm and its membrane, and a chunk multiple. */
    public static final int SPACING = 512;
    /** Cells per row before the next row starts. */
    public static final int ROW = 1024;
    /** The height of every realm's floor layer. */
    public static final int FLOOR_Y = 64;

    /** The anchor (the caster's block, one above the floor) of cell {@code index}: x, y, z. */
    public static int[] anchor(int index) {
        if (index < 0) throw new IllegalArgumentException("cell " + index);
        int col = index % ROW, row = index / ROW;
        return new int[]{col * SPACING + SPACING / 2, FLOOR_Y + 1, row * SPACING + SPACING / 2};
    }

    /**
     * Joined rooms (rf64): the anchor of room {@code slot} of a cell, slots running east from the cell's
     * centre, each one room width and a shared membrane wall past the last ({@link #stride}).
     */
    public static int[] anchor(int index, int slot, RealmSpec s) {
        int[] a = anchor(index);
        a[0] += slot * stride(s);
        return a;
    }

    /** Blocks between joined rooms' anchors: one room width plus the wall they share. */
    public static int stride(RealmSpec s) {
        return s.width() + 1;
    }

    /** How many joined rooms fit side by side in a cell without leaving it. */
    public static int maxSlots(RealmSpec s) {
        return (SPACING / 2 - 2 - s.halfWidth()) / stride(s) + 1;
    }

    /** The joined room of cell {@code index} an x position is in (the nearest, from 0). */
    public static int slotAt(int index, RealmSpec s, double x) {
        double from = anchor(index)[0];
        return Math.max(0, (int) Math.round((x - from) / stride(s)));
    }

    /** The cell a position in the pocket dimension is in, or -1 outside the grid. */
    public static int cellAt(double x, double z) {
        if (x < 0 || z < 0) return -1;
        int col = (int) Math.floor(x / SPACING), row = (int) Math.floor(z / SPACING);
        if (col >= ROW) return -1;
        return row * ROW + col;
    }

    /** Whether a block position belongs to cell {@code index}'s realm or its membrane. */
    public static boolean inside(int index, RealmSpec s, int x, int y, int z) {
        return inside(index, 0, s, x, y, z);
    }

    /** Whether a block position belongs to joined room {@code slot} of cell {@code index} or its membrane. */
    public static boolean inside(int index, int slot, RealmSpec s, int x, int y, int z) {
        int[] a = anchor(index, slot, s);
        return Math.abs(x - a[0]) <= Math.max(s.halfWidth(), s.halfDepth()) + 1
                && Math.abs(z - a[2]) <= Math.max(s.halfWidth(), s.halfDepth()) + 1
                && y >= a[1] - 2 && y <= a[1] + s.height();
    }
}
