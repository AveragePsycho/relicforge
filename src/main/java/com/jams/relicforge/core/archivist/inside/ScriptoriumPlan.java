package com.jams.relicforge.core.archivist.inside;

import com.jams.relicforge.core.archivist.inside.InsidePlan.Fill;
import com.jams.relicforge.core.archivist.inside.InsidePlan.Sink;
import com.jams.relicforge.core.archivist.inside.RingPlan.Feature;
import com.jams.relicforge.core.archivist.inside.RingPlan.Kind;
import com.jams.relicforge.core.archivist.inside.layout.DistrictLayout;
import com.jams.relicforge.core.archivist.inside.layout.DistrictLayout.Lane;
import com.jams.relicforge.core.archivist.inside.layout.DistrictLayout.Obstacle;
import com.jams.relicforge.core.archivist.inside.layout.DistrictLayout.Segment;
import com.jams.relicforge.core.archivist.inside.layout.DistrictLayout.Spot;
import com.jams.relicforge.core.archivist.inside.layout.DistrictLayout.Thing;
import com.jams.relicforge.core.archivist.inside.layout.Ground;
import com.jams.relicforge.core.archivist.inside.layout.RingLayouts;
import com.jams.relicforge.core.archivist.inside.layout.ScriptoriumLayout;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

import static com.jams.relicforge.core.archivist.inside.Bands.THREE_HALF;
import static com.jams.relicforge.core.archivist.inside.Bands.THREE_LEN;
import static com.jams.relicforge.core.archivist.inside.Bands.THREE_OFFSET;
import static com.jams.relicforge.core.archivist.inside.Bands.THREE_Z;
import static com.jams.relicforge.core.archivist.inside.RingPlan.FLOOR;
import static com.jams.relicforge.core.archivist.inside.RingPlan.WALL;
import static com.jams.relicforge.core.archivist.inside.RingPlan.WALL_THICK;
import static com.jams.relicforge.core.archivist.inside.RingPlan.hash;

/**
 * Ring three laid out: the Scriptorium, the Archivist's writing hand (blight/archivist-inside-design.md, Jams T1-T8 all
 * A), as this world's seed rolled it (G1A-G3A, {@link ScriptoriumLayout} through {@link RingLayouts#current}). A band
 * 980 round and 64 wide in six districts. The narrowest ring has no floor of its own (T6A): each district is its
 * bulkhead and landing, a chain of great pages hung on chains from the walls' tops over the drop, and the eye's page,
 * bridged across the gaps by quill shafts. Fall between them and you land on ring two below. Each page carries its
 * obstacle (G3A): ink flooding its gutters on a tide, blotted words that are written back and erased again, a quill
 * thicket, a wax wall with seal gates poured open for good, or a leaf that folds up on its crease into a ramp and a wall
 * and lies down again. One page forks: a short guarded way and a long safe one. On the pages: lecterns under canopies
 * (cover from the Gaze, T4A), and the district's organs (T5A) in the layout's sockets: a wax-sealed folio door in its
 * bulkhead, three inkwells (its batteries), two quill racks (its spawners), two Font wells, a seal, the put-back pad on
 * the landing, and its great eye on the last page.
 *
 * <p>Positions: {@code l} along the district from its bulkhead, {@code zl} across from the band's middle (z - THREE_Z,
 * the layout's z), {@code u} counting out from the middle (0 for the two middle rows). An organ stands centred on the
 * middle of its socket's block. Pure and periodic round the ring; any thread.
 */
public final class ScriptoriumPlan {
    private ScriptoriumPlan() {}

    public static final int DISTRICTS = 6, DLEN = THREE_LEN / DISTRICTS;
    /** The landing at the bulkhead (the layout's). */
    public static final int LANDING = ScriptoriumLayout.LANDING;
    /** How far across a page reaches (the gap to the walls is the drop too), and its curled edge. */
    public static final int PAGE_HALF = 26, CURL = 2;
    /** Quill shafts across each gap: how wide, and how many. */
    public static final int SHAFT = 3, SHAFTS = 2;
    /** The great eye's socket. */
    public static final int SOCKET_R = 9;
    /** Lecterns under canopies: how many a district tries for, a canopy's half size and how high it stands. */
    public static final int CANOPIES = 4, CANOPY = 4, CANOPY_H = 8;

    /** Organs a district holds (RingProgress counts by these), and their footprints. */
    public static final int INKWELLS = 3, RACKS = 2, WELLS = 2;
    public static final int INKWELL_R = 2, RACK_R = 3, WELL_R = 3, PAD_R = 3;

    // ---- the ground's clocks (G3A), on the rings' shared clock ---------------------------------------------------------

    /** Ink floods: a tide every {@link #INK_EVERY} ticks, warned {@link #INK_WARN} before it rises, deep for {@link #INK_DEEP}. */
    public static final int INK_EVERY = 20 * 45, INK_WARN = 20 * 3, INK_DEEP = 20 * 15;
    /** Deep ink: its bite every second, and how hard. */
    public static final float INK_BITE = 2;
    /**
     * Blotted words: each blot (two sets of them, by turns) is written back for {@link #BLOT_BACK} ticks of every
     * {@link #BLOT_EVERY}, fading {@link #BLOT_WARN} before it is erased again. Erased is how the layout leaves them, and
     * the layout keeps a way across with every blot erased.
     */
    public static final int BLOT_EVERY = 20 * 30, BLOT_BACK = 20 * 11, BLOT_WARN = 20 * 2;
    /**
     * A folding leaf, every {@link #FOLD_EVERY} ticks: flat, then (warned {@link #FOLD_WARN} before) lifting as a ramp for
     * {@link #FOLD_TURN}, standing as a wall for {@link #FOLD_STAND}, lowering as a ramp again for {@link #FOLD_TURN}.
     */
    public static final int FOLD_EVERY = 20 * 40, FOLD_FLAT = 20 * 22, FOLD_WARN = 20 * 3, FOLD_TURN = 20 * 2, FOLD_STAND = 20 * 8;
    /** Seal gates: at most this many in a district (one seal-gate page, two gates on a wide one), and the Font one takes. */
    public static final int GATES = 2;
    public static final double GATE = 0.12;
    /** How high a wax wall stands, and a gate's passage under its lintel. */
    public static final int WAX_H = 7, GATE_H = 4;
    /** The quill thicket's stems: how tall they stand at most. */
    public static final int STEM_H = 6;

    /** Where the fight stands on ring three, as far as blocks show it. */
    public interface View {
        default boolean clean(int d) { return false; }
        default boolean doorOpen(int d) { return false; }
        default int inkwell(int d, int i) { return 0; }
        default boolean rackClean(int d, int i) { return false; }
        default boolean eyeOpen(int d) { return false; }
        default int well(int d, int i) { return 2; }
        default boolean sealed(int d) { return false; }
        default boolean padLit(int d) { return false; }
        /** Seal gate (d, i) poured open (it stays open). */
        default boolean gateOpen(int d, int i) { return false; }
        /** The rings' clock: the ink's tide, the blots and the folding leaves go by it. */
        default long time() { return 0; }
    }

    public static final View FRESH = new View() {};

    public static int district(int r) {
        return Math.min(DISTRICTS - 1, Math.floorMod(r - THREE_OFFSET, THREE_LEN) / DLEN);
    }

    public static int local(int r) {
        return Math.floorMod(r - THREE_OFFSET, THREE_LEN) - district(r) * DLEN;
    }

    public static int start(int d) {
        return Math.floorMod(THREE_OFFSET + d * DLEN, THREE_LEN);
    }

    public static int wrap(int r) {
        return Math.floorMod(r, THREE_LEN);
    }

    /** The shortest way from a to b round ring three, signed. */
    public static int toward(int a, int b) {
        int d = Math.floorMod(b - a, THREE_LEN);
        return d > THREE_LEN / 2 ? d - THREE_LEN : d;
    }

    // ---- the ground's clocks --------------------------------------------------------------------------------------

    /** How far through its tide district d's ink is at tick {@code t}. */
    static int inkPhase(int d, long t) {
        return (int) Math.floorMod(t + d * 173L + 200, INK_EVERY);
    }

    /** Whether district d's gutters run deep with ink at tick {@code t}. */
    public static boolean inkDeep(int d, long t) {
        return inkPhase(d, t) >= INK_EVERY - INK_DEEP;
    }

    /** Whether district d's ink is about to rise (its warning) at tick {@code t}. */
    public static boolean inkRising(int d, long t) {
        int p = inkPhase(d, t);
        return p >= INK_EVERY - INK_DEEP - INK_WARN && p < INK_EVERY - INK_DEEP;
    }

    /** How far through its turn blot set {@code group} of district d is at tick {@code t}; written back while under {@link #BLOT_BACK}. */
    static int blotPhase(int d, int group, long t) {
        return (int) Math.floorMod(t + d * 97L + group * (BLOT_EVERY / 2), BLOT_EVERY);
    }

    /** Whether blot set {@code group} (0 or 1) of district d is written back (stood on) at tick {@code t}. */
    public static boolean blotBack(int d, int group, long t) {
        return blotPhase(d, group, t) < BLOT_BACK;
    }

    /** Whether blot set {@code group} of district d is fading (about to be erased under whoever stands on it). */
    public static boolean blotFading(int d, int group, long t) {
        int p = blotPhase(d, group, t);
        return p >= BLOT_BACK - BLOT_WARN && p < BLOT_BACK;
    }

    /** Whether blot set {@code group} of district d has just been written back (its words appearing). */
    public static boolean blotWriting(int d, int group, long t) {
        return blotPhase(d, group, t) < BLOT_WARN;
    }

    /** A folding leaf's pose: lying flat, half up as a ramp, or standing as a wall. */
    public enum Fold { FLAT, RAMP, WALL }

    static int foldPhase(int d, long t) {
        return (int) Math.floorMod(t + d * 131L + 50, FOLD_EVERY);
    }

    /** District d's folding leaves at tick {@code t}. */
    public static Fold fold(int d, long t) {
        int p = foldPhase(d, t);
        if (p < FOLD_FLAT) return Fold.FLAT;
        if (p < FOLD_FLAT + FOLD_TURN) return Fold.RAMP;
        if (p < FOLD_FLAT + FOLD_TURN + FOLD_STAND) return Fold.WALL;
        if (p < FOLD_FLAT + FOLD_TURN * 2 + FOLD_STAND) return Fold.RAMP;
        return Fold.FLAT;
    }

    /** Whether district d's leaves are about to lift (their warning). */
    public static boolean foldStirring(int d, long t) {
        int p = foldPhase(d, t);
        return p >= FOLD_FLAT - FOLD_WARN && p < FOLD_FLAT;
    }

    // ---- this world's districts, read off the seeded layout ---------------------------------------------------------

    /** A folding leaf: its crease column, its leaf's cells along (l0..l1, half open), across (z0..z1), which way it lies. */
    public record Leaf(int crease, int l0, int l1, int z0, int z1, int dir) {
        /** How many blocks long the leaf is. */
        public int length() {
            return l1 - l0;
        }

        /** How far from the crease block (l) is, 1 for the leaf's first row. */
        public int from(int l) {
            return dir > 0 ? l - crease : crease - l;
        }

        /** The column {@code k} blocks out from the crease. */
        public int at(int k) {
            return crease + dir * k;
        }

        public boolean holds(int l, int z) {
            return l >= l0 && l < l1 && z >= z0 && z < z1;
        }

        /** How far out a ramp reaches (the leaf at 45 degrees). */
        public int rampReach() {
            return Math.max(1, (int) Math.floor(length() * 0.7071));
        }
    }

    /** A seal gate in a wax wall: its box (half open) and its passage across (z0 + 1 .. z1 - 1, between its jambs). */
    public record Gate(int index, int l0, int l1, int z0, int z1) {
        public boolean holds(int l, int z) {
            return l >= l0 && l < l1 && z >= z0 && z < z1;
        }
    }

    /**
     * District d of ring three as the generator and the server read it: the seeded layout, which page each column is on,
     * its lecterns, folding leaves, seal gates, the blots' two sets, and the boxes of each obstacle (to redraw). Built once
     * per world and district (pure; any thread).
     */
    public static final class Pages {
        public final int d;
        public final DistrictLayout layout;
        /** Per column along: the page segment it's on ({l0, l1}), or null over a gap. */
        private final int[][] pageOf;
        /** Lecterns {l, zl} (their canopies cover from the Gaze). */
        public final List<int[]> canopies;
        public final List<Leaf> leaves;
        public final List<Gate> gates;
        /** Per cell: which set (0 or 1) a blot belongs to, -1 off the blots. */
        private final byte[] blotSet;
        /** Each blot's box {l0, zl0, l1, zl1 (half open), set}. */
        public final List<int[]> blotBoxes;
        /** Each obstacle's box by type (the layout's names), for redrawing and cues. */
        public final List<Obstacle> inks, blots, thickets;
        /** The organs in their sockets (not the door). */
        public final List<Spot> organs;
        public final Spot eye;

        Pages(int d, DistrictLayout L, long seed) {
            this.d = d;
            this.layout = L;
            pageOf = new int[L.len][];
            for (Segment s : L.segments) {
                if (s.lane() != Lane.MAIN) continue;
                int[] span = {s.l0(), s.l1()};
                for (int l = s.l0(); l < s.l1(); l++) pageOf[l] = span;
            }
            List<Leaf> lv = new ArrayList<>();
            List<Gate> gt = new ArrayList<>();
            List<Obstacle> ink = new ArrayList<>(), blot = new ArrayList<>(), thick = new ArrayList<>();
            for (Obstacle o : L.obstacles) {
                switch (o.type()) {
                    case "folding leaf" -> lv.add(ScriptoriumPlan.leaf(L, o));
                    case "seal gate" -> { if (gt.size() < GATES) gt.add(new Gate(gt.size(), o.l0(), o.l1(), o.z0(), o.z1())); }
                    case "ink gutter" -> ink.add(o);
                    case "blotted words" -> blot.add(o);
                    case "quill thicket" -> thick.add(o);
                    default -> {}
                }
            }
            leaves = Collections.unmodifiableList(lv);
            gates = Collections.unmodifiableList(gt);
            inks = Collections.unmodifiableList(ink);
            blots = Collections.unmodifiableList(blot);
            thickets = Collections.unmodifiableList(thick);
            List<int[]> boxes = new ArrayList<>();
            blotSet = sets(L, boxes);
            blotBoxes = Collections.unmodifiableList(boxes);
            List<Spot> org = new ArrayList<>();
            Spot e = null;
            for (Spot s : L.spots) {
                if (s.thing() == Thing.EYE) e = s;
                else if (s.thing() != Thing.DOOR) org.add(s);
            }
            organs = Collections.unmodifiableList(org);
            eye = e;
            canopies = Collections.unmodifiableList(lecterns(L, seed, d));
        }

        /** The page column l is on ({l0, l1}), or null. */
        public int[] page(int l) {
            return l >= 0 && l < pageOf.length ? pageOf[l] : null;
        }

        /** Which set block (l, zl)'s blot belongs to, or -1 if it isn't one. */
        public int blotSet(int l, int zl) {
            if (!layout.in(0, l, zl)) return -1;
            return blotSet[l * layout.half * 2 + zl + layout.half];
        }

        public Leaf leaf(int l, int zl) {
            for (Leaf f : leaves) if (f.holds(l, zl) || (l == f.crease && zl >= f.z0 && zl < f.z1)) return f;
            return null;
        }

        public Gate gate(int l, int zl) {
            for (Gate g : gates) if (g.holds(l, zl)) return g;
            return null;
        }

        /** What the walking layer is at (l, zl): past the layout's end, the last gap's shafts run on. */
        public Ground ground(int l, int zl) {
            if (l >= layout.len) return layout.ground(0, layout.len - 1, zl) == Ground.SHAFT ? Ground.SHAFT : Ground.GAP;
            return layout.ground(0, l, zl);
        }
    }

    /** A folding leaf from its obstacle box: the crease in it, the leaf on the far side of the crease. */
    static Leaf leaf(DistrictLayout L, Obstacle o) {
        int mz = (o.z0() + o.z1()) / 2, crease = o.l0();
        for (int l = o.l0(); l < o.l1(); l++) if (L.ground(0, l, mz) == Ground.CREASE) { crease = l; break; }
        boolean far = crease == o.l0();
        return far ? new Leaf(crease, crease + 1, o.l1(), o.z0(), o.z1(), 1) : new Leaf(crease, o.l0(), crease, o.z0(), o.z1(), -1);
    }

    /** The blots split into two sets by turns: each blot (a run of erased blocks) takes the set its order gives it. */
    static byte[] sets(DistrictLayout L, List<int[]> boxes) {
        int w = L.half * 2;
        byte[] out = new byte[L.len * w];
        java.util.Arrays.fill(out, (byte) -1);
        int n = 0;
        ArrayDeque<int[]> q = new ArrayDeque<>();
        for (int l = 0; l < L.len; l++) {
            for (int z = -L.half; z < L.half; z++) {
                if (L.ground(0, l, z) != Ground.BLOT || out[l * w + z + L.half] >= 0) continue;
                byte set = (byte) (n++ & 1);
                out[l * w + z + L.half] = set;
                q.add(new int[] {l, z});
                int[] box = {l, z, l + 1, z + 1, set};
                boxes.add(box);
                while (!q.isEmpty()) {
                    int[] c = q.poll();
                    box[0] = Math.min(box[0], c[0]);
                    box[1] = Math.min(box[1], c[1]);
                    box[2] = Math.max(box[2], c[0] + 1);
                    box[3] = Math.max(box[3], c[1] + 1);
                    int[][] near = {{c[0] + 1, c[1]}, {c[0] - 1, c[1]}, {c[0], c[1] + 1}, {c[0], c[1] - 1}};
                    for (int[] x : near) {
                        if (L.ground(0, x[0], x[1]) != Ground.BLOT || out[x[0] * w + x[1] + L.half] >= 0) continue;
                        out[x[0] * w + x[1] + L.half] = set;
                        q.add(x);
                    }
                }
            }
        }
        return out;
    }

    /**
     * Lecterns under canopies, set on open page: a canopy's square and a block round it all plain floor off the fork's
     * short way, clear of the organs and of each other. Rolled from the world's seed, so everyone's are the same.
     */
    static List<int[]> lecterns(DistrictLayout L, long seed, int d) {
        Random rnd = new Random(seed * 0x9E3779B97F4A7C15L + d * 7919L + 0x1EC7E5L);
        List<int[]> out = new ArrayList<>();
        int m = CANOPY;
        for (int tries = 0; tries < 4000 && out.size() < CANOPIES; tries++) {
            int part = out.size();
            // spread them: each in its own quarter of the run past the landing
            int lo = LANDING + part * (L.len - LANDING) / CANOPIES, hi = LANDING + (part + 1) * (L.len - LANDING) / CANOPIES;
            if (tries > 2000) { lo = LANDING; hi = L.len; }
            int l = lo + rnd.nextInt(Math.max(1, hi - lo)), z = -PAGE_HALF + CURL + m + rnd.nextInt(Math.max(1, 2 * (PAGE_HALF - CURL - m)));
            boolean ok = true;
            for (int dl = -m; dl <= m && ok; dl++) {
                for (int dz = -m; dz <= m && ok; dz++) {
                    // open page, or a thicket's fallen quills (its stems stand round the posts); never on the fork's short way
                    Ground g = L.ground(0, l + dl, z + dz);
                    boolean post = Math.abs(dl) == m && Math.abs(dz) == m, stand = Math.abs(dl) <= 1 && Math.abs(dz) <= 1;
                    ok = (g == Ground.FLOOR || (g == Ground.THICKET && !post && !stand)) && !L.guarded(0, l + dl, z + dz);
                }
            }
            if (!ok) continue;
            for (Spot s : L.spots) {
                if (s.thing() == Thing.DOOR) continue;
                if (Math.hypot(s.l() - l, s.z() - z) < s.radius() + CANOPY * 1.42 + 2) { ok = false; break; }
            }
            for (int[] c : out) if (Math.abs(c[0] - l) < CANOPY * 2 + 6 && Math.abs(c[1] - z) < CANOPY * 2 + 6) ok = false;
            if (ok) out.add(new int[] {l, z});
        }
        return out;
    }

    private static volatile long cachedSeed;
    private static volatile Pages[] pages = new Pages[DISTRICTS];
    private static volatile List<Feature> features;

    /** District d as this world rolled it. */
    public static Pages pages(int d) {
        long seed = RingLayouts.seed();
        Pages[] c = pages;
        if (seed != cachedSeed) {
            c = new Pages[DISTRICTS];
            pages = c;
            features = null;
            cachedSeed = seed;
        }
        Pages p = c[d];
        DistrictLayout L = RingLayouts.current(3, d);
        if (p == null || p.layout != L) {
            p = new Pages(d, L, seed);
            c[d] = p;
        }
        return p;
    }

    // ---- what's in it, as features (ring one's kinds: inkwells are BATTERY, quill racks SPAWNER, the seal INDEX) -----

    private static List<Feature> build() {
        List<Feature> out = new ArrayList<>();
        for (int d = 0; d < DISTRICTS; d++) {
            int s = start(d);
            DistrictLayout L = pages(d).layout;
            out.add(new Feature(Kind.DOOR, d, 0, wrap(s + 1), 0, RingPlan.DOOR_R));
            Spot eye = L.spot(Thing.EYE, 0);
            out.add(new Feature(Kind.SOCKET, d, 0, wrap(s + eye.l()), eye.z(), SOCKET_R));
            for (int i = 0; i < INKWELLS; i++) out.add(feature(s, L.spot(Thing.BATTERY, i), Kind.BATTERY, d, INKWELL_R));
            for (int i = 0; i < RACKS; i++) out.add(feature(s, L.spot(Thing.SPAWNER, i), Kind.SPAWNER, d, RACK_R));
            for (int i = 0; i < WELLS; i++) out.add(feature(s, L.spot(Thing.WELL, i), Kind.WELL, d, WELL_R));
            out.add(feature(s, L.spot(Thing.PAD, 0), Kind.PAD, d, PAD_R));
            out.add(feature(s, L.spot(Thing.INDEX, 0), Kind.INDEX, d, 2));
        }
        return Collections.unmodifiableList(out);
    }

    private static Feature feature(int start, Spot s, Kind kind, int d, int radius) {
        return new Feature(kind, d, s.index(), wrap(start + s.l()), s.z(), radius);
    }

    /** Every organ of ring three in this world (ids are stable: by district, kind and index, as ring one's). */
    public static List<Feature> features() {
        if (RingLayouts.seed() != cachedSeed) pages(0);
        List<Feature> f = features;
        if (f == null) {
            f = build();
            features = f;
        }
        return f;
    }

    public static Feature feature(Kind kind, int district, int index) {
        for (Feature f : features()) if (f.kind() == kind && f.district() == district && f.index() == index) return f;
        return null;
    }

    /** The y someone stands at on a page (one over it). */
    public static final int STAND = FLOOR + 1;

    /**
     * The feature at ring three's (x, y, z) (world z), within {@code slack} of its footprint and from the page to
     * {@code reach} over it; null if none. An organ is centred on its block's middle; the folio door straddles the band's
     * middle in its bulkhead.
     */
    public static Feature at(double x, double y, double z, double slack, double reach) {
        if (y < FLOOR - 1 || y > FLOOR + reach) return null;
        double zl = z - THREE_Z;
        Feature best = null;
        double bestD = Double.MAX_VALUE;
        for (Feature f : features()) {
            double dr = toward(f.r(), (int) Math.floor(x)) + (x - Math.floor(x)) - 0.5;
            double d;
            if (f.kind() == Kind.DOOR) {
                d = Math.abs(dr) <= RingPlan.BULKHEAD_THICK + slack ? Math.max(0, Math.abs(zl - f.z()) - f.radius()) : Double.MAX_VALUE;
            } else {
                d = Math.max(0, Math.hypot(dr, zl - f.z() - 0.5) - f.radius());
            }
            if (d <= slack && d < bestD) {
                bestD = d;
                best = f;
            }
        }
        return best;
    }

    /** Whether (x, y, z) (world z) is under cover from the Gaze: beneath a lectern's canopy, or in a bulkhead's doorway. */
    public static boolean underCover(double x, double y, double z) {
        int r = wrap((int) Math.floor(x)), l = local(r), zl = (int) Math.floor(z) - THREE_Z;
        if (y < FLOOR || y > FLOOR + CANOPY_H) return false;
        if (l < 3 && Math.abs(zl + 0.5) < RingPlan.DOOR_R) return true;
        for (int[] c : pages(district(r)).canopies) if (Math.abs(l - c[0]) <= CANOPY && Math.abs(zl - c[1]) <= CANOPY) return true;
        return false;
    }

    /**
     * Where the Gaze's stare stands in district d, {@code f} (0..1) through its sweep: {ring x, zl}. It runs the
     * district from its landing to its far end, swinging from wall to wall as it goes, so the open pages can't be outrun
     * along the middle.
     */
    public static double[] gaze(int d, double f) {
        double l = LANDING + f * (DLEN - LANDING);
        double zl = Math.sin(f * Math.PI * 5 + d * 1.3) * (PAGE_HALF - 8);
        return new double[] {start(d) + l, zl};
    }

    /** Whether there's footing at (l, zl) of district d: the bulkhead's sill, a page (not an erased blot), or a quill shaft. */
    public static boolean footing(int d, int l, int zl) {
        if (InsidePlan.across(zl) >= PAGE_HALF) return false;
        if (l < 3) return true;
        Ground g = pages(d).ground(l, zl);
        return g != Ground.GAP && g != Ground.VOID && g != Ground.BLOT && g != Ground.WALL && g != Ground.STEM;
    }

    // ---- as blocks ----------------------------------------------------------------------------------------------------

    static void column(int x, int z, int minY, int maxY, View v, Sink s) {
        int zl = z - THREE_Z, u = InsidePlan.across(zl);
        int lo = Math.max(minY, InsidePlan.BASE), hi = maxY - 1;
        if (u > THREE_HALF + WALL_THICK) return;
        if (u == THREE_HALF + WALL_THICK) {
            for (int y = lo; y <= hi; y++) s.put(x, y, z, Fill.BARRIER, 0);
            return;
        }
        int r = Math.floorMod(x, THREE_LEN), d = district(r), l = local(r);
        boolean clean = v.clean(d);
        if (u >= THREE_HALF) {
            wall(x, z, l, u, lo, hi, s);
            if (l == 1) for (int y = Math.max(lo, FLOOR + WALL + 1); y <= hi; y++) s.put(x, y, z, Fill.BARRIER, 0);
            return;
        }
        if (l < 3) {
            bulkhead(x, z, u, l, zl, lo, hi, v.doorOpen(d), s);
            return;
        }
        Pages P = pages(d);
        chains(x, z, P, l, u, lo, hi, s);
        Ground g = P.ground(l, zl);
        long t = v.time();
        switch (g) {
            case GAP, VOID, WALL -> { return; }
            case SHAFT -> {
                // a quill shaft laid across the gap (tag 2: along the band)
                if (in(FLOOR, lo, hi)) s.put(x, FLOOR, z, Fill.QUILL, 2);
                return;
            }
            case BLOT -> {
                // an erased word: nothing, until it's written back for a while
                int set = P.blotSet(l, zl);
                if (set < 0 || !blotBack(d, set, t)) return;
                if (in(FLOOR, lo, hi)) s.put(x, FLOOR, z, Math.floorMod(zl, 3) == 0 || hash(l, zl, 66) > 0.8 ? Fill.INK : Fill.VELLUM, 0);
                if (in(FLOOR - 1, lo, hi)) s.put(x, FLOOR - 1, z, Fill.VELLUM, 0);
                return;
            }
            case INK -> {
                // a gutter sunk a block into the page, ink pooled in its bed; on the tide it runs deep, over the page
                if (in(FLOOR - 1, lo, hi)) s.put(x, FLOOR - 1, z, Fill.INK, 0);
                if (inkDeep(d, t)) {
                    for (int y = Math.max(lo, FLOOR); y <= Math.min(hi, FLOOR + 1); y++) s.put(x, y, z, Fill.INK_FLOOD, 0);
                }
                return;
            }
            case FOLD -> {
                Leaf f = P.leaf(l, zl);
                if (f != null && leafUp(x, z, f, l, d, t, lo, hi, s)) return;
            }
            case WAX -> {
                // a wall of sealing wax across the page
                if (in(FLOOR, lo, hi)) s.put(x, FLOOR, z, Fill.VELLUM, 0);
                if (in(FLOOR - 1, lo, hi)) s.put(x, FLOOR - 1, z, Fill.VELLUM, 0);
                for (int y = Math.max(lo, FLOOR + 1); y <= Math.min(hi, FLOOR + WAX_H); y++) s.put(x, y, z, Fill.WAX, 0);
                return;
            }
            case SEAL_GATE -> {
                Gate gate = P.gate(l, zl);
                if (in(FLOOR, lo, hi)) s.put(x, FLOOR, z, Fill.VELLUM, 0);
                if (in(FLOOR - 1, lo, hi)) s.put(x, FLOOR - 1, z, Fill.VELLUM, 0);
                gate(x, z, zl, gate, gate != null && v.gateOpen(d, gate.index()), lo, hi, s);
                return;
            }
            case STEM -> {
                // a quill's stem standing up out of the fallen ones, its nib on top
                if (in(FLOOR, lo, hi)) s.put(x, FLOOR, z, Fill.QUILL, Math.floorMod(l + zl, 2) == 0 ? 2 : 3);
                if (in(FLOOR - 1, lo, hi)) s.put(x, FLOOR - 1, z, Fill.VELLUM, 0);
                int top = FLOOR + 3 + (int) (hash(l, zl, 67) * (STEM_H - 2));
                for (int y = Math.max(lo, FLOOR + 1); y <= Math.min(hi, top); y++) s.put(x, y, z, Fill.QUILL, y == top && hash(l, zl, 68) > 0.5 ? 1 : 0);
                return;
            }
            case THICKET -> {
                // fallen quills underfoot, every which way
                if (in(FLOOR, lo, hi)) s.put(x, FLOOR, z, Fill.QUILL, hash(l / 2, zl, 69) > 0.5 ? 2 : 3);
                if (in(FLOOR - 1, lo, hi)) s.put(x, FLOOR - 1, z, Fill.VELLUM, 0);
                // a lectern's canopy may stand over the thicket's edge
                canopies(x, z, l, zl, P, lo, hi, s);
                return;
            }
            case CREASE -> {
                // the hinge the leaf folds on
                if (in(FLOOR, lo, hi)) s.put(x, FLOOR, z, Fill.SHELF, 0);
                if (in(FLOOR - 1, lo, hi)) s.put(x, FLOOR - 1, z, Fill.VELLUM, 0);
                return;
            }
            default -> {}
        }
        int[] page = P.page(l);
        boolean landing = l < LANDING;
        // the page: vellum a block thick, written over, its edges curled up (a folding leaf lies blank)
        Fill face = g == Ground.FOLD ? Fill.VELLUM : landing ? Fill.PLATE : pageFill(r, l, zl, u, v.sealed(d), clean);
        if (in(FLOOR, lo, hi)) s.put(x, FLOOR, z, face, 0);
        if (landing) {
            // the landing stands on the wall's footing: deep under it
            for (int y = Math.max(lo, FLOOR - 6); y <= Math.min(hi, FLOOR - 1); y++) s.put(x, y, z, Fill.PLATE_DARK, 0);
        } else if (in(FLOOR - 1, lo, hi)) {
            s.put(x, FLOOR - 1, z, Fill.VELLUM, 0);
        }
        int edge = u - (PAGE_HALF - CURL);
        if (edge >= 0) {
            for (int y = FLOOR + 1; y <= FLOOR + edge + 1; y++) if (in(y, lo, hi)) s.put(x, y, z, Fill.VELLUM, 0);
            return;
        }
        if (page != null && !landing && (l == page[0] || l == page[1] - 1) && u >= PAGE_HALF - CURL - 1) {
            if (in(FLOOR + 1, lo, hi)) s.put(x, FLOOR + 1, z, Fill.VELLUM, 0);
        }
        if (g != Ground.FLOOR) return;
        Spot e = P.eye;
        if (e != null) {
            double eye = Math.hypot(l - e.l(), zl - e.z());
            if (eye < SOCKET_R + 1) {
                socket(x, z, eye, zl - e.z(), v.eyeOpen(d), lo, hi, s);
                return;
            }
        }
        if (organs(x, z, l, zl, d, P, v, lo, hi, s)) return;
        canopies(x, z, l, zl, P, lo, hi, s);
    }

    /**
     * A folding leaf off the flat: as a ramp, stairs climbing away from the crease at 45 degrees (the leaf past its reach
     * is in the air); as a wall, standing straight up from the crease as tall as the leaf is long. True if it drew the
     * column (nothing lies where the leaf lifted from); false while it lies flat.
     */
    static boolean leafUp(int x, int z, Leaf f, int l, int d, long t, int lo, int hi, Sink s) {
        Fold pose = fold(d, t);
        if (pose == Fold.FLAT) return false;
        int k = f.from(l);
        if (pose == Fold.RAMP) {
            if (k >= 1 && k <= f.rampReach() && in(FLOOR + k, lo, hi)) s.put(x, FLOOR + k, z, Fill.FOLD_STAIR, f.dir() > 0 ? 0 : 1);
            return true;
        }
        if (k == 1) for (int y = Math.max(lo, FLOOR + 1); y <= Math.min(hi, FLOOR + f.length()); y++) s.put(x, y, z, Fill.VELLUM, 0);
        return true;
    }

    /** The top of a folding leaf's column at (l, zl) as it stands (the block someone on it stands over), or -1 for none. */
    public static int leafTop(Leaf f, int l, Fold pose) {
        int k = f.from(l);
        if (k < 1 || k > f.length()) return -1;
        return switch (pose) {
            case FLAT -> FLOOR;
            case RAMP -> k <= f.rampReach() ? FLOOR + k : -1;
            case WALL -> k == 1 ? FLOOR + f.length() : -1;
        };
    }

    /** A seal gate: plate jambs either side, a lintel over its passage, the passage wax until it's poured open. */
    static void gate(int x, int z, int zl, Gate g, boolean open, int lo, int hi, Sink s) {
        boolean jamb = g == null || zl == g.z0() || zl == g.z1() - 1;
        for (int y = Math.max(lo, FLOOR + 1); y <= Math.min(hi, FLOOR + WAX_H); y++) {
            if (jamb) {
                s.put(x, y, z, Fill.PLATE_RIB, 0);
            } else if (y > FLOOR + GATE_H) {
                // the lintel: the gate's seal pressed in its face, lit once poured
                s.put(x, y, z, y == FLOOR + GATE_H + 1 ? Fill.WAX : Fill.PLATE_DARK, y == FLOOR + GATE_H + 1 && open ? 1 : 0);
            } else if (!open) {
                s.put(x, y, z, Fill.WAX, 0);
            }
        }
    }

    /** A page's face: ruled vellum, lines of its writing across it (stilled straight once the district's seal is poured). */
    static Fill pageFill(int r, int l, int zl, int u, boolean sealed, boolean clean) {
        // a margin rule down each side
        if (u == PAGE_HALF - CURL - 3) return Fill.INK;
        if (u >= PAGE_HALF - CURL - 2) return Fill.VELLUM;
        // lines of writing along the page every third row; held pages' lines crawl off true
        int row = Math.floorMod(zl, 3);
        int crawl = sealed || clean ? 0 : (int) (hash(r / 9, zl / 3, 63) * 3) - 1;
        if (Math.floorMod(zl + crawl, 3) == 0 && row != 1 && Math.floorMod(r, 7) != 6 && hash(r / 7, zl, 62) > 0.25) return Fill.INK;
        return Fill.VELLUM;
    }

    /** Chains from each page's corners up to the walls' tops: a stepped line in the across plane. */
    static void chains(int x, int z, Pages P, int l, int u, int lo, int hi, Sink s) {
        if (u < PAGE_HALF - 1 || l < LANDING) return;
        int[] page = P.page(l);
        if (page == null || (l != page[0] + 1 && l != page[1] - 2)) return;
        // from (u = PAGE_HALF - 1, FLOOR + 1) up to (u = THREE_HALF - 1, FLOOR + WALL)
        double t0 = (u - (PAGE_HALF - 1)) / (double) (THREE_HALF - PAGE_HALF), t1 = (u + 1 - (PAGE_HALF - 1)) / (double) (THREE_HALF - PAGE_HALF);
        int y0 = FLOOR + 1 + (int) Math.floor(t0 * (WALL - 1)), y1 = FLOOR + 1 + (int) Math.ceil(Math.min(1, t1) * (WALL - 1));
        for (int y = Math.max(lo, y0); y <= Math.min(hi, y1); y++) s.put(x, y, z, Fill.CHAIN, 0);
    }

    /** A lectern under its canopy: a stand with a slanted book, four posts, a gold-leafed roof (cover from the Gaze). */
    static void canopies(int x, int z, int l, int zl, Pages P, int lo, int hi, Sink s) {
        for (int[] c : P.canopies) {
            int dl = l - c[0], dz = zl - c[1];
            if (Math.abs(dl) > CANOPY || Math.abs(dz) > CANOPY) continue;
            int top = FLOOR + CANOPY_H;
            boolean post = Math.abs(dl) == CANOPY && Math.abs(dz) == CANOPY;
            if (post) for (int y = Math.max(lo, FLOOR + 1); y < Math.min(hi + 1, top); y++) s.put(x, y, z, Fill.PLATE_RIB, 0);
            boolean rim = Math.abs(dl) == CANOPY || Math.abs(dz) == CANOPY;
            if (in(top, lo, hi)) s.put(x, top, z, rim ? Fill.PLATE_DARK : Fill.PLATE, 0);
            if (!rim && Math.abs(dl) <= CANOPY - 2 && Math.abs(dz) <= CANOPY - 2 && in(top + 1, lo, hi)) s.put(x, top + 1, z, Fill.PLATE, 0);
            if (Math.abs(dl) <= 1 && Math.abs(dz) <= 1) {
                // the lectern: a stand, and its open book
                for (int y = Math.max(lo, FLOOR + 1); y <= Math.min(hi, FLOOR + 2); y++) s.put(x, y, z, Fill.SHELF, 0);
                if (in(FLOOR + 3, lo, hi)) s.put(x, FLOOR + 3, z, dz == 0 ? Fill.INK : Fill.DESK, 0);
            }
            return;
        }
    }

    /** A wall: gold plate climbing to the cap, lamps, and a band of its writing; the chains hang from its top. */
    static void wall(int x, int z, int l, int u, int lo, int hi, Sink s) {
        int topY = FLOOR + WALL;
        for (int y = Math.max(lo, FLOOR - 6); y <= Math.min(hi, topY); y++) {
            if (u != THREE_HALF || y == topY) {
                s.put(x, y, z, y == topY ? Fill.PLATE_DARK : Fill.TISSUE_DEEP, 0);
                continue;
            }
            boolean lamp = y == FLOOR + 6 && Math.floorMod(l, 15) == 7;
            boolean script = y >= FLOOR + 20 && y <= FLOOR + 22 && hash(x, y, 64) > 0.45;
            boolean rib = Math.floorMod(l, 15) == 0;
            int ribTag = y <= FLOOR ? 0 : Looks.ribTag(y == FLOOR + 1 ? Looks.RIB_BASE : y == topY - 1 ? Looks.RIB_CAP : Looks.RIB_SHAFT, Looks.wallFacing(z - THREE_Z));
            s.put(x, y, z, lamp ? Fill.LAMP : script ? Fill.INK : rib ? Fill.PLATE_RIB : Fill.PLATE, !lamp && !script && rib ? ribTag : 0);
        }
    }

    // ---- organs ---------------------------------------------------------------------------------------------------

    static boolean organs(int x, int z, int l, int zl, int d, Pages P, View v, int lo, int hi, Sink s) {
        for (Spot o : P.organs) {
            int dl = l - o.l(), dz = zl - o.z();
            if (Math.abs(dl) > 4 || Math.abs(dz) > 4) continue;
            double q = Math.hypot(dl, dz);
            switch (o.thing()) {
                case BATTERY -> {
                    if (q >= INKWELL_R + 0.6) continue;
                    // an inkwell of Font: a dark pot, its glass full as it's charged
                    int level = v.inkwell(d, o.index());
                    if (q >= 1.6) {
                        for (int y = Math.max(lo, FLOOR + 1); y <= Math.min(hi, FLOOR + 2); y++) s.put(x, y, z, Fill.PLATE_DARK, 0);
                    } else {
                        for (int y = Math.max(lo, FLOOR + 1); y <= Math.min(hi, FLOOR + 4); y++) s.put(x, y, z, q < 0.8 ? Fill.BATTERY_CORE : Fill.BATTERY_SHELL, level | (y == FLOOR + 4 ? Looks.TIP : 0));
                        if (q < 0.8 && in(FLOOR + 5, lo, hi)) s.put(x, FLOOR + 5, z, Fill.QUILL, 1);
                    }
                    return true;
                }
                case SPAWNER -> {
                    if (q >= RACK_R + 0.5) continue;
                    boolean clean = v.rackClean(d, o.index());
                    // a quill rack: a block of marrow, quills standing out of it, the tallest its lit core
                    if (in(FLOOR + 1, lo, hi)) s.put(x, FLOOR + 1, z, Fill.MARROW, clean ? 1 : 0);
                    boolean quill = q < 0.8 || (q < RACK_R - 0.5 && Math.floorMod(l + zl, 2) == 0);
                    int top = q < 0.8 ? FLOOR + 7 : FLOOR + 3 + (int) (hash(l, zl, 65) * 3);
                    if (quill) for (int y = Math.max(lo, FLOOR + 2); y <= Math.min(hi, top); y++) s.put(x, y, z, q < 0.8 ? Fill.MARROW_CORE : Fill.QUILL, q < 0.8 ? (clean ? 1 : 0) : 0);
                    return true;
                }
                case WELL -> {
                    if (q >= WELL_R + 0.6) continue;
                    if (q >= WELL_R - 0.5) {
                        if (in(FLOOR + 1, lo, hi)) s.put(x, FLOOR + 1, z, Fill.WELL_RIM, 0);
                    } else {
                        int level = v.well(d, o.index());
                        if (in(FLOOR + 1, lo, hi)) s.put(x, FLOOR + 1, z, level == 2 || (level == 1 && q < 1.5) ? Fill.FONT : Fill.WELL_BED, 0);
                    }
                    return true;
                }
                case INDEX -> {
                    // the district's seal: a disc of wax pressed into the page, raised once poured
                    if (q >= 1.6) continue;
                    if (in(FLOOR + 1, lo, hi)) s.put(x, FLOOR + 1, z, Fill.WAX, Looks.sealTag(v.sealed(d), dl, dz));
                    return true;
                }
                case PAD -> {
                    if (q >= PAD_R) continue;
                    if (in(FLOOR, lo, hi)) s.put(x, FLOOR, z, q > PAD_R - 1 ? Fill.PAD_RING : q < 1.2 ? Fill.PAD_CORE : Fill.PAD, v.padLit(d) ? 1 : 0);
                    return true;
                }
                default -> {}
            }
        }
        return false;
    }

    // ---- the bulkhead and the eye -----------------------------------------------------------------------------------

    /** A bulkhead with its door: a folio of plate sealed shut with wax, gone once poured open. */
    static void bulkhead(int x, int z, int u, int l, int zl, int lo, int hi, boolean open, Sink s) {
        int topY = FLOOR + WALL, door = RingPlan.DOOR_R;
        for (int y = Math.max(lo, FLOOR - 6); y <= Math.min(hi, topY); y++) {
            if (y <= FLOOR) {
                s.put(x, y, z, Fill.PLATE_DARK, 0);
                continue;
            }
            boolean inDoor = Math.abs(zl + 0.5) < door && y <= FLOOR + door * 2;
            if (inDoor) {
                if (open) continue;
                // two leaves of a folio, a wax seal across the join
                boolean join = Math.abs(zl + 0.5) < 1;
                double sy = y - (FLOOR + door);
                boolean seal = Math.hypot(zl + 0.5, sy) < 2.2 && l == 1;
                s.put(x, y, z, seal ? Fill.WAX : join ? Fill.DOOR_RIM : Fill.DOOR_LID, seal ? 0 : join ? 0 : 1);
            } else if (y == topY) {
                s.put(x, y, z, Fill.PLATE_DARK, 0);
            } else {
                s.put(x, y, z, u % 8 == 0 ? Fill.PLATE_RIB : Fill.PLATE, 0);
            }
        }
        if (l == 1) for (int y = Math.max(lo, topY + 1); y <= hi; y++) s.put(x, y, z, Fill.BARRIER, 0);
    }

    static void socket(int x, int z, double rr, double zc, boolean open, int lo, int hi, Sink s) {
        int R = SOCKET_R;
        if (rr >= R) {
            if (in(FLOOR, lo, hi)) s.put(x, FLOOR, z, Fill.VELLUM, 0);
            if (in(FLOOR + 1, lo, hi)) s.put(x, FLOOR + 1, z, Fill.SOCKET_RIM, 0);
            return;
        }
        if (open) {
            // an open eye in a hanging page looks straight down through it, at ring two
            if (in(FLOOR, lo, hi)) s.put(x, FLOOR, z, rr > R * 0.86 ? Fill.LENS_RIM : Fill.LENS, 0);
            return;
        }
        Fill f = rr > R * 0.9 ? Fill.SOCKET_RIM : rr > R * 0.8 || Math.abs(zc) < 0.5 ? Fill.SOCKET_SEAM : Fill.SOCKET_LID;
        if (in(FLOOR, lo, hi)) s.put(x, FLOOR, z, f, 0);
    }

    private static boolean in(int y, int lo, int hi) {
        return y >= lo && y <= hi;
    }
}
