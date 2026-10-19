package com.jams.relicforge.core.archivist.inside;

/**
 * The ring worlds laid side by side in the witness dimension: ring one's band round z 0 ({@link RingPlan}), ring two's
 * round {@link #TWO_Z}, far enough off that neither is ever drawn from the other. Each loops along x by its own length
 * (the sky's mesh measures ring two at 1,514 blocks round, 88 wide, ring three at 980 and 64). Ring two is the Stacks
 * ({@link StacksPlan}); ring three is a plain band until its layout is chosen (T1-T8).
 */
public final class Bands {
    private Bands() {}

    /** Ring two's middle across, its length round, and from its middle to a wall's inner face. */
    public static final int TWO_Z = 1024, TWO_LEN = 1512, TWO_HALF = 44;
    /** Where ring two's district 0 begins (its seam falls in open ground). */
    public static final int TWO_OFFSET = 60;
    /** Ring three's middle across, its length round, from its middle to a wall's inner face, and where its district 0 begins. */
    public static final int THREE_Z = 2048, THREE_LEN = 980, THREE_HALF = 32, THREE_OFFSET = 40;

    /** Which ring the column at {@code z} belongs to: 1, 2, 3, or 0 for none. */
    public static int ring(double z) {
        if (Math.abs(z + 0.5) <= RingPlan.HALF + RingPlan.WALL_THICK + 1) return 1;
        if (Math.abs(z - TWO_Z + 0.5) <= TWO_HALF + RingPlan.WALL_THICK + 1) return 2;
        if (Math.abs(z - THREE_Z + 0.5) <= THREE_HALF + RingPlan.WALL_THICK + 1) return 3;
        return 0;
    }

    /** A ring's length round. */
    public static int len(int ring) {
        return ring == 3 ? THREE_LEN : ring == 2 ? TWO_LEN : RingPlan.LEN;
    }

    /** A ring's middle across. */
    public static int middle(int ring) {
        return ring == 3 ? THREE_Z : ring == 2 ? TWO_Z : 0;
    }

    /** From a ring's middle to a wall's inner face. */
    public static int half(int ring) {
        return ring == 3 ? THREE_HALF : ring == 2 ? TWO_HALF : RingPlan.HALF;
    }

    /** Where a ring's district 0 begins. */
    public static int offset(int ring) {
        return ring == 3 ? THREE_OFFSET : ring == 2 ? TWO_OFFSET : 0;
    }

    /** The ring as the sky's mesh numbers it: ring one is mesh ring 2, ring two 1, ring three 0. */
    public static int meshRing(int ring) {
        return 3 - Math.max(1, Math.min(3, ring));
    }

    /** {@code x} on ring {@code ring} as the mesh measures round it, 0..1. */
    public static float meshF(int ring, double x) {
        if (ring != 2 && ring != 3) return RingPlan.meshF(x);
        int len = len(ring);
        double u = Math.floorMod((long) Math.floor(x) - offset(ring), len) + (x - Math.floor(x));
        return (float) (u / len);
    }

    /**
     * Ring three's column at (x, z), plain until its layout is chosen: a written floor over the deep tissue, plate walls
     * with lamps, the barrier past them, and a bulkhead line where each of six districts begins.
     */
    static void three(int x, int z, int minY, int maxY, InsidePlan.Sink s) {
        int zl = z - THREE_Z, u = InsidePlan.across(zl);
        int lo = Math.max(minY, InsidePlan.BASE), hi = maxY - 1, F = RingPlan.FLOOR;
        if (u > THREE_HALF + RingPlan.WALL_THICK) return;
        if (u == THREE_HALF + RingPlan.WALL_THICK) {
            for (int y = lo; y <= hi; y++) s.put(x, y, z, InsidePlan.Fill.BARRIER, 0);
            return;
        }
        if (u >= THREE_HALF) {
            for (int y = lo; y <= Math.min(hi, F + RingPlan.WALL); y++) {
                boolean lamp = u == THREE_HALF && y == F + 6 && Math.floorMod(x, 16) == 0;
                s.put(x, y, z, lamp ? InsidePlan.Fill.LAMP : y == F + RingPlan.WALL ? InsidePlan.Fill.PLATE_DARK : InsidePlan.Fill.PLATE, 0);
            }
            for (int y = Math.max(lo, F + RingPlan.WALL + 1); y <= hi; y++) s.put(x, y, z, InsidePlan.Fill.BARRIER, 0);
            return;
        }
        for (int y = lo; y <= Math.min(hi, F - 1); y++) s.put(x, y, z, InsidePlan.Fill.TISSUE_DEEP, 0);
        int l = Math.floorMod(x - THREE_OFFSET, THREE_LEN) % (THREE_LEN / 6);
        // lines of writing across the floor, and a dark rule where each district begins
        InsidePlan.Fill f = l < 2 ? InsidePlan.Fill.PLATE_DARK : Math.floorMod(x, 5) == 0 && (u * 7 + x / 5 * 3) % 11 < 7 ? InsidePlan.Fill.INK : InsidePlan.Fill.VELLUM;
        if (F >= lo && F <= hi) s.put(x, F, z, f, 0);
    }

    /** Ring two's column at (x, z): the Stacks ({@link StacksPlan}). */
    static void two(int x, int z, int minY, int maxY, StacksPlan.View v, InsidePlan.Sink s) {
        StacksPlan.column(x, z, minY, maxY, v, s);
    }
}
