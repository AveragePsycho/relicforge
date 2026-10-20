package com.jams.relicforge.core.archivist.inside;

import com.jams.relicforge.core.archivist.inside.layout.DistrictLayout;
import com.jams.relicforge.core.archivist.inside.layout.DistrictLayout.Obstacle;
import com.jams.relicforge.core.archivist.inside.layout.DistrictLayout.Spot;
import com.jams.relicforge.core.archivist.inside.layout.DistrictLayout.Thing;
import com.jams.relicforge.core.archivist.inside.layout.Ground;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Ring one's obstacles (blight/archivist-inside-design.md G3A, the flesh ring), read block by block from each district's
 * seeded layout ({@link RingPlan#layout}) for the generator, the server and the client, with the numbers that make them
 * play:
 * <ul>
 *   <li>tissue masses (the fork's spine and baffles, canal banks, the eye's chamber) stand {@link #MASS} high, barred above;</li>
 *   <li>sphincter gates in their walls open and shut on the Heart's beat ({@link #gatesOpen}, the rings' clock);</li>
 *   <li>crust walls take {@link #CRUST} share of poured Font each, then stay burnt through until the fight resets;</li>
 *   <li>vein canals carry whoever stands in them along the ring, or hold them back ({@link #current}, {@link #CANAL_PUSH});</li>
 *   <li>cysts burst into blighted cells when someone passes within {@link #CYST_REACH}, and grow back after {@link #CYST_REGROW};</li>
 *   <li>scar pits sink {@link #PIT_DEPTH} with rough sides: here and there their edge steps up a block at a time;</li>
 *   <li>a rift, where a district rolled one, open to the dark, its light bridge standing while a battery either side is lit.</li>
 * </ul>
 * Pure; each district's lookups are built once from its layout (any thread) and kept while the world's seed stands.
 */
public final class FleshPlan {
    private FleshPlan() {}

    /** How high a tissue mass stands over the floor (barriers above it, to the walls' height). */
    public static final int MASS = 12;
    /** A sphincter gate's way through: this high under its lintel, its leaf the two middle layers of its wall. */
    public static final int GATE_H = 7;
    /** The Heart's beat on the rings' clock: the gates stand open the first {@link #BEAT_OPEN} ticks of every {@link #BEAT}. */
    public static final int BEAT = 100, BEAT_OPEN = 40;
    /** What a shutting gate does to whoever it catches in its leaf (they're thrust out to the nearer side). */
    public static final float GATE_PINCH = 3;
    /** Share of Font a crust wall takes before it burns through. */
    public static final double CRUST = 0.2;
    /** A crust wall's ragged height: this, up to three more. */
    public static final int CRUST_LOW = 4;
    /** A canal's push along the ring a tick (blocks a tick, added to whoever stands in it). */
    public static final double CANAL_PUSH = 0.045;
    /** How deep a scar pit sinks. */
    public static final int PIT_DEPTH = 4;
    /** How near (blocks, across the floor) a cyst bursts, how long it takes to grow back, and the cells it lets out. */
    public static final double CYST_REACH = 2.5;
    public static final int CYST_REGROW = 20 * 90, CYST_CELLS = 2, CYST_BIG = 24;
    /** Room kept per district for crust walls (two a crust segment at most) and cysts (each indexed in a byte map). */
    public static final int MAX_WALLS = 12, MAX_CYSTS = 120;

    /** Whether the sphincter gates stand open at tick {@code t} of the rings' clock. */
    public static boolean gatesOpen(long t) {
        return Math.floorMod(t, (long) BEAT) < BEAT_OPEN;
    }

    /** A box of a district, l0..l1 by z0..z1 (half open), local to it. */
    public record Box(int l0, int z0, int l1, int z1) {
        public boolean has(int l, int z) {
            return l >= l0 && l < l1 && z >= z0 && z < z1;
        }

        public double midL() {
            return (l0 + l1) / 2.0;
        }

        public double midZ() {
            return (z0 + z1) / 2.0;
        }
    }

    /** One district's obstacles as lookups. */
    public static final class District {
        public final DistrictLayout layout;
        public final int len, half;
        /** Per block: crust wall, gate (a negative value for its rim in the wall beside it), cyst, each index + 1 (0 none). */
        private final byte[] crust, gate, cyst;
        /** Per block of a scar pit: how far its floor lies under {@link RingPlan#FLOOR} (0..{@link #PIT_DEPTH}; a rough edge comes up flush). */
        private final byte[] pit;
        public final List<Box> walls, gates, cysts;
        /** The district's rift and its light bridge, or null where it rolled none. */
        public final Box rift, bridge;
        /** The batteries before and after the rift (by index, -1 for none): either lit holds its bridge up. */
        public final int bridgeBefore, bridgeAfter;
        /** The organs drawn in the floor (door and graft slots left out). */
        public final Spot[] organs;

        District(DistrictLayout L) {
            layout = L;
            len = L.len;
            half = L.half;
            int n = len * half * 2;
            crust = new byte[n];
            gate = new byte[n];
            cyst = new byte[n];
            pit = new byte[n];
            List<Box> w = new ArrayList<>(), g = new ArrayList<>();
            Box rf = null, br = null;
            for (Obstacle o : L.obstacles) {
                Box b = new Box(o.l0(), o.z0(), o.l1(), o.z1());
                switch (o.type()) {
                    case "crust wall" -> {
                        if (w.size() < MAX_WALLS) w.add(b);
                    }
                    case "sphincter gate" -> {
                        if (g.size() < 120) g.add(b);
                    }
                    case "rift" -> rf = rf == null ? b : rf;
                    case "light bridge" -> br = br == null ? b : br;
                    default -> {}
                }
            }
            for (int i = 0; i < w.size(); i++) {
                Box b = w.get(i);
                for (int l = b.l0; l < b.l1; l++) for (int z = b.z0; z < b.z1; z++) if (ground(l, z) == Ground.CRUST) crust[idx(l, z)] = (byte) (i + 1);
            }
            for (int i = 0; i < g.size(); i++) {
                Box b = g.get(i);
                for (int l = b.l0; l < b.l1; l++) {
                    for (int z = b.z0 - 1; z <= b.z1; z++) {
                        if (!in(l, z)) continue;
                        if (b.has(l, z)) gate[idx(l, z)] = (byte) (i + 1);
                        else if (ground(l, z) == Ground.WALL) gate[idx(l, z)] = (byte) -(i + 1);
                    }
                }
            }
            walls = Collections.unmodifiableList(w);
            gates = Collections.unmodifiableList(g);
            rift = rf;
            bridge = br;
            cysts = Collections.unmodifiableList(cysts());
            pits();
            int before = -1, after = -1, bl = Integer.MIN_VALUE, al = Integer.MAX_VALUE;
            if (rf != null) {
                for (Spot s : L.spots(Thing.BATTERY)) {
                    if (s.l() < rf.l0 && s.l() > bl) { bl = s.l(); before = s.index(); }
                    if (s.l() >= rf.l1 && s.l() < al) { al = s.l(); after = s.index(); }
                }
            }
            bridgeBefore = before;
            bridgeAfter = after;
            List<Spot> o = new ArrayList<>();
            for (Spot s : L.spots) if (s.thing() != Thing.DOOR && s.thing() != Thing.GRAFT) o.add(s);
            organs = o.toArray(new Spot[0]);
        }

        public boolean in(int l, int z) {
            return l >= 0 && l < len && z >= -half && z < half;
        }

        int idx(int l, int z) {
            return l * half * 2 + z + half;
        }

        /** The ground at local block (l, z); a wall past the district's ends or the band's edges. */
        public Ground ground(int l, int z) {
            return in(l, z) ? layout.ground(0, l, z) : Ground.WALL;
        }

        /** The crust wall this block is part of, or -1. */
        public int wall(int l, int z) {
            return in(l, z) ? crust[idx(l, z)] - 1 : -1;
        }

        /** The sphincter gate this block is the way through, or -1. */
        public int gate(int l, int z) {
            int g = in(l, z) ? gate[idx(l, z)] : 0;
            return g > 0 ? g - 1 : -1;
        }

        /** The gate whose rim this block of wall is, or -1. */
        public int gateRim(int l, int z) {
            int g = in(l, z) ? gate[idx(l, z)] : 0;
            return g < 0 ? -g - 1 : -1;
        }

        /** Whether block (l, z) of gate {@code g}'s way through is its leaf (the two middle layers, which shut). */
        public boolean leaf(int g, int l) {
            Box b = gates.get(g);
            int k = l - b.l0, mid = (b.l1 - b.l0) / 2;
            return k == mid - 1 || k == mid;
        }

        /** The cyst this block is part of, or -1. */
        public int cyst(int l, int z) {
            return in(l, z) ? cyst[idx(l, z)] - 1 : -1;
        }

        /** How far under the floor a scar pit's floor lies here (0 where there's no pit). */
        public int pitDepth(int l, int z) {
            return in(l, z) ? pit[idx(l, z)] : 0;
        }

        /** Whether this block of a rift is its lip (the edge along the ring, where the floor breaks off). */
        public boolean lip(int l, int z) {
            return gash(ground(l, z)) && (!gash(ground(l - 1, z)) || !gash(ground(l + 1, z)));
        }

        /** A light bridge's edge, where its rail runs. */
        public boolean rail(int l, int z) {
            return ground(l, z) == Ground.BRIDGE && (ground(l, z - 1) != Ground.BRIDGE || ground(l, z + 1) != Ground.BRIDGE);
        }

        static boolean gash(Ground g) {
            return g == Ground.RIFT || g == Ground.BRIDGE;
        }

        /** The cysts: each four-way patch of cyst ground, numbered in the order a sweep along the district meets them. */
        private List<Box> cysts() {
            List<Box> out = new ArrayList<>();
            ArrayDeque<int[]> q = new ArrayDeque<>();
            for (int l = 0; l < len; l++) {
                for (int z = -half; z < half; z++) {
                    if (ground(l, z) != Ground.CYST || cyst[idx(l, z)] != 0 || out.size() >= MAX_CYSTS) continue;
                    byte id = (byte) (out.size() + 1);
                    int l0 = l, l1 = l + 1, z0 = z, z1 = z + 1;
                    cyst[idx(l, z)] = id;
                    q.add(new int[] {l, z});
                    while (!q.isEmpty()) {
                        int[] c = q.poll();
                        l0 = Math.min(l0, c[0]);
                        l1 = Math.max(l1, c[0] + 1);
                        z0 = Math.min(z0, c[1]);
                        z1 = Math.max(z1, c[1] + 1);
                        int[][] dirs = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
                        for (int[] dd : dirs) {
                            int nl = c[0] + dd[0], nz = c[1] + dd[1];
                            if (!in(nl, nz) || ground(nl, nz) != Ground.CYST || cyst[idx(nl, nz)] != 0) continue;
                            cyst[idx(nl, nz)] = id;
                            q.add(new int[] {nl, nz});
                        }
                    }
                    out.add(new Box(l0, z0, l1, z1));
                }
            }
            return out;
        }

        /**
         * The scar pits' floors: sheer {@link #PIT_DEPTH} down, except where a stretch of the rim is rough: there the edge
         * comes up in steps of a block, flush with the floor at the lip, so you can climb out. A block of the pit takes the
         * roughness of the stretch of rim straight out from it (the nearest way out, along or across the ring), so a rough
         * stretch runs straight from the pit's floor to its lip; and every pit gets one staircase, three wide, up the
         * middle of its first side, whatever the dice said.
         */
        private void pits() {
            int[][] dirs = {{-1, 0}, {1, 0}, {0, -1}, {0, 1}};
            for (int l = 0; l < len; l++) {
                for (int z = -half; z < half; z++) {
                    if (ground(l, z) != Ground.PIT) continue;
                    // the nearest way out, straight along or across
                    int best = Integer.MAX_VALUE, way = 0;
                    for (int w = 0; w < 4; w++) {
                        int k = 1;
                        while (k <= PIT_DEPTH + 2 && ground(l + dirs[w][0] * k, z + dirs[w][1] * k) == Ground.PIT) k++;
                        if (k < best) { best = k; way = w; }
                    }
                    // that stretch of rim: where the way out meets it, in fours along it
                    int rl = l + dirs[way][0] * best, rz = z + dirs[way][1] * best;
                    int along = dirs[way][0] != 0 ? Math.floorDiv(rz, 4) : Math.floorDiv(rl, 4);
                    int at = dirs[way][0] != 0 ? rl : rz;
                    boolean rough = RingPlan.hash(along * 4 + way + 13 * layout.district, at, 63) > 0.62;
                    pit[idx(l, z)] = (byte) (rough ? Math.min(PIT_DEPTH, best - 1) : PIT_DEPTH);
                }
            }
            // each pit's own staircase: up the middle of its side nearest the bulkhead
            int n = len * half * 2;
            boolean[] seen = new boolean[n];
            ArrayDeque<int[]> q = new ArrayDeque<>();
            for (int l = 0; l < len; l++) {
                for (int z = -half; z < half; z++) {
                    if (ground(l, z) != Ground.PIT || seen[idx(l, z)]) continue;
                    int z0 = z, z1 = z;
                    seen[idx(l, z)] = true;
                    q.add(new int[] {l, z});
                    while (!q.isEmpty()) {
                        int[] c = q.poll();
                        z0 = Math.min(z0, c[1]);
                        z1 = Math.max(z1, c[1]);
                        for (int[] dd : dirs) {
                            int nl = c[0] + dd[0], nz = c[1] + dd[1];
                            if (!in(nl, nz) || ground(nl, nz) != Ground.PIT || seen[idx(nl, nz)]) continue;
                            seen[idx(nl, nz)] = true;
                            q.add(new int[] {nl, nz});
                        }
                    }
                    int zc = (z0 + z1) / 2, l0 = l;
                    while (l0 < len && ground(l0, zc) != Ground.PIT) l0++;
                    while (l0 > 0 && ground(l0 - 1, zc) == Ground.PIT) l0--;
                    for (int dz = -1; dz <= 1; dz++) {
                        for (int k = 0; k <= PIT_DEPTH; k++) {
                            if (ground(l0 + k, zc + dz) != Ground.PIT) break;
                            int ix = idx(l0 + k, zc + dz);
                            pit[ix] = (byte) Math.min(pit[ix], k);
                        }
                    }
                }
            }
            // and no step inside a pit is more than a block: settle every floor to within one of its neighbours, so the
            // staircase reaches every corner
            for (int l = 0; l < len; l++) {
                for (int z = -half; z < half; z++) {
                    if (ground(l, z) == Ground.PIT) q.add(new int[] {l, z});
                }
            }
            while (!q.isEmpty()) {
                int[] c = q.poll();
                int here = pit[idx(c[0], c[1])];
                for (int[] dd : dirs) {
                    int nl = c[0] + dd[0], nz = c[1] + dd[1];
                    if (!in(nl, nz) || ground(nl, nz) != Ground.PIT) continue;
                    int ix = idx(nl, nz);
                    if (pit[ix] > here + 1) {
                        pit[ix] = (byte) (here + 1);
                        q.add(new int[] {nl, nz});
                    }
                }
            }
        }
    }

    private static volatile District[] cache = new District[RingPlan.DISTRICTS];

    /** District d's obstacles in this world. */
    public static District of(int d) {
        DistrictLayout L = RingPlan.layout(d);
        District[] c = cache;
        District m = c[d];
        if (m == null || m.layout != L) {
            m = new District(L);
            c[d] = m;
        }
        return m;
    }

    /** District d's obstacles in any layout (tools, tests). */
    public static District of(DistrictLayout L) {
        return new District(L);
    }

    /** The ground at ring position (r, z) of ring one. */
    public static Ground ground(int r, int z) {
        r = RingPlan.wrap(r);
        return of(RingPlan.district(r)).ground(RingPlan.local(r), z);
    }

    /** The way a canal at (r, z) runs along the ring: +1 with the ring (on toward the eye), -1 against, 0 none. */
    public static int current(int r, int z) {
        Ground g = ground(r, z);
        return g == Ground.CANAL ? 1 : g == Ground.CANAL_BACK ? -1 : 0;
    }

    /** The batteries either side of district d's rift {before, after} (-1 for none). */
    public static int[] bridgeBatteries(int d) {
        District m = of(d);
        return new int[] {m.bridgeBefore, m.bridgeAfter};
    }
}
