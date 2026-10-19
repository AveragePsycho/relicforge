package com.jams.relicforge.core.archivist.inside;

import com.jams.relicforge.core.archivist.inside.InsidePlan.Fill;
import com.jams.relicforge.core.archivist.inside.InsidePlan.Sink;

import com.jams.relicforge.core.archivist.inside.RingPlan.Feature;
import com.jams.relicforge.core.archivist.inside.RingPlan.Kind;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static com.jams.relicforge.core.archivist.inside.Bands.TWO_HALF;
import static com.jams.relicforge.core.archivist.inside.Bands.TWO_LEN;
import static com.jams.relicforge.core.archivist.inside.Bands.TWO_OFFSET;
import static com.jams.relicforge.core.archivist.inside.Bands.TWO_Z;
import static com.jams.relicforge.core.archivist.inside.RingPlan.FLOOR;
import static com.jams.relicforge.core.archivist.inside.RingPlan.WALL;
import static com.jams.relicforge.core.archivist.inside.RingPlan.WALL_THICK;
import static com.jams.relicforge.core.archivist.inside.RingPlan.hash;

/**
 * Ring two laid out: the Stacks, the Archivist's memory (blight/archivist-inside-design.md, Jams R1-R8 all A). A band
 * 1,512 round and 88 wide in six districts, each a reading hall: a ruled vellum nave down the middle with the
 * district's great eye in it; rows of shelving either side (books, and specimens of what it took, in glass) with aisles
 * between them; a first gallery over the shelves and the corridor along the wall, a second along the wall above that,
 * stairs up to both; shelving walls with margins cut into them at every level (shelter from the Page-turn, R4A). Each
 * district's organs (R5A): an iris door in its bulkhead, three batteries (reading lamps of Font), two copying desks (its
 * spawners), two Font wells, and an index stone hidden in an aisle. Some sit up on the galleries (R6A).
 *
 * <p>Positions: {@code l} along the district from its bulkhead, {@code zl} across from the band's middle (z - TWO_Z),
 * {@code u} counting out from the middle (0 for the two middle rows). Pure and periodic round the ring.
 */
public final class StacksPlan {
    private StacksPlan() {}

    public static final int DISTRICTS = 6, DLEN = TWO_LEN / DISTRICTS;
    /** The nave's half width; shelf rows' depth from it; the galleries' decks over the floor, and where they start across. */
    public static final int NAVE = 14, SHELF_IN = 16, SHELF_OUT = 25, SHELF_H = 12;
    public static final int G1 = FLOOR + 13, G1_IN = 17, G2 = FLOOR + 27, G2_IN = 29;
    /** The upper shelf rows on the first gallery. */
    public static final int UPPER_IN = 30, UPPER_OUT = 39;
    /** The great eye in the nave. */
    public static final int EYE_AT = DLEN / 2, SOCKET_R = 10;
    /** Stairs: floor to the first gallery (both sides), the first to the second. */
    public static final int[] STAIRS_UP = {30, 160}, STAIRS_HIGH = {90, 214};
    public static final int STEPS = 13;
    /** Margins: every 24 along, 4 wide, at each level, 3 deep into the wall. */
    public static final int MARGIN_EVERY = 24, MARGIN_AT = 10, MARGIN_W = 4, MARGIN_H = 4, MARGIN_DEEP = 3;

    /** Organs {along, zl, level 0 floor / 1 first gallery / 2 second}. */
    public static final int[][] BATTERIES = {{44, -8, 0}, {148, 34, 0}, {206, -36, 1}};
    public static final int[][] DESKS = {{100, 33, 0}, {196, -10, 0}};
    public static final int[][] WELLS = {{70, 37, 2}, {232, 7, 0}};
    public static final int[] INDEX = {185, -21, 0};
    /** The put-back pad in the nave by each district's door (the way home, as on ring one; also where the spoke sets you down). */
    public static final int[] PAD = {16, 0, 0};
    public static final int BATTERY_R = 2, DESK_R = 3, WELL_R = 3, PAD_R = 4;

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

    // ---- what's in it, as features (ring one's kinds; z is across from the band's middle, zl) -----------------------

    /** Each feature's level (0 floor, 1 first gallery, 2 second); filled by {@link #build()}, so declared first. */
    private static final Map<Feature, Integer> LEVEL = new HashMap<>();
    private static final List<Feature> FEATURES = build();

    private static List<Feature> build() {
        List<Feature> out = new ArrayList<>();
        for (int d = 0; d < DISTRICTS; d++) {
            int s = start(d);
            add(out, new Feature(Kind.DOOR, d, 0, wrap(s + 1), 0, RingPlan.DOOR_R), 0);
            add(out, new Feature(Kind.SOCKET, d, 0, wrap(s + EYE_AT), 0, SOCKET_R), 0);
            for (int i = 0; i < BATTERIES.length; i++) add(out, new Feature(Kind.BATTERY, d, i, wrap(s + BATTERIES[i][0]), BATTERIES[i][1], BATTERY_R), BATTERIES[i][2]);
            for (int i = 0; i < DESKS.length; i++) add(out, new Feature(Kind.SPAWNER, d, i, wrap(s + DESKS[i][0]), DESKS[i][1], DESK_R), DESKS[i][2]);
            for (int i = 0; i < WELLS.length; i++) add(out, new Feature(Kind.WELL, d, i, wrap(s + WELLS[i][0]), WELLS[i][1], WELL_R), WELLS[i][2]);
            add(out, new Feature(Kind.PAD, d, 0, wrap(s + PAD[0]), PAD[1], PAD_R), PAD[2]);
            add(out, new Feature(Kind.INDEX, d, 0, wrap(s + INDEX[0]), INDEX[1], 1), INDEX[2]);
        }
        return Collections.unmodifiableList(out);
    }

    private static void add(List<Feature> out, Feature f, int level) {
        out.add(f);
        LEVEL.put(f, level);
    }

    public static List<Feature> features() {
        return FEATURES;
    }

    public static Feature feature(Kind kind, int district, int index) {
        for (Feature f : FEATURES) if (f.kind() == kind && f.district() == district && f.index() == index) return f;
        return null;
    }

    /** The level a feature stands on (0 floor, 1 first gallery, 2 second). */
    public static int level(Feature f) {
        Integer l = LEVEL.get(f);
        return l == null ? 0 : l;
    }

    /** The y someone stands at on a feature's level (one over its deck). */
    public static int standY(Feature f) {
        return levelY(level(f)) + 1;
    }

    /**
     * The feature at ring two's (x, y, z) (world z), within {@code slack} of its footprint and on its level (from its
     * deck to {@code reach} over it); null if none.
     */
    public static Feature at(double x, double y, double z, double slack, double reach) {
        double zl = z - TWO_Z;
        Feature best = null;
        double bestD = Double.MAX_VALUE;
        for (Feature f : FEATURES) {
            int base = levelY(level(f));
            if (y < base - 1 || y > base + reach) continue;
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

    /** Whether (x, y, z) (world z) is sheltered from the Page-turn in a margin: in one of the alcoves cut into the walls. */
    public static boolean inMargin(double x, double y, double z) {
        int zl = (int) Math.floor(z) - TWO_Z, u = InsidePlan.across(zl);
        if (u < TWO_HALF || u >= TWO_HALF + MARGIN_DEEP) return false;
        int l = local(wrap((int) Math.floor(x)));
        if (l <= 3 || Math.floorMod(l - MARGIN_AT, MARGIN_EVERY) >= MARGIN_W) return false;
        int by = (int) Math.floor(y);
        int level = by > G2 ? 2 : by > G1 ? 1 : 0;
        int h = by - levelY(level);
        return h >= 1 && h <= MARGIN_H;
    }

    /** The y a level's floor is laid at (what stands on it starts one above). */
    public static int levelY(int level) {
        return level == 2 ? G2 : level == 1 ? G1 : FLOOR;
    }

    /** Whether (l, u) is under a shelf row on the floor. */
    static boolean shelfRow(int l, int u) {
        return u >= SHELF_IN && u <= SHELF_OUT && Math.floorMod(l, 12) < 2;
    }

    static boolean upperRow(int l, int u) {
        return u >= UPPER_IN && u <= UPPER_OUT && Math.floorMod(l, 12) >= 6 && Math.floorMod(l, 12) < 8;
    }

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
        if (in(FLOOR, lo, hi)) s.put(x, FLOOR, z, floorFill(r, l, zl, u, clean), clean ? 1 : 0);
        if (l < 3) {
            bulkhead(x, z, u, l, zl, lo, hi, v.doorOpen(d), clean, s);
            return;
        }
        double lc = l + 0.5, zc = zl + 0.5;
        // the great eye in the nave
        double eye = Math.hypot(lc - EYE_AT, zc);
        if (eye < SOCKET_R + 1) {
            socket(x, z, eye, zc, v.eyeOpen(d), lo, hi, s);
            return;
        }
        if (organs(x, z, l, zl, u, d, v, lo, hi, s)) return;
        stairs(x, z, l, u, lo, hi, s);
        // shelf rows on the floor, under the first gallery
        if (shelfRow(l, u)) shelf(x, z, r, zl, FLOOR + 1, FLOOR + SHELF_H, u == SHELF_IN, lo, hi, s);
        // the first gallery's deck and rail
        if (u >= G1_IN && !stairHole(l, u, 1)) {
            if (in(G1, lo, hi)) s.put(x, G1, z, Fill.PLATE, 0);
            if (u == G1_IN && in(G1 + 1, lo, hi) && !landing(l, 1)) s.put(x, G1 + 1, z, Fill.RAIL, clean ? 1 : 0);
        }
        if (upperRow(l, u)) shelf(x, z, r, zl, G1 + 1, G2 - 1, false, lo, hi, s);
        if (u >= G2_IN && !stairHole(l, u, 2)) {
            if (in(G2, lo, hi)) s.put(x, G2, z, Fill.PLATE, 0);
            if (u == G2_IN && in(G2 + 1, lo, hi) && !landing(l, 2)) s.put(x, G2 + 1, z, Fill.RAIL, clean ? 1 : 0);
        }
    }

    /** The floor's top: ruled lines along the hall, and lines of its writing across the nave. */
    static Fill floorFill(int r, int l, int zl, int u, boolean clean) {
        if (u == NAVE - 1 || u == 6) return Fill.INK;
        // lines of its writing: words along the hall on every third row
        if (u >= 2 && u < NAVE - 2 && u != 5 && u != 7 && Math.floorMod(zl, 3) == 0 && Math.floorMod(r, 6) != 5 && hash(r / 6, zl, 41) > 0.3) return Fill.INK;
        return Fill.VELLUM;
    }

    /** A shelf: boards every four up and at the open end, books between, now and then a specimen in its glass. */
    static void shelf(int x, int z, int r, int zl, int y0, int y1, boolean end, int lo, int hi, Sink s) {
        for (int y = Math.max(lo, y0); y <= Math.min(hi, y1); y++) {
            boolean board = end || y == y1 || Math.floorMod(y - y0, 4) == 3;
            if (board) {
                s.put(x, y, z, Fill.SHELF, 0);
            } else {
                float h = hash(r, zl * 31 + (y - y0) / 4, 43);
                if (h > 0.82f) s.put(x, y, z, Fill.SPECIMEN, (int) (hash(r, zl, 44 + y) * 4));
                else s.put(x, y, z, Fill.BOOKS, (int) (h * 5) % 4);
            }
        }
    }

    /** A shelving wall: books on boards up to the cap, margins cut into it at each level, lit at the back. */
    static void wall(int x, int z, int l, int u, int lo, int hi, Sink s) {
        int topY = FLOOR + WALL;
        int k = Math.floorMod(l - MARGIN_AT, MARGIN_EVERY);
        boolean marginCol = k < MARGIN_W && l > 3;
        for (int y = lo; y <= Math.min(hi, topY); y++) {
            if (y <= FLOOR || y == topY) {
                s.put(x, y, z, y == topY ? Fill.PLATE_DARK : Fill.TISSUE_DEEP, 0);
                continue;
            }
            int level = y > G2 ? 2 : y > G1 ? 1 : 0;
            int h = y - levelY(level);
            boolean margin = marginCol && h >= 1 && h <= MARGIN_H;
            if (margin && u < TWO_HALF + MARGIN_DEEP) continue;
            if (margin && u == TWO_HALF + MARGIN_DEEP) {
                s.put(x, y, z, k == 1 && h == 3 ? Fill.LAMP : Fill.PLATE, 0);
                continue;
            }
            if (u == TWO_HALF) {
                boolean board = y == G1 || y == G2 || Math.floorMod(y - FLOOR, 4) == 0;
                s.put(x, y, z, board ? Fill.SHELF : Fill.BOOKS, board ? 0 : (int) (hash(x, y, 45) * 4));
            } else {
                s.put(x, y, z, Fill.TISSUE_DEEP, 0);
            }
        }
    }

    // ---- stairs ---------------------------------------------------------------------------------------------------

    /** Steps along the hall: floor to the first gallery at the nave's edge (u 14-15), the first to the second (u 27-28). */
    static void stairs(int x, int z, int l, int u, int lo, int hi, Sink s) {
        for (int a : STAIRS_UP) {
            if (u >= NAVE && u <= NAVE + 1 && l >= a && l < a + STEPS) {
                for (int y = Math.max(lo, FLOOR + 1); y <= Math.min(hi, FLOOR + (l - a) + 1); y++) s.put(x, y, z, Fill.PLATE_RIB, 0);
            }
            // the landing across to the gallery
            if (u >= NAVE && u <= G1_IN - 1 && l >= a + STEPS && l < a + STEPS + 2 && in(G1, lo, hi)) s.put(x, G1, z, Fill.PLATE_RIB, 0);
        }
        for (int a : STAIRS_HIGH) {
            if (u >= G2_IN - 2 && u <= G2_IN - 1 && l >= a && l < a + STEPS) {
                for (int y = Math.max(lo, G1 + 1); y <= Math.min(hi, G1 + (l - a) + 1); y++) s.put(x, y, z, Fill.PLATE_RIB, 0);
            }
        }
    }

    /** Where a stair comes up through a deck. */
    static boolean stairHole(int l, int u, int level) {
        if (level == 2) {
            for (int a : STAIRS_HIGH) if (u >= G2_IN && u <= G2_IN && l >= a && l < a + STEPS - 1) return false;
        }
        return false;
    }

    /** Where a rail opens onto a stair's landing. */
    static boolean landing(int l, int level) {
        int[] at = level == 1 ? STAIRS_UP : STAIRS_HIGH;
        for (int a : at) if (l >= a + STEPS - 1 && l < a + STEPS + 2) return true;
        return false;
    }

    // ---- organs ---------------------------------------------------------------------------------------------------

    static boolean organs(int x, int z, int l, int zl, int u, int d, View v, int lo, int hi, Sink s) {
        double lc = l + 0.5, zc = zl + 0.5;
        for (int i = 0; i < BATTERIES.length; i++) {
            int[] b = BATTERIES[i];
            double q = Math.hypot(lc - b[0], zc - b[1]);
            if (q < BATTERY_R + 0.6) {
                int base = levelY(b[2]);
                deckUnder(x, z, u, b[2], lo, hi, s);
                if (in(base + 1, lo, hi)) s.put(x, base + 1, z, Fill.PLATE_DARK, 0);
                if (q < 1.6) {
                    int level = v.battery(d, i);
                    for (int y = Math.max(lo, base + 2); y <= Math.min(hi, base + 6); y++) s.put(x, y, z, q < 0.8 ? Fill.BATTERY_CORE : Fill.BATTERY_SHELL, level);
                    if (q < 0.8 && in(base + 7, lo, hi)) s.put(x, base + 7, z, Fill.PLATE_DARK, 0);
                }
                return true;
            }
        }
        for (int i = 0; i < DESKS.length; i++) {
            int[] b = DESKS[i];
            double q = Math.hypot(lc - b[0], zc - b[1]);
            if (q < DESK_R + 0.5) {
                int base = levelY(b[2]);
                deckUnder(x, z, u, b[2], lo, hi, s);
                boolean clean = v.deskClean(d, i);
                // a copying desk: a slanted top on a block of marrow, a lit core standing out of it
                int top = q < 0.8 ? base + 4 : base + (q < 2 ? 2 : 1);
                for (int y = Math.max(lo, base + 1); y <= Math.min(hi, top); y++) s.put(x, y, z, q < 0.8 ? Fill.MARROW_CORE : y == top ? Fill.DESK : Fill.MARROW, clean ? 1 : 0);
                return true;
            }
        }
        for (int i = 0; i < WELLS.length; i++) {
            int[] b = WELLS[i];
            double q = Math.hypot(lc - b[0], zc - b[1]);
            if (q < WELL_R + 0.6) {
                int base = levelY(b[2]);
                deckUnder(x, z, u, b[2], lo, hi, s);
                if (q >= WELL_R - 0.5) {
                    if (in(base + 1, lo, hi)) s.put(x, base + 1, z, Fill.WELL_RIM, 0);
                } else {
                    int level = v.well(d, i);
                    if (in(base + 1, lo, hi) && (level == 2 || (level == 1 && q < 1.5))) s.put(x, base + 1, z, Fill.FONT, 0);
                    else if (in(base + 1, lo, hi)) s.put(x, base + 1, z, Fill.WELL_BED, 0);
                }
                return true;
            }
        }
        double pad = Math.hypot(lc - PAD[0], zc - PAD[1]);
        if (pad < PAD_R) {
            if (in(FLOOR, lo, hi)) s.put(x, FLOOR, z, pad > PAD_R - 1 ? Fill.PAD_RING : pad < 1.5 ? Fill.PAD_CORE : Fill.PAD, v.padLit(d) ? 1 : 0);
            return true;
        }
        if (Math.abs(lc - INDEX[0]) < 1 && Math.abs(zc - INDEX[1]) < 1) {
            for (int y = Math.max(lo, FLOOR + 1); y <= Math.min(hi, FLOOR + 2); y++) s.put(x, y, z, Fill.INDEX, v.indexLit(d) ? 1 : 0);
            if (u >= G1_IN && in(G1, lo, hi)) s.put(x, G1, z, Fill.PLATE, 0);
            return true;
        }
        return false;
    }

    /** An organ up on a gallery keeps the deck under it (and the decks above it for one on the floor). */
    static void deckUnder(int x, int z, int u, int level, int lo, int hi, Sink s) {
        if (level >= 1 && u >= G1_IN && in(G1, lo, hi)) s.put(x, G1, z, Fill.PLATE, 0);
        if (level >= 2 && u >= G2_IN && in(G2, lo, hi)) s.put(x, G2, z, Fill.PLATE, 0);
        if (level == 0 && u >= G1_IN && in(G1, lo, hi)) s.put(x, G1, z, Fill.PLATE, 0);
        if (level <= 1 && u >= G2_IN && in(G2, lo, hi)) s.put(x, G2, z, Fill.PLATE, 0);
    }

    // ---- the bulkhead and the eye -----------------------------------------------------------------------------------

    static void bulkhead(int x, int z, int u, int l, int zl, int lo, int hi, boolean open, boolean clean, Sink s) {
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
        // the galleries end at it: the iris door is the only way on (Jams: no way round it)
        if (u >= G1_IN && in(G1, lo, hi)) s.put(x, G1, z, Fill.PLATE, 0);
        if (u >= G2_IN && in(G2, lo, hi)) s.put(x, G2, z, Fill.PLATE, 0);
        if (l == 1) for (int y = Math.max(lo, topY + 1); y <= hi; y++) s.put(x, y, z, Fill.BARRIER, 0);
    }

    static void socket(int x, int z, double rr, double zc, boolean open, int lo, int hi, Sink s) {
        int R = SOCKET_R;
        if (rr >= R) {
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
