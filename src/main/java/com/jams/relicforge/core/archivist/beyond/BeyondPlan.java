package com.jams.relicforge.core.archivist.beyond;

import com.jams.relicforge.core.archivist.beyond.BeyondMap.Debris;
import com.jams.relicforge.core.archivist.beyond.BeyondMap.Island;
import com.jams.relicforge.core.archivist.beyond.BeyondMap.Kind;
import com.jams.relicforge.core.archivist.beyond.BeyondMap.Thread;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.random.Seeds;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * What every block of the dark between is ({@link BeyondMap} says where things are; this says which blocks they are
 * made of). Pure and fixed, so the chunk generator draws any chunk on any thread in any order and neighbours meet.
 * Later writes win: the wall and gallery first, then debris, the Font, the anchors, and the threads over everything.
 */
public final class BeyondPlan {
    private BeyondPlan() {}

    /** What a block is. {@code tag} carries the rest (see each). */
    public enum Fill {
        /** The wall's outer face: plain, a rib (every {@link #RIB} blocks round), the band at the gallery. */
        WALL, WALL_RIB, WALL_BAND,
        /** A lamp set into the gallery floor, and the gallery's floor, its lip and the beams under it. */
        LAMP, GALLERY, GALLERY_LIP, GALLERY_BEAM,
        /** A piece of debris: tag = {@code kind * 16 + layer} ({@link #kind}, {@link #layer}). */
        ISLAND,
        /** The Font: its rim's top, its stone, the light in its well. */
        FONT_RIM, FONT_STONE, FONT,
        /** An anchor's lattice shell, its core, the veins inside: tag = the anchor. */
        ANCHOR_SHELL, ANCHOR_CORE, VEIN,
        /** One of an anchor's knots: tag = {@code anchor * 8 + knot}. */
        KNOT,
        /** A Blight thread: tag = the anchor whose cutting kills it. */
        THREAD,
        /** The Archivist's own pale thread, to the Font. */
        FONT_THREAD
    }

    /** What part of a piece of debris a block is. */
    public enum Layer {
        TOP, SUB, CORE, ORE, ACCENT,
        /** Standing on it: a tree's trunk, its leaves, a stretch of wall, a dead screen, a lattice spike. */
        TRUNK, LEAVES, PROP
    }

    public static int islandTag(Debris kind, Layer layer) {
        return kind.ordinal() * 16 + layer.ordinal();
    }

    public static Debris kind(int tag) {
        return Debris.values()[tag / 16];
    }

    public static Layer layer(int tag) {
        return Layer.values()[tag % 16];
    }

    /** Ribs stand out on the wall's face this far apart (blocks round); lamps in the gallery floor this far apart. */
    public static final int RIB = 32, LAMP_EVERY = 24;

    @FunctionalInterface
    public interface Sink {
        void put(int x, int y, int z, Fill fill, int tag);
    }

    /** Draws every block in the columns [{@code x0}, {@code x0 + w}) by [{@code z0}, {@code z0 + d}), heights {@code minY} to {@code maxY} - 1. */
    public static void fill(int x0, int z0, int w, int d, int minY, int maxY, Sink sink) {
        wall(x0, z0, w, d, minY, maxY, sink);
        for (Island is : Index.ISLANDS.near(x0, z0, w, d)) island(is, x0, z0, w, d, minY, maxY, sink);
        font(x0, z0, w, d, sink);
        for (int i = 0; i < BeyondMap.ANCHORS; i++) anchor(i, x0, z0, w, d, sink);
        threads(x0, z0, w, d, minY, maxY, sink);
    }

    // ---- the wall ---------------------------------------------------------------------------------------------------

    static void wall(int x0, int z0, int w, int d, int minY, int maxY, Sink sink) {
        int inner = BeyondMap.DOME, face = inner + BeyondMap.WALL, out = BeyondMap.GALLERY_OUT;
        int gy = BeyondMap.GALLERY_Y;
        for (int x = x0; x < x0 + w; x++) {
            for (int z = z0; z < z0 + d; z++) {
                double r = Math.sqrt((x + 0.5) * (x + 0.5) + (z + 0.5) * (z + 0.5));
                if (r < inner || r >= out) continue;
                int around = (int) Math.floor(Math.atan2(z + 0.5, x + 0.5) * BeyondMap.DOME);
                if (r < face) {
                    boolean rib = Math.floorMod(around, RIB) < 2;
                    // ribs stand proud of the face by a block; the rest of the outermost ring is set back
                    if (!rib && r >= face - 1) continue;
                    int top = Math.min(maxY - 1, BeyondMap.WALL_TOP);
                    for (int y = minY; y <= top; y++) {
                        Fill f = Math.abs(y - (gy + 6)) <= 1 ? Fill.WALL_BAND : rib ? Fill.WALL_RIB : Fill.WALL;
                        sink.put(x, y, z, f, 0);
                    }
                } else {
                    boolean lamp = Math.floorMod(around, LAMP_EVERY) == 0 && r < face + 2;
                    sink.put(x, gy, z, lamp ? Fill.LAMP : Fill.GALLERY, 0);
                    if (Math.floorMod(around, 16) < 2) sink.put(x, gy - 1, z, Fill.GALLERY_BEAM, 0);
                    if (r >= out - 1 && !threadLeaves(x, z)) sink.put(x, gy + 1, z, Fill.GALLERY_LIP, 0);
                }
            }
        }
    }

    /** Whether a thread leaves the gallery here (its lip is left open so you can step out onto it). */
    static boolean threadLeaves(int x, int z) {
        double a = Math.atan2(z + 0.5, x + 0.5);
        for (int i = 0; i < BeyondMap.ANCHORS; i++) if (gap(a, BeyondMap.angle(i))) return true;
        return gap(a, 0);
    }

    private static boolean gap(double a, double at) {
        double da = Math.abs(Math.IEEEremainder(a - at, 2 * Math.PI));
        return da * BeyondMap.GALLERY_OUT < 2.5;
    }

    // ---- debris -----------------------------------------------------------------------------------------------------

    /** How far a piece of debris (and anything standing on it) can reach from its centre column. */
    static int reach(Island is) {
        return (int) Math.ceil(is.r() * 1.2) + 4;
    }

    /** The edge of an island round its centre, at angle {@code a}: wobbly, never round. */
    static double edge(Island is, double a) {
        return is.r() * (0.78 + 0.4 * loop(a, 7, is.seed()));
    }

    /** Its top surface over the column {@code u} of the way out (0 middle, 1 edge). */
    static int surface(Island is, int x, int z, double u) {
        return is.top() + (int) Math.floor(2.4 * (1 - u * u) + 0.9 * hash(is.seed() ^ 0x5L, x, z));
    }

    static int bottom(Island is, int x, int z, double u) {
        double jag = 0.65 + 0.35 * hash(is.seed() ^ 0xB0L, x >> 1, z >> 1);
        return is.top() - (int) Math.floor(is.depth() * Math.pow(Math.max(0, 1 - u), 0.6) * jag);
    }

    static void island(Island is, int x0, int z0, int w, int d, int minY, int maxY, Sink sink) {
        int reach = reach(is);
        int ax = Math.max(x0, is.x() - reach), bx = Math.min(x0 + w - 1, is.x() + reach);
        int az = Math.max(z0, is.z() - reach), bz = Math.min(z0 + d - 1, is.z() + reach);
        Debris kind = is.kind();
        for (int x = ax; x <= bx; x++) {
            for (int z = az; z <= bz; z++) {
                double dx = x - is.x(), dz = z - is.z();
                double rho = Math.sqrt(dx * dx + dz * dz);
                double e = edge(is, Math.atan2(dz, dx));
                if (rho > e) continue;
                double u = rho / e;
                int top = surface(is, x, z, u), bot = Math.min(top, bottom(is, x, z, u));
                for (int y = Math.max(minY, bot); y <= Math.min(maxY - 1, top); y++) {
                    Layer l = layer(kind, top - y, is.seed(), x, y, z);
                    sink.put(x, y, z, Fill.ISLAND, islandTag(kind, l));
                }
            }
        }
        for (int[] p : props(is)) {
            if (p[0] < x0 || p[0] >= x0 + w || p[2] < z0 || p[2] >= z0 + d || p[1] < minY || p[1] >= maxY) continue;
            sink.put(p[0], p[1], p[2], Fill.ISLAND, islandTag(kind, Layer.values()[p[3]]));
        }
    }

    /** What a block {@code down} below an island's top is made of. */
    static Layer layer(Debris kind, int down, long seed, int x, int y, int z) {
        double h = hash3(seed ^ 0x0E5L, x, y, z);
        return switch (kind) {
            case HILL -> down == 0 ? Layer.TOP : down <= 3 ? Layer.SUB : h < 0.025 ? Layer.ORE : Layer.CORE;
            case QUARRY -> down == 0 ? (h < 0.3 ? Layer.ACCENT : Layer.TOP) : down <= 4 ? Layer.SUB : h < 0.07 ? Layer.ORE : Layer.CORE;
            // the screens' grid lines on top: dead panels between
            case SCREEN -> down == 0 ? (Math.floorMod(x, 5) == 0 || Math.floorMod(z, 5) == 0 ? Layer.TOP : Layer.ACCENT) : down <= 2 ? Layer.SUB : Layer.CORE;
            case ANNEX -> down == 0 ? (h < 0.18 ? Layer.ACCENT : Layer.TOP) : down <= 2 ? Layer.SUB : Layer.CORE;
            case BACKROOMS -> down == 0 ? Layer.TOP : down == 1 ? Layer.SUB : Layer.CORE;
        };
    }

    /** What stands on a piece of debris: [x, y, z, layer ordinal] each. */
    static List<int[]> props(Island is) {
        List<int[]> out = new ArrayList<>();
        SeededRandom rng = new SeededRandom(Seeds.combine(is.seed(), 0x9809L));
        int count = switch (is.kind()) {
            case HILL -> is.r() >= 8 ? rng.nextInt(1, 4) : rng.nextInt(0, 2);
            case BACKROOMS -> rng.nextInt(1, 3);
            default -> rng.nextInt(0, 3);
        };
        for (int k = 0; k < count; k++) {
            double a = rng.nextDouble(0, 2 * Math.PI), f = rng.nextDouble(0, 0.5);
            double e = edge(is, a);
            int x = is.x() + (int) Math.round(Math.cos(a) * e * f), z = is.z() + (int) Math.round(Math.sin(a) * e * f);
            double dx = x - is.x(), dz = z - is.z();
            double u = Math.sqrt(dx * dx + dz * dz) / Math.max(1, edge(is, Math.atan2(dz, dx)));
            if (u >= 0.8) continue;
            int base = surface(is, x, z, u) + 1;
            switch (is.kind()) {
                case HILL -> {
                    int h = rng.nextInt(4, 6);
                    for (int y = 0; y < h; y++) out.add(new int[] {x, base + y, z, Layer.TRUNK.ordinal()});
                    int cy = base + h - 1;
                    for (int lx = -2; lx <= 2; lx++)
                        for (int ly = -1; ly <= 2; ly++)
                            for (int lz = -2; lz <= 2; lz++) {
                                if (lx == 0 && lz == 0 && ly <= 0) continue;
                                double q = lx * lx + ly * ly * 1.6 + lz * lz;
                                if (q <= 5.2 && hash3(is.seed() ^ k, lx, ly, lz) < 0.9) out.add(new int[] {x + lx, cy + ly, z + lz, Layer.LEAVES.ordinal()});
                            }
                }
                case BACKROOMS -> {
                    // a stretch of wall still standing, three high
                    boolean alongX = rng.chance(0.5);
                    int len = rng.nextInt(3, 7);
                    for (int s = 0; s < len; s++)
                        for (int y = 0; y < 3; y++) out.add(new int[] {x + (alongX ? s : 0), base + y, z + (alongX ? 0 : s), Layer.PROP.ordinal()});
                }
                case SCREEN -> {
                    // a dead screen panel on its edge, leaning nowhere
                    boolean alongX = rng.chance(0.5);
                    for (int s = 0; s < 3; s++)
                        for (int y = 0; y < 2; y++) out.add(new int[] {x + (alongX ? s : 0), base + y, z + (alongX ? 0 : s), Layer.PROP.ordinal()});
                }
                case ANNEX -> {
                    int h = rng.nextInt(3, 7);
                    for (int y = 0; y < h; y++) out.add(new int[] {x, base + y, z, Layer.PROP.ordinal()});
                }
                case QUARRY -> {
                    // a boulder
                    for (int lx = 0; lx < 2; lx++) for (int lz = 0; lz < 2; lz++) out.add(new int[] {x + lx, base, z + lz, Layer.CORE.ordinal()});
                    out.add(new int[] {x, base + 1, z, Layer.CORE.ordinal()});
                }
            }
        }
        return out;
    }

    // ---- the Font ---------------------------------------------------------------------------------------------------

    static void font(int x0, int z0, int w, int d, Sink sink) {
        int[] c = BeyondMap.font();
        int R = BeyondMap.FONT_R, well = BeyondMap.FONT_WELL;
        for (int x = Math.max(x0, c[0] - R); x <= Math.min(x0 + w - 1, c[0] + R); x++) {
            for (int z = Math.max(z0, c[2] - R); z <= Math.min(z0 + d - 1, c[2] + R); z++) {
                double dx = x - c[0], dz = z - c[2], rho = Math.sqrt(dx * dx + dz * dz);
                if (rho > R) continue;
                // a bowl: deepest under the well, thinning to the rim
                int under = c[1] - 7 - (int) Math.floor(10 * (1 - rho / R));
                if (rho <= well) {
                    for (int y = under; y < c[1] - 6; y++) sink.put(x, y, z, Fill.FONT_STONE, 0);
                    for (int y = c[1] - 6; y <= c[1]; y++) sink.put(x, y, z, Fill.FONT, 0);
                } else {
                    int top = c[1] + (rho <= well + 1.5 ? 1 : 0);
                    for (int y = under; y < top; y++) sink.put(x, y, z, Fill.FONT_STONE, 0);
                    sink.put(x, top, z, Fill.FONT_RIM, 0);
                }
            }
        }
    }

    // ---- anchors ----------------------------------------------------------------------------------------------------

    /** The way out from an anchor's centre to its knot {@code k}: four round its middle, one on top. */
    public static double[] knotDir(int anchor, int k) {
        if (k == BeyondMap.KNOTS - 1) return new double[] {0, 1, 0};
        double a = BeyondMap.angle(anchor) + Math.PI / 4 + k * Math.PI / 2;
        return new double[] {Math.cos(a) * 0.94, -0.34, Math.sin(a) * 0.94};
    }

    /** Where knot {@code k} of an anchor is: [x, y, z]. */
    public static int[] knot(int anchor, int k) {
        int[] c = BeyondMap.anchor(anchor);
        double[] dir = knotDir(anchor, k);
        double r = BeyondMap.ANCHOR_R + 0.5;
        return new int[] {(int) Math.floor(c[0] + 0.5 + dir[0] * r), (int) Math.floor(c[1] + 0.5 + dir[1] * r), (int) Math.floor(c[2] + 0.5 + dir[2] * r)};
    }

    static void anchor(int i, int x0, int z0, int w, int d, Sink sink) {
        int[] c = BeyondMap.anchor(i);
        int R = BeyondMap.ANCHOR_R + 1;
        if (c[0] + R < x0 || c[0] - R >= x0 + w || c[2] + R < z0 || c[2] - R >= z0 + d) return;
        long seed = Seeds.combine(BeyondMap.SEED, 0xA1C40L + i);
        int[][] knots = new int[BeyondMap.KNOTS][];
        for (int k = 0; k < BeyondMap.KNOTS; k++) knots[k] = knot(i, k);
        for (int x = Math.max(x0, c[0] - R); x <= Math.min(x0 + w - 1, c[0] + R); x++) {
            for (int z = Math.max(z0, c[2] - R); z <= Math.min(z0 + d - 1, c[2] + R); z++) {
                for (int y = c[1] - R; y <= c[1] + R; y++) {
                    double dx = x - c[0], dy = y - c[1], dz = z - c[2];
                    double r = Math.sqrt(dx * dx + dy * dy + dz * dz);
                    if (r <= 2.6) {
                        sink.put(x, y, z, Fill.ANCHOR_CORE, i);
                        continue;
                    }
                    if (r > BeyondMap.ANCHOR_R + 0.5) continue;
                    if (r > BeyondMap.ANCHOR_R - 1.6) {
                        // the shell is lattice: hex-ish holes through it
                        boolean hole = hash3(seed, x >> 1, y >> 1, z >> 1) < 0.2;
                        if (!hole) sink.put(x, y, z, Fill.ANCHOR_SHELL, i);
                        continue;
                    }
                    for (int k = 0; k < BeyondMap.KNOTS; k++) {
                        if (onSegment(x, y, z, c, knotDir(i, k), r, 0.75)) {
                            sink.put(x, y, z, Fill.VEIN, i);
                            break;
                        }
                    }
                }
            }
        }
        for (int k = 0; k < BeyondMap.KNOTS; k++) {
            int[] p = knots[k];
            if (p[0] >= x0 && p[0] < x0 + w && p[2] >= z0 && p[2] < z0 + d) sink.put(p[0], p[1], p[2], Fill.KNOT, i * 8 + k);
        }
    }

    /** Whether block (x, y, z), {@code r} from {@code c}, lies within {@code width} of the ray out from c along {@code dir}. */
    static boolean onSegment(int x, int y, int z, int[] c, double[] dir, double r, double width) {
        double dx = x - c[0], dy = y - c[1], dz = z - c[2];
        double along = dx * dir[0] + dy * dir[1] + dz * dir[2];
        if (along <= 0) return false;
        double off = r * r - along * along;
        return off <= width * width;
    }

    // ---- threads ----------------------------------------------------------------------------------------------------

    /** A thread's blocks: [x, y, z] each. Walkable threads are two strands wide. */
    public static List<int[]> voxels(Thread t) {
        Set<Long> seen = new HashSet<>();
        List<int[]> out = new ArrayList<>();
        int n = (int) Math.ceil(t.length() * 3) + 1;
        double[] side = t.side();
        for (int s = 0; s <= n; s++) {
            double[] p = t.at(s / (double) n);
            add(out, seen, p[0], p[1], p[2]);
            add(out, seen, p[0] + side[0], p[1], p[2] + side[2]);
        }
        return out;
    }

    private static void add(List<int[]> out, Set<Long> seen, double x, double y, double z) {
        int bx = (int) Math.floor(x), by = (int) Math.floor(y), bz = (int) Math.floor(z);
        if (seen.add(pack(bx, by, bz))) out.add(new int[] {bx, by, bz});
    }

    static long pack(int x, int y, int z) {
        return ((long) (x & 0x3FFFFFF) << 38) | ((long) (z & 0x3FFFFFF) << 12) | (y & 0xFFF);
    }

    static long chunk(int x, int z) {
        return ((long) (x >> 4) << 32) ^ ((z >> 4) & 0xFFFFFFFFL);
    }

    static void threads(int x0, int z0, int w, int d, int minY, int maxY, Sink sink) {
        for (int cx = x0 >> 4; cx <= (x0 + w - 1) >> 4; cx++) {
            for (int cz = z0 >> 4; cz <= (z0 + d - 1) >> 4; cz++) {
                List<int[]> here = Index.THREADS.get(((long) cx << 32) ^ (cz & 0xFFFFFFFFL));
                if (here == null) continue;
                for (int[] v : here) {
                    if (v[0] < x0 || v[0] >= x0 + w || v[2] < z0 || v[2] >= z0 + d || v[1] < minY || v[1] >= maxY) continue;
                    sink.put(v[0], v[1], v[2], v[3] < 0 ? Fill.FONT_THREAD : Fill.THREAD, v[3]);
                }
            }
        }
    }

    /** The blocks of every thread that dies with {@code anchor}: [x, y, z] each. */
    public static List<int[]> threadBlocks(int anchor) {
        List<int[]> out = new ArrayList<>();
        for (Thread t : BeyondMap.threads()) if (t.anchor() == anchor) out.addAll(voxels(t));
        return out;
    }

    /** The precomputed indexes: threads' blocks by chunk ([x, y, z, anchor or -1 for the Font's]), debris by chunk. */
    private static final class Index {
        static final Map<Long, List<int[]>> THREADS = buildThreads();
        static final IslandIndex ISLANDS = new IslandIndex(BeyondMap.islands());

        static Map<Long, List<int[]>> buildThreads() {
            Map<Long, List<int[]>> out = new HashMap<>();
            for (Thread t : BeyondMap.threads()) {
                int tag = t.kind() == Kind.FONT ? -1 : t.anchor();
                for (int[] v : voxels(t)) out.computeIfAbsent(chunk(v[0], v[2]), k -> new ArrayList<>()).add(new int[] {v[0], v[1], v[2], tag});
            }
            out.replaceAll((k, v) -> Collections.unmodifiableList(v));
            return out;
        }
    }

    /** Debris by chunk, so a chunk only looks at the islands that reach it. */
    static final class IslandIndex {
        private final Map<Long, List<Island>> byChunk = new HashMap<>();

        IslandIndex(List<Island> islands) {
            for (Island is : islands) {
                int reach = reach(is);
                for (int cx = (is.x() - reach) >> 4; cx <= (is.x() + reach) >> 4; cx++)
                    for (int cz = (is.z() - reach) >> 4; cz <= (is.z() + reach) >> 4; cz++)
                        byChunk.computeIfAbsent(((long) cx << 32) ^ (cz & 0xFFFFFFFFL), k -> new ArrayList<>()).add(is);
            }
        }

        List<Island> near(int x0, int z0, int w, int d) {
            if (w <= 16 && d <= 16 && (x0 >> 4) == ((x0 + w - 1) >> 4) && (z0 >> 4) == ((z0 + d - 1) >> 4))
                return byChunk.getOrDefault(((long) (x0 >> 4) << 32) ^ ((z0 >> 4) & 0xFFFFFFFFL), List.of());
            Set<Island> out = new java.util.LinkedHashSet<>();
            for (int cx = x0 >> 4; cx <= (x0 + w - 1) >> 4; cx++)
                for (int cz = z0 >> 4; cz <= (z0 + d - 1) >> 4; cz++)
                    out.addAll(byChunk.getOrDefault(((long) cx << 32) ^ (cz & 0xFFFFFFFFL), List.of()));
            return new ArrayList<>(out);
        }
    }

    // ---- noise ------------------------------------------------------------------------------------------------------

    /** A fixed value in [0, 1) for a column. */
    static double hash(long seed, int x, int z) {
        long h = Seeds.mix(seed ^ Seeds.combine(x, z));
        return (h >>> 11) * 0x1.0p-53;
    }

    static double hash3(long seed, int x, int y, int z) {
        long h = Seeds.mix(Seeds.combine(seed ^ y * 0x632BE59BD9B4E019L, Seeds.combine(x, z)));
        return (h >>> 11) * 0x1.0p-53;
    }

    /** Smooth noise round a circle, {@code cells} bumps round, in [0, 1]. */
    static double loop(double a, int cells, long seed) {
        double t = (a / (2 * Math.PI) + 1) * cells;
        int i = (int) Math.floor(t);
        double f = t - i, s = f * f * (3 - 2 * f);
        double v0 = hash(seed, Math.floorMod(i, cells), 0), v1 = hash(seed, Math.floorMod(i + 1, cells), 0);
        return v0 + (v1 - v0) * s;
    }
}
