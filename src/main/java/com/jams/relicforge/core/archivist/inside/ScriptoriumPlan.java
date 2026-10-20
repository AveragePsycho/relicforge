package com.jams.relicforge.core.archivist.inside;

import com.jams.relicforge.core.archivist.inside.InsidePlan.Fill;
import com.jams.relicforge.core.archivist.inside.InsidePlan.Sink;
import com.jams.relicforge.core.archivist.inside.RingPlan.Feature;
import com.jams.relicforge.core.archivist.inside.RingPlan.Kind;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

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
 * A). A band 980 round and 64 wide in six districts. The narrowest ring has no floor of its own (T6A): each district is
 * a run of great pages hung on chains from the walls' tops over the drop, a landing at its bulkhead and five pages,
 * their edges curled, bridged across the gaps by quill shafts. Fall between them and you land on ring two below. On the
 * pages: lecterns under canopies (cover from the Gaze, T4A), and the district's organs (T5A): a wax-sealed folio door
 * in its bulkhead, three inkwells (its batteries), two quill racks (its spawners), two Font wells, a seal, the
 * put-back pad on the landing, and its great eye in the middle page. The pages are written over in its hand.
 *
 * <p>Positions: {@code l} along the district from its bulkhead, {@code zl} across from the band's middle (z - THREE_Z),
 * {@code u} counting out from the middle (0 for the two middle rows). Pure and periodic round the ring.
 */
public final class ScriptoriumPlan {
    private ScriptoriumPlan() {}

    public static final int DISTRICTS = 6, DLEN = THREE_LEN / DISTRICTS;
    /** The landing at the bulkhead; then pages {@link #PAGE} long every {@link #PERIOD}, from {@link #FIRST}. */
    public static final int LANDING = 10, FIRST = 12, PAGE = 24, PERIOD = 30, PAGES = 5;
    /** How far across a page reaches (the gap to the walls is the drop too), and its curled edge. */
    public static final int PAGE_HALF = 26, CURL = 2;
    /** Quill shafts across each gap: how wide, and how many. */
    public static final int SHAFT = 3, SHAFTS = 2;
    /** The great eye, in the middle page. */
    public static final int EYE_AT = FIRST + 2 * PERIOD + PAGE / 2, SOCKET_R = 9;
    /** Lecterns under canopies {along, zl}; a canopy's half size and how high it stands. */
    public static final int[][] CANOPIES = {{20, 12}, {52, -12}, {112, -14}, {146, 12}};
    public static final int CANOPY = 4, CANOPY_H = 8;

    /** Organs {along, zl}. */
    public static final int[][] INKWELLS = {{28, -16}, {118, 16}, {150, -16}};
    public static final int[][] RACKS = {{58, 16}, {120, -2}};
    public static final int[][] WELLS = {{30, 4}, {140, -4}};
    public static final int[] SEAL = {62, -16};
    public static final int[] PAD = {6, 0};
    public static final int INKWELL_R = 2, RACK_R = 3, WELL_R = 3, PAD_R = 3;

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

    // ---- what's in it, as features (ring one's kinds: inkwells are BATTERY, quill racks SPAWNER, the seal INDEX) -----

    private static final List<Feature> FEATURES = build();

    private static List<Feature> build() {
        List<Feature> out = new ArrayList<>();
        for (int d = 0; d < DISTRICTS; d++) {
            int s = start(d);
            out.add(new Feature(Kind.DOOR, d, 0, wrap(s + 1), 0, RingPlan.DOOR_R));
            out.add(new Feature(Kind.SOCKET, d, 0, wrap(s + EYE_AT), 0, SOCKET_R));
            for (int i = 0; i < INKWELLS.length; i++) out.add(new Feature(Kind.BATTERY, d, i, wrap(s + INKWELLS[i][0]), INKWELLS[i][1], INKWELL_R));
            for (int i = 0; i < RACKS.length; i++) out.add(new Feature(Kind.SPAWNER, d, i, wrap(s + RACKS[i][0]), RACKS[i][1], RACK_R));
            for (int i = 0; i < WELLS.length; i++) out.add(new Feature(Kind.WELL, d, i, wrap(s + WELLS[i][0]), WELLS[i][1], WELL_R));
            out.add(new Feature(Kind.PAD, d, 0, wrap(s + PAD[0]), PAD[1], PAD_R));
            out.add(new Feature(Kind.INDEX, d, 0, wrap(s + SEAL[0]), SEAL[1], 2));
        }
        return Collections.unmodifiableList(out);
    }

    public static List<Feature> features() {
        return FEATURES;
    }

    public static Feature feature(Kind kind, int district, int index) {
        for (Feature f : FEATURES) if (f.kind() == kind && f.district() == district && f.index() == index) return f;
        return null;
    }

    /** The y someone stands at on a page (one over it). */
    public static final int STAND = FLOOR + 1;

    /**
     * The feature at ring three's (x, y, z) (world z), within {@code slack} of its footprint and from the page to
     * {@code reach} over it; null if none.
     */
    public static Feature at(double x, double y, double z, double slack, double reach) {
        if (y < FLOOR - 1 || y > FLOOR + reach) return null;
        double zl = z - THREE_Z;
        Feature best = null;
        double bestD = Double.MAX_VALUE;
        for (Feature f : FEATURES) {
            double dr = toward(f.r(), (int) Math.floor(x)) + (x - Math.floor(x)), dz = zl - f.z();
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

    /** Whether (x, y, z) (world z) is under cover from the Gaze: beneath a lectern's canopy, or in a bulkhead's doorway. */
    public static boolean underCover(double x, double y, double z) {
        int r = wrap((int) Math.floor(x)), l = local(r), zl = (int) Math.floor(z) - THREE_Z;
        if (y < FLOOR || y > FLOOR + CANOPY_H) return false;
        if (l < 3 && Math.abs(zl + 0.5) < RingPlan.DOOR_R) return true;
        for (int[] c : CANOPIES) if (Math.abs(l - c[0]) <= CANOPY && Math.abs(zl - c[1]) <= CANOPY) return true;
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

    /** Which page {@code l} is on (0..4), or -1 between pages (on the landing: -2). */
    public static int page(int l) {
        if (l < LANDING) return -2;
        int k = (l - FIRST) / PERIOD;
        if (l < FIRST || k >= PAGES) return -1;
        return l - FIRST - k * PERIOD < PAGE ? k : -1;
    }

    /** Whether there's footing at (l, u): the landing, a page, or a quill shaft across a gap. */
    public static boolean footing(int d, int l, int zl) {
        int u = InsidePlan.across(zl);
        if (u >= PAGE_HALF) return false;
        if (l < LANDING || page(l) >= 0) return true;
        return shaft(d, l, zl);
    }

    /** A quill shaft across the gap before page {@code k}: its middle across, which wanders from gap to gap. */
    static int shaftAt(int d, int gap, int i) {
        float h = hash(d * 7 + gap, i, 61);
        int lane = PAGE_HALF - 6;
        return (int) ((i == 0 ? -1 : 1) * (4 + h * (lane - 4)));
    }

    /** Whether (l, zl) lies on a quill shaft across a gap (the gap after the landing counts). */
    static boolean shaft(int d, int l, int zl) {
        int gap = l < FIRST ? 0 : (l - FIRST) / PERIOD + 1;
        if (gap > PAGES) gap = PAGES;
        for (int i = 0; i < SHAFTS; i++) {
            int m = shaftAt(d, gap, i);
            if (zl >= m - SHAFT / 2 && zl <= m + SHAFT / 2) return true;
        }
        return false;
    }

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
        chains(x, z, l, u, lo, hi, s);
        int k = page(l);
        if (k == -1) {
            // the gap: a quill shaft laid across it (tag 2: along the band), or the drop to ring two
            if (shaft(d, l, zl) && u < PAGE_HALF && in(FLOOR, lo, hi)) s.put(x, FLOOR, z, Fill.QUILL, 2);
            return;
        }
        if (u >= PAGE_HALF) return;
        // the page: vellum a block thick, written over, its edges curled up
        if (in(FLOOR, lo, hi)) s.put(x, FLOOR, z, pageFill(r, l, zl, u, k, v.sealed(d), clean), 0);
        if (in(FLOOR - 1, lo, hi) && k >= 0) s.put(x, FLOOR - 1, z, Fill.VELLUM, 0);
        if (k == -2) {
            // the landing stands on the wall's footing: deep under it
            for (int y = Math.max(lo, FLOOR - 6); y <= Math.min(hi, FLOOR - 1); y++) s.put(x, y, z, Fill.PLATE_DARK, 0);
        }
        int edge = u - (PAGE_HALF - CURL);
        if (edge >= 0) {
            for (int y = FLOOR + 1; y <= FLOOR + edge + 1; y++) if (in(y, lo, hi)) s.put(x, y, z, Fill.VELLUM, 0);
            return;
        }
        int pl = l - FIRST - Math.max(0, k) * PERIOD;
        if (k >= 0 && (pl == 0 || pl == PAGE - 1) && u >= PAGE_HALF - CURL - 1) {
            if (in(FLOOR + 1, lo, hi)) s.put(x, FLOOR + 1, z, Fill.VELLUM, 0);
        }
        double lc = l + 0.5, zc = zl + 0.5;
        double eye = Math.hypot(lc - EYE_AT, zc);
        if (eye < SOCKET_R + 1) {
            socket(x, z, eye, zc, v.eyeOpen(d), lo, hi, s);
            return;
        }
        if (organs(x, z, l, zl, u, d, v, lo, hi, s)) return;
        canopies(x, z, l, zl, clean, lo, hi, s);
    }

    /** A page's face: ruled vellum, lines of its writing across it (stilled straight once the district's seal is poured). */
    static Fill pageFill(int r, int l, int zl, int u, int k, boolean sealed, boolean clean) {
        if (k == -2) return Fill.PLATE;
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
    static void chains(int x, int z, int l, int u, int lo, int hi, Sink s) {
        int pl = l < FIRST ? -1 : (l - FIRST) % PERIOD;
        boolean corner = l >= FIRST && (pl == 1 || pl == PAGE - 2) && (l - FIRST) / PERIOD < PAGES;
        if (!corner || u < PAGE_HALF - 1) return;
        // from (u = PAGE_HALF - 1, FLOOR + 1) up to (u = THREE_HALF - 1, FLOOR + WALL)
        double t0 = (u - (PAGE_HALF - 1)) / (double) (THREE_HALF - PAGE_HALF), t1 = (u + 1 - (PAGE_HALF - 1)) / (double) (THREE_HALF - PAGE_HALF);
        int y0 = FLOOR + 1 + (int) Math.floor(t0 * (WALL - 1)), y1 = FLOOR + 1 + (int) Math.ceil(Math.min(1, t1) * (WALL - 1));
        for (int y = Math.max(lo, y0); y <= Math.min(hi, y1); y++) s.put(x, y, z, Fill.CHAIN, 0);
    }

    /** A lectern under its canopy: a stand with a slanted book, four posts, a gold-leafed roof (cover from the Gaze). */
    static void canopies(int x, int z, int l, int zl, boolean clean, int lo, int hi, Sink s) {
        for (int[] c : CANOPIES) {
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
            s.put(x, y, z, lamp ? Fill.LAMP : script ? Fill.INK : Math.floorMod(l, 15) == 0 ? Fill.PLATE_RIB : Fill.PLATE, 0);
        }
    }

    // ---- organs ---------------------------------------------------------------------------------------------------

    static boolean organs(int x, int z, int l, int zl, int u, int d, View v, int lo, int hi, Sink s) {
        double lc = l + 0.5, zc = zl + 0.5;
        for (int i = 0; i < INKWELLS.length; i++) {
            int[] b = INKWELLS[i];
            double q = Math.hypot(lc - b[0], zc - b[1]);
            if (q < INKWELL_R + 0.6) {
                // an inkwell of Font: a dark pot, its glass full as it's charged
                int level = v.inkwell(d, i);
                if (q >= 1.6) {
                    for (int y = Math.max(lo, FLOOR + 1); y <= Math.min(hi, FLOOR + 2); y++) s.put(x, y, z, Fill.PLATE_DARK, 0);
                } else {
                    for (int y = Math.max(lo, FLOOR + 1); y <= Math.min(hi, FLOOR + 4); y++) s.put(x, y, z, q < 0.8 ? Fill.BATTERY_CORE : Fill.BATTERY_SHELL, level);
                    if (q < 0.8 && in(FLOOR + 5, lo, hi)) s.put(x, FLOOR + 5, z, Fill.QUILL, 1);
                }
                return true;
            }
        }
        for (int i = 0; i < RACKS.length; i++) {
            int[] b = RACKS[i];
            double q = Math.hypot(lc - b[0], zc - b[1]);
            if (q < RACK_R + 0.5) {
                boolean clean = v.rackClean(d, i);
                // a quill rack: a block of marrow, quills standing out of it, the tallest its lit core
                if (in(FLOOR + 1, lo, hi)) s.put(x, FLOOR + 1, z, Fill.MARROW, clean ? 1 : 0);
                boolean quill = q < 0.8 || (q < RACK_R - 0.5 && Math.floorMod(l + zl, 2) == 0);
                int top = q < 0.8 ? FLOOR + 7 : FLOOR + 3 + (int) (hash(l, zl, 65) * 3);
                if (quill) for (int y = Math.max(lo, FLOOR + 2); y <= Math.min(hi, top); y++) s.put(x, y, z, q < 0.8 ? Fill.MARROW_CORE : Fill.QUILL, q < 0.8 ? (clean ? 1 : 0) : 0);
                return true;
            }
        }
        for (int i = 0; i < WELLS.length; i++) {
            int[] b = WELLS[i];
            double q = Math.hypot(lc - b[0], zc - b[1]);
            if (q < WELL_R + 0.6) {
                if (q >= WELL_R - 0.5) {
                    if (in(FLOOR + 1, lo, hi)) s.put(x, FLOOR + 1, z, Fill.WELL_RIM, 0);
                } else {
                    int level = v.well(d, i);
                    if (in(FLOOR + 1, lo, hi)) s.put(x, FLOOR + 1, z, level == 2 || (level == 1 && q < 1.5) ? Fill.FONT : Fill.WELL_BED, 0);
                }
                return true;
            }
        }
        if (Math.abs(lc - SEAL[0]) < 1.6 && Math.abs(zc - SEAL[1]) < 1.6) {
            // the district's seal: a disc of wax pressed into the page, raised once poured
            double q = Math.hypot(lc - SEAL[0], zc - SEAL[1]);
            if (q < 1.6 && in(FLOOR + 1, lo, hi)) s.put(x, FLOOR + 1, z, Fill.WAX, v.sealed(d) ? 1 : 0);
            return q < 1.6;
        }
        double pad = Math.hypot(lc - PAD[0], zc - PAD[1]);
        if (pad < PAD_R) {
            if (in(FLOOR, lo, hi)) s.put(x, FLOOR, z, pad > PAD_R - 1 ? Fill.PAD_RING : pad < 1.2 ? Fill.PAD_CORE : Fill.PAD, v.padLit(d) ? 1 : 0);
            return true;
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
        Fill f = rr > R * 0.9 ? Fill.SOCKET_RIM : rr > R * 0.8 || Math.abs(zc) < 0.9 ? Fill.SOCKET_SEAM : Fill.SOCKET_LID;
        if (in(FLOOR, lo, hi)) s.put(x, FLOOR, z, f, 0);
    }

    private static boolean in(int y, int lo, int hi) {
        return y >= lo && y <= hi;
    }
}
