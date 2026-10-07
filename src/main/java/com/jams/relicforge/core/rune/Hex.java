package com.jams.relicforge.core.rune;

/**
 * A dot of the slate's lattice (rf85), in axial coordinates: q across, r down-right. Neighbours lie
 * in the six {@link #DIRS}, numbered counter-clockwise from east, so a turn between two steps is the
 * difference of their numbers.
 */
public record Hex(int q, int r) {
    /** East, north-east, north-west, west, south-west, south-east (screen y grows downward). */
    public static final int[][] DIRS = {{1, 0}, {1, -1}, {0, -1}, {-1, 0}, {-1, 1}, {0, 1}};

    public Hex step(int dir) {
        int[] d = DIRS[Math.floorMod(dir, 6)];
        return new Hex(q + d[0], r + d[1]);
    }

    /** The direction from here to a neighbour, or -1 if {@code o} isn't one. */
    public int dirTo(Hex o) {
        for (int i = 0; i < 6; i++) if (q + DIRS[i][0] == o.q && r + DIRS[i][1] == o.r) return i;
        return -1;
    }

    /** Where it sits on a page, one lattice step being {@code spacing}: x, y. */
    public double[] screen(double spacing) {
        return new double[] {spacing * (q + r / 2.0), spacing * r * Math.sqrt(3) / 2};
    }

    /** The dot nearest a page position (the inverse of {@link #screen}). */
    public static Hex nearest(double x, double y, double spacing) {
        double r = y / (spacing * Math.sqrt(3) / 2), q = x / spacing - r / 2;
        // Cube rounding.
        double s = -q - r;
        long rq = Math.round(q), rr = Math.round(r), rs = Math.round(s);
        double dq = Math.abs(rq - q), dr = Math.abs(rr - r), ds = Math.abs(rs - s);
        if (dq > dr && dq > ds) rq = -rr - rs;
        else if (dr > ds) rr = -rq - rs;
        return new Hex((int) rq, (int) rr);
    }
}
