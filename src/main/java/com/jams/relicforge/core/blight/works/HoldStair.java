package com.jams.relicforge.core.blight.works;

import java.util.ArrayList;
import java.util.List;

/**
 * The stair down a Hold's first shaft (rf233), round a pillar at the shaft's middle. Each step is a radial wedge of
 * stairs, a block lower than the last and edge-on to it, so it walks: eight steps a turn (seven blocks of headroom),
 * the pillar lit with a glyph every few blocks. The old stair turned 45 degrees a block with two cells a step, so its
 * diagonal steps were one block wide and only touched corner to corner.
 *
 * <p>rf330: each step block faces the way up round the shaft where it stands (its own tangent), not one way for the
 * whole wedge: the outer cells of the diagonal wedges faced sideways into their own step, so from the stair they read
 * as turned the wrong way round.
 */
public final class HoldStair {
    private HoldStair() {}

    /** The ring of cells round the pillar, walked in order going down (each edge-on to the next). */
    static final int[][] RING = {{1, 0}, {1, 1}, {0, 1}, {-1, 1}, {-1, 0}, {-1, -1}, {0, -1}, {1, -1}};
    /** The shaft's radius (as {@code Holds.shaft} carves it); every few blocks the pillar shows a glyph. */
    public static final double RADIUS = 2.5;
    public static final int GLYPH_EVERY = 3;

    /** LANDING (rf332, Jams): a step's outer corner with no step above it to rise to, laid as a bottom slab level with its tread. */
    public enum Kind { STEP, LANDING, PILLAR, GLYPH }

    /**
     * A block of the stair, relative to the shaft's middle; a step's {@code fx, fz} is the way up from it (the facing of
     * its stair block: round the shaft towards the step above, never towards one below).
     */
    public record Cell(int dx, int y, int dz, Kind kind, int fx, int fz) {}

    /** The stair from {@code top} (level with the Heart chamber's floor) down to {@code bottom}. */
    public static List<Cell> cells(int top, int bottom) {
        List<Cell> out = new ArrayList<>();
        for (int y = bottom; y <= top; y++) {
            out.add(new Cell(0, y, 0, (top - y) % GLYPH_EVERY == GLYPH_EVERY - 1 ? Kind.GLYPH : Kind.PILLAR, 0, 0));
            int k = Math.floorMod(top - y, RING.length);
            List<int[]> above = wedge(Math.floorMod(k - 1, RING.length));
            for (int[] c : wedge(k)) {
                int[] f = facing(c[0], c[1], above);
                boolean rises = false;
                for (int[] a : above) rises |= a[0] == c[0] + f[0] && a[1] == c[1] + f[1];
                out.add(new Cell(c[0], y, c[1], rises ? Kind.STEP : Kind.LANDING, f[0], f[1]));
            }
        }
        return out;
    }

    /**
     * The way up from a step cell: round the shaft against the way down (the tangent (dz, -dx)), along its stronger
     * axis; where both are as strong (a diagonal), towards whichever neighbour is part of the step above.
     */
    static int[] facing(int dx, int dz, List<int[]> above) {
        int tx = dz, tz = -dx;
        int[] alongX = {Integer.signum(tx), 0}, alongZ = {0, Integer.signum(tz)};
        if (Math.abs(tx) != Math.abs(tz)) return Math.abs(tx) > Math.abs(tz) ? alongX : alongZ;
        for (int[] a : above) if (a[0] == dx + alongX[0] && a[1] == dz) return alongX;
        return alongZ;
    }

    /** A step's cells: its ring cell and the cells of the shaft beyond it nearest its angle. */
    static List<int[]> wedge(int k) {
        List<int[]> out = new ArrayList<>();
        out.add(RING[k]);
        int r = (int) Math.ceil(RADIUS);
        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
                if (Math.max(Math.abs(dx), Math.abs(dz)) < 2 || Math.hypot(dx, dz) > RADIUS) continue;
                if (nearest(dx, dz) == k) out.add(new int[]{dx, dz});
            }
        }
        return out;
    }

    /** The ring cell whose angle is nearest (ties go to the edge cell, so corners don't take three). */
    static int nearest(int dx, int dz) {
        double a = Math.atan2(dz, dx);
        int best = 0;
        double bd = Double.MAX_VALUE;
        for (int i = 0; i < RING.length; i++) {
            double d = Math.abs(Math.IEEEremainder(a - Math.atan2(RING[i][1], RING[i][0]), Math.PI * 2));
            if (d < bd - 1e-9 || (Math.abs(d - bd) < 1e-9 && i % 2 == 0)) {
                bd = d;
                best = i;
            }
        }
        return best;
    }
}
