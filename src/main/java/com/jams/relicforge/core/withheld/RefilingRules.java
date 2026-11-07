package com.jams.relicforge.core.withheld;

/**
 * The Re-filing suite's numbers (Withheld Index S7, behind Cell Zero): two cubes marked as folders swap their contents
 * whole, and drift back after a while. Also the way into Cell Zero: an Archive fold walked the wrong way (backwards),
 * as many times running as the way line's first number. Pure.
 */
public final class RefilingRules {
    private RefilingRules() {}

    /** A folder's half-width by tier (Rare 3x3x3, Fabled and Mythic 5x5x5). */
    public static int half(int tierFromRare) {
        return tierFromRare <= 0 ? 1 : 2;
    }

    /** How far past the Research Floor plan's edge Cell Zero's way counts from (clear of every wing it can grow). */
    public static final int CELL_MARGIN = 20;

    /**
     * Where Cell Zero stands (x, z): its way offset counted from the middle of the plan's edge the way points out of,
     * {@link #CELL_MARGIN} beyond it, so no wing, maze or shift of the Floor ever reaches it. A way of nothing at all
     * counts out of the east edge.
     */
    public static int[] cellZero(int[] way, int originX, int originZ, int xs, int zs) {
        int dx = way[0], dz = way[1], midX = originX + xs / 2, midZ = originZ + zs / 2;
        if (dz < 0) return new int[] {midX + dx, originZ - CELL_MARGIN + dz};
        if (dz > 0) return new int[] {midX + dx, originZ + zs - 1 + CELL_MARGIN + dz};
        if (dx < 0) return new int[] {originX - CELL_MARGIN + dx, midZ};
        return new int[] {originX + xs - 1 + CELL_MARGIN + dx, midZ};
    }

    /** How far a filed room (Index of Rooms) can be from you to be opened as a folder again. */
    public static final int ROOM_REACH = 64;

    /** How many rooms the Index of Rooms keeps, by folder size (Rare 1, Fabled and Mythic 3). */
    public static int rooms(int half) {
        return half >= 2 ? 3 : 1;
    }

    /** How far from the caster a folder can be marked by tier. */
    public static int reach(int tierFromRare) {
        return tierFromRare <= 0 ? 16 : 24;
    }

    /** Ticks before swapped blocks drift back. */
    public static final int DRIFT = 600;
    /** Misfile (Mythic): the wrong room's half-width and how long it's there. */
    public static final int MISFILE_HALF = 3, MISFILE_TICKS = 200;
    /** Ticks a run of wrong-way folds holds between folds before it's forgotten. */
    public static final int RUN_GAP = 600;
    /** cross_referenced: ticks within which a second target links with the first. */
    public static final int CROSS_WINDOW = 40;
    /** misfiled: how far its target can be sent. */
    public static final int MISFILE_REACH = 8;

    /** Whether two folders (centres, same half-width) overlap: then they can't swap. */
    public static boolean overlap(int[] a, int[] b, int half) {
        int w = 2 * half + 1;
        return Math.abs(a[0] - b[0]) < w && Math.abs(a[1] - b[1]) < w && Math.abs(a[2] - b[2]) < w;
    }

    /** Whether a fold is walked the wrong way: stepping north (the way the Archive folds) while looking back south. */
    public static boolean wrongWay(double lookZ) {
        return lookZ > 0.5;
    }

    /** How many wrong-way folds running take you to Cell Zero: the way line's first number (1-4). */
    public static int folds(int firstDigit) {
        return Math.max(1, Math.min(4, firstDigit));
    }
}
