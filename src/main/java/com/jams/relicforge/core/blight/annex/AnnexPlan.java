package com.jams.relicforge.core.blight.annex;

import com.jams.relicforge.core.blight.works.HivePlan;
import com.jams.relicforge.core.blight.works.Part;
import com.jams.relicforge.core.blight.works.SealFrame;
import com.jams.relicforge.core.blight.works.Shape;
import com.jams.relicforge.core.random.SeededRandom;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * One region of the Annex (part 5, project file blight/blight-annex-design.md sections 2 and 3; step 1 of its build
 * order): a piece of a world the Blight has finished, drawn from the Breach key's seed and tier. Pure and seeded, so
 * the chunk generator can draw any chunk of it on any thread, in any order.
 *
 * <p>Step 1 draws one district, the <b>Foundry Yards</b>: rows of print yards (the Works' Foundry, with now and then a
 * Refinery or a Mast among them) on a ground of plating, every yard feeding a trunk conduit that runs toward the
 * caged light in the sky ({@link #heart()}); lit seams of the Grid between them; Masts round the horizon; the Ward at
 * the edge; and the Beachhead in the middle, where the party lands and the way out stands.
 *
 * <p>Coordinates are blocks from the region's landing (its {@link AnnexRegions#centre}), y as in the world.
 */
public final class AnnexPlan {
    /** The bedrock floor under the ground, the ground's top (the plating you walk on is at GROUND, you stand at GROUND + 1). */
    public static final int FLOOR = 40, GROUND = 63;
    /** Spacing between yards, and how clear the Beachhead's ground is kept. */
    public static final int YARD = 52, LANDING = 40;
    /** The Annex's Works are a Hive's grown larger: every yard's Work is drawn at this many times a Hive's proportion. */
    public static final double SCALE = 1.3;
    /** The Beachhead's platform radius; its top is at GROUND + 1, the way out in its middle. */
    public static final int BEACHHEAD = 7;
    /** Conduit height over the ground, and the gap between the struts holding it up. */
    public static final int CONDUIT_Y = GROUND + 4, STRUT_EVERY = 6;
    /** The Ward's pylons stand this far apart round the edge. */
    public static final int WARD_EVERY = 12, WARD_HEIGHT = 9;

    /** A region's strain at its tier (design section 6): the Annex starts where the overworld's worst ends. */
    public static int strain(int tier) {
        return 100 + 25 * Math.max(1, tier);
    }

    /** What a cell is, past the Works' parts. */
    public enum Fill {
        /** One of the Works' parts ({@link Cell#part}). */
        PART,
        /** The unbreakable floor of the world. */
        BEDROCK,
        /** The Ward's wall: nothing passes. */
        BARRIER,
        /** The way out: an open seal. */
        EXIT
    }

    public record Cell(int x, int y, int z, Part part, Fill fill) {}

    public interface Sink {
        void put(int x, int y, int z, Part part, Fill fill);
    }

    /** What stands on a yard. */
    public enum Kind { FOUNDRY, REFINERY, MAST }

    /**
     * A yard: its middle, what stands on it, the way its Work faces (radians), and how high its plinth lifts it over the
     * ground (a stepped hex, a block a step). A Foundry's print bed is at (x, {@link #floor}() + 1, z).
     */
    public record Yard(Kind kind, int x, int z, double facing, int rise) {
        /** The height of the Work's own floor. */
        public int floor() {
            return GROUND + rise;
        }
    }

    /** The highest a yard's plinth stands. */
    public static final int MAX_RISE = 4;

    private final long seed;
    private final int tier;
    private final HivePlan.Plan hive;
    private final double heart;
    private final List<Yard> yards;
    private volatile Map<Long, Map<Long, Cell>> byChunk;

    private AnnexPlan(long seed, int tier, double heart) {
        this.seed = seed;
        this.tier = Math.max(1, tier);
        // The region's symmetry and proportion are a Hive's: the whole world is one mind, and every yard obeys it.
        HivePlan.Plan h = HivePlan.plan(seed);
        this.hive = new HivePlan.Plan(h.seed(), h.order(), h.proportion() * SCALE, h.turn(), h.sites());
        this.heart = heart;
        this.yards = Collections.unmodifiableList(layout(new SeededRandom(seed).fork("annex").fork("yards")));
    }

    /** The region on cell {@code cell} from a key's seed and tier; the light it faces is the cell's ({@link AnnexRegions#heart}). */
    public static AnnexPlan of(long seed, int tier, int cell) {
        return new AnnexPlan(seed, tier, AnnexRegions.heart(cell));
    }

    public long seed() {
        return seed;
    }

    public int tier() {
        return tier;
    }

    public int strain() {
        return strain(tier);
    }

    public HivePlan.Plan hive() {
        return hive;
    }

    /** The azimuth (radians, from +x toward +z) of the caged light every Mast points at; trunk conduits run toward it. */
    public double heart() {
        return heart;
    }

    public List<Yard> yards() {
        return yards;
    }

    /** Where a party lands (feet), beside the way out. */
    public static int[] landing() {
        return new int[]{3, GROUND + 2, 0};
    }

    /** The way out on the Beachhead: an open seal in the platform's top. */
    public static int[] exit() {
        return new int[]{0, GROUND + 1, 0};
    }

    // --- layout ---------------------------------------------------------------------------------------------------

    private double ux() {
        return Math.cos(heart);
    }

    private double uz() {
        return Math.sin(heart);
    }

    /** From the region's own frame (u toward the light, v across it) to blocks. */
    private int[] world(double u, double v) {
        return new int[]{(int) Math.round(u * ux() - v * uz()), (int) Math.round(u * uz() + v * ux())};
    }

    private List<Yard> layout(SeededRandom rng) {
        List<Yard> out = new ArrayList<>();
        int rows = AnnexRegions.RADIUS / YARD + 1;
        for (int k = -rows; k <= rows; k++) {
            for (int m = -rows; m <= rows; m++) {
                double u = m * YARD + ((k & 1) != 0 ? YARD / 2.0 : 0), v = k * YARD;
                int[] p = world(u, v);
                double d = Math.hypot(p[0], p[1]);
                if (d > AnnexRegions.RADIUS - 44 || d < LANDING + 14) continue;
                double roll = rng.nextDouble();
                Kind kind = roll < 0.15 ? Kind.MAST : roll < 0.27 ? Kind.REFINERY : Kind.FOUNDRY;
                out.add(new Yard(kind, p[0], p[1], heart, 1 + rng.nextInt(MAX_RISE)));
            }
        }
        // Masts round the horizon, where nothing else stands: the edge's silhouette.
        int n = 14;
        for (int i = 0; i < n; i++) {
            double a = heart + (i + 0.5) * 2 * Math.PI / n;
            int x = (int) Math.round(Math.cos(a) * (AnnexRegions.RADIUS - 22)), z = (int) Math.round(Math.sin(a) * (AnnexRegions.RADIUS - 22));
            boolean clear = true;
            for (Yard o : out) clear &= Math.hypot(o.x() - x, o.z() - z) >= 34;
            if (clear) out.add(new Yard(Kind.MAST, x, z, heart, 2));
        }
        return out;
    }

    // --- drawing --------------------------------------------------------------------------------------------------

    /** Draws the blocks of the box from (x0, z0), {@code w} by {@code d} columns: the ground, then the Works over it. */
    public void fill(int x0, int z0, int w, int d, Sink sink) {
        Map<Long, Map<Long, Cell>> chunks = chunks();
        for (int x = x0; x < x0 + w; x++) {
            for (int z = z0; z < z0 + d; z++) {
                Map<Long, Cell> in = chunks.get(chunkKey(x >> 4, z >> 4));
                ground(x, z, in, sink);
            }
        }
        for (int cx = x0 >> 4; cx <= (x0 + w - 1) >> 4; cx++) {
            for (int cz = z0 >> 4; cz <= (z0 + d - 1) >> 4; cz++) {
                Map<Long, Cell> in = chunks.get(chunkKey(cx, cz));
                if (in == null) continue;
                for (Cell c : in.values()) {
                    if (c.x() < x0 || c.x() >= x0 + w || c.z() < z0 || c.z() >= z0 + d) continue;
                    sink.put(c.x(), c.y(), c.z(), c.part(), c.fill());
                }
            }
        }
    }

    /** One block of the region: a Work's cell, else the ground's; null for open air. */
    public Cell at(int x, int y, int z) {
        Map<Long, Cell> in = chunks().get(chunkKey(x >> 4, z >> 4));
        Cell c = in == null ? null : in.get(Shape.key(x, y, z));
        if (c != null) return c.part() == Part.AIR || c.part() == Part.CUT ? null : c;
        Cell[] got = new Cell[1];
        ground(x, z, null, (gx, gy, gz, part, fill) -> {
            if (gy == y) got[0] = new Cell(gx, gy, gz, part, fill);
        });
        return got[0];
    }

    /** Whether a column is inside the region. */
    public static boolean inside(int x, int z) {
        return (long) x * x + (long) z * z <= (long) AnnexRegions.RADIUS * AnnexRegions.RADIUS;
    }

    private void ground(int x, int z, Map<Long, Cell> works, Sink sink) {
        long r2 = (long) x * x + (long) z * z;
        long edge = (long) AnnexRegions.RADIUS * AnnexRegions.RADIUS;
        if (r2 > (long) (AnnexRegions.RADIUS + 1) * (AnnexRegions.RADIUS + 1)) return;
        if (r2 > edge) {
            // The Ward: a wall nobody passes, from the floor of the world to its roof.
            for (int y = FLOOR; y < 256; y++) sink.put(x, y, z, null, Fill.BARRIER);
            return;
        }
        sink.put(x, FLOOR, z, null, Fill.BEDROCK);
        for (int y = FLOOR + 1; y < GROUND; y++) sink.put(x, y, z, Part.CHITIN, Fill.PART);
        sink.put(x, GROUND, z, seam(x, z) ? Part.GLYPH : comb(x, z) ? Part.COMB : Part.PLATE, Fill.PART);
    }

    /** Patches of lit comb set flush in the ground: hex cells three blocks across, one in twenty-odd lit. */
    boolean comb(int x, int z) {
        double q = (2.0 / 3 * x) / 3, r = (-1.0 / 3 * x + Math.sqrt(3) / 3 * z) / 3;
        long cq = Math.round(q), cr = Math.round(r);
        long h = (cq * 0x9E3779B97F4A7C15L) ^ (cr * 0xC2B2AE3D27D4EB4FL) ^ seed;
        h ^= h >>> 31;
        h *= 0xBF58476D1CE4E5B9L;
        h ^= h >>> 29;
        return Math.floorMod(h, 23) == 0;
    }

    /**
     * The Grid's lit seams: the lines between yards (half a spacing off their rows and columns), and a ring just inside
     * the Ward, so the way across and the edge both read from afar.
     */
    boolean seam(int x, int z) {
        double u = x * ux() + z * uz(), v = -x * uz() + z * ux();
        double fv = Math.abs(Math.IEEEremainder(v - YARD / 2.0, YARD));
        if (fv < 0.5) return true;
        double r = Math.hypot(x, z);
        if (Math.abs(r - (AnnexRegions.RADIUS - 6)) < 0.5) return true;
        // Cross seams every yard along the rows, broken where a yard stands so they read as plots.
        double fu = Math.abs(Math.IEEEremainder(u - YARD / 4.0, YARD));
        return fu < 0.5 && fv < YARD / 2.0 - 14;
    }

    private Map<Long, Map<Long, Cell>> chunks() {
        Map<Long, Map<Long, Cell>> c = byChunk;
        if (c != null) return c;
        synchronized (this) {
            if (byChunk == null) byChunk = build();
            return byChunk;
        }
    }

    static long chunkKey(int cx, int cz) {
        return ((long) cx << 32) | (cz & 0xFFFFFFFFL);
    }

    /** Every Work's cells, placed once and filed by chunk. Later puts win, as in a {@link Shape}. */
    private Map<Long, Map<Long, Cell>> build() {
        Map<Long, Map<Long, Cell>> out = new HashMap<>();
        Placer put = (x, y, z, part, fill) -> {
            if (!inside(x, z)) return;
            out.computeIfAbsent(chunkKey(x >> 4, z >> 4), k -> new HashMap<>()).put(Shape.key(x, y, z), new Cell(x, y, z, part, fill));
        };
        Map<String, Shape> shapes = new HashMap<>();
        for (Yard y : yards) {
            Shape s = shapes.computeIfAbsent(y.kind().name(), k -> switch (y.kind()) {
                case FOUNDRY -> HivePlan.foundry(hive, y.facing());
                case REFINERY -> HivePlan.refinery(hive);
                case MAST -> HivePlan.mast(hive);
            });
            plinth(put, y);
            for (Shape.Cell c : s.cells()) {
                Part p = c.part() == Part.CUT ? Part.AIR : c.part();
                // The Works stand on their plinths: what they'd fill under their terrace is plinth already.
                if (p == Part.FILL) continue;
                put.at(y.x() + c.x(), y.floor() + c.y(), y.z() + c.z(), p, Fill.PART);
            }
        }
        conduits(put);
        relays(put);
        ward(put);
        beachhead(put);
        return out;
    }

    private interface Placer {
        void at(int x, int y, int z, Part part, Fill fill);
    }

    /** The inradius of a yard's top: its Work's terrace and a block of apron. */
    int top(Yard y) {
        HivePlan.Kind k = switch (y.kind()) {
            case FOUNDRY -> HivePlan.Kind.FOUNDRY;
            case REFINERY -> HivePlan.Kind.REFINERY;
            case MAST -> HivePlan.Kind.MAST;
        };
        return HivePlan.siteRadius(k, hive.order(), hive.proportion()) + 1;
    }

    /** A yard's plinth's height at (dx, dz) from its middle: its rise on the top, a block less a step out, 0 off it. */
    int step(Yard y, int dx, int dz) {
        double d = Shape.poly(dx, dz, hive.order(), hive.turn());
        int top = top(y);
        return d <= top ? y.rise() : Math.max(0, y.rise() - (int) Math.ceil(d - top));
    }

    /** How far a yard's plinth reaches from its middle, its steps included. */
    public int reach(Yard y) {
        return Shape.reach(hive.order(), top(y) + y.rise());
    }

    /**
     * A yard's plinth: a hex (in the region's symmetry) of plating stepping down a block at a time from the Work's floor
     * to the ground, each step's edge a lit seam of glyphs, and at its corners pillars with a lens on top.
     */
    private void plinth(Placer put, Yard y) {
        int n = hive.order(), top = top(y);
        double t = hive.turn();
        int reach = reach(y);
        for (int dx = -reach; dx <= reach; dx++) {
            for (int dz = -reach; dz <= reach; dz++) {
                int h = step(y, dx, dz);
                if (h < 1) continue;
                int x = y.x() + dx, z = y.z() + dz;
                for (int yy = GROUND + 1; yy < GROUND + h; yy++) put.at(x, yy, z, Part.CHITIN, Fill.PART);
                boolean edge = step(y, dx + 1, dz) < h || step(y, dx - 1, dz) < h || step(y, dx, dz + 1) < h || step(y, dx, dz - 1) < h;
                put.at(x, GROUND + h, z, edge ? Part.GLYPH : Part.PLATE, Fill.PART);
            }
        }
        if (y.kind() == Kind.MAST) return;
        for (int i = 0; i < n; i++) {
            double a = hive.spoke(i);
            double r = (top + y.rise() - 0.5) / Math.cos(Math.PI / n) - 0.6;
            int x = y.x() + (int) Math.round(Math.cos(a) * r), z = y.z() + (int) Math.round(Math.sin(a) * r);
            int base = GROUND + 1;
            for (int yy = base; yy <= base + 5; yy++) put.at(x, yy, z, Part.PILLAR, Fill.PART);
            put.at(x, base + 6, z, Part.LENS, Fill.PART);
        }
    }

    /**
     * The trunk conduits: one between every two rows of yards, running the length of the region toward the light, held
     * up on struts; and a feeder from every Foundry and Refinery across to the trunk beside it.
     */
    private void conduits(Placer put) {
        int rows = AnnexRegions.RADIUS / YARD + 1;
        int end = AnnexRegions.RADIUS - 30;
        for (int k = -rows; k <= rows; k++) {
            double v = k * YARD + YARD / 2.0;
            if (Math.abs(v) > end) continue;
            double half = Math.sqrt(Math.max(0, (double) end * end - v * v));
            // A bundle of three: two side by side, one riding over them, on portal frames every few blocks.
            run(put, -half, v - 1, half, v - 1, CONDUIT_Y, false);
            run(put, -half, v + 1, half, v + 1, CONDUIT_Y, false);
            run(put, -half, v, half, v, CONDUIT_Y + 2, false);
            for (double u = -half + 2; u <= half - 2; u += FRAME_EVERY) frame(put, u, v);
        }
        for (Yard y : yards) {
            if (y.kind() == Kind.MAST) continue;
            double u = y.x() * ux() + y.z() * uz(), v = -y.x() * uz() + y.z() * ux();
            double from = v + reach(y) + 1, to = v + YARD / 2.0 - 2;
            if (from < to) run(put, u, from, u, to, CONDUIT_Y, true);
        }
    }

    /**
     * Relays: between every two yards in a row, a pylon on a pad of grilles, a ring turning half way up it and a lens on
     * top, so the ground between the yards has its own rhythm.
     */
    private void relays(Placer put) {
        int rows = AnnexRegions.RADIUS / YARD + 1;
        for (int k = -rows; k <= rows; k++) {
            for (int m = -rows; m <= rows; m++) {
                double u = m * YARD + YARD / 2.0 + ((k & 1) != 0 ? YARD / 2.0 : 0), v = k * YARD;
                int[] p = world(u, v);
                double d = Math.hypot(p[0], p[1]);
                if (d > AnnexRegions.RADIUS - 30 || d < LANDING) continue;
                int h = 7 + Math.floorMod(k * 31 + m * 17, 5);
                for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) put.at(p[0] + dx, GROUND, p[1] + dz, dx == 0 && dz == 0 ? Part.COMB : Part.GRILLE, Fill.PART);
                for (int y = GROUND + 1; y <= GROUND + h; y++) put.at(p[0], y, p[1], y == GROUND + h / 2 ? Part.ROTOR : Part.PILLAR, Fill.PART);
                put.at(p[0], GROUND + h + 1, p[1], Part.LENS, Fill.PART);
            }
        }
    }

    /** A trunk's portal frames stand this far apart along it. */
    public static final int FRAME_EVERY = 9;

    /** A portal frame over a trunk bundle at u: a strut post either side, a beam of plating across the top. */
    private void frame(Placer put, double u, double v) {
        int[] a = world(u, v - 2), b = world(u, v + 2);
        for (int[] p : new int[][]{a, b}) {
            for (int y = GROUND + 1; y <= CONDUIT_Y + 2; y++) put.at(p[0], y, p[1], Part.STRUT, Fill.PART);
        }
        for (double k = -2; k <= 2; k += 0.5) {
            int[] p = world(u, v + k);
            put.at(p[0], CONDUIT_Y + 3, p[1], Math.abs(k) > 1.6 ? Part.GLYPH : Part.PLATE, Fill.PART);
        }
    }

    /**
     * A straight conduit in the region's frame from (u0, v0) to (u1, v1) at height {@code y}, stepping one axis at a
     * time so it joins up; a feeder ({@code struts}) stands on struts of its own.
     */
    private void run(Placer put, double u0, double v0, double u1, double v1, int y, boolean struts) {
        double len = Math.hypot(u1 - u0, v1 - v0);
        int px = Integer.MIN_VALUE, pz = 0;
        for (double s = 0; s <= len + 1e-9; s += 0.25) {
            double t = len == 0 ? 0 : s / len;
            int[] p = world(u0 + (u1 - u0) * t, v0 + (v1 - v0) * t);
            if (p[0] == px && p[1] == pz) continue;
            if (px != Integer.MIN_VALUE && p[0] != px && p[1] != pz) pipe(put, p[0], pz, y, struts);
            pipe(put, p[0], p[1], y, struts);
            px = p[0];
            pz = p[1];
        }
    }

    private void pipe(Placer put, int x, int z, int y, boolean struts) {
        put.at(x, y, z, Part.PIPE, Fill.PART);
        if (struts && Math.floorMod(x * 7 + z * 13, STRUT_EVERY) == 0) {
            for (int yy = GROUND + 1; yy < y; yy++) put.at(x, yy, z, Part.STRUT, Fill.PART);
        }
    }

    /** The Ward's pylons round the edge: pillars with a lit core and a lens on top, a seam of glyphs between them. */
    private void ward(Placer put) {
        int r = AnnexRegions.RADIUS - 2;
        int n = (int) Math.round(2 * Math.PI * r / WARD_EVERY);
        for (int i = 0; i < n; i++) {
            double a = heart + i * 2 * Math.PI / n;
            int x = (int) Math.round(Math.cos(a) * r), z = (int) Math.round(Math.sin(a) * r);
            for (int y = GROUND + 1; y <= GROUND + WARD_HEIGHT; y++) put.at(x, y, z, y == GROUND + WARD_HEIGHT / 2 ? Part.GLYPH : Part.PILLAR, Fill.PART);
            put.at(x, GROUND + WARD_HEIGHT + 1, z, Part.LENS, Fill.PART);
        }
    }

    /**
     * The Beachhead (section 3): a raised platform of plating, ringed in glyphs, a lattice of struts round its rim, and the
     * way out in its middle, standing in a seal's gate.
     */
    private void beachhead(Placer put) {
        int n = hive.order();
        double t = hive.turn();
        int reach = Shape.reach(n, BEACHHEAD + 1);
        for (int x = -reach; x <= reach; x++) {
            for (int z = -reach; z <= reach; z++) {
                double d = Shape.poly(x, z, n, t);
                if (d > BEACHHEAD) continue;
                boolean rim = d > BEACHHEAD - 1;
                put.at(x, GROUND + 1, z, rim ? Part.GLYPH : Part.PLATE, Fill.PART);
                if (rim && Shape.onSpoke(x, z, n, t, 0.6)) {
                    for (int y = GROUND + 2; y <= GROUND + 5; y++) put.at(x, y, z, Part.PILLAR, Fill.PART);
                    put.at(x, GROUND + 6, z, Part.LENS, Fill.PART);
                }
            }
        }
        int[] e = exit();
        for (SealFrame.Cell c : SealFrame.cells()) {
            Part p = c.part();
            if (c.floor()) put.at(e[0] + c.dx(), e[1], e[2] + c.dz(), p, Fill.PART);
            else put.at(e[0] + c.dx(), e[1] + c.dy(), e[2] + c.dz(), p, Fill.PART);
        }
        put.at(e[0], e[1], e[2], null, Fill.EXIT);
    }
}
