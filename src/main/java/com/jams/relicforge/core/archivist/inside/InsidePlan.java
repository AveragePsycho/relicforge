package com.jams.relicforge.core.archivist.inside;

import static com.jams.relicforge.core.archivist.inside.RingPlan.*;

import com.jams.relicforge.core.archivist.inside.layout.DistrictLayout.Spot;
import com.jams.relicforge.core.archivist.inside.layout.Ground;

/**
 * Ring one as blocks (blight/archivist-inside-design.md I2A/I9A, G1A-G3A): every block of the band drawn from its
 * district's seeded layout ({@link RingPlan#layout}, its obstacles through {@link FleshPlan}) and where the fight stands
 * ({@link View}), so the chunk generator, the server putting a door or battery right after
 * it changes, and the break protection all agree on what belongs where. Pure; a column at a time, any order, any
 * thread. The block each {@link Fill} is lives with the generator.
 *
 * <p>Looks follow the sky's mesh ({@code WitnessMesh.floorColour}): pale tissue, the Blight's blue veins and black crust
 * on what it holds (gold veins and no crust once a district's spawners are cleansed), gold plate walls and bulkheads,
 * the sealed great eye a chitin lid in a ring of blue seam, an open one a window down onto an eye.
 */
public final class InsidePlan {
    private InsidePlan() {}

    /** The floor's underside; nothing is drawn under it (it's the body's own tissue, and nobody can dig). */
    public static final int BASE = FLOOR - 12;
    /** How deep the open great eye's window looks down. */
    public static final int PIT = 9;

    /** What a block is; {@code tag} carries the rest. */
    public enum Fill {
        /** The floor: tag = variant 0..2. Under it, and inside walls, the deep tissue. */
        TISSUE, TISSUE_DEEP,
        /** The Blight's crust on what it holds: tag 0 core, 1 edge. */
        CRUST,
        /** A vein in the floor or a wall's band: tag 1 once cleansed (gold), else the Blight's lit blue. */
        VEIN,
        /** A floor vein running up a step's face, in the air over the lower vein (Looks.wallVeinTag: cleansed, and the
         *  faces it lies on), so a vein crossing a ledge two or more high goes up its whole side unbroken. */
        VEIN_WALL,
        /** Gold plate: walls and bulkheads, their ribs, and the dark caps and plinths. A lamp set in the wall. */
        PLATE, PLATE_RIB, PLATE_DARK, LAMP,
        /** Past the walls and over walls and bulkheads, so nobody climbs out. */
        BARRIER,
        /** An iris door's lids (tag 0, 1 the blades, 2 the Blight's seam between them) and its rim (tag 1 open). */
        DOOR_LID, DOOR_RIM,
        /** A sealed great eye: its plate rim, its seam, its lid. Open: the window, its gold rim, and the eye below. */
        SOCKET_RIM, SOCKET_SEAM, SOCKET_LID, LENS, LENS_RIM, PUPIL, IRIS,
        /** A battery's crystal and its core: tag = charge 0..3 (3 lit). */
        BATTERY_SHELL, BATTERY_CORE,
        /** A spawner (marrow node) and its core: tag 1 once cleansed (gold). */
        MARROW, MARROW_CORE,
        /** A Font well's rim, its bed, and the Font in it. */
        WELL_RIM, WELL_BED, FONT,
        /** A put-back pad, its ring and its middle: tag 1 while it's lit (the way home). */
        PAD, PAD_RING, PAD_CORE,
        /** A rift's lip (tag 1 the Blight's lit seam along it), and its light bridge while powered (tag 1 the rails). */
        RIFT_LIP, BRIDGE,
        /** Ring two, the Stacks: the ruled vellum floor and its ink; shelf boards, books on them (tag 0..3) and specimens
         *  in glass (tag 0..3); gallery rails (tag 1 once cleansed); an index stone (tag 1 lit); a copying desk's top. */
        VELLUM, INK, SHELF, BOOKS, SPECIMEN, RAIL, INDEX, DESK,
        /** Ring three, the Scriptorium: the chains its pages hang from, a quill's shaft (tag 1 its steel nib), wax (tag 1 a
         *  seal once poured). */
        CHAIN, QUILL, WAX,
        /** Cleared on purpose (the open eye's window well): air over what the floor would have been. */
        HOLLOW,
        // ---- ring three, the Scriptorium's seeded ground (G3A) ----
        /** Ink risen deep in a page's gutter on its tide: you wade through it, slowed and bitten. */
        INK_FLOOD,
        /** A folding leaf half up as a ramp: a stair climbing away from its crease (tag 0 up toward +x, 1 toward -x). */
        FOLD_STAIR,
        // ---- ring two, the Stacks (its seeded four-floor library, G4A) ----
        /** A step of a spiral stair (tag the way up it faces: 0 north, 1 east, 2 south, 3 west), and a rolling ladder on a
         *  shelf (tag the way it faces, away from the shelf). */
        STAIR, LADDER,
        // ---- ring one's obstacles (the flesh ring, seeded layout G3A; FleshPlan) ----
        /** A cyst: tag bit 0 its husk once burst, else whole with its look bits (Looks.cystTag). A vein canal's bed: tag 0 its current runs along the ring, 1 against. */
        CYST, CANAL
    }

    @FunctionalInterface
    public interface Sink {
        void put(int x, int y, int z, Fill fill, int tag);
    }

    /** Where the fight stands, as far as blocks show it. */
    public interface View {
        boolean clean(int d);

        boolean doorOpen(int d);

        /** Battery (d, i)'s charge as the crystal shows it, 0..3 (3 lit). */
        int battery(int d, int i);

        boolean spawnerClean(int d, int i);

        boolean eyeOpen(int d);

        /** Font in well (d, i) as it shows: 0 dry, 1 low, 2 full. */
        int well(int d, int i);

        boolean padLit(int d);

        /** Whether district d's rift has its light bridge up. */
        default boolean bridge(int d) {
            return false;
        }

        // ring one's obstacles (FleshPlan)

        /** Whether ring one's sphincter gates stand open (they go by the Heart's beat). */
        default boolean gatesOpen(int d) {
            return false;
        }

        /** Whether crust wall {@code wall} of district d is burnt through. */
        default boolean crustBurnt(int d, int wall) {
            return false;
        }

        /** Whether cyst {@code i} of district d lies burst. */
        default boolean cystBurst(int d, int i) {
            return false;
        }

        /** Ring two (the Stacks) as it stands. */
        default StacksPlan.View stacks() {
            return StacksPlan.FRESH;
        }

        /** The Heart's chamber as it stands. */
        default HeartPlan.View heart() {
            return HeartPlan.FRESH;
        }

        /** Ring three (the Scriptorium) as it stands. */
        default ScriptoriumPlan.View three() {
            return ScriptoriumPlan.FRESH;
        }
    }

    /** The ring as it starts: all held, all shut, wells full. */
    public static final View FRESH = new View() {
        public boolean clean(int d) { return false; }
        public boolean doorOpen(int d) { return false; }
        public int battery(int d, int i) { return 0; }
        public boolean spawnerClean(int d, int i) { return false; }
        public boolean eyeOpen(int d) { return false; }
        public int well(int d, int i) { return 2; }
        public boolean padLit(int d) { return false; }
    };

    /** A battery's charge as its crystal shows it. */
    public static int batteryLevel(double charge) {
        return charge >= InsideRules.LIT ? 3 : charge >= 0.45 ? 2 : charge >= 0.1 ? 1 : 0;
    }

    /** A well's Font as it shows. */
    public static int wellLevel(double font) {
        return font >= 0.5 ? 2 : font >= 0.08 ? 1 : 0;
    }

    /** Draws every block in the columns [{@code x0}, {@code x0 + w}) by [{@code z0}, {@code z0 + d}), heights {@code minY} to {@code maxY} - 1. */
    public static void fill(int x0, int z0, int w, int d, int minY, int maxY, View v, Sink sink) {
        // a wall band's tendon learns which of its sides face the room, so it turns corners cleanly (Looks.bandSides)
        Sink out = (x, y, z, f, t) -> sink.put(x, y, z, f, f == Fill.VEIN && (t & Looks.VEIN_BAND) != 0 ? Looks.bandSides(t, x, y, z, v) : t);
        for (int x = x0; x < x0 + w; x++) for (int z = z0; z < z0 + d; z++) {
            Steps st = steps(x, z, v);
            if (st == null) {
                column(x, z, minY, maxY, v, out);
                continue;
            }
            // a floor vein joins the floor veins really beside it, climbing where the floor steps (Looks.veinLinks)
            int links = Looks.veinLinks(0, st.top, st.tops, st.climb);
            column(x, z, minY, maxY, v, (bx, by, bz, f, t) ->
                    out.put(bx, by, bz, f, f == Fill.VEIN && by == st.top && (t & Looks.VEIN_BAND) == 0 ? (t & 1) | links : t));
            // and up a step two or more high, the rest of its face over this one (cells the column leaves empty: steps)
            boolean clean = v.clean(district(wrap(x)));
            for (int y = Math.max(minY, st.top + 2); y <= Math.min(maxY - 1, st.top + FleshPlan.MASS); y++) {
                int sides = st.wall(y);
                if (sides != 0) sink.put(x, y, z, Fill.VEIN_WALL, Looks.wallVeinTag(clean, sides));
            }
        }
    }

    /** What belongs at (x, y, z): null for nothing (air). */
    public static Fill at(int x, int y, int z, View v) {
        Fill f = raw(x, y, z, v);
        if (f != null || y < FLOOR + 2) return f;
        Steps st = steps(x, z, v);
        return st != null && st.wall(y) != 0 ? Fill.VEIN_WALL : null;
    }

    /** What the column itself puts at (x, y, z), without the veins climbing steps over it. */
    private static Fill raw(int x, int y, int z, View v) {
        Fill[] out = new Fill[1];
        column(x, z, y, y + 1, v, (bx, by, bz, f, t) -> out[0] = f);
        return out[0];
    }

    // ---- floor veins over steps (Jams: "like redstone") --------------------------------------------------------------

    /**
     * The floor vein's top block at (x, z), as the plan draws it: {@link Looks#NO_VEIN} where the floor shows none (no
     * vein line there, or a pit, a cyst, a canal, a crust wall, a rift, a wall over it). Folds stand it one higher, a
     * tissue mass or a gate's lintel {@link FleshPlan#MASS} higher.
     */
    public static int veinTop(int x, int z, View v) {
        int band = Bands.ring(z);
        if (band == 2 || band == 3 || band == 4 || !vein(wrap(x), z)) return Looks.NO_VEIN;
        int[] top = {Looks.NO_VEIN};
        column(x, z, FLOOR, FLOOR + FleshPlan.MASS + 1, v, (bx, by, bz, f, t) -> {
            if (f == Fill.VEIN && (t & Looks.VEIN_BAND) == 0) top[0] = Math.max(top[0], by);
            else if (by == top[0]) top[0] = Looks.NO_VEIN; // drawn over
        });
        return top[0];
    }

    /** Whether the column (x, z) leaves every cell from {@code y0} to {@code y1} empty. */
    private static boolean clear(int x, int z, int y0, int y1, View v) {
        if (y1 < y0) return true;
        boolean[] any = {false};
        column(x, z, y0, y1 + 1, v, (bx, by, bz, f, t) -> any[0] = true);
        return !any[0];
    }

    /**
     * A floor vein and its neighbours' heights: {@code tops} north, east, south, west ({@link Looks#NO_VEIN} where none);
     * {@code climb} per side whether a tube runs up the step between them: from the lower vein, up the higher one's face
     * in the empty cells over the lower one (one high: the lower tube's own climbing piece; more: {@link Fill#VEIN_WALL}
     * in the cells above that), only where every cell of the way is empty, so a climb never stops halfway.
     */
    record Steps(int top, int[] tops, boolean[] climb) {
        /** The faces a vein runs up in the cell {@code y} over this one (bits as Looks' sides). */
        int wall(int y) {
            if (y < top + 2) return 0;
            int sides = 0;
            for (int i = 0; i < 4; i++) if (climb[i] && tops[i] >= y) sides |= Looks.VEIN_SIDES[i];
            return sides;
        }
    }

    /** The floor vein at (x, z) and its steps, or null where there's none. */
    static Steps steps(int x, int z, View v) {
        int top = veinTop(x, z, v);
        if (top == Looks.NO_VEIN) return null;
        int[] tops = new int[4];
        boolean[] climb = new boolean[4];
        for (int i = 0; i < 4; i++) {
            int nx = x + Looks.SIDE_DX[i], nz = z + Looks.SIDE_DZ[i];
            int n = tops[i] = veinTop(nx, nz, v);
            if (n == Looks.NO_VEIN || n == top) continue;
            // the lower one climbs, in the cells over its own column
            climb[i] = n > top ? clear(x, z, top + 1, n, v) : clear(nx, nz, n + 1, top, v);
        }
        return new Steps(top, tops, climb);
    }

    /** The floor's top block at (x, z) on ring one (folds stand one higher; a scar pit's floor lies lower). */
    public static int top(int x, int z) {
        int r = wrap(x);
        if (Math.abs(z + 0.5) < HALF) {
            int d = district(r), l = local(r);
            FleshPlan.District m = FleshPlan.of(d);
            Ground g = m.ground(l, z);
            if (g == Ground.PIT) return FLOOR - m.pitDepth(l, z);
            if (g != Ground.FLOOR && l >= BULKHEAD_THICK) return FLOOR;
        }
        return FLOOR + fold(r, z);
    }

    /** How far across from the middle, counting cells (0 for the two middle rows). */
    static int across(int z) {
        return z >= 0 ? z : -z - 1;
    }

    static void column(int x, int z, int minY, int maxY, View v, Sink s) {
        int band = Bands.ring(z);
        if (band == 2) {
            Bands.two(x, z, minY, maxY, v.stacks(), s);
            return;
        }
        if (band == 3) {
            ScriptoriumPlan.column(x, z, minY, maxY, v.three(), s);
            return;
        }
        if (band == 4) {
            HeartPlan.column(x, z, minY, maxY, v.heart(), s);
            return;
        }
        int r = wrap(x), u = across(z);
        int lo = Math.max(minY, BASE), hi = maxY - 1;
        if (u > HALF + WALL_THICK) return;
        if (u == HALF + WALL_THICK) {
            for (int y = lo; y <= hi; y++) s.put(x, y, z, Fill.BARRIER, 0);
            return;
        }
        int d = district(r), l = local(r);
        boolean clean = v.clean(d);
        if (u >= HALF) {
            wall(x, z, r, u, lo, hi, clean, s);
            return;
        }
        if (l < BULKHEAD_THICK) {
            int top = FLOOR + fold(r, z);
            for (int y = lo; y <= Math.min(hi, top - 1); y++) s.put(x, y, z, y >= FLOOR ? Fill.TISSUE : Fill.TISSUE_DEEP, 0);
            if (inY(top, lo, hi)) surface(x, z, r, top, clean, s);
            bulkhead(x, z, u, l, lo, hi, d, v, s);
            return;
        }
        FleshPlan.District m = FleshPlan.of(d);
        Ground g = m.ground(l, z);
        if (g == Ground.RIFT || g == Ground.BRIDGE) {
            rift(x, z, m, l, lo, hi, v.bridge(d), clean, s);
            return;
        }
        int top = g == Ground.FLOOR ? FLOOR + fold(r, z) : g == Ground.PIT ? FLOOR - m.pitDepth(l, z) : FLOOR;
        for (int y = lo; y <= Math.min(hi, top - 1); y++) s.put(x, y, z, y >= FLOOR ? Fill.TISSUE : Fill.TISSUE_DEEP, 0);
        switch (g) {
            case WALL -> {
                int rim = m.gateRim(l, z);
                mass(x, z, r, lo, hi, clean, rim >= 0 && m.leaf(rim, l) ? (v.gatesOpen(d) ? 2 : 1) : 0, s);
                return;
            }
            case GATE -> {
                int gi = m.gate(l, z);
                if (inY(FLOOR, lo, hi)) surface(x, z, r, FLOOR, clean, s);
                if (gi >= 0) gate(x, z, r, lo, hi, m.gates.get(gi), m.leaf(gi, l), v.gatesOpen(d), clean, s);
                return;
            }
            case CRUST -> {
                crustWall(x, z, r, lo, hi, v.crustBurnt(d, m.wall(l, z)), s);
                return;
            }
            case CANAL, CANAL_BACK -> {
                if (inY(FLOOR, lo, hi)) s.put(x, FLOOR, z, Fill.CANAL, g == Ground.CANAL ? 0 : 1);
                return;
            }
            case CYST -> {
                int ci = m.cyst(l, z);
                cyst(x, z, l, lo, hi, ci < 0 ? null : m.cysts.get(ci), ci >= 0 && v.cystBurst(d, ci), ci >= 0 && cystEdge(m, ci, l, z), s);
                return;
            }
            case PIT -> {
                if (inY(top, lo, hi)) {
                    if (!clean && hash(r, z, 64) > 0.84) s.put(x, top, z, Fill.CRUST, 1);
                    else s.put(x, top, z, Fill.TISSUE_DEEP, 0);
                }
                return;
            }
            default -> {}
        }
        double rc = l + 0.5, zc = z + 0.5;
        for (Spot o : m.organs) {
            double q = Math.hypot(rc - o.l(), zc - o.z());
            switch (o.thing()) {
                case EYE -> {
                    if (q < SOCKET_R + 1) {
                        socket(x, z, top, lo, hi, q, zc - o.z(), v.eyeOpen(d), r, clean, s);
                        return;
                    }
                }
                case BATTERY -> {
                    if (q < 2.6) {
                        if (inY(top, lo, hi)) surface(x, z, r, top, clean, s);
                        battery(x, z, top, lo, hi, q, v.battery(d, o.index()), s);
                        return;
                    }
                }
                case SPAWNER -> {
                    if (q < SPAWNER_R + 0.4) {
                        if (inY(top, lo, hi)) surface(x, z, r, top, clean, s);
                        marrow(x, z, top, lo, hi, q, v.spawnerClean(d, o.index()), s);
                        return;
                    }
                }
                case WELL -> {
                    if (q < WELL_R + 0.6) {
                        well(x, z, FLOOR, lo, hi, q, v.well(d, o.index()), s);
                        return;
                    }
                }
                case PAD -> {
                    if (q < PAD_R) {
                        pad(x, z, top, lo, hi, q, v.padLit(d), s);
                        return;
                    }
                }
                default -> {}
            }
        }
        if (inY(top, lo, hi)) surface(x, z, r, top, clean, s);
    }

    /** A put-back pad set in the floor: its ring and its middle lit while it's the way home. */
    static void pad(int x, int z, int top, int lo, int hi, double q, boolean lit, Sink s) {
        if (inY(FLOOR, lo, hi)) {
            Fill f = q > PAD_R - 1 ? Fill.PAD_RING : q < 1.5 ? Fill.PAD_CORE : Fill.PAD;
            s.put(x, FLOOR, z, f, lit ? 1 : 0);
        }
        if (top > FLOOR && inY(top, lo, hi)) s.put(x, top, z, Fill.TISSUE, 0);
    }

    // ---- ring one's obstacles (FleshPlan) ---------------------------------------------------------------------------

    /**
     * A tissue mass {@link FleshPlan#MASS} high (a spine, a baffle, a canal's bank, the eye chamber's shoulders): deep
     * tissue with a vein band, the Blight's crust streaking it where it holds, the floor's skin over its top and barriers
     * above to the walls' height. {@code rim} 1 or 2: it frames a sphincter gate's leaf (2 while the gate stands open).
     */
    static void mass(int x, int z, int r, int lo, int hi, boolean clean, int rim, Sink s) {
        int topY = FLOOR + FleshPlan.MASS;
        for (int y = Math.max(lo, FLOOR); y <= Math.min(hi, FLOOR + WALL); y++) {
            int h = y - FLOOR;
            if (y > topY) {
                s.put(x, y, z, Fill.BARRIER, 0);
            } else if (rim > 0 && h >= 1 && h <= FleshPlan.GATE_H + 1) {
                s.put(x, y, z, Fill.DOOR_RIM, rim == 2 ? 1 : 0);
            } else if (y == topY) {
                surface(x, z, r, y, clean, s);
            } else if (h == FleshPlan.MASS - 3) {
                s.put(x, y, z, Fill.VEIN, Looks.bandTag(clean));
            } else if (!clean && h > 0 && hash(r / 3, z / 3, 65) > 0.8 && h < 2 + hash(r / 3, z / 3, 66) * 7) {
                s.put(x, y, z, Fill.CRUST, 1);
            } else {
                s.put(x, y, z, Fill.TISSUE_DEEP, 0);
            }
        }
    }

    /**
     * A sphincter gate's way through its wall: open floor {@link FleshPlan#GATE_H} high under a lintel of the rim, its
     * leaf (the wall's two middle layers) an iris of blades and the Blight's seam while shut, nothing while open; the
     * mass goes on over it.
     */
    static void gate(int x, int z, int r, int lo, int hi, FleshPlan.Box box, boolean leaf, boolean open, boolean clean, Sink s) {
        double midY = FLOOR + 1 + FleshPlan.GATE_H / 2.0, midZ = box.midZ();
        for (int y = Math.max(lo, FLOOR + 1); y <= Math.min(hi, FLOOR + WALL); y++) {
            int h = y - FLOOR;
            if (h <= FleshPlan.GATE_H) {
                if (!leaf || open) continue;
                double dy = (y + 0.5 - midY) * 10.0 / FleshPlan.GATE_H, dz = z + 0.5 - midZ, rr = Math.hypot(dy, dz);
                double ang = Math.atan2(dy, dz) + rr * 0.22;
                double k = (ang / (Math.PI * 2) + 1) * 8, frac = k - Math.floor(k);
                s.put(x, y, z, Fill.DOOR_LID, frac < 0.2 || rr < 0.9 ? 2 : ((int) Math.floor(k)) & 1);
            } else if (h == FleshPlan.GATE_H + 1 && leaf) {
                s.put(x, y, z, Fill.DOOR_RIM, open ? 1 : 0);
            } else if (h < FleshPlan.MASS) {
                boolean band = h == FleshPlan.MASS - 3;
                s.put(x, y, z, band ? Fill.VEIN : Fill.TISSUE_DEEP, band ? Looks.bandTag(clean) : 0);
            } else if (h == FleshPlan.MASS) {
                surface(x, z, r, y, clean, s);
            } else {
                s.put(x, y, z, Fill.BARRIER, 0);
            }
        }
    }

    /**
     * A crust wall: the Blight's chitin standing {@link FleshPlan#CRUST_LOW} to three more high, ragged, flecked with its
     * lit veins, barriers over it to the walls' height; burnt through, a scorch of crust's edge on the floor.
     */
    static void crustWall(int x, int z, int r, int lo, int hi, boolean burnt, Sink s) {
        if (burnt) {
            if (inY(FLOOR, lo, hi)) s.put(x, FLOOR, z, Fill.CRUST, 1);
            return;
        }
        int h = crustHeight(r, z);
        for (int y = Math.max(lo, FLOOR); y <= Math.min(hi, FLOOR + WALL); y++) {
            int k = y - FLOOR;
            if (k > h) s.put(x, y, z, Fill.BARRIER, 0);
            else if (k > 0 && hash(r * 7 + k, z, 68) > 0.86) s.put(x, y, z, Fill.VEIN, Looks.bandTag(false));
            else s.put(x, y, z, Fill.CRUST, k == h ? 1 : 0);
        }
    }

    /** How high a crust wall stands at ring block (r, z). */
    public static int crustHeight(int r, int z) {
        return FleshPlan.CRUST_LOW + (int) (hash(wrap(r), z, 67) * 3.99f);
    }

    /**
     * A cyst: a blocky blister on the floor, two high in its middle; burst, its husk in the floor. The top of each
     * stack wears a dome, or a low blister on the patch's edge (Looks.cystTag); the shape is the same either way.
     */
    static void cyst(int x, int z, int l, int lo, int hi, FleshPlan.Box box, boolean burst, boolean edge, Sink s) {
        if (burst || box == null) {
            if (inY(FLOOR, lo, hi)) s.put(x, FLOOR, z, Fill.CYST, burst ? 1 : 0);
            return;
        }
        double q = Math.hypot(l + 0.5 - box.midL(), z + 0.5 - box.midZ());
        double rad = Math.min(box.l1() - box.l0(), box.z1() - box.z0()) / 2.0;
        int h = q < rad * 0.55 ? 2 : 1;
        for (int y = Math.max(lo, FLOOR); y <= Math.min(hi, FLOOR + h); y++) s.put(x, y, z, Fill.CYST, Looks.cystTag(y == FLOOR + h, edge));
    }

    /** Whether ring block (l, z) of cyst {@code ci} lies on its patch's edge (a side of it not the same cyst). */
    static boolean cystEdge(FleshPlan.District m, int ci, int l, int z) {
        return m.cyst(l - 1, z) != ci || m.cyst(l + 1, z) != ci || m.cyst(l, z - 1) != ci || m.cyst(l, z + 1) != ci;
    }

    private static boolean inY(int y, int lo, int hi) {
        return y >= lo && y <= hi;
    }

    /** The floor's top block: veins, the Blight's crust on what it holds, tissue between. */
    static void surface(int x, int z, int r, int y, boolean clean, Sink s) {
        if (vein(r, z)) {
            s.put(x, y, z, Fill.VEIN, Looks.veinTag(clean, r, z));
            return;
        }
        double sw = swirl(r, z);
        if (crust(r, z)) {
            // held, the Blight's crust (its core, or its edge creeping over the tissue); won back, the scar it left
            if (clean) s.put(x, y, z, Fill.TISSUE, Looks.TISSUE_SCAR);
            else s.put(x, y, z, Fill.CRUST, sw < 0.62 ? 1 : 0);
            return;
        }
        int variant = sw > 0.36 ? 1 : sw < -0.4 ? 2 : 0;
        s.put(x, y, z, Fill.TISSUE, variant);
    }

    /** A wall: gold plate ribbed every 16 round, lamps, a vein band, the Blight's streaks on what it holds; capped. */
    static void wall(int x, int z, int r, int u, int lo, int hi, boolean clean, Sink s) {
        int topY = FLOOR + WALL;
        for (int y = lo; y <= Math.min(hi, topY); y++) {
            if (u > HALF || y <= FLOOR) {
                s.put(x, y, z, y == topY ? Fill.PLATE_DARK : Fill.TISSUE_DEEP, 0);
                continue;
            }
            Fill f;
            int h = y - FLOOR;
            if (y == topY) f = Fill.PLATE_DARK;
            else if (r % 32 == 16 && (h == 22 || h == 23)) f = Fill.LAMP;
            else if (h == 30) f = Fill.VEIN;
            else if (r % 16 == 0) f = Fill.PLATE_RIB;
            else if (!clean && hash(r / 3, 0, 27) > 0.82 && h < 8 + hash(r / 3, 1, 28) * 30) f = Fill.CRUST;
            else f = Fill.PLATE;
            int tag = switch (f) {
                case VEIN -> Looks.bandTag(clean);
                case PLATE -> Looks.plateTag(r, 16);
                case PLATE_RIB -> Looks.ribTag(h == 1 ? Looks.RIB_BASE : h == WALL - 1 ? Looks.RIB_CAP : Looks.RIB_SHAFT, Looks.wallFacing(z));
                default -> 0;
            };
            s.put(x, y, z, f, tag);
        }
    }

    /** A bulkhead across the band at the district's start, its iris door in the middle, a barrier over it. */
    static void bulkhead(int x, int z, int u, int l, int lo, int hi, int d, View v, Sink s) {
        int topY = FLOOR + BULKHEAD;
        boolean open = v.doorOpen(d);
        double mid = FLOOR + 1 + DOOR_R;
        for (int y = Math.max(lo, FLOOR + 1); y <= hi; y++) {
            if (y > topY) {
                if (l == 1) s.put(x, y, z, Fill.BARRIER, 0);
                continue;
            }
            double dy = y + 0.5 - mid, dz = z + 0.5, rr = Math.hypot(dy, dz);
            if (rr < DOOR_R) {
                if (open) continue;
                // the iris's blades, and the Blight's seam where they meet
                double ang = Math.atan2(dy, dz) + rr * 0.18;
                double k = (ang / (Math.PI * 2) + 1) * 8;
                double frac = k - Math.floor(k);
                s.put(x, y, z, Fill.DOOR_LID, frac < 0.2 || rr < 0.8 ? 2 : ((int) Math.floor(k)) & 1);
            } else if (rr < DOOR_R + 1.5) {
                s.put(x, y, z, Fill.DOOR_RIM, open ? 1 : 0);
            } else if (y == topY) {
                s.put(x, y, z, Fill.PLATE_DARK, 0);
            } else if (y - FLOOR == BULKHEAD - 4) {
                s.put(x, y, z, Fill.VEIN, Looks.bandTag(v.clean(d)));
            } else {
                s.put(x, y, z, u % 12 == 0 ? Fill.PLATE_RIB : Fill.PLATE, 0);
            }
        }
    }

    /**
     * A rift (where the district rolled one): nothing under the floor here but the dark, a plate lip along both edges with
     * the Blight's seam lit in it (gold once cleansed), and while a battery beside it is lit, a bridge of light across it
     * where the layout set it.
     */
    static void rift(int x, int z, FleshPlan.District m, int l, int lo, int hi, boolean bridge, boolean clean, Sink s) {
        boolean deck = bridge && m.ground(l, z) == Ground.BRIDGE;
        if (m.lip(l, z)) {
            // a lip hangs a little way down the gash's face, and the seam runs along its top
            for (int y = Math.max(lo, FLOOR - 3); y <= Math.min(hi, FLOOR); y++) {
                s.put(x, y, z, Fill.RIFT_LIP, y == FLOOR && !deck && Math.floorMod(z, 4) != 0 ? 1 : 0);
            }
            if (!clean && inY(FLOOR, lo, hi) && hash(wrap(x), z, 30) > 0.9) s.put(x, FLOOR, z, Fill.CRUST, 1);
            return;
        }
        if (deck && inY(FLOOR, lo, hi)) s.put(x, FLOOR, z, Fill.BRIDGE, m.rail(l, z) ? 1 : 0);
    }

    /** A district's great eye in the floor: sealed under a chitin lid, or open, a window onto an eye below. */
    static void socket(int x, int z, int top, int lo, int hi, double rr, double zc, boolean open, int r, boolean clean, Sink s) {
        int R = SOCKET_R;
        if (rr >= R) {
            // its raised plate rim
            if (inY(FLOOR, lo, hi)) s.put(x, FLOOR, z, Fill.SOCKET_RIM, 0);
            if (inY(FLOOR + 1, lo, hi)) s.put(x, FLOOR + 1, z, Fill.SOCKET_RIM, 0);
            return;
        }
        if (top > FLOOR && inY(top, lo, hi)) s.put(x, top, z, Fill.TISSUE, 0); // a fold over the eye is flattened below
        if (open) {
            if (rr > R * 0.86) {
                if (inY(FLOOR, lo, hi)) s.put(x, FLOOR, z, Fill.LENS_RIM, 0);
                return;
            }
            if (inY(FLOOR, lo, hi)) s.put(x, FLOOR, z, Fill.LENS, 0);
            int bottom = FLOOR - PIT;
            // clear the window's well, then the eye at its bottom
            for (int y = Math.max(lo, bottom + 1); y <= Math.min(hi, FLOOR - 1); y++) s.put(x, y, z, Fill.HOLLOW, 0);
            if (inY(bottom, lo, hi)) s.put(x, bottom, z, rr < R * 0.3 ? Fill.PUPIL : Fill.IRIS, hash(wrap(x), z, 29) > 0.6 ? 1 : 0);
            return;
        }
        Fill f;
        if (rr > R * 0.9) f = Fill.SOCKET_RIM;
        else if (rr > R * 0.8 || Math.abs(zc) < 0.9) f = Fill.SOCKET_SEAM;
        else f = Fill.SOCKET_LID;
        if (inY(FLOOR, lo, hi)) s.put(x, FLOOR, z, f, 0);
        // the lid bulges a little
        if (f == Fill.SOCKET_LID && rr < R * 0.55 && inY(FLOOR + 1, lo, hi)) s.put(x, FLOOR + 1, z, Fill.SOCKET_LID, 0);
    }

    /** A battery: a plinth, a crystal pillar with a core, a cap; the crystal shows its charge. */
    static void battery(int x, int z, int top, int lo, int hi, double q, int level, Sink s) {
        if (inY(top + 1, lo, hi)) s.put(x, top + 1, z, Fill.PLATE_DARK, 0);
        if (q >= 1.6) return;
        for (int y = Math.max(lo, top + 2); y <= Math.min(hi, top + 7); y++) s.put(x, y, z, q < 0.8 ? Fill.BATTERY_CORE : Fill.BATTERY_SHELL, level | (y == top + 7 ? Looks.TIP : 0));
        if (q < 0.8 && inY(top + 8, lo, hi)) s.put(x, top + 8, z, Fill.PLATE_DARK, 0);
    }

    /** A spawner: a mound of marrow round a core that stands out of it. */
    static void marrow(int x, int z, int top, int lo, int hi, double q, boolean clean, Sink s) {
        int h = Math.max(1, (int) Math.round(3.8 - q));
        boolean core = q < 0.8;
        int to = core ? top + 5 : top + h;
        for (int y = Math.max(lo, top + 1); y <= Math.min(hi, to); y++) s.put(x, y, z, core ? Fill.MARROW_CORE : Fill.MARROW, clean ? 1 : 0);
    }

    /** A Font well: a quartz rim, a calcite bed, the Font standing in it (less of it as it's drunk). */
    static void well(int x, int z, int top, int lo, int hi, double q, int level, Sink s) {
        if (q >= WELL_R - 0.5) {
            if (inY(top, lo, hi)) s.put(x, top, z, Fill.WELL_RIM, 0);
            if (inY(top + 1, lo, hi)) s.put(x, top + 1, z, Fill.WELL_RIM, 0);
            return;
        }
        if (inY(top - 1, lo, hi)) s.put(x, top - 1, z, Fill.WELL_BED, 0);
        if (inY(top, lo, hi) && (level == 2 || (level == 1 && q < 2))) s.put(x, top, z, Fill.FONT, 0);
    }

    /** Whether a block of this fill is part of the body (not to be broken). */
    public static boolean solid(Fill f) {
        return f != null && f != Fill.HOLLOW;
    }

    /** The rifts' depth under the floor before the dark swallows whoever falls (they are put back, scalded). */
    public static final int SWALLOW = 20;
}
