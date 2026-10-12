package com.jams.relicforge.core.blight.annex;

import com.jams.relicforge.core.blight.Finish;
import com.jams.relicforge.core.blight.SpirePlan;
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
 * <p>Step 4 splits the region into 3 to 5 <b>districts</b> ({@link District}), wedges round the Beachhead, each a Work
 * grown to the size of a biome: the Foundry Yards (always), the Refinery Flats (ichor tanks crossed on catwalks), the
 * Mast Forest (lens turrets on pickets under the Masts), the Index Cloisters (walls of shelves and specimen cases),
 * the Siphon Fields (stepped pits down to the bores) and, from tier 3, the Convergence (a Spire). The Grid's
 * causeways run along the borders between them and round the Beachhead.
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
        EXIT,
        /** A tank's ichor: hot resin that burns and slows whoever wades in it (step 4). */
        ICHOR,
        /** A Spire's open lattice (step 4). */
        LATTICE,
        /** A Spire's lit conduits (step 4). */
        VEIN
    }

    public record Cell(int x, int y, int z, Part part, Fill fill) {}

    public interface Sink {
        void put(int x, int y, int z, Part part, Fill fill);
    }

    /** What stands on a yard: a Work of the Hive's, or (step 4) an ichor tank, or a Convergence's Spire. */
    public enum Kind { FOUNDRY, REFINERY, MAST, INDEX, SIPHON, TANK, SPIRE }

    /**
     * A district (design section 2.3; step 4): a wedge of the region with its own mix of yards and its own ground.
     * {@code fleck} is what the lit cells set in its ground are.
     */
    public enum District {
        FOUNDRY_YARDS(Part.COMB),
        REFINERY_FLATS(Part.VENT),
        MAST_FOREST(Part.GRILLE),
        INDEX_CLOISTERS(Part.GLYPH),
        SIPHON_FIELDS(Part.CHITIN),
        CONVERGENCE(Part.COMB);

        public final Part fleck;

        District(Part fleck) {
            this.fleck = fleck;
        }

        /** Its name's translation key (and {@code + ".hint"} for its line under it). */
        public String key() {
            return "annex.relicforge.district." + name().toLowerCase(java.util.Locale.ROOT);
        }

        /** What stands on one of its yards, from a roll in [0, 1). */
        Kind kind(double roll) {
            return switch (this) {
                case FOUNDRY_YARDS -> roll < 0.15 ? Kind.MAST : roll < 0.27 ? Kind.REFINERY : Kind.FOUNDRY;
                case REFINERY_FLATS -> roll < 0.55 ? Kind.TANK : roll < 0.9 ? Kind.REFINERY : Kind.MAST;
                case MAST_FOREST -> roll < 0.75 ? Kind.MAST : roll < 0.9 ? Kind.FOUNDRY : Kind.REFINERY;
                case INDEX_CLOISTERS -> roll < 0.8 ? Kind.INDEX : Kind.FOUNDRY;
                case SIPHON_FIELDS -> roll < 0.8 ? Kind.SIPHON : Kind.MAST;
                case CONVERGENCE -> roll < 0.4 ? Kind.MAST : roll < 0.75 ? Kind.FOUNDRY : Kind.REFINERY;
            };
        }

        /** Whether the trunk conduits run through it (the Works that feed the heart). */
        boolean trunks() {
            return this == FOUNDRY_YARDS || this == REFINERY_FLATS;
        }
    }

    /** The Grid's causeways: half their width, and how far apart the pylons along them stand. */
    public static final int CAUSEWAY = 3, PYLON_EVERY = 16;
    /** The causeway ring round the Beachhead. */
    public static final int RING = LANDING - 6;
    /** A Siphon's pit: how far below the ground its floor is, and the width of each step up (a step rises 2). */
    public static final int PIT = 8, PIT_STEP = 2;
    /** An ichor tank's size (mean radius, in the region's symmetry) and the top of its ichor. */
    public static final double TANK = 15;
    public static final int ICHOR_TOP = GROUND - 2;

    /**
     * A yard: its middle, what stands on it, the way its Work faces (radians), and how high its plinth lifts it over the
     * ground (a stepped hex, a block a step). A Foundry's print bed is at (x, {@link #floor}() + 1, z).
     */
    public record Yard(Kind kind, int x, int z, double facing, int rise, District district) {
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
    /** The districts round the region, counter-clockwise, and where each begins (radians; the last ends at the first + 2 pi). */
    private final List<District> districts;
    private final double[] bounds;
    /** The Convergence's Spire, if the region has one. */
    private final SpirePlan.Plan spire;
    /** Yards by the chunks their ground reaches (for the pits, tanks and what must keep clear of them). */
    private final Map<Long, List<Yard>> yardsByChunk = new HashMap<>();
    private volatile Map<Long, Map<Long, Cell>> byChunk;
    private volatile List<int[]> turrets;

    private AnnexPlan(long seed, int tier, double heart) {
        this.seed = seed;
        this.tier = Math.max(1, tier);
        // The region's symmetry and proportion are a Hive's: the whole world is one mind, and every yard obeys it.
        HivePlan.Plan h = HivePlan.plan(seed);
        this.hive = new HivePlan.Plan(h.seed(), h.order(), h.proportion() * SCALE, h.turn(), h.sites());
        this.heart = heart;
        SeededRandom rng = new SeededRandom(seed).fork("annex");
        List<District> ds = new ArrayList<>();
        this.bounds = districts(rng.fork("districts"), this.tier, ds);
        this.districts = Collections.unmodifiableList(ds);
        this.spire = ds.contains(District.CONVERGENCE) ? SpirePlan.plan(seed ^ 0xA22E_C0DEL, strain(this.tier) + 30) : null;
        this.yards = Collections.unmodifiableList(layout(rng.fork("yards")));
        for (Yard y : yards) {
            int r = ground(y) + 2;
            for (int cx = (y.x() - r) >> 4; cx <= (y.x() + r) >> 4; cx++)
                for (int cz = (y.z() - r) >> 4; cz <= (y.z() + r) >> 4; cz++)
                    yardsByChunk.computeIfAbsent(chunkKey(cx, cz), k -> new ArrayList<>()).add(y);
        }
    }

    /**
     * Picks the region's districts and lays them round it: the Foundry Yards always, 3 to 5 in all, the Convergence
     * only from tier 3 (likelier as tiers climb). Returns where each begins; their widths vary a little, none past a
     * half turn.
     */
    private static double[] districts(SeededRandom rng, int tier, List<District> out) {
        List<District> rest = new ArrayList<>(List.of(District.REFINERY_FLATS, District.MAST_FOREST, District.INDEX_CLOISTERS, District.SIPHON_FIELDS));
        int n = 3 + rng.nextInt(3);
        out.add(District.FOUNDRY_YARDS);
        if (tier >= 3 && rng.chance(Math.min(1, 0.4 + 0.15 * (tier - 3)))) out.add(District.CONVERGENCE);
        while (out.size() < n) out.add(rest.remove(rng.nextInt(rest.size())));
        // Shuffled round the circle.
        for (int i = out.size() - 1; i > 0; i--) {
            int j = rng.nextInt(i + 1);
            District t = out.get(i);
            out.set(i, out.get(j));
            out.set(j, t);
        }
        double[] w = new double[n];
        double sum = 0;
        for (int i = 0; i < n; i++) sum += w[i] = rng.nextDouble(0.8, 1.2);
        double[] b = new double[n];
        double a = rng.nextDouble() * 2 * Math.PI;
        for (int i = 0; i < n; i++) {
            b[i] = a;
            a += Math.min(Math.PI - 0.3, w[i] / sum * 2 * Math.PI);
        }
        return b;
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

    /** The districts round the region, counter-clockwise. */
    public List<District> districts() {
        return districts;
    }

    /** Where the Convergence's Spire stands (its foot's middle, x and z), or null without one. */
    public int[] spireAt() {
        for (Yard y : yards) if (y.kind() == Kind.SPIRE) return new int[]{y.x(), y.z()};
        return null;
    }

    public SpirePlan.Plan spire() {
        return spire;
    }

    // --- districts and the Grid -----------------------------------------------------------------------------------

    /** Border i's angle at {@code r} from the middle: a little wavy, so the districts don't read as a cut pie. */
    double border(int i, double r) {
        return bounds[i] + 0.06 * Math.sin(r / 47.0 + i * 2.1) + 0.035 * Math.sin(r / 19.0 + i * 0.7);
    }

    /** The district a column lies in. */
    public District district(int x, int z) {
        double r = Math.hypot(x, z), a = Math.atan2(z, x);
        int best = 0;
        double bs = Double.MAX_VALUE;
        for (int i = 0; i < bounds.length; i++) {
            double past = mod(a - border(i, r));
            if (past < bs) {
                bs = past;
                best = i;
            }
        }
        return districts.get(best);
    }

    private static double mod(double a) {
        double m = a % (2 * Math.PI);
        return m < 0 ? m + 2 * Math.PI : m;
    }

    /** How far a column is from the nearest border between districts (blocks, round the arc). */
    public double toBorder(int x, int z) {
        double r = Math.hypot(x, z), a = Math.atan2(z, x), best = Double.MAX_VALUE;
        for (int i = 0; i < bounds.length; i++) best = Math.min(best, Math.abs(Math.IEEEremainder(a - border(i, r), 2 * Math.PI)) * r);
        return best;
    }

    /** Whether a column is on the Grid: a causeway along a border, or the ring round the Beachhead. */
    public boolean causeway(int x, int z) {
        double r = Math.hypot(x, z);
        if (r > AnnexRegions.RADIUS - 8 || r < BEACHHEAD + 1) return false;
        return Math.abs(r - RING) < CAUSEWAY || (r > RING && toBorder(x, z) < CAUSEWAY);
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
        int[] sp = null;
        if (spire != null) {
            // The Spire breaks the ground half way out along the middle of the Convergence.
            int i = districts.indexOf(District.CONVERGENCE);
            double a0 = bounds[i], a1 = i + 1 < bounds.length ? bounds[i + 1] : bounds[0] + 2 * Math.PI;
            double a = (a0 + a1) / 2, r = AnnexRegions.RADIUS * 0.5;
            sp = new int[]{(int) Math.round(Math.cos(a) * r), (int) Math.round(Math.sin(a) * r)};
            out.add(new Yard(Kind.SPIRE, sp[0], sp[1], heart, 0, District.CONVERGENCE));
        }
        int rows = AnnexRegions.RADIUS / YARD + 1;
        for (int k = -rows; k <= rows; k++) {
            for (int m = -rows; m <= rows; m++) {
                double u = m * YARD + ((k & 1) != 0 ? YARD / 2.0 : 0), v = k * YARD;
                int[] p = world(u, v);
                double d = Math.hypot(p[0], p[1]);
                if (d > AnnexRegions.RADIUS - 44 || d < LANDING + 14) continue;
                double roll = rng.nextDouble();
                int rise = 1 + rng.nextInt(MAX_RISE);
                District dist = district(p[0], p[1]);
                Kind kind = dist.kind(roll);
                if (kind == Kind.SIPHON) rise = -PIT;
                else if (kind == Kind.TANK) rise = 0;
                if (sp != null && Math.hypot(p[0] - sp[0], p[1] - sp[1]) < spire.radius() + 36) continue;
                Yard y = new Yard(kind, p[0], p[1], heart, rise, dist);
                if (d - ground(y) < RING + CAUSEWAY + 2) continue; // nor on the ring round the Beachhead
                // Nothing stands on the Grid: a yard too near a border gives way to the causeway.
                if (toBorder(p[0], p[1]) < ground(y) + CAUSEWAY + 2) continue;
                out.add(y);
            }
        }
        // The Mast Forest grows thicker: a Mast between every two yards in a row, where there's room for its footing.
        if (districts.contains(District.MAST_FOREST)) {
            for (int k = -rows; k <= rows; k++) {
                for (int m = -rows; m <= rows; m++) {
                    int[] p = world(m * YARD + YARD / 2.0 + ((k & 1) != 0 ? YARD / 2.0 : 0), k * YARD);
                    double d = Math.hypot(p[0], p[1]);
                    if (d > AnnexRegions.RADIUS - 44 || d < LANDING + 14 || district(p[0], p[1]) != District.MAST_FOREST) continue;
                    Yard y = new Yard(Kind.MAST, p[0], p[1], heart, 1, District.MAST_FOREST);
                    if (toBorder(p[0], p[1]) < ground(y) + CAUSEWAY + 2 || d - ground(y) < RING + CAUSEWAY + 2) continue;
                    boolean clear = true;
                    for (Yard o : out) clear &= Math.hypot(o.x() - p[0], o.z() - p[1]) >= ground(o) + ground(y) + 1;
                    if (clear) out.add(y);
                }
            }
        }
        // Masts round the horizon, where nothing else stands: the edge's silhouette.
        int n = 14;
        for (int i = 0; i < n; i++) {
            double a = heart + (i + 0.5) * 2 * Math.PI / n;
            int x = (int) Math.round(Math.cos(a) * (AnnexRegions.RADIUS - 22)), z = (int) Math.round(Math.sin(a) * (AnnexRegions.RADIUS - 22));
            Yard y = new Yard(Kind.MAST, x, z, heart, 2, district(x, z));
            boolean clear = toBorder(x, z) >= ground(y) + CAUSEWAY + 2;
            for (Yard o : out) clear &= Math.hypot(o.x() - x, o.z() - z) >= 34;
            if (clear) out.add(y);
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
        // Step 4: the ground under a tank or in a Siphon's pit, unless a yard's plinth stands there.
        List<Yard> near = yardsByChunk.get(chunkKey(x >> 4, z >> 4));
        int pit = GROUND;
        boolean held = false;
        if (near != null) {
            for (Yard y : near) {
                int dx = x - y.x(), dz = z - y.z();
                switch (y.kind()) {
                    case TANK -> {
                        double d = Shape.poly(dx, dz, hive.order(), hive.turn());
                        if (d <= tankR() - 1) {
                            tank(x, z, d, sink);
                            return;
                        }
                    }
                    case SIPHON -> pit = Math.min(pit, pitTop(y, dx, dz));
                    case SPIRE -> {}
                    default -> held |= step(y, dx, dz) > 0;
                }
            }
        }
        if (pit < GROUND && !held) {
            for (int y = FLOOR + 1; y < pit; y++) sink.put(x, y, z, Part.CHITIN, Fill.PART);
            sink.put(x, pit, z, pitFace(x, z, pit, near), Fill.PART);
            return;
        }
        for (int y = FLOOR + 1; y < GROUND; y++) sink.put(x, y, z, Part.CHITIN, Fill.PART);
        if (causeway(x, z)) {
            // The Grid: a causeway raised a block, curbed in glyphs, lit cells down its middle.
            double r = Math.hypot(x, z), e = Math.abs(r - RING);
            if (r > RING) e = Math.min(e, toBorder(x, z));
            sink.put(x, GROUND, z, Part.PLATE, Fill.PART);
            sink.put(x, GROUND + 1, z, e > CAUSEWAY - 1 ? Part.GLYPH : e < 0.6 && Math.floorMod(x + z, 5) == 0 ? Part.COMB : Part.PLATE, Fill.PART);
            return;
        }
        sink.put(x, GROUND, z, seam(x, z) ? Part.GLYPH : comb(x, z) ? district(x, z).fleck : Part.PLATE, Fill.PART);
    }

    /** An ichor tank's inner radius (in the region's symmetry). */
    double tankR() {
        return Shape.fit(hive.order(), TANK);
    }

    /** A tank's column at {@code d} from its middle: three deep of ichor, or the ledge inside its rim a block over it. */
    private void tank(int x, int z, double d, Sink sink) {
        if (d <= tankR() - 2.5) {
            for (int y = FLOOR + 1; y <= ICHOR_TOP - 3; y++) sink.put(x, y, z, Part.CHITIN, Fill.PART);
            for (int y = ICHOR_TOP - 2; y <= ICHOR_TOP; y++) sink.put(x, y, z, null, Fill.ICHOR);
            return;
        }
        for (int y = FLOOR + 1; y < ICHOR_TOP + 1; y++) sink.put(x, y, z, Part.CHITIN, Fill.PART);
        sink.put(x, ICHOR_TOP + 1, z, d <= tankR() - 2 ? Part.GLYPH : Part.PLATE, Fill.PART);
    }

    /** How far a Siphon's pit floor reaches (round its terrace's corners). */
    double pitFloor(Yard y) {
        return top(y) / Math.cos(Math.PI / hive.order()) + 1;
    }

    /**
     * The top of the ground in a Siphon's pit, at (dx, dz) from its middle: the floor, then steps two high and
     * {@link #PIT_STEP} wide up to the ground, but for a ramp a block a step up each of its spokes.
     */
    int pitTop(Yard y, int dx, int dz) {
        double dist = Math.hypot(dx, dz), out = dist - pitFloor(y);
        if (out <= 0) return GROUND - PIT;
        boolean ramp = Shape.onSpoke(dx, dz, hive.order(), hive.turn(), 1.1);
        int h = ramp ? (int) Math.ceil(out * 2.0 / PIT_STEP) : 2 * (int) Math.ceil(out / PIT_STEP);
        return Math.min(GROUND, GROUND - PIT + h);
    }

    /** What a step of a pit is: its inner edge lit, thorns on some of it, plating else. */
    private Part pitFace(int x, int z, int h, List<Yard> near) {
        if (h <= GROUND - PIT) return Part.PLATE;
        for (Yard y : near) {
            if (y.kind() != Kind.SIPHON) continue;
            double out = Math.hypot(x - y.x(), z - y.z()) - pitFloor(y);
            if (out <= 0 || pitTop(y, x - y.x(), z - y.z()) != h) continue;
            double into = out / PIT_STEP - Math.floor(out / PIT_STEP);
            if (into > 0 && into <= 1.0 / PIT_STEP) return Part.GLYPH;
        }
        return HivePlan.thornCell(x, z) && Math.floorMod(x * 3 + z * 5, 4) == 0 ? Part.THORN : Part.PLATE;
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
            if (y.kind() == Kind.SPIRE) {
                spire(put, y);
                continue;
            }
            Shape s = shapes.computeIfAbsent(y.kind().name(), k -> switch (y.kind()) {
                case FOUNDRY -> HivePlan.foundry(hive, y.facing());
                case REFINERY -> HivePlan.refinery(hive);
                case MAST -> HivePlan.mast(hive);
                case INDEX -> HivePlan.index(hive, y.facing());
                case SIPHON -> HivePlan.siphon(hive);
                case TANK -> tankShape();
                case SPIRE -> throw new IllegalStateException();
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
        cloisters(put);
        forest(put);
        pylons(put);
        ward(put);
        beachhead(put);
        return out;
    }

    /** Every lens turret in the region (x, y, z from the landing): on the Masts, and on the Mast Forest's pickets. */
    public List<int[]> turrets() {
        List<int[]> t = turrets;
        if (t != null) return t;
        List<int[]> got = new ArrayList<>();
        for (Map<Long, Cell> in : chunks().values())
            for (Cell c : in.values()) if (c.part() == Part.TURRET && c.fill() == Fill.PART) got.add(new int[]{c.x(), c.y(), c.z()});
        return turrets = Collections.unmodifiableList(got);
    }

    /**
     * Where a yard prints its creatures (x, y of the feet, z from the landing): a Foundry's bed, a tank's island, an
     * Index's court, the terrace of anything else beside its Work; null for a Spire.
     */
    public int[] spot(Yard y) {
        int n = hive.order();
        double flat = hive.turn() + Math.PI / n, p = hive.proportion();
        double d = switch (y.kind()) {
            case FOUNDRY -> 0;
            case TANK -> 2; // on its island, beside the vent stack
            case REFINERY -> (Shape.fit(n, 3.3 * p) + 2.3) / Math.cos(Math.PI / n); // out along a corner, past the tank's step
            case MAST -> top(y) - 1.5; // on its footing's rim
            case INDEX -> 1.2; // in its court, beside the lens
            case SIPHON -> (Math.max(1.7, Shape.fit(n, 2.4)) + 1.1 + (top(y) - 1) - 3.2) / 2 + 0.5;
            case SPIRE -> -1;
        };
        if (d < 0) return null;
        double a = y.kind() == Kind.REFINERY ? hive.turn() : flat;
        return new int[]{y.x() + (int) Math.round(Math.cos(a) * d), (y.kind() == Kind.TANK ? GROUND : y.floor()) + 1, y.z() + (int) Math.round(Math.sin(a) * d)};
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
            case INDEX -> HivePlan.Kind.INDEX;
            case SIPHON -> HivePlan.Kind.SIPHON;
            case TANK -> null;
            case SPIRE -> null;
        };
        if (y.kind() == Kind.TANK) return (int) Math.ceil(tankR());
        if (y.kind() == Kind.SPIRE) return spire.radius() + 3;
        return HivePlan.siteRadius(k, hive.order(), hive.proportion()) + 1;
    }

    /** How far a yard's ground reaches from its middle: its plinth, its pit or its tank's rim and vents. */
    int ground(Yard y) {
        return switch (y.kind()) {
            case SIPHON -> (int) Math.ceil(pitFloor(y)) + PIT / 2 * PIT_STEP + 1;
            case TANK -> Shape.reach(hive.order(), tankR() + 3);
            case SPIRE -> spire.radius() + 4;
            default -> reach(y);
        };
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
        if (y.kind() != Kind.FOUNDRY && y.kind() != Kind.REFINERY && y.kind() != Kind.INDEX) return;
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
            for (double u = -half + 2; u <= half - 2; u += FRAME_EVERY) {
                int[] at = world(u, v);
                if (trunked(at[0], at[1]) && !causeway(at[0], at[1])) frame(put, u, v);
            }
        }
        for (Yard y : yards) {
            if (y.kind() != Kind.FOUNDRY && y.kind() != Kind.REFINERY || !y.district().trunks()) continue;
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
                if (toBorder(p[0], p[1]) < CAUSEWAY + 3 || nearSpire(p[0], p[1], 20)) continue;
                District in = district(p[0], p[1]);
                if (in == District.MAST_FOREST) {
                    if (!onYard(p[0], p[1], 2)) picket(put, p[0], p[1], 9 + Math.floorMod(k * 13 + m * 7, 4));
                    continue;
                }
                if (in == District.INDEX_CLOISTERS || in == District.SIPHON_FIELDS) continue;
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

    /** Whether the trunk conduits run over a column (step 4: only through the districts that feed the heart). */
    private boolean trunked(int x, int z) {
        return district(x, z).trunks();
    }

    private void pipe(Placer put, int x, int z, int y, boolean struts) {
        if (!trunked(x, z)) return;
        put.at(x, y, z, Part.PIPE, Fill.PART);
        if (struts && Math.floorMod(x * 7 + z * 13, STRUT_EVERY) == 0) {
            for (int yy = GROUND + 1; yy < y; yy++) put.at(x, yy, z, Part.STRUT, Fill.PART);
        }
    }

    // --- step 4: the districts' own Works ---------------------------------------------------------------------------

    private boolean nearSpire(int x, int z, int margin) {
        int[] sp = spireAt();
        return sp != null && Math.hypot(x - sp[0], z - sp[1]) < spire.radius() + margin;
    }

    /** Whether a column lies on a yard's ground (its plinth, pit or tank), with {@code margin} to spare. */
    private boolean onYard(int x, int z, int margin) {
        List<Yard> near = yardsByChunk.get(chunkKey(x >> 4, z >> 4));
        if (near == null) return false;
        for (Yard y : near) if (Math.hypot(x - y.x(), z - y.z()) <= ground(y) + margin) return true;
        return false;
    }

    /** The Mast Forest's second rank of pickets, on the lines between its rows (no trunks run there). */
    private void forest(Placer put) {
        if (!districts.contains(District.MAST_FOREST)) return;
        int rows = AnnexRegions.RADIUS / YARD + 1;
        for (int k = -rows; k <= rows; k++) {
            for (int m = -rows; m <= rows; m++) {
                double u = m * YARD + YARD / 4.0 + ((k & 1) != 0 ? YARD / 2.0 : 0), v = k * YARD + YARD / 2.0;
                int[] p = world(u, v);
                double d = Math.hypot(p[0], p[1]);
                if (d > AnnexRegions.RADIUS - 30 || d < LANDING + 8 || district(p[0], p[1]) != District.MAST_FOREST) continue;
                if (toBorder(p[0], p[1]) < CAUSEWAY + 3 || onYard(p[0], p[1], 2)) continue;
                picket(put, p[0], p[1], 8 + Math.floorMod(k * 7 + m * 11, 5));
            }
        }
    }

    /**
     * A Mast Forest picket: a truss column on a pad of grilles, a plated cap and a lens turret on it, low enough that
     * its sight sweeps the ground between the Masts.
     */
    private void picket(Placer put, int x, int z, int h) {
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) put.at(x + dx, GROUND, z + dz, dx == 0 && dz == 0 ? Part.COMB : Part.GRILLE, Fill.PART);
        for (int y = GROUND + 1; y < GROUND + h; y++) put.at(x, y, z, Part.TRUSS, Fill.PART);
        put.at(x, GROUND + h, z, Part.PLATE, Fill.PART);
        put.at(x, GROUND + h + 1, z, Part.TURRET, Fill.PART);
    }

    /**
     * An ichor tank (Refinery Flats), over the ground's pool ({@link #tank}): a waist-high membrane lip round its rim,
     * open on its spokes and where its catwalks land; two catwalks across it, crossing at an island with a vent stack
     * breathing in the middle, on struts down to the ichor; and a vent stack on each spoke outside the rim.
     */
    private Shape tankShape() {
        Shape s = new Shape();
        int n = hive.order();
        double t = hive.turn(), r = tankR();
        double[] walks = {heart, heart + Math.PI / 2};
        int reach = Shape.reach(n, r + 3);
        for (int x = -reach; x <= reach; x++) {
            for (int z = -reach; z <= reach; z++) {
                double d = Shape.poly(x, z, n, t);
                if (d > r) continue;
                boolean walk = false;
                double along = 0;
                for (double a : walks) {
                    if (Math.abs(-x * Math.sin(a) + z * Math.cos(a)) <= 1.0) {
                        walk = true;
                        along = x * Math.cos(a) + z * Math.sin(a);
                    }
                }
                if (d > r - 1) {
                    if (!walk && !Shape.onSpoke(x, z, n, t, 1.2)) s.put(x, 1, z, Part.MEMBRANE);
                    continue;
                }
                if (Math.hypot(x, z) <= 2.5) {
                    s.put(x, 0, z, x == 0 && z == 0 ? Part.GRILLE : Part.PLATE);
                    s.put(x, -1, z, Part.STRUT);
                    continue;
                }
                if (walk) {
                    s.put(x, 0, z, Part.GANTRY_TOP);
                    if (d <= r - 2.5 && Math.floorMod(Math.round(along), 5) == 0) s.put(x, -1, z, Part.STRUT);
                }
            }
        }
        for (int y = 1; y <= 3; y++) s.put(0, y, 0, Part.VENT);
        s.put(0, 4, 0, Part.GRILLE);
        for (int i = 0; i < n; i++) {
            double a = t + i * 2 * Math.PI / n, rr = r / Math.cos(Math.PI / n) + 2;
            int x = (int) Math.round(Math.cos(a) * rr), z = (int) Math.round(Math.sin(a) * rr);
            for (int y = 1; y <= 4; y++) s.put(x, y, z, Part.VENT);
            s.put(x, 5, z, Part.GRILLE);
            s.put(x, 6, z, Part.LENS);
        }
        return s;
    }

    /**
     * The Index Cloisters' walls: along the lines between rows of yards, two blocks thick and six high, shelves of
     * sealed comb between plated ledges with a glyph coping, a pillar every eighth block (a lens on every other), a
     * specimen case half way between, and a gate every 32 blocks.
     */
    private void cloisters(Placer put) {
        if (!districts.contains(District.INDEX_CLOISTERS)) return;
        int rows = AnnexRegions.RADIUS / YARD + 1, end = AnnexRegions.RADIUS - 30, top = 6;
        for (int k = -rows; k <= rows; k++) {
            double v = k * YARD + YARD / 2.0;
            if (Math.abs(v) > end) continue;
            double half = Math.sqrt(Math.max(0, (double) end * end - v * v));
            for (double u = -half; u <= half; u += 0.25) {
                int uu = (int) Math.floor(u);
                if (Math.floorMod(uu, 32) < 4) continue; // a gate
                boolean post = Math.floorMod(uu, 8) == 0, kept = Math.floorMod(uu, 8) == 4;
                for (double side : new double[]{-0.5, 0.5}) {
                    int[] p = world(u, v + side);
                    if (Math.hypot(p[0], p[1]) < LANDING + 6 || district(p[0], p[1]) != District.INDEX_CLOISTERS) continue;
                    if (toBorder(p[0], p[1]) < CAUSEWAY + 2 || onYard(p[0], p[1], 1)) continue;
                    for (int y = 1; y <= top; y++) {
                        Part w = post ? Part.PILLAR : y == 1 ? Part.PLATE : y == top ? Part.GLYPH : y == 3 && kept ? Part.SPECIMEN : Part.COMB;
                        put.at(p[0], GROUND + y, p[1], w, Fill.PART);
                    }
                    if (post && Math.floorMod(uu, 16) == 0) put.at(p[0], GROUND + top + 1, p[1], Part.LENS, Fill.PART);
                }
            }
        }
    }

    /** The Grid's pylons: pillars with a lit core and a lens, either side of each causeway and round the ring. */
    private void pylons(Placer put) {
        double off = CAUSEWAY + 1.5;
        for (int i = 0; i < bounds.length; i++) {
            for (double r = RING + PYLON_EVERY; r < AnnexRegions.RADIUS - 14; r += PYLON_EVERY) {
                for (int side = -1; side <= 1; side += 2) {
                    double a = border(i, r) + side * off / r;
                    pylon(put, (int) Math.round(Math.cos(a) * r), (int) Math.round(Math.sin(a) * r));
                }
            }
        }
        int n = (int) Math.round(2 * Math.PI * (RING + off) / PYLON_EVERY);
        for (int i = 0; i < n; i++) {
            double a = heart + (i + 0.5) * 2 * Math.PI / n;
            int x = (int) Math.round(Math.cos(a) * (RING + off)), z = (int) Math.round(Math.sin(a) * (RING + off));
            if (!causeway(x, z) && toBorder(x, z) > CAUSEWAY + 1 && !onYard(x, z, 1)) pylon(put, x, z);
        }
    }

    private void pylon(Placer put, int x, int z) {
        for (int y = GROUND + 1; y <= GROUND + 8; y++) put.at(x, y, z, y == GROUND + 4 ? Part.GLYPH : Part.PILLAR, Fill.PART);
        put.at(x, GROUND + 9, z, Part.LENS, Fill.PART);
    }

    /**
     * The Convergence's Spire (a Convergence's, rf205, at the region's strain + 30): its foot a block over the ground,
     * its plinth sunk into it, its veins lit in the ground round it. Its seal down is the Crucible's (step 4b); until
     * then a glyph marks the place.
     */
    private void spire(Placer put, Yard y) {
        SpirePlan.Plan sp = spire;
        int r = sp.radius() + 4;
        for (int x = -r; x <= r; x++) {
            for (int z = -r; z <= r; z++) {
                for (int h = -SpirePlan.PLINTH; h <= sp.height() + 8; h++) {
                    SpirePlan.Block b = sp.block(x, h, z);
                    if (b == SpirePlan.Block.NONE) continue;
                    int wx = y.x() + x, wy = GROUND + 1 + h, wz = y.z() + z;
                    switch (b) {
                        case SHELL -> put.at(wx, wy, wz, part(sp.finish(x, h, z)), Fill.PART);
                        case COMB -> put.at(wx, wy, wz, Part.COMB, Fill.PART);
                        case AIR -> put.at(wx, wy, wz, x == sp.seal()[0] && h == sp.seal()[1] && z == sp.seal()[2] ? Part.GLYPH : Part.AIR, Fill.PART);
                        case LATTICE -> put.at(wx, wy, wz, null, Fill.LATTICE);
                        case CONDUIT -> put.at(wx, wy, wz, null, Fill.VEIN);
                        default -> {}
                    }
                }
            }
        }
        for (SpirePlan.Vein v : sp.veins())
            for (int[] c : v.cells()) put.at(y.x() + c[0], GROUND, y.z() + c[1], Part.COMB, Fill.PART);
    }

    private static Part part(Finish f) {
        return switch (f) {
            case CHITIN -> Part.CHITIN;
            case PLATE -> Part.PLATE;
            case PILLAR -> Part.PILLAR;
            case GLYPH -> Part.GLYPH;
            case GRILLE -> Part.GRILLE;
            case TRUSS -> Part.TRUSS;
        };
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
