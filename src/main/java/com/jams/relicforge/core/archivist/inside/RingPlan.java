package com.jams.relicforge.core.archivist.inside;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Ring one laid out (blight/archivist-inside-design.md, Jams I1-I14 all A): the band of the Archivist's outermost
 * blighted ring that players ride into, as blocks in the witness dimension. It runs along x and loops: {@link #LEN}
 * blocks round, so x and x + LEN are the same place (the generator repeats, the server moves anyone who crosses the
 * seam). Across it runs z, from -{@link #HALF} to +{@link #HALF}, walled at both edges. Six districts round six great
 * eyes, each entered through a bulkhead's iris door, with batteries, spawners (marrow nodes), Font wells, grafted
 * ground and a put-back pad for the way home.
 *
 * <p>Ring positions are {@code r} in 0..LEN; the sky's mesh measures the same ring as {@code f} 0..1 round
 * ({@code WitnessMesh}), {@link #meshF}. Pure and fixed, so the generator, the server and the tests all agree.
 */
public final class RingPlan {
    private RingPlan() {}

    /** Blocks round (WitnessMesh.INSIDE's 2,048), and across from the middle to a wall's inner face. */
    public static final int LEN = 2048, HALF = 96;
    /** The floor's top block, and how high the walls and bulkheads stand over it. */
    public static final int FLOOR = 64, WALL = 48, BULKHEAD = 40, WALL_THICK = 6;
    public static final int DISTRICTS = 6;
    /** Where district 0 begins: the seam (r = 0) then falls in open ground, in district 5. */
    public static final int OFFSET = 100;

    /** Each district's length (the last takes the remainder). */
    public static int start(int d) {
        return Math.floorMod(OFFSET + (int) Math.floor(d * (double) LEN / DISTRICTS), LEN);
    }

    /** Which district ring position {@code r} is in. */
    public static int district(double r) {
        double u = Math.floorMod((long) Math.floor(r) - OFFSET, LEN);
        return Math.min(DISTRICTS - 1, (int) Math.floor(u * DISTRICTS / LEN));
    }

    /** How far into its district {@code r} is. */
    public static int local(double r) {
        return Math.floorMod((int) Math.floor(r) - start(district(r)), LEN);
    }

    /** The district's heart, where its great eye is. */
    public static int heart(int d) {
        return wrap(start(d) + EYE_AT);
    }

    /** {@code r} as the sky's mesh measures round the ring, 0..1, district d's great eye at (d + 0.5) / 6. */
    public static float meshF(double r) {
        double u = Math.floorMod((long) Math.floor(r) - OFFSET, LEN) + (r - Math.floor(r));
        return (float) (u / LEN);
    }

    public static int wrap(int r) {
        return Math.floorMod(r, LEN);
    }

    /** The shortest way from a to b round the ring, signed. */
    public static int toward(int a, int b) {
        int d = Math.floorMod(b - a, LEN);
        return d > LEN / 2 ? d - LEN : d;
    }

    // ---- what's in a district (local position along it, z across) -------------------------------------------------

    /** The bulkhead's thickness at the district's start, its iris door's radius (centred on z 0, its foot on the floor). */
    public static final int BULKHEAD_THICK = 3, DOOR_R = 6;
    /** The great eye's socket: at this far along, z 0, this radius. */
    public static final int EYE_AT = 170, SOCKET_R = 12;
    /** A battery's footprint radius, a spawner's, a well's, a put-back pad's. */
    public static final int BATTERY_R = 2, SPAWNER_R = 3, WELL_R = 4, PAD_R = 5;

    /** Local positions {along, z} of each district's batteries, spawners, wells, graft slots and put-back pad. */
    public static final int[][] BATTERIES = {{80, -50}, {205, 58}, {290, -38}};
    public static final int[][] SPAWNERS = {{120, 48}, {262, 22}};
    public static final int[][] WELLS = {{48, 34}, {200, -60}};
    public static final int[][] GRAFTS = {{40, -62}, {130, -20}, {300, 58}, {222, -28}};
    public static final int[] PAD = {22, 72};
    /** The district's local band left clear for the seam (r = 0 falls inside district 5's). */
    static final int SEAM_LO = 210, SEAM_HI = 270;

    public enum Kind { DOOR, SOCKET, BATTERY, SPAWNER, WELL, PAD }

    /** One thing in the ring: what it is, its district, its index among its kind there, and where (ring r, z). */
    public record Feature(Kind kind, int district, int index, int r, int z, int radius) {
        /** A number unique round the ring, for saving and syncing. */
        public int id() {
            return district * 32 + kind.ordinal() * 4 + index;
        }
    }

    private static final List<Feature> FEATURES = build();

    private static List<Feature> build() {
        List<Feature> out = new ArrayList<>();
        for (int d = 0; d < DISTRICTS; d++) {
            int s = start(d);
            out.add(new Feature(Kind.DOOR, d, 0, wrap(s + 1), 0, DOOR_R));
            out.add(new Feature(Kind.SOCKET, d, 0, wrap(s + EYE_AT), 0, SOCKET_R));
            for (int i = 0; i < BATTERIES.length; i++) out.add(new Feature(Kind.BATTERY, d, i, wrap(s + BATTERIES[i][0]), BATTERIES[i][1], BATTERY_R));
            for (int i = 0; i < SPAWNERS.length; i++) out.add(new Feature(Kind.SPAWNER, d, i, wrap(s + SPAWNERS[i][0]), SPAWNERS[i][1], SPAWNER_R));
            for (int i = 0; i < WELLS.length; i++) out.add(new Feature(Kind.WELL, d, i, wrap(s + WELLS[i][0]), WELLS[i][1], WELL_R));
            out.add(new Feature(Kind.PAD, d, 0, wrap(s + PAD[0]), PAD[1], PAD_R));
        }
        return Collections.unmodifiableList(out);
    }

    public static List<Feature> features() {
        return FEATURES;
    }

    public static List<Feature> features(Kind kind) {
        List<Feature> out = new ArrayList<>();
        for (Feature f : FEATURES) if (f.kind == kind) out.add(f);
        return out;
    }

    public static Feature feature(Kind kind, int district, int index) {
        for (Feature f : FEATURES) if (f.kind == kind && f.district == district && f.index == index) return f;
        return null;
    }

    public static Feature byId(int id) {
        for (Feature f : FEATURES) if (f.id() == id) return f;
        return null;
    }

    /** The feature a block at (r, z) belongs to, within {@code slack} of its footprint; null if none. */
    public static Feature at(double r, double z, double slack) {
        Feature best = null;
        double bestD = Double.MAX_VALUE;
        for (Feature f : FEATURES) {
            double dr = toward(f.r, (int) Math.floor(r)) + (r - Math.floor(r)) - 0.5, dz = z - f.z - 0.5;
            double d;
            if (f.kind == Kind.DOOR) {
                // a door is a disc standing across the band: near it along r, round its middle across
                d = Math.abs(dr) <= BULKHEAD_THICK + slack ? Math.max(0, Math.abs(dz) - f.radius) : Double.MAX_VALUE;
            } else {
                d = Math.max(0, Math.hypot(dr, dz) - f.radius);
            }
            if (d <= slack && d < bestD) {
                bestD = d;
                best = f;
            }
        }
        return best;
    }

    /** Graft slots round the ring {r, z}, in the order taken ground fills them. */
    public static List<int[]> graftSlots() {
        List<int[]> out = new ArrayList<>();
        for (int[] g : GRAFTS) for (int d = 0; d < DISTRICTS; d++) out.add(new int[] {wrap(start(d) + g[0]), g[1]});
        return out;
    }

    /** Clear of the seam: nothing that matters lies within the seam's band, so the world on both sides of it is the plan's alone. */
    public static boolean nearSeam(int r, int reach) {
        int d = Math.abs(toward(0, r));
        return d < reach;
    }

    // ---- the ground ------------------------------------------------------------------------------------------------

    /** The floor's height over {@link #FLOOR} at (r, z): low folds in the tissue running across, repeating round the ring. */
    public static int fold(int r, int z) {
        r = wrap(r);
        // whole cycles round the ring, so the fold meets itself at the seam
        double a = Math.PI * 2 * r / LEN;
        double f = Math.sin(a * 117 + Math.sin(z * 0.05) * 1.5) * 0.5 + 0.5;
        return f > 0.82 ? 1 : 0;
    }

    /** The Blight's veins in the floor: a warped grid of lit lines. */
    public static boolean vein(int r, int z) {
        r = wrap(r);
        double a = Math.PI * 2 * r / LEN;
        // 120 whole cells round the ring, so the grid meets itself at the seam
        double u = r * (120.0 / LEN) + 0.8 * Math.sin(z * 0.07), v = z / 17.0 + 0.8 * Math.sin(a * 122);
        double lu = Math.abs(u - Math.round(u)), lv = Math.abs(v - Math.round(v));
        return Math.min(lu, lv) < 0.045;
    }

    /** A crust of chitin on the floor here (blotches, repeating round the ring). */
    public static boolean crust(int r, int z) {
        r = wrap(r);
        return hash(r / 8, Math.floorDiv(z, 8), 24) > 0.8 && hash(r / 4, Math.floorDiv(z, 4), 25) > 0.35;
    }

    /** 0..1 from two ints and a seed (the sky's hash). */
    public static float hash(int x, int z, int seed) {
        long h = (x * 374761393L + z * 668265263L + seed * 2147483647L) & 0xFFFFFFFFL;
        h = ((h ^ (h >> 13)) * 1274126177L) & 0xFFFFFFFFL;
        return ((h ^ (h >> 16)) & 0xFFFF) / 65535f;
    }
}
