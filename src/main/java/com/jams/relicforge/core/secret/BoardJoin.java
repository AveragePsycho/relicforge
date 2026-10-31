package com.jams.relicforge.core.secret;

/**
 * Incident Boards side by side join into one wider board (secrets design, "The board"), up to {@link #COLS} across and
 * {@link #ROWS} high. Cells are counted on the wall as the viewer sees it, {@code i} to the right and {@code j} up. A
 * run of boards is cut into groups from its left (and bottom) end, so every board of a group finds the same anchor;
 * a board whose group wouldn't be a whole rectangle (an odd shape) stays a board on its own. Pure.
 */
public final class BoardJoin {
    private BoardJoin() {}

    public static final int COLS = 4, ROWS = 3;
    /** How far a run is followed to find its end. */
    static final int RUN = 64;

    /** Whether there's a board (same wall, same way) at a cell. */
    public interface Cells {
        boolean board(int i, int j);
    }

    /** The group a board at (i, j) is part of: {anchor i, anchor j, cols, rows}, the anchor its bottom left. */
    public static int[] group(Cells c, int i, int j) {
        int[] a = anchor(c, i, j);
        int cols = 0;
        while (cols < COLS && c.board(a[0] + cols, a[1])) cols++;
        int rows = 0;
        rows:
        while (rows < ROWS) {
            for (int k = 0; k < cols; k++) if (!c.board(a[0] + k, a[1] + rows)) break rows;
            rows++;
        }
        if (i < a[0] || i >= a[0] + cols || j < a[1] || j >= a[1] + rows) return new int[] {i, j, 1, 1};
        // Every board in it must see the same group, or it's an odd shape.
        for (int x = 0; x < cols; x++)
            for (int y = 0; y < rows; y++) {
                int[] b = anchor(c, a[0] + x, a[1] + y);
                if (b[0] != a[0] || b[1] != a[1]) return new int[] {i, j, 1, 1};
            }
        return new int[] {a[0], a[1], cols, rows};
    }

    /** The bottom left of the group a cell falls in: its row's run cut into fours from the left, then its column's into threes. */
    static int[] anchor(Cells c, int i, int j) {
        int left = i;
        for (int t = 0; t < RUN && c.board(left - 1, j); t++) left--;
        int ai = left + (i - left) / COLS * COLS;
        int bottom = j;
        for (int t = 0; t < RUN && c.board(ai, bottom - 1); t++) bottom--;
        int aj = bottom + (j - bottom) / ROWS * ROWS;
        return new int[] {ai, aj};
    }
}
