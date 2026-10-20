package com.jams.relicforge.core.archivist.inside;

import com.jams.relicforge.core.archivist.inside.layout.DistrictLayout;
import com.jams.relicforge.core.archivist.inside.layout.DistrictLayout.Spot;
import com.jams.relicforge.core.archivist.inside.layout.DistrictLayout.Thing;
import com.jams.relicforge.core.archivist.inside.layout.RingLayouts;
import com.jams.relicforge.core.archivist.inside.layout.RingOneLayout;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Ring one laid out (blight/archivist-inside-design.md, Jams I1-I14 all A): the band of the Archivist's outermost
 * blighted ring that players ride into, as blocks in the witness dimension. It runs along x and loops: {@link #LEN}
 * blocks round, so x and x + LEN are the same place (the generator repeats, the server moves anyone who crosses the
 * seam). Across it runs z, from -{@link #HALF} to +{@link #HALF}, walled at both edges. Six districts round six great
 * eyes, each entered through a bulkhead's iris door, with batteries, spawners (marrow nodes), Font wells, grafted
 * ground and a put-back pad for the way home. Where each stands, and the obstacles between, are the district's seeded
 * layout ({@link RingOneLayout}, rolled from the world's seed); {@link FleshPlan} reads the obstacles block by block.
 *
 * <p>Ring positions are {@code r} in 0..LEN; the sky's mesh measures the same ring as {@code f} 0..1 round
 * ({@code WitnessMesh}), {@link #meshF}. Pure for a given world seed, so the generator, the server, the client and the
 * tests all agree.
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

    /** Which district ring position {@code r} is in (the same edges as {@link #start}). */
    public static int district(double r) {
        int u = Math.floorMod((int) Math.floor(r) - OFFSET, LEN);
        int d = Math.min(DISTRICTS - 1, (int) ((long) u * DISTRICTS / LEN));
        if (d < DISTRICTS - 1 && u >= edge(d + 1)) d++;
        if (d > 0 && u < edge(d)) d--;
        return d;
    }

    /** District d's first block, counted from {@link #OFFSET}. */
    private static int edge(int d) {
        return (int) Math.floor(d * (double) LEN / DISTRICTS);
    }

    /** District d's length along the ring. */
    public static int len(int d) {
        return Math.floorMod(start((d + 1) % DISTRICTS) - start(d), LEN);
    }

    /** How far into its district {@code r} is. */
    public static int local(double r) {
        return Math.floorMod((int) Math.floor(r) - start(district(r)), LEN);
    }

    /** The district's heart, where its great eye is (its eye's chamber closes off the district, G2A). */
    public static int heart(int d) {
        return wrap(start(d) + eyeAt(d));
    }

    /** How far along district d its great eye is. */
    public static int eyeAt(int d) {
        return len(d) - RingOneLayout.EYE_BACK;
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
    /** The great eye's socket radius (it stands {@link #eyeAt} along, z 0). */
    public static final int SOCKET_R = 12;
    /** A battery's footprint radius, a spawner's, a well's, a put-back pad's. */
    public static final int BATTERY_R = 2, SPAWNER_R = 3, WELL_R = 4, PAD_R = 5;
    /** Each district's batteries, spawners (marrow nodes), Font wells and graft slots; where they stand is its layout's. */
    public static final int BATTERY_COUNT = 3, SPAWNER_COUNT = 2, WELL_COUNT = 2, GRAFT_COUNT = 4;

    /** District d's seeded layout in this world (blight/archivist-inside-design.md G1A-G3A): where everything stands. */
    public static DistrictLayout layout(int d) {
        return RingLayouts.current(1, d);
    }

    /** INDEX: ring two's index stones (ring one has none). */
    public enum Kind { DOOR, SOCKET, BATTERY, SPAWNER, WELL, PAD, INDEX }

    /** One thing in the ring: what it is, its district, its index among its kind there, and where (ring r, z). */
    public record Feature(Kind kind, int district, int index, int r, int z, int radius) {
        /** A number unique round the ring, for saving and syncing. */
        public int id() {
            return district * 32 + kind.ordinal() * 4 + index;
        }
    }

    /** The features and graft slots of this world's layouts, rebuilt when the world's seed changes. */
    private record Built(long seed, List<Feature> features, List<int[]> slots) {}

    private static volatile Built built;

    private static Built built() {
        long seed = RingLayouts.seed();
        Built b = built;
        if (b == null || b.seed != seed) {
            b = build(seed);
            built = b;
        }
        return b;
    }

    /** Each district's organs from its layout's sockets, in the order they always came (so ids are kept). */
    private static Built build(long seed) {
        List<Feature> out = new ArrayList<>();
        DistrictLayout[] ls = new DistrictLayout[DISTRICTS];
        for (int d = 0; d < DISTRICTS; d++) {
            DistrictLayout L = ls[d] = seed == RingLayouts.seed() ? RingLayouts.current(1, d) : RingLayouts.of(seed, 1, d);
            int s = start(d);
            out.add(new Feature(Kind.DOOR, d, 0, wrap(s + 1), 0, DOOR_R));
            Spot eye = L.spot(Thing.EYE, 0);
            out.add(new Feature(Kind.SOCKET, d, 0, wrap(s + eye.l()), eye.z(), SOCKET_R));
            add(out, L, Thing.BATTERY, BATTERY_COUNT, d, s);
            add(out, L, Thing.SPAWNER, SPAWNER_COUNT, d, s);
            add(out, L, Thing.WELL, WELL_COUNT, d, s);
            add(out, L, Thing.PAD, 1, d, s);
        }
        List<int[]> slots = new ArrayList<>();
        for (int i = 0; i < GRAFT_COUNT; i++) {
            for (int d = 0; d < DISTRICTS; d++) {
                Spot g = ls[d].spot(Thing.GRAFT, i);
                slots.add(new int[] {wrap(start(d) + g.l()), g.z()});
            }
        }
        return new Built(seed, Collections.unmodifiableList(out), Collections.unmodifiableList(slots));
    }

    private static void add(List<Feature> out, DistrictLayout L, Thing t, int n, int d, int s) {
        for (int i = 0; i < n; i++) {
            Spot p = L.spot(t, i);
            out.add(new Feature(t.kind, d, i, wrap(s + p.l()), p.z(), p.radius()));
        }
    }

    public static List<Feature> features() {
        return built().features;
    }

    public static List<Feature> features(Kind kind) {
        List<Feature> out = new ArrayList<>();
        for (Feature f : features()) if (f.kind == kind) out.add(f);
        return out;
    }

    public static Feature feature(Kind kind, int district, int index) {
        for (Feature f : features()) if (f.kind == kind && f.district == district && f.index == index) return f;
        return null;
    }

    public static Feature byId(int id) {
        for (Feature f : features()) if (f.id() == id) return f;
        return null;
    }

    /** The feature at ring position (r, z) (a block's middle is its index + 0.5), within {@code slack} of its footprint; null if none. */
    public static Feature at(double r, double z, double slack) {
        Feature best = null;
        double bestD = Double.MAX_VALUE;
        for (Feature f : features()) {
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

    /** Graft slots round the ring {r, z}, in the order taken ground fills them: every district's first, then its second... */
    public static List<int[]> graftSlots() {
        return built().slots;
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

    /** The vein grid's cells: 60 whole cells round the ring, so the grid meets itself at the seam. */
    private static final double VEIN_CELLS = 60, VEIN_SIZE = LEN / VEIN_CELLS, VEIN_WOBBLE = 0.22;

    /**
     * The Blight's veins in the floor: a gently warped grid of lines about 34 blocks apart, as the mesh draws them. Each
     * line is exactly one block wide and 4-connected: a line across the band (z as a function of r) fills, in each column,
     * the run from its row there to its row in the next column, so where it steps the two runs share a block and the tubes
     * join side to side, never only at a corner; the lines along the ring likewise with r and z swapped. Where two lines
     * cross and a block of one only touches a block of the other at a corner, the block between them on the later column
     * is filled too.
     */
    public static boolean vein(int r, int z) {
        r = wrap(r);
        if (veinLine(r, z)) return true;
        // a corner-only touch between columns r - 1 and r: the left block beside this one, and the block above or below
        // it on this column, with the other block they share empty
        if (!veinLine(r - 1, z)) return false;
        for (int dz = -1; dz <= 1; dz += 2) {
            if (veinLine(r, z + dz) && !veinLine(r - 1, z + dz)) return true;
        }
        return false;
    }

    private static boolean veinLine(int r, int z) {
        r = wrap(r);
        return veinAcross(r, z) || veinAlong(r, z);
    }

    /** Line k across the band (v = k) in column r: the row it crosses. */
    private static int veinRow(int r, int k) {
        double a = Math.PI * 2 * r / LEN;
        return (int) Math.round((k - VEIN_WOBBLE * Math.sin(a * 23)) * VEIN_SIZE - 0.5);
    }

    /** Line k along the ring (u = k) in row z: the column it crosses (unwrapped). */
    private static int veinColumn(int z, int k) {
        return (int) Math.round((k - VEIN_WOBBLE * Math.sin((z + 0.5) / 15.0)) * VEIN_SIZE - 0.5);
    }

    private static boolean veinAcross(int r, int z) {
        int k0 = (int) Math.floor((z + 0.5) / VEIN_SIZE);
        for (int k = k0 - 1; k <= k0 + 2; k++) {
            // the row's sine is whole cycles round the ring, so r + 1 past the seam is r 0's row
            int a = veinRow(r, k), b = veinRow(r + 1, k);
            if (z >= Math.min(a, b) && z <= Math.max(a, b)) return true;
        }
        return false;
    }

    private static boolean veinAlong(int r, int z) {
        // the columns run unwrapped (line 0 can sit a little below 0, line 60 is line 0 again): try r a ring either way too
        for (int rr = r - LEN; rr <= r + LEN; rr += LEN) {
            int k0 = (int) Math.floor((rr + 0.5) / VEIN_SIZE);
            for (int k = k0 - 1; k <= k0 + 2; k++) {
                int a = veinColumn(z, k), b = veinColumn(z + 1, k);
                if (rr >= Math.min(a, b) && rr <= Math.max(a, b)) return true;
            }
        }
        return false;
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
