package com.jams.relicforge.core.archivist.inside;

import com.jams.relicforge.core.archivist.inside.InsidePlan.Fill;
import com.jams.relicforge.core.archivist.inside.InsidePlan.Sink;
import com.jams.relicforge.core.archivist.inside.RingPlan.Feature;
import com.jams.relicforge.core.archivist.inside.RingPlan.Kind;
import com.jams.relicforge.core.archivist.inside.layout.DistrictLayout;
import com.jams.relicforge.core.archivist.inside.layout.DistrictLayout.Lane;
import com.jams.relicforge.core.archivist.inside.layout.DistrictLayout.Link;
import com.jams.relicforge.core.archivist.inside.layout.DistrictLayout.Obstacle;
import com.jams.relicforge.core.archivist.inside.layout.DistrictLayout.Segment;
import com.jams.relicforge.core.archivist.inside.layout.DistrictLayout.Spot;
import com.jams.relicforge.core.archivist.inside.layout.DistrictLayout.Thing;
import com.jams.relicforge.core.archivist.inside.layout.DistrictLayout.Way;
import com.jams.relicforge.core.archivist.inside.layout.Ground;
import com.jams.relicforge.core.archivist.inside.layout.RingLayouts;
import com.jams.relicforge.core.archivist.inside.layout.StacksLayout;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import static com.jams.relicforge.core.archivist.inside.Bands.TWO_HALF;
import static com.jams.relicforge.core.archivist.inside.Bands.TWO_LEN;
import static com.jams.relicforge.core.archivist.inside.Bands.TWO_OFFSET;
import static com.jams.relicforge.core.archivist.inside.Bands.TWO_Z;
import static com.jams.relicforge.core.archivist.inside.RingPlan.FLOOR;
import static com.jams.relicforge.core.archivist.inside.RingPlan.WALL;
import static com.jams.relicforge.core.archivist.inside.RingPlan.WALL_THICK;
import static com.jams.relicforge.core.archivist.inside.RingPlan.hash;

/**
 * Ring two laid out: the Stacks, the Archivist's memory (blight/archivist-inside-design.md R1-R8, G3A, G4A). A band
 * 1,512 round and 88 wide in six districts, each a vertical library rolled from the world's seed
 * ({@link StacksLayout}, through {@link RingLayouts#current}): four floors (the nave, the first gallery 13 up, the second
 * 27 up, the upper stacks 40 up), every floor's wings a shelf maze of solid bookcases you can't see over, the nave parted
 * into halls by shelf screens. Its organs stand in rooms the roll opened (R5A, G4A): an iris door in its bulkhead, three
 * batteries (reading lamps of Font) on three floors, two copying desks, two Font wells, an index stone deep in the nave's
 * maze, a put-back pad by the door, the great eye closing off the last hall. Spiral stairs, rolling ladders and the book
 * lift join the floors; the halls' obstacles (G3A) are drawn as they stand ({@link View}): falling stacks, a reshelving
 * section, catalogue locks with their margin notes, a collapsed gallery, a reading room, a shelf gap. The walls carry
 * margins at every floor (shelter from the Page-turn, R4A).
 *
 * <p>Positions: {@code l} along the district from its bulkhead, {@code zl} across from the band's middle (z - TWO_Z),
 * {@code u} counting out from the middle (0 for the two middle rows). Pure and periodic round the ring; any thread.
 */
public final class StacksPlan {
    private StacksPlan() {}

    public static final int DISTRICTS = 6, DLEN = TWO_LEN / DISTRICTS;
    /** Floors; each floor's deck over the nave's floor. */
    public static final int FLOORS = 4, H1 = 13, H2 = 27, H3 = 40;
    public static final int G1 = FLOOR + H1, G2 = FLOOR + H2, G3 = FLOOR + H3;
    /** The nave's half width; how tall a shelf stands where nothing is over it. */
    public static final int NAVE = 12, SHELF_H = 12;
    /** The great eye in the nave, closing off the last hall. */
    public static final int EYE_AT = DLEN - 26, SOCKET_R = 10;
    /** Margins: every 24 along, 4 wide, at each floor, 3 deep into the wall. */
    public static final int MARGIN_EVERY = 24, MARGIN_AT = 10, MARGIN_W = 4, MARGIN_H = 4, MARGIN_DEEP = 3;
    /** Organs per district (the counts ring two's progress keeps; the layout says where). */
    public static final int BATTERY_COUNT = 3, DESK_COUNT = 2, WELL_COUNT = 2;
    public static final int BATTERY_R = 2, DESK_R = 3, WELL_R = 3, PAD_R = 4;
    /** A reshelving section's arrangements (it moves on one each time the Page passes it). */
    public static final int ARRANGEMENTS = 4;
    /** Margin notes a catalogue lock wants lit in order. */
    public static final int MARKS = 3;

    /** Where the fight stands on ring two, as far as blocks show it. */
    public interface View {
        default boolean clean(int d) { return false; }
        default boolean doorOpen(int d) { return false; }
        default int battery(int d, int i) { return 0; }
        default boolean deskClean(int d, int i) { return false; }
        default boolean eyeOpen(int d) { return false; }
        default int well(int d, int i) { return 2; }
        default boolean indexLit(int d) { return false; }
        default boolean padLit(int d) { return false; }
        /** Which arrangement district d's reshelving section stands in (0 the layout's own). */
        default int reshelved(int d) { return 0; }
        /** Whether falling stacks (d, g) lie fallen. */
        default boolean fallen(int d, int g) { return false; }
        /** Margin notes lit in order in district d. */
        default int marks(int d) { return 0; }
        /** Whether district d's catalogue locks are open. */
        default boolean lockOpen(int d) { return false; }
        /** Whether shelf b of district d is pulled out across its gap. */
        default boolean pulled(int d, int b) { return false; }
    }

    public static final View FRESH = new View() {};

    public static int district(int r) {
        return Math.min(DISTRICTS - 1, Math.floorMod(r - TWO_OFFSET, TWO_LEN) / DLEN);
    }

    public static int local(int r) {
        return Math.floorMod(r - TWO_OFFSET, TWO_LEN) - district(r) * DLEN;
    }

    public static int start(int d) {
        return Math.floorMod(TWO_OFFSET + d * DLEN, TWO_LEN);
    }

    public static int wrap(int r) {
        return Math.floorMod(r, TWO_LEN);
    }

    /** The shortest way from a to b round ring two, signed. */
    public static int toward(int a, int b) {
        int d = Math.floorMod(b - a, TWO_LEN);
        return d > TWO_LEN / 2 ? d - TWO_LEN : d;
    }

    /** District d's layout in this world. */
    public static DistrictLayout layout(int d) {
        return RingLayouts.current(2, d);
    }

    // ---- what's in it, as features (ring one's kinds; z is across from the band's middle, zl) -----------------------

    /** This world's features and the floor each stands on, built from its layouts (rebuilt if the seed changes). */
    private record Built(long seed, List<Feature> features, Map<Feature, Integer> level) {}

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

    private static Built build(long seed) {
        List<Feature> out = new ArrayList<>();
        Map<Feature, Integer> level = new HashMap<>();
        for (int d = 0; d < DISTRICTS; d++) {
            DistrictLayout L = layout(d);
            int s = start(d);
            add(out, level, new Feature(Kind.DOOR, d, 0, wrap(s + 1), 0, RingPlan.DOOR_R), 0);
            add(out, level, new Feature(Kind.SOCKET, d, 0, wrap(s + EYE_AT), 0, SOCKET_R), 0);
            for (int i = 0; i < BATTERY_COUNT; i++) spot(out, level, L, Thing.BATTERY, Kind.BATTERY, d, i, BATTERY_R);
            for (int i = 0; i < DESK_COUNT; i++) spot(out, level, L, Thing.SPAWNER, Kind.SPAWNER, d, i, DESK_R);
            for (int i = 0; i < WELL_COUNT; i++) spot(out, level, L, Thing.WELL, Kind.WELL, d, i, WELL_R);
            spot(out, level, L, Thing.PAD, Kind.PAD, d, 0, PAD_R);
            spot(out, level, L, Thing.INDEX, Kind.INDEX, d, 0, 1);
        }
        return new Built(seed, Collections.unmodifiableList(out), level);
    }

    private static void spot(List<Feature> out, Map<Feature, Integer> level, DistrictLayout L, Thing t, Kind k, int d, int i, int radius) {
        Spot s = L.spot(t, i);
        add(out, level, new Feature(k, d, i, wrap(start(d) + s.l()), s.z(), radius), s.floor());
    }

    private static void add(List<Feature> out, Map<Feature, Integer> level, Feature f, int floor) {
        out.add(f);
        level.put(f, floor);
    }

    public static List<Feature> features() {
        return built().features;
    }

    public static Feature feature(Kind kind, int district, int index) {
        for (Feature f : features()) if (f.kind() == kind && f.district() == district && f.index() == index) return f;
        return null;
    }

    /** The floor a feature stands on (0 the nave .. 3 the upper stacks). */
    public static int level(Feature f) {
        Integer l = built().level.get(f);
        return l == null ? 0 : l;
    }

    /** The y someone stands at on a feature's floor (one over its deck). */
    public static int standY(Feature f) {
        return levelY(level(f)) + 1;
    }

    /** Whether a feature's footprint is centred on its block's corner (the door and the eye, across the band's middle) rather than on its block. */
    static boolean cornered(Feature f) {
        return f.kind() == Kind.DOOR || f.kind() == Kind.SOCKET;
    }

    /**
     * The feature at ring two's (x, y, z) (world z), within {@code slack} of its footprint and on its floor (from its
     * deck to {@code reach} over it); null if none.
     */
    public static Feature at(double x, double y, double z, double slack, double reach) {
        double zl = z - TWO_Z;
        Feature best = null;
        double bestD = Double.MAX_VALUE;
        for (Feature f : features()) {
            int base = levelY(level(f));
            if (y < base - 1 || y > base + reach) continue;
            double c = cornered(f) ? 0 : 0.5;
            double dr = toward(f.r(), (int) Math.floor(x)) + (x - Math.floor(x)) - c, dz = zl - f.z() - c;
            double d;
            if (f.kind() == Kind.DOOR) {
                d = Math.abs(dr) <= RingPlan.BULKHEAD_THICK + slack ? Math.max(0, Math.abs(dz) - f.radius()) : Double.MAX_VALUE;
            } else {
                d = Math.max(0, Math.hypot(dr, dz) - f.radius());
            }
            if (d <= slack && d < bestD) {
                bestD = d;
                best = f;
            }
        }
        return best;
    }

    /** The floor a y is on (by the decks: a deck's own block counts with the floor under it). */
    public static int floorAt(double y) {
        int by = (int) Math.floor(y);
        return by > G3 ? 3 : by > G2 ? 2 : by > G1 ? 1 : 0;
    }

    /** Whether (x, y, z) (world z) is sheltered from the Page-turn in a margin: in one of the alcoves cut into the walls. */
    public static boolean inMargin(double x, double y, double z) {
        int zl = (int) Math.floor(z) - TWO_Z, u = InsidePlan.across(zl);
        if (u < TWO_HALF || u >= TWO_HALF + MARGIN_DEEP) return false;
        int l = local(wrap((int) Math.floor(x)));
        if (l <= 3 || Math.floorMod(l - MARGIN_AT, MARGIN_EVERY) >= MARGIN_W) return false;
        int h = (int) Math.floor(y) - levelY(floorAt(y));
        return h >= 1 && h <= MARGIN_H;
    }

    /** The y a floor's deck is laid at (what stands on it starts one above). */
    public static int levelY(int level) {
        return switch (level) {
            case 3 -> G3;
            case 2 -> G2;
            case 1 -> G1;
            default -> FLOOR;
        };
    }

    // ---- what the layout's pieces become: links, falling stacks, margin notes, reshelving, pulled shelves -----------

    private static final int W = 2 * TWO_HALF;

    static int idx(int l, int zl) {
        return l * W + zl + TWO_HALF;
    }

    /** z across from u on a side (0 the low side, 1 the high side). */
    static int zOf(int side, int u) {
        return StacksLayout.zOf(side, u);
    }

    /** A district's layout read once for drawing and play: per-block lookups, so a column costs a few array reads. */
    public static final class Parts {
        public final DistrictLayout L;
        public final int district;
        final long seed;
        final List<List<Spot>> spots = new ArrayList<>();
        public final List<Link> links;
        /** Per block (l, z): -1, or (link << 2 | role), role 0 inside its cell, 1 the shelf a ladder leans on. */
        final int[] link = new int[DLEN * W];
        /** The book lift's middle block (l, z), or -1. */
        public final int liftL, liftZ;
        /** Per block: -1, or (group << 2 | role), role 1 the leaning stack, 2 where it falls, 3 a guarded gap's stacks. */
        final int[] fall = new int[DLEN * W];
        /** Falling stacks: {l0, l1, z0, z1 (inclusive, all it covers), gap 1/0, the screen's l (a gap), side}. */
        public final List<int[]> groups = new ArrayList<>();
        /** The margin notes: {l, z} each, the order they want lighting in (indices into marks), the hall they're in. */
        public final List<int[]> marks = new ArrayList<>();
        public final int[] order;
        public final boolean locks;
        /** The reshelving section: its first cell, how many cells along, its side, and its far end (l); w 0 for none. */
        public final int reI0, reW, reSide, reEnd;
        private final boolean[][][] variants = new boolean[ARRANGEMENTS][][];
        /** Shelf gaps across the upper stacks: the cell line l each bridge's cell starts at. */
        public final List<Integer> bridges = new ArrayList<>();
        /** The marked shelves you pull: {l, z, bridge} each. */
        public final List<int[]> pulls = new ArrayList<>();
        private volatile List<int[]> trail;

        Parts(DistrictLayout L, long seed) {
            this.L = L;
            this.district = L.district;
            this.seed = seed;
            for (int f = 0; f < FLOORS; f++) spots.add(new ArrayList<>());
            for (Spot s : L.spots) if (s.thing() != Thing.DOOR && s.thing() != Thing.EYE) spots.get(s.floor()).add(s);
            links = L.links;
            Arrays.fill(link, -1);
            Arrays.fill(fall, -1);
            int ll = -1, lz = -1;
            for (int k = 0; k < links.size(); k++) {
                Link ln = links.get(k);
                int side = ln.za() >= 0 ? 1 : 0, uc = InsidePlan.across(ln.za());
                if (ln.way() == Way.LIFT) {
                    ll = ln.la();
                    lz = ln.za();
                }
                for (int dl = 0; dl < 3; dl++) for (int du = 0; du < 3; du++) setLink(ln.la() - 1 + dl, zOf(side, uc - 1 + du), k << 2);
                if (ln.way() == Way.LADDER) setLink(ln.la(), zOf(side, uc - 2), k << 2 | 1);
            }
            liftL = ll;
            liftZ = lz;
            stackfalls();
            // margin notes, where there are catalogue locks
            boolean anyLock = false;
            for (Obstacle o : L.obstacles) if (o.type().contains("catalogue lock")) anyLock = true;
            locks = anyLock;
            order = marks(new Random(seed * 31 + L.district * 0x9E3779B97F4A7C15L + 0x3A2C));
            // the reshelving section
            int i0 = 0, w = 0, side = 0, end = 0;
            for (Obstacle o : L.obstacles) {
                if (o.floor() != 0 || !o.type().startsWith("reshelves")) continue;
                i0 = (o.l0() - StacksLayout.LB) / StacksLayout.CELL;
                w = (o.l1() - 1 - StacksLayout.LB) / StacksLayout.CELL - i0;
                side = o.z0() < 0 ? 0 : 1;
                end = o.l1();
            }
            reI0 = i0;
            reW = w;
            reSide = side;
            reEnd = end;
            // every arrangement carved up front, so generator threads only ever read them
            if (reW > 0) for (int k = 1; k < ARRANGEMENTS; k++) variants[k] = StacksLayout.reshelve(seed, district, reI0, reW, k);
            // shelf gaps: the bridge's cell, a marked shelf on each stub
            for (Obstacle o : L.obstacles) {
                if (o.floor() != 3 || !o.type().startsWith("shelf gap")) continue;
                int b = bridges.size(), lw = o.l0() - 1;
                bridges.add(lw);
                for (int s = 0; s < 2; s++) pulls.add(new int[] {lw + 1, zOf(s, 7), b});
            }
        }

        private void setLink(int l, int z, int v) {
            if (l >= 0 && l < DLEN && z >= -TWO_HALF && z < TWO_HALF) link[idx(l, z)] = v;
        }

        /** Falling stacks: each run of their ground on the nave floor, the stack leaning over it and where it falls. */
        private void stackfalls() {
            boolean[] seen = new boolean[DLEN * W];
            for (int l = 0; l < DLEN; l++) {
                for (int z = -TWO_HALF; z < TWO_HALF; z++) {
                    if (seen[idx(l, z)] || L.ground(0, l, z) != Ground.STACKFALL) continue;
                    int l0 = l, l1 = l, z0 = z, z1 = z;
                    List<int[]> cells = new ArrayList<>();
                    ArrayDeque<int[]> q = new ArrayDeque<>();
                    q.add(new int[] {l, z});
                    seen[idx(l, z)] = true;
                    while (!q.isEmpty()) {
                        int[] c = q.poll();
                        cells.add(c);
                        l0 = Math.min(l0, c[0]); l1 = Math.max(l1, c[0]); z0 = Math.min(z0, c[1]); z1 = Math.max(z1, c[1]);
                        int[][] dirs = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
                        for (int[] dd : dirs) {
                            int nl = c[0] + dd[0], nz = c[1] + dd[1];
                            if (!L.in(0, nl, nz) || seen[idx(nl, nz)] || L.ground(0, nl, nz) != Ground.STACKFALL) continue;
                            seen[idx(nl, nz)] = true;
                            q.add(new int[] {nl, nz});
                        }
                    }
                    int g = groups.size();
                    if (g >= StacksState.GROUPS) continue;
                    if (L.guarded(0, l0, z0)) {
                        // the fork's short way: the screen's ends lean over the gap and fall into it
                        for (int[] c : cells) fall[idx(c[0], c[1])] = g << 2 | 3;
                        groups.add(new int[] {l0, l1, z0, z1, 1, (l0 + l1) / 2, 0});
                    } else {
                        // a stack leaning out of the nave's edge (its outer row), falling across toward the middle
                        int side = z0 < 0 ? 0 : 1, za = Integer.MAX_VALUE, zb = Integer.MIN_VALUE;
                        for (int a = l0; a <= l1; a++) {
                            for (int u = 5; u <= NAVE - 1; u++) {
                                int zz = zOf(side, u), i = idx(a, zz);
                                if (fall[i] >= 0) continue;
                                fall[i] = g << 2 | (u == NAVE - 1 ? 1 : 2);
                                za = Math.min(za, zz);
                                zb = Math.max(zb, zz);
                            }
                        }
                        groups.add(new int[] {l0, l1, za, zb, 0, -1, side});
                    }
                }
            }
        }

        /** Margin notes along the hall the catalogue locks guard: on the shelf at the nave's edge, facing it; their order. */
        private int[] marks(Random rnd) {
            if (!locks) return new int[0];
            Segment hall = null, shortWay = null;
            List<Segment> main = new ArrayList<>();
            for (Segment s : L.segments) {
                if (s.lane() == Lane.MAIN) main.add(s);
                if (s.lane() == Lane.SHORT) shortWay = s;
            }
            for (Segment s : main) if (s.type().equals("catalogue lock")) hall = s;
            if (hall == null && shortWay != null) for (Segment s : main) if (s.l1() == shortWay.l0() + 1) hall = s;
            if (hall == null) hall = main.get(0);
            int first = rnd.nextInt(2);
            for (int j = 0; j < MARKS; j++) {
                int want = hall.l0() + (hall.l1() - hall.l0()) * (j + 1) / (MARKS + 1);
                int[] got = null;
                for (int k = 0; k < 40 && got == null; k++) {
                    for (int sgn = -1; sgn <= 1 && got == null; sgn += 2) {
                        int l = want + sgn * k;
                        if (l < hall.l0() + 2 || l > hall.l1() - 2 || l > EYE_AT - SOCKET_R - 3) continue;
                        for (int t = 0; t < 2 && got == null; t++) {
                            int side = (j + first + t) % 2, z = zOf(side, NAVE), front = zOf(side, NAVE - 1);
                            if (L.ground(0, l, z) != Ground.SHELF || L.ground(0, l, front) != Ground.FLOOR || fall[idx(l, front)] >= 0) continue;
                            if (taken(l, z)) continue;
                            got = new int[] {l, z};
                        }
                    }
                }
                if (got != null) marks.add(got);
            }
            int[] o = new int[marks.size()];
            List<Integer> ord = new ArrayList<>();
            for (int i = 0; i < o.length; i++) ord.add(i);
            Collections.shuffle(ord, rnd);
            for (int i = 0; i < o.length; i++) o[i] = ord.get(i);
            return o;
        }

        private boolean taken(int l, int z) {
            for (int[] m : marks) if (Math.abs(m[0] - l) < 3 && m[1] == z) return true;
            return false;
        }

        /** Which margin note block (l, z) holds, or -1. */
        public int markAt(int l, int zl) {
            for (int i = 0; i < marks.size(); i++) if (marks.get(i)[0] == l && marks.get(i)[1] == zl) return i;
            return -1;
        }

        /** Where note {@code mark} comes in the order (0 first). */
        public int rank(int mark) {
            for (int i = 0; i < order.length; i++) if (order[i] == mark) return i;
            return -1;
        }

        /** The marked shelf (an index into pulls) at block (l, zl) of the upper stacks, or -1. */
        public int pullAt(int l, int zl) {
            for (int i = 0; i < pulls.size(); i++) if (pulls.get(i)[0] == l && pulls.get(i)[1] == zl) return i;
            return -1;
        }

        /** Which shelf gap's bridge block (l, zl) of the upper stacks lies on, or -1. */
        public int bridgeAt(int l, int zl) {
            if (Math.abs(zl + 0.5) > 7) return -1;
            for (int b = 0; b < bridges.size(); b++) if (l > bridges.get(b) && l <= bridges.get(b) + 3) return b;
            return -1;
        }

        /**
         * The nave falling stack whose wall shelf block (l, zl) is (the shelf at the nave's edge it stands flush in, over
         * the run it falls across), or -1.
         */
        public int leanAt(int l, int zl) {
            for (int i = 0; i < groups.size(); i++) {
                int[] g = groups.get(i);
                if (g[4] == 0 && l >= g[0] && l <= g[1] && zl == zOf(g[6], NAVE)) return i;
            }
            return -1;
        }

        /** Falling stacks at block (l, zl), as (group << 2 | role), or -1. */
        public int fallAt(int l, int zl) {
            return l >= 0 && l < DLEN && zl >= -TWO_HALF && zl < TWO_HALF ? fall[idx(l, zl)] : -1;
        }

        /** Whether block (l, zl) lies in the reshelving section (its cells and the shelves between them, one wing). */
        public boolean inReshelf(int l, int zl) {
            if (reW <= 0 || (zl >= 0 ? 1 : 0) != reSide) return false;
            int u = InsidePlan.across(zl);
            return u >= NAVE && u < TWO_HALF && l >= StacksLayout.LB + StacksLayout.CELL * reI0 && l <= StacksLayout.LB + StacksLayout.CELL * (reI0 + reW);
        }

        /**
         * Whether a shelf stands at nave-floor block (l, zl) in arrangement k of the reshelving section: TRUE a shelf,
         * FALSE open, null where the arrangement changes nothing (outside it, a cell's middle, its outer lines, arrangement 0).
         */
        public Boolean reshelf(int k, int l, int zl) {
            if (k <= 0 || !inReshelf(l, zl)) return null;
            int rl = l - StacksLayout.LB, ru = InsidePlan.across(zl) - StacksLayout.BASE[0], C = StacksLayout.CELL;
            int i = rl / C, J = ru / C;
            boolean vline = rl % C == 0, hline = ru % C == 0;
            if (!vline && !hline) return null;
            boolean[][] v = variant(k);
            if (vline && hline) {
                // a post: inside the section always a shelf
                return i > reI0 && i < reI0 + reW && J > 0 ? Boolean.TRUE : null;
            }
            if (vline) {
                if (i <= reI0 || i >= reI0 + reW) return null;
                return !v[0][(i - 1 - reI0) * StacksLayout.NJ + J];
            }
            if (J <= 0 || J >= StacksLayout.NJ || i < reI0 || i >= reI0 + reW) return null;
            return !v[1][(i - reI0) * StacksLayout.NJ + J - 1];
        }

        private boolean[][] variant(int k) {
            return variants[k];
        }

        /** The organ (not the door or eye) whose footprint covers block (l, zl) of floor f, or null. */
        Spot spotAt(int f, int l, int zl) {
            for (Spot s : spots.get(f)) {
                int dl = l - s.l(), dz = zl - s.z();
                double q = Math.sqrt(dl * dl + dz * dz);
                boolean in = switch (s.thing()) {
                    case BATTERY -> q < BATTERY_R + 0.6;
                    case SPAWNER -> q < DESK_R + 0.5;
                    case WELL -> q < WELL_R + 0.6;
                    case PAD -> q < PAD_R;
                    case INDEX -> dl == 0 && dz == 0;
                    default -> false;
                };
                if (in) return s;
            }
            return null;
        }

        /** The walk from the index stone to the great eye's rim, turn by turn: {floor, l, z} each. */
        public List<int[]> trail() {
            List<int[]> t = trail;
            if (t != null) return t;
            Spot from = L.spot(Thing.INDEX, 0);
            int[] dist = L.reach(0, EYE_AT - SOCKET_R - 2, 0, true);
            Map<Long, List<int[]>> up = new HashMap<>();
            for (Link k : links) {
                up.computeIfAbsent(key(k.floorA(), k.la(), k.za()), q -> new ArrayList<>()).add(new int[] {k.floorB(), k.lb(), k.zb()});
                up.computeIfAbsent(key(k.floorB(), k.lb(), k.zb()), q -> new ArrayList<>()).add(new int[] {k.floorA(), k.la(), k.za()});
            }
            List<int[]> walk = new ArrayList<>();
            int cf = from.floor(), cl = from.l(), cz = from.z();
            if (L.dist(dist, cf, cl, cz) < 0) {
                // the stone's own block isn't walked: start beside it
                int[][] dirs = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
                for (int[] dd : dirs) if (L.dist(dist, cf, cl + dd[0], cz + dd[1]) >= 0) { cl += dd[0]; cz += dd[1]; break; }
            }
            walk.add(new int[] {cf, cl, cz});
            int[][] dirs = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
            for (int steps = 0; steps < 4000 && L.dist(dist, cf, cl, cz) > 0; steps++) {
                int want = L.dist(dist, cf, cl, cz) - 1;
                int[] next = null;
                for (int[] dd : dirs) if (L.dist(dist, cf, cl + dd[0], cz + dd[1]) == want) { next = new int[] {cf, cl + dd[0], cz + dd[1]}; break; }
                if (next == null) {
                    List<int[]> to = up.get(key(cf, cl, cz));
                    if (to != null) for (int[] n : to) if (L.dist(dist, n[0], n[1], n[2]) == want) { next = n; break; }
                }
                if (next == null) break;
                cf = next[0]; cl = next[1]; cz = next[2];
                walk.add(next);
            }
            // keep the turns
            List<int[]> out = new ArrayList<>();
            for (int i = 0; i < walk.size(); i++) {
                if (i == 0 || i == walk.size() - 1) { out.add(walk.get(i)); continue; }
                int[] a = walk.get(i - 1), b = walk.get(i), c = walk.get(i + 1);
                boolean straight = a[0] == b[0] && b[0] == c[0] && b[1] - a[1] == c[1] - b[1] && b[2] - a[2] == c[2] - b[2];
                if (!straight) out.add(b);
            }
            trail = out;
            return out;
        }

        private static long key(int f, int l, int z) {
            return ((long) f << 40) ^ ((long) l << 20) ^ (z & 0xFFFFF);
        }
    }

    private static volatile Parts[] parts = new Parts[DISTRICTS];

    /** District d's parts in this world. */
    public static Parts parts(int d) {
        DistrictLayout L = layout(d);
        Parts[] c = parts;
        Parts p = c[d];
        if (p == null || p.L != L) {
            p = new Parts(L, RingLayouts.seed());
            c[d] = p;
        }
        return p;
    }

    /** The number of falling stacks district d has. */
    public static int fallGroups(int d) {
        return parts(d).groups.size();
    }

    /**
     * How close a player must come to set a falling stack off: within {@link #FALL_REACH} blocks along the hall of its
     * footprint (all it covers, {@code g}'s l0..l1, z0..z1) and {@link #FALL_ACROSS} across, on the nave floor (floor 0)
     * of its own district. Walking toward it down the way (or through a gap) sets it creaking; passing a few blocks off
     * its line, or on a gallery over it, does not.
     */
    public static final int FALL_REACH = 4, FALL_ACROSS = 2;

    /** Whether someone at (l, zl) on floor {@code floor} of a stack's own district sets falling stack {@code g} off. */
    public static boolean fallSetOff(int[] g, int floor, int l, int zl) {
        if (floor != 0) return false;
        int dl = Math.max(0, Math.max(g[0] - l, l - g[1])), dz = Math.max(0, Math.max(g[2] - zl, zl - g[3]));
        return dl <= FALL_REACH && dz <= FALL_ACROSS;
    }

    /**
     * Which arrangement district d's reshelving section stands in at time {@code t} (before any nudge): it moves on one
     * each time the Page-turn's front passes the section's far end (R4A, G4A), so the shelves slide behind the page.
     */
    public static int reshelvedAt(int d, long t) {
        Parts p = parts(d);
        if (p.reW <= 0) return 0;
        double at = Math.floorMod(start(d) + p.reEnd - TWO_OFFSET, TWO_LEN);
        long cyc = Math.floorDiv(t - InsideRules.PAGE_OFFSET, (long) InsideRules.PAGE_EVERY);
        long ph = t - InsideRules.PAGE_OFFSET - cyc * InsideRules.PAGE_EVERY;
        long passes = cyc + (Math.min(ph * InsideRules.PAGE_SPEED, TWO_LEN) > at ? 1 : 0);
        return (int) Math.floorMod(passes, (long) ARRANGEMENTS);
    }

    // ---- the blocks -------------------------------------------------------------------------------------------------

    static void column(int x, int z, int minY, int maxY, View v, Sink s) {
        int zl = z - TWO_Z, u = InsidePlan.across(zl);
        int lo = Math.max(minY, InsidePlan.BASE), hi = maxY - 1;
        if (u > TWO_HALF + WALL_THICK) return;
        if (u == TWO_HALF + WALL_THICK) {
            for (int y = lo; y <= hi; y++) s.put(x, y, z, Fill.BARRIER, 0);
            return;
        }
        int r = Math.floorMod(x, TWO_LEN), d = district(r), l = local(r);
        boolean clean = v.clean(d);
        if (u >= TWO_HALF) {
            wall(x, z, l, u, lo, hi, s);
            // nobody walks the wall's top round a shut door
            if (l == 1) for (int y = Math.max(lo, FLOOR + WALL + 1); y <= hi; y++) s.put(x, y, z, Fill.BARRIER, 0);
            return;
        }
        // the floor, ruled vellum over the deep tissue
        for (int y = lo; y <= Math.min(hi, FLOOR - 1); y++) s.put(x, y, z, Fill.TISSUE_DEEP, 0);
        if (l < 3) {
            if (in(FLOOR, lo, hi)) s.put(x, FLOOR, z, floorFill(r, l, zl, u), 0);
            bulkhead(x, z, u, l, zl, lo, hi, v.doorOpen(d), s);
            return;
        }
        Parts P = parts(d);
        if (P.L.ground(0, l, zl) == Ground.WALL) {
            pier(x, z, r, lo, hi, s);
            return;
        }
        double eye = Math.hypot(l + 0.5 - EYE_AT, zl + 0.5);
        for (int f = 0; f < FLOORS; f++) {
            if (f == 0 && eye < SOCKET_R + 1) {
                socket(x, z, eye, zl + 0.5, v.eyeOpen(d), lo, hi, s);
                continue;
            }
            floor(x, z, r, l, zl, u, f, d, P, v, clean, lo, hi, s);
        }
    }

    /** Ground that bears a deck (a floor of the maze, a rail, a shelf's foot), so a shelf under it rises to meet it. */
    static boolean decked(Ground g) {
        return g != Ground.VOID && g != Ground.HOLE && g != Ground.PULL;
    }

    /** One floor of a column: its deck, what stands on it (a shelf, a rail, an organ), and the links between floors. */
    static void floor(int x, int z, int r, int l, int zl, int u, int f, int d, Parts P, View v, boolean clean, int lo, int hi, Sink s) {
        int y = levelY(f);
        Spot o = P.spotAt(f, l, zl);
        if (o != null) {
            organ(x, z, r, l, zl, u, f, o, d, v, lo, hi, s);
            return;
        }
        DistrictLayout L = P.L;
        Ground g = L.ground(f, l, zl);
        int top = f == 3 ? FLOOR + WALL - 1 : f < 3 && decked(L.ground(f + 1, l, zl)) ? levelY(f + 1) - 1 : Math.min(y + SHELF_H, levelY(f + 1) - 1);
        if (f == 0) {
            Boolean shelf = P.reshelf(v.reshelved(d), l, zl);
            if (shelf != null) g = shelf ? Ground.SHELF : Ground.RESHELF;
        }
        // links between floors: which one this block is in, and whether its deck is cut here for the stair or ladder
        int lk = P.link[idx(l, zl)];
        Link link = lk >= 0 ? P.links.get(lk >> 2) : null;
        int role = lk & 3;
        boolean cut = link != null && role == 0 && link.way() != Way.LIFT && Math.max(link.floorA(), link.floorB()) == f && cutDeck(link, l, zl);
        switch (g) {
            case VOID, HOLE -> { }
            case WALL -> {
                for (int yy = Math.max(lo, y); yy <= Math.min(hi, top); yy++) s.put(x, yy, z, Fill.PLATE, 0);
            }
            case SHELF -> {
                deck(x, z, r, l, zl, u, f, false, lo, hi, s);
                int lean = f == 0 ? P.leanAt(l, zl) : -1;
                if (lean >= 0 && !v.fallen(d, lean)) leaning(x, z, r, l, zl, y + 1, top, P.groups.get(lean), lo, hi, s);
                else if (lean >= 0) emptied(x, z, r, l, zl, y + 1, top, P.groups.get(lean), lo, hi, s);
                else shelf(x, z, r, zl, y + 1, top, false, lo, hi, s);
            }
            case RAIL -> {
                deck(x, z, r, l, zl, u, f, false, lo, hi, s);
                if (in(y + 1, lo, hi)) s.put(x, y + 1, z, Fill.RAIL, clean ? 1 : 0);
            }
            case PULL -> {
                // a shelf pulled out lies flat across the gap
                if (v.pulled(d, P.bridgeAt(l, zl)) && in(y, lo, hi)) s.put(x, y, z, Fill.SHELF, 0);
            }
            case LOCK -> {
                deck(x, z, r, l, zl, u, f, false, lo, hi, s);
                // a locked passage: glass cases of specimens, floor to the shelves' top
                if (!v.lockOpen(d)) {
                    for (int yy = Math.max(lo, y + 1); yy <= Math.min(hi, top); yy++) s.put(x, yy, z, Fill.SPECIMEN, (int) (hash(r, zl, 47 + yy) * 4));
                }
            }
            default -> {
                if (!cut) deck(x, z, r, l, zl, u, f, g == Ground.READING, lo, hi, s);
            }
        }
        if (f == 0) {
            int fg = P.fallAt(l, zl);
            if (fg >= 0) stack(x, z, r, l, zl, u, P.groups.get(fg >> 2), fg & 3, v.fallen(d, fg >> 2), lo, hi, s);
            int m = P.markAt(l, zl);
            if (m >= 0) {
                boolean lit = v.lockOpen(d) || P.rank(m) < v.marks(d);
                for (int yy = Math.max(lo, FLOOR + 2); yy <= Math.min(hi, FLOOR + 3); yy++) s.put(x, yy, z, Fill.INDEX, lit ? 1 : 0);
            }
        }
        if (f == 3) {
            int pm = P.pullAt(l, zl);
            if (pm >= 0) {
                boolean out = v.pulled(d, P.pulls.get(pm)[2]);
                for (int yy = Math.max(lo, y + 1); yy <= Math.min(hi, y + 3); yy++) {
                    s.put(x, yy, z, yy == y + 2 ? Fill.INDEX : yy == y + 3 ? Fill.SHELF : Fill.BOOKS, yy == y + 2 ? (out ? 0 : 1) : (int) (hash(r, zl, 48) * 4));
                }
            }
        }
        if (link != null) link(x, z, l, zl, f, link, role, lo, hi, s);
    }

    /** A floor's deck: ruled vellum on the nave's floor (and a reading room's), gold plate on the galleries. */
    static void deck(int x, int z, int r, int l, int zl, int u, int f, boolean reading, int lo, int hi, Sink s) {
        int y = levelY(f);
        if (!in(y, lo, hi)) return;
        if (f == 0) s.put(x, y, z, floorFill(r, l, zl, u), 0);
        else if (reading) s.put(x, y, z, Math.floorMod(l, 4) == 0 || Math.floorMod(zl, 4) == 0 ? Fill.INK : Fill.VELLUM, 0);
        else s.put(x, y, z, Fill.PLATE, 0);
    }

    // ---- links: spiral stairs, rolling ladders, the book lift ---------------------------------------------------------

    /** The spiral's eight places round its newel, in the order you climb them ({dl, du} in the cell). */
    static final int[][] SPIRAL = {{0, 0}, {1, 0}, {2, 0}, {2, 1}, {2, 2}, {1, 2}, {0, 2}, {0, 1}};

    /** A block's place in a link's cell: {dl, du} (du -1 for the shelf a ladder leans on). */
    static int[] inCell(Link k, int l, int zl) {
        return new int[] {l - k.la() + 1, InsidePlan.across(zl) - InsidePlan.across(k.za()) + 1};
    }

    static int spiralAt(int dl, int du) {
        for (int i = 0; i < 8; i++) if (SPIRAL[i][0] == dl && SPIRAL[i][1] == du) return i;
        return -1;
    }

    /** Whether the upper floor's deck is cut at this block of a stair's or ladder's cell (headroom, the ladder's hole). */
    static boolean cutDeck(Link k, int l, int zl) {
        int[] c = inCell(k, l, zl);
        if (k.way() == Way.LADDER) return c[0] == 1 && c[1] == 0;
        int p = spiralAt(c[0], c[1]);
        if (p < 0) return false;
        int H = levelY(Math.max(k.floorA(), k.floorB())) - levelY(Math.min(k.floorA(), k.floorB()));
        // the top step stands in the deck; the four under it need headroom
        for (int st = p; st < H; st += 8) if (st >= H - 5) return true;
        return false;
    }

    /** The way along the ring a step or ladder faces, from a direction in the cell (+l, +u), for the cell's side. */
    static int facing(int dl, int du, int side) {
        if (dl > 0) return 1;
        if (dl < 0) return 3;
        boolean south = (du > 0) == (side == 1);
        return south ? 2 : 0;
    }

    /** What a link puts in this block: drawn with its lower floor (the steps, the newel, the ladder) and the lift's decks. */
    static void link(int x, int z, int l, int zl, int f, Link k, int role, int lo, int hi, Sink s) {
        int fa = Math.min(k.floorA(), k.floorB()), fb = Math.max(k.floorA(), k.floorB());
        int ya = levelY(fa), yb = levelY(fb), side = k.za() >= 0 ? 1 : 0;
        int[] c = inCell(k, l, zl);
        if (k.way() == Way.LIFT) {
            // the lift's platform, at the nave's floor and at the upper stacks' deck: ribbed plate round a lamp
            if (f == fa || f == fb) {
                int y = f == fa ? ya : yb;
                if (in(y, lo, hi)) s.put(x, y, z, c[0] == 1 && c[1] == 1 ? Fill.LAMP : Fill.PLATE_RIB, 0);
            }
            return;
        }
        if (f != fa) return;
        if (role == 1) {
            // the shelf a ladder leans on, solid all the way up
            for (int y = Math.max(lo, ya + 1); y <= Math.min(hi, yb - 1); y++) s.put(x, y, z, Fill.SHELF, 0);
            return;
        }
        if (k.way() == Way.LADDER) {
            if (c[0] != 1 || c[1] != 0) return;
            int face = facing(0, 1, side);
            for (int y = Math.max(lo, ya + 1); y <= Math.min(hi, yb); y++) s.put(x, y, z, Fill.LADDER, face);
            return;
        }
        // a spiral stair round a newel, a step up a block each place round
        int H = yb - ya;
        if (c[0] == 1 && c[1] == 1) {
            for (int y = Math.max(lo, ya + 1); y <= Math.min(hi, yb - 1); y++) s.put(x, y, z, Fill.SHELF, 0);
            return;
        }
        int p = spiralAt(c[0], c[1]);
        if (p < 0) return;
        int[] next = SPIRAL[(p + 1) % 8];
        int face = facing(next[0] - c[0], next[1] - c[1], side);
        for (int st = p; st < H; st += 8) {
            int y = ya + 1 + st;
            if (in(y, lo, hi)) s.put(x, y, z, Fill.STAIR, face);
        }
    }

    // ---- falling stacks -----------------------------------------------------------------------------------------------

    /**
     * Falling stacks: standing, a nave stack stands flush in the shelf at the nave's edge like any other ({@link #leaning}
     * draws it there, its tell only up close: books working loose a pixel or two, a cracked board sagging), and the
     * screen's ends sag over its gap as a lintel, as loose; fallen, its books lie across the way (a gap's fill it with a
     * heap two high). Nothing of a standing stack stands out in the way.
     */
    static void stack(int x, int z, int r, int l, int zl, int u, int[] g, int role, boolean down, int lo, int hi, Sink s) {
        switch (role) {
            case 2 -> {
                if (down && in(FLOOR + 1, lo, hi)) s.put(x, FLOOR + 1, z, Fill.BOOKS, (int) (hash(r, zl, 50) * 4));
            }
            case 3 -> {
                if (down) {
                    for (int y = Math.max(lo, FLOOR + 1); y <= Math.min(hi, FLOOR + 2); y++) s.put(x, y, z, Fill.BOOKS, (int) (hash(r, zl * 3 + y, 52) * 4));
                    // where the lintel hung: a broken stub of its top board off each side of the gap, facing in
                    if (l == g[5] && (zl == g[2] || zl == g[3]) && in(FLOOR + SHELF_H, lo, hi))
                        s.put(x, FLOOR + SHELF_H, z, Fill.SHELF, Looks.tornTag(Looks.TORN_STUB, zl == g[2] ? 2 : 0));
                } else if (l == g[5]) {
                    // the lintel faces along the hall, east or west, as the hash has it
                    int face = hash(r, zl, 54) < 0.5f ? 1 : 3;
                    for (int y = Math.max(lo, FLOOR + 9); y <= Math.min(hi, FLOOR + SHELF_H); y++) {
                        int shuffle = (int) (hash(r, y, 53) * 4);
                        if (y == FLOOR + SHELF_H) s.put(x, y, z, Fill.SHELF, Looks.looseTag(0, face));
                        else s.put(x, y, z, Fill.BOOKS, hash(r, zl * 5 + y, 55) < 0.45f ? Looks.looseTag(shuffle, face) : shuffle);
                    }
                }
            }
            default -> { }
        }
    }

    /**
     * The shelf a nave stack stands flush in while it stands: the shelf as any other, but its books only (no jar, no
     * lamp), the board over its middle course cracked and sagging (over the run's middle) and some of its books working
     * loose toward the way.
     */
    static void leaning(int x, int z, int r, int l, int zl, int y0, int y1, int[] g, int lo, int hi, Sink s) {
        int face = g[6] == 0 ? 2 : 0;
        boolean middle = l == (g[0] + g[1]) / 2;
        for (int y = Math.max(lo, y0); y <= Math.min(hi, y1); y++) {
            int k = Math.floorMod(y - y0, 4), course = (y - y0) / 4;
            int shuffle = (int) (hash(r, zl * 31 + course, 43) * 5) % 4;
            if (y == y1 || k == 3) {
                // the board over the middle course cracked and sagging: over the run's middle, and now and then beside it
                boolean cracked = course == 1 && y != y1 && (middle || hash(r, zl, 57) < 0.3f);
                s.put(x, y, z, Fill.SHELF, cracked ? Looks.looseTag(0, face) : 0);
            } else {
                // the middle course works loosest (the middle book of the run always), the lowest a little
                float loose = course == 1 ? 0.4f : course == 0 ? 0.15f : 0f;
                boolean out = (middle && course == 1 && k == 1) || hash(r, zl * 7 + y, 56) < loose;
                s.put(x, y, z, Fill.BOOKS, out ? Looks.looseTag(shuffle, face) : shuffle);
            }
        }
    }

    /**
     * The shelf a nave stack fell out of, while it lies fallen: torn out to its bare back panel. The boards across the
     * run are gone but for a splintered lip along the back and a bent bracket, their broken ends sticking out of the
     * shelf either side; the books are gone but for a few left leaning on a lip (now and then a torn page hanging); the
     * top board stays, cracked and sagging over the hollow. When the stack stands back up the shelf refills ({@link #leaning}).
     */
    static void emptied(int x, int z, int r, int l, int zl, int y0, int y1, int[] g, int lo, int hi, Sink s) {
        int face = g[6] == 0 ? 2 : 0;
        // a board's broken end shows on the model's left (west when it faces south; the model turns with its facing)
        boolean south = face == 2;
        int end = l == g[0] ? (south ? Looks.TORN_LEFT : Looks.TORN_RIGHT)
                : l == g[1] ? (south ? Looks.TORN_RIGHT : Looks.TORN_LEFT) : Looks.TORN_GONE;
        for (int y = Math.max(lo, y0); y <= Math.min(hi, y1); y++) {
            int k = Math.floorMod(y - y0, 4);
            if (y == y1) {
                s.put(x, y, z, Fill.SHELF, Looks.looseTag(0, face));
            } else if (k == 3) {
                s.put(x, y, z, Fill.SHELF, Looks.tornTag(end, face));
            } else {
                // just over a board's lip a few books are left leaning (0, 1); higher the hollow is bare (3), now and then
                // a torn page hanging in it (2)
                int left = k == 0 ? (int) (hash(r, zl * 7 + y, 58) * 2) : hash(r, zl * 7 + y, 59) < 0.2f ? 2 : 3;
                s.put(x, y, z, Fill.BOOKS, Looks.tornTag(left, face));
            }
        }
    }

    // ---- the floor and its shelves ------------------------------------------------------------------------------------

    /** The floor's top: ruled lines along the hall, and lines of its writing across the nave. */
    static Fill floorFill(int r, int l, int zl, int u) {
        if (u == NAVE - 1 || u == 6) return Fill.INK;
        // lines of its writing: words along the hall on every third row
        if (u >= 2 && u < NAVE - 2 && u != 5 && u != 7 && Math.floorMod(zl, 3) == 0 && Math.floorMod(r, 6) != 5 && hash(r / 6, zl, 41) > 0.3) return Fill.INK;
        return Fill.VELLUM;
    }

    /** A shelf: boards every four up and at the open end, books between, now and then a specimen in its glass or a lamp. */
    static void shelf(int x, int z, int r, int zl, int y0, int y1, boolean end, int lo, int hi, Sink s) {
        for (int y = Math.max(lo, y0); y <= Math.min(hi, y1); y++) {
            boolean board = end || y == y1 || Math.floorMod(y - y0, 4) == 3;
            if (board) {
                s.put(x, y, z, Fill.SHELF, 0);
            } else {
                float h = hash(r, zl * 31 + (y - y0) / 4, 43);
                if (Math.floorMod(y - y0, 4) == 1 && hash(r, zl * 7 + y, 46) > 0.985f) s.put(x, y, z, Fill.LAMP, 0);
                else if (h > 0.82f) s.put(x, y, z, Fill.SPECIMEN, (int) (hash(r, zl, 44 + y) * 4));
                else s.put(x, y, z, Fill.BOOKS, (int) (h * 5) % 4);
            }
        }
    }

    /** The end of the maze's wings at the bulkheads: a plate pier, floor to the walls' cap. */
    static void pier(int x, int z, int r, int lo, int hi, Sink s) {
        int topY = FLOOR + WALL;
        for (int y = Math.max(lo, FLOOR); y <= Math.min(hi, topY); y++) {
            s.put(x, y, z, y == topY ? Fill.PLATE_DARK : y == FLOOR ? Fill.TISSUE_DEEP : y == G1 || y == G2 || y == G3 ? Fill.PLATE_RIB : Fill.PLATE, 0);
        }
    }

    /** A shelving wall: books on boards up to the cap, margins cut into it at each floor, lit at the back. */
    static void wall(int x, int z, int l, int u, int lo, int hi, Sink s) {
        int topY = FLOOR + WALL;
        int k = Math.floorMod(l - MARGIN_AT, MARGIN_EVERY);
        boolean marginCol = k < MARGIN_W && l > 3;
        for (int y = lo; y <= Math.min(hi, topY); y++) {
            if (y <= FLOOR || y == topY) {
                s.put(x, y, z, y == topY ? Fill.PLATE_DARK : Fill.TISSUE_DEEP, 0);
                continue;
            }
            int h = y - levelY(floorAt(y));
            boolean margin = marginCol && h >= 1 && h <= MARGIN_H;
            if (margin && u < TWO_HALF + MARGIN_DEEP) continue;
            if (margin && u == TWO_HALF + MARGIN_DEEP) {
                s.put(x, y, z, k == 1 && h == 3 ? Fill.LAMP : Fill.PLATE, 0);
                continue;
            }
            if (u == TWO_HALF) {
                boolean board = y == G1 || y == G2 || y == G3 || Math.floorMod(y - FLOOR, 4) == 0;
                s.put(x, y, z, board ? Fill.SHELF : Fill.BOOKS, board ? 0 : (int) (hash(x, y, 45) * 4));
            } else {
                s.put(x, y, z, Fill.TISSUE_DEEP, 0);
            }
        }
    }

    // ---- organs ---------------------------------------------------------------------------------------------------

    /** An organ on its floor: its deck, and it (a battery's lamp, a desk, a well, the pad, the index stone). */
    static void organ(int x, int z, int r, int l, int zl, int u, int f, Spot o, int d, View v, int lo, int hi, Sink s) {
        int base = levelY(f);
        int dl = l - o.l(), dz = zl - o.z();
        double q = Math.sqrt(dl * dl + dz * dz);
        if (o.thing() == Thing.PAD) {
            if (in(base, lo, hi)) s.put(x, base, z, q > PAD_R - 1 ? Fill.PAD_RING : q < 1.5 ? Fill.PAD_CORE : Fill.PAD, v.padLit(d) ? 1 : 0);
            return;
        }
        deck(x, z, r, l, zl, u, f, false, lo, hi, s);
        switch (o.thing()) {
            case BATTERY -> {
                if (in(base + 1, lo, hi)) s.put(x, base + 1, z, Fill.PLATE_DARK, 0);
                if (q < 1.6) {
                    int level = v.battery(d, o.index());
                    for (int y = Math.max(lo, base + 2); y <= Math.min(hi, base + 6); y++) s.put(x, y, z, q < 0.8 ? Fill.BATTERY_CORE : Fill.BATTERY_SHELL, level | (y == base + 6 ? Looks.TIP : 0));
                    if (q < 0.8 && in(base + 7, lo, hi)) s.put(x, base + 7, z, Fill.PLATE_DARK, 0);
                }
            }
            case SPAWNER -> {
                boolean clean = v.deskClean(d, o.index());
                // a copying desk: a slanted top on a block of marrow, a lit core standing out of it
                int top = q < 0.8 ? base + 4 : base + (q < 2 ? 2 : 1);
                for (int y = Math.max(lo, base + 1); y <= Math.min(hi, top); y++) s.put(x, y, z, q < 0.8 ? Fill.MARROW_CORE : y == top ? Fill.DESK : Fill.MARROW, clean ? 1 : 0);
            }
            case WELL -> {
                if (q >= WELL_R - 0.5) {
                    if (in(base + 1, lo, hi)) s.put(x, base + 1, z, Fill.WELL_RIM, 0);
                } else {
                    int level = v.well(d, o.index());
                    if (in(base + 1, lo, hi) && (level == 2 || (level == 1 && q < 1.5))) s.put(x, base + 1, z, Fill.FONT, 0);
                    else if (in(base + 1, lo, hi)) s.put(x, base + 1, z, Fill.WELL_BED, 0);
                }
            }
            case INDEX -> {
                // a carved lectern: its pedestal, and its head with the glyph on its slanted face
                for (int y = Math.max(lo, base + 1); y <= Math.min(hi, base + 2); y++) {
                    s.put(x, y, z, Fill.INDEX, (v.indexLit(d) ? 1 : 0) | (y == base + 1 ? Looks.LECTERN_BASE : Looks.LECTERN_HEAD));
                }
            }
            default -> { }
        }
    }

    // ---- the bulkhead and the eye -----------------------------------------------------------------------------------

    static void bulkhead(int x, int z, int u, int l, int zl, int lo, int hi, boolean open, Sink s) {
        int topY = FLOOR + WALL;
        int door = RingPlan.DOOR_R;
        double mid = FLOOR + 1 + door;
        for (int y = Math.max(lo, FLOOR + 1); y <= Math.min(hi, topY); y++) {
            double dy = y + 0.5 - mid, dz = zl + 0.5, rr = Math.hypot(dy, dz);
            if (rr < door) {
                if (open) continue;
                double ang = Math.atan2(dy, dz) + rr * 0.18;
                double k = (ang / (Math.PI * 2) + 1) * 8;
                double frac = k - Math.floor(k);
                s.put(x, y, z, Fill.DOOR_LID, frac < 0.2 || rr < 0.8 ? 2 : ((int) Math.floor(k)) & 1);
            } else if (rr < door + 1.5) {
                s.put(x, y, z, Fill.DOOR_RIM, open ? 1 : 0);
            } else if (y == topY) {
                s.put(x, y, z, Fill.PLATE_DARK, 0);
            } else {
                s.put(x, y, z, u % 12 == 0 ? Fill.PLATE_RIB : Fill.PLATE, 0);
            }
        }
        // the floors end at it: the iris door is the only way on (Jams: no way round it)
        if (l == 1) for (int y = Math.max(lo, topY + 1); y <= hi; y++) s.put(x, y, z, Fill.BARRIER, 0);
    }

    static void socket(int x, int z, double rr, double zc, boolean open, int lo, int hi, Sink s) {
        int R = SOCKET_R;
        if (rr >= R) {
            if (in(FLOOR, lo, hi)) s.put(x, FLOOR, z, Fill.SOCKET_RIM, 0);
            if (in(FLOOR + 1, lo, hi)) s.put(x, FLOOR + 1, z, Fill.SOCKET_RIM, 0);
            return;
        }
        if (open) {
            if (in(FLOOR, lo, hi)) s.put(x, FLOOR, z, rr > R * 0.86 ? Fill.LENS_RIM : Fill.LENS, 0);
            for (int y = Math.max(lo, FLOOR - InsidePlan.PIT + 1); y <= Math.min(hi, FLOOR - 1); y++) s.put(x, y, z, Fill.HOLLOW, 0);
            if (in(FLOOR - InsidePlan.PIT, lo, hi)) s.put(x, FLOOR - InsidePlan.PIT, z, rr < R * 0.3 ? Fill.PUPIL : Fill.IRIS, 0);
            return;
        }
        Fill f = rr > R * 0.9 ? Fill.SOCKET_RIM : rr > R * 0.8 || Math.abs(zc) < 0.9 ? Fill.SOCKET_SEAM : Fill.SOCKET_LID;
        if (in(FLOOR, lo, hi)) s.put(x, FLOOR, z, f, 0);
    }

    private static boolean in(int y, int lo, int hi) {
        return y >= lo && y <= hi;
    }
}
