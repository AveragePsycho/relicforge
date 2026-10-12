package com.jams.relicforge.core.blight.annex;

/**
 * Where the Annex's regions lie (part 5, project file blight/blight-annex-design.md section 2.1, answer 55A). Every
 * Breach claims a fresh region of the one endless world, on its own cell of a grid: cell n's middle is the region's
 * landing, and the region reaches {@link #RADIUS} out from it. Cells are never reused, so a chunk that once belonged to
 * a closed region can never be drawn again as part of a new one; a closed region's files are deleted instead.
 */
public final class AnnexRegions {
    private AnnexRegions() {}

    /** Cell size: four region files wide, so a region (and its margin) never shares a file with another. */
    public static final int CELL = 2048;
    /** How far a region reaches from its landing; past it is the Ward. */
    public static final int RADIUS = 384;
    /** Cells per row of the grid (rows grow along +z without end). */
    public static final int ROW = 32;

    /** The middle (landing) of cell {@code n}, {x, z}. */
    public static int[] centre(int n) {
        if (n < 0) throw new IllegalArgumentException("cell " + n);
        int cx = n % ROW, cz = n / ROW;
        return new int[]{cx * CELL + CELL / 2, cz * CELL + CELL / 2};
    }

    /**
     * The azimuth (radians, from +x toward +z) of the caged light over cell {@code n}'s region: where its Masts point and
     * its conduits run. Read off the cell alone, so the client draws the sky's light where the server built toward it.
     */
    public static double heart(int n) {
        long h = n * 0x9E3779B97F4A7C15L;
        h ^= h >>> 29;
        h *= 0xBF58476D1CE4E5B9L;
        h ^= h >>> 32;
        return (h >>> 11) * 0x1.0p-53 * 2 * Math.PI;
    }

    /** The cell a block column is in, or -1 outside the grid. */
    public static int cell(int x, int z) {
        if (x < 0 || z < 0) return -1;
        int cx = x / CELL, cz = z / CELL;
        if (cx >= ROW) return -1;
        return cz * ROW + cx;
    }

    /** Whether a column is inside cell {@code n}'s region (its Ward included). */
    public static boolean inside(int n, int x, int z) {
        int[] c = centre(n);
        long dx = x - c[0], dz = z - c[1];
        return dx * dx + dz * dz <= (long) (RADIUS + 1) * (RADIUS + 1);
    }

    /**
     * The region files (r.X.Z.mca, 512 blocks a side) cell {@code n} may have written: {minX, minZ, maxX, maxZ}, the
     * whole cell (chunks past the Ward get made too, for view distance), all inside it, so deleting them touches no
     * other region.
     */
    public static int[] files(int n) {
        if (n < 0) throw new IllegalArgumentException("cell " + n);
        int per = CELL / 512, x0 = (n % ROW) * per, z0 = (n / ROW) * per;
        return new int[]{x0, z0, x0 + per - 1, z0 + per - 1};
    }
}
