package com.jams.relicforge.core.archivist.inside;

/**
 * The ring worlds laid side by side in the witness dimension: ring one's band round z 0 ({@link RingPlan}), ring two's
 * round {@link #TWO_Z}, far enough off that neither is ever drawn from the other. Each loops along x by its own length
 * (the sky's mesh measures ring two at 1,514 blocks round, 88 wide). Ring two's own layout waits on Jams's answers to
 * R1-R8 (blight/archivist-inside-design.md); until then it is a plain band of tissue between its walls.
 */
public final class Bands {
    private Bands() {}

    /** Ring two's middle across, its length round, and from its middle to a wall's inner face. */
    public static final int TWO_Z = 1024, TWO_LEN = 1512, TWO_HALF = 44;
    /** Where ring two's district 0 begins (its seam falls in open ground). */
    public static final int TWO_OFFSET = 60;

    /** Which ring the column at {@code z} belongs to: 1, 2, or 0 for neither. */
    public static int ring(double z) {
        if (Math.abs(z + 0.5) <= RingPlan.HALF + RingPlan.WALL_THICK + 1) return 1;
        if (Math.abs(z - TWO_Z + 0.5) <= TWO_HALF + RingPlan.WALL_THICK + 1) return 2;
        return 0;
    }

    /** A ring's length round. */
    public static int len(int ring) {
        return ring == 2 ? TWO_LEN : RingPlan.LEN;
    }

    /** A ring's middle across. */
    public static int middle(int ring) {
        return ring == 2 ? TWO_Z : 0;
    }

    /** From a ring's middle to a wall's inner face. */
    public static int half(int ring) {
        return ring == 2 ? TWO_HALF : RingPlan.HALF;
    }

    /** The ring as the sky's mesh numbers it: ring one is mesh ring 2, ring two 1, ring three 0. */
    public static int meshRing(int ring) {
        return 3 - Math.max(1, Math.min(3, ring));
    }

    /** {@code x} on ring {@code ring} as the mesh measures round it, 0..1. */
    public static float meshF(int ring, double x) {
        if (ring != 2) return RingPlan.meshF(x);
        double u = Math.floorMod((long) Math.floor(x) - TWO_OFFSET, TWO_LEN) + (x - Math.floor(x));
        return (float) (u / TWO_LEN);
    }

    /** Ring two's column at (x, z): until its layout is settled, tissue floor between gold walls, barriers past them. */
    static void two(int x, int z, int minY, int maxY, InsidePlan.Sink s) {
        int zl = z - TWO_Z, u = InsidePlan.across(zl);
        int lo = Math.max(minY, InsidePlan.BASE), hi = maxY - 1;
        int r = Math.floorMod(x, TWO_LEN);
        if (u > TWO_HALF + RingPlan.WALL_THICK) return;
        if (u == TWO_HALF + RingPlan.WALL_THICK) {
            for (int y = lo; y <= hi; y++) s.put(x, y, z, InsidePlan.Fill.BARRIER, 0);
            return;
        }
        int topY = RingPlan.FLOOR + RingPlan.WALL;
        if (u >= TWO_HALF) {
            for (int y = lo; y <= Math.min(hi, topY); y++) {
                InsidePlan.Fill f = y <= RingPlan.FLOOR || u > TWO_HALF ? InsidePlan.Fill.TISSUE_DEEP
                        : y == topY ? InsidePlan.Fill.PLATE_DARK : r % 16 == 0 ? InsidePlan.Fill.PLATE_RIB : InsidePlan.Fill.PLATE;
                s.put(x, y, z, f, 0);
            }
            return;
        }
        for (int y = lo; y <= Math.min(hi, RingPlan.FLOOR); y++) {
            if (y < RingPlan.FLOOR) s.put(x, y, z, InsidePlan.Fill.TISSUE_DEEP, 0);
            else s.put(x, y, z, r % 36 == 0 || Math.floorMod(zl, 36) == 0 ? InsidePlan.Fill.VEIN : InsidePlan.Fill.TISSUE, 0);
        }
    }
}
