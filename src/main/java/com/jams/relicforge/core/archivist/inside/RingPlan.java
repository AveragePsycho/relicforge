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
    /**
     * Each district's rift (blight/archivist-inside-design.md I9A: light bridges over the rifts in the band): a gash
     * right across the floor from {@code RIFT_AT} for {@code RIFT_LEN} along, open to the dark below. Its light bridge
     * stands while the battery on either side of it is lit (batteries 0 and 1), {@code BRIDGE_HALF} either side of the
     * middle.
     */
    public static final int RIFT_AT = 92, RIFT_LEN = 12, BRIDGE_HALF = 3;

    /** Whether local position {@code l} along a district is in its rift. */
    public static boolean inRift(int l) {
        return l >= RIFT_AT && l < RIFT_AT + RIFT_LEN;
    }

    /** Whether {@code z} is on a rift's bridge. */
    public static boolean onBridge(int z) {
        return z >= -BRIDGE_HALF && z < BRIDGE_HALF;
    }

    /** Ring position of district d's rift's first block. */
    public static int rift(int d) {
        return wrap(start(d) + RIFT_AT);
    }

    /** The district's local band left clear for the seam (r = 0 falls inside district 5's). */
    static final int SEAM_LO = 210, SEAM_HI = 270;

    /** INDEX: ring two's index stones (ring one has none). */
    public enum Kind { DOOR, SOCKET, BATTERY, SPAWNER, WELL, PAD, INDEX }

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

    /** The feature at ring position (r, z) (a block's middle is its index + 0.5), within {@code slack} of its footprint; null if none. */
    public static Feature at(double r, double z, double slack) {
        Feature best = null;
        double bestD = Double.MAX_VALUE;
        for (Feature f : FEATURES) {
            // from the feature's middle (a block's middle is at its index + 0.5)
            double dr = toward(f.r, (int) Math.floor(r)) + (r - Math.floor(r)), dz = z - f.z;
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
        return SLOTS;
    }

    private static final List<int[]> SLOTS = slots();

    private static List<int[]> slots() {
        List<int[]> out = new ArrayList<>();
        for (int[] g : GRAFTS) for (int d = 0; d < DISTRICTS; d++) out.add(new int[] {wrap(start(d) + g[0]), g[1]});
        return Collections.unmodifiableList(out);
    }

    /** Clear of the seam: nothing that matters lies within the seam's band, so the world on both sides of it is the plan's alone. */
    public static boolean nearSeam(int r, int reach) {
        int d = Math.abs(toward(0, r));
        return d < reach;
    }

    // ---- the ground ------------------------------------------------------------------------------------------------

    /** The tissue's slow swirl, -1..1 (whole cycles round the ring, so it meets itself at the seam): the mesh's floor pattern. */
    public static double swirl(int r, int z) {
        r = wrap(r);
        double a = Math.PI * 2 * r / LEN;
        return Math.sin(a * 41 + 1.7 * Math.sin(z / 13.0)) * Math.sin(z / 9.0 + 1.3 * Math.sin(a * 29));
    }

    /** The floor's height over {@link #FLOOR} at (r, z): a low ridge of tissue round each pale swirl. */
    public static int fold(int r, int z) {
        double sw = swirl(r, z);
        return sw > 0.2 && sw < 0.36 ? 1 : 0;
    }

    /** The Blight's veins in the floor: a gently warped grid of lines about 34 blocks apart, as the mesh draws them. */
    public static boolean vein(int r, int z) {
        r = wrap(r);
        double a = Math.PI * 2 * r / LEN;
        // 60 whole cells round the ring, so the grid meets itself at the seam
        double cells = 60, size = LEN / cells;
        double u = (r + 0.5) / size + 0.22 * Math.sin((z + 0.5) / 15.0), v = (z + 0.5) / size + 0.22 * Math.sin(a * 23);
        double lu = Math.abs(u - Math.round(u)) * size, lv = Math.abs(v - Math.round(v)) * size;
        return Math.min(lu, lv) < 0.62;
    }

    /** The Blight's crust on the floor here (on the swirl's crests, edges broken up a little). */
    public static boolean crust(int r, int z) {
        return swirl(r, z) + 0.1 * (hash(wrap(r), z, 24) - 0.5) > 0.55;
    }

    /** 0..1 from two ints and a seed (the sky's hash). */
    public static float hash(int x, int z, int seed) {
        long h = (x * 374761393L + z * 668265263L + seed * 2147483647L) & 0xFFFFFFFFL;
        h = ((h ^ (h >> 13)) * 1274126177L) & 0xFFFFFFFFL;
        return ((h ^ (h >> 16)) & 0xFFFF) / 65535f;
    }
}
