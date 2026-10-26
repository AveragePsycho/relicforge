package com.jams.relicforge.core;

import com.jams.relicforge.core.backrooms.BackroomsLayout;
import com.jams.relicforge.core.backrooms.BackroomsLayout.Column;
import com.jams.relicforge.core.backrooms.BackroomsLayout.Placed;
import com.jams.relicforge.core.backrooms.BackroomsLayout.Solid;
import com.jams.relicforge.core.backrooms.Epochs;
import com.jams.relicforge.core.backrooms.GridLevel;
import com.jams.relicforge.core.backrooms.LevelPlan;
import com.jams.relicforge.core.backrooms.Piece;
import com.jams.relicforge.core.backrooms.Tile;

import java.util.Arrays;
import java.util.BitSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Shared for the level tests: a filled block of a level's regions, a walker over its standing spots (Level 0's
 * floors and folds, the grid levels' half-block storeys and water), the check that it is all joined with no traps,
 * and the six-sided "nothing open touches the void" check.
 */
public final class LevelWalk {
    public static final int[][] SIDES = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};

    private LevelWalk() {}

    /** A block of whole regions of a level, filled. */
    public static final class World {
        final LevelPlan level;
        final Epochs epochs;
        final int x0, z0, n, h;
        final int[] tiles;
        private Walk walk;

        World(LevelPlan level, int r0, int regions, Epochs epochs) {
            this.level = level;
            this.epochs = epochs;
            x0 = r0 * level.span();
            z0 = r0 * level.span();
            n = regions * level.span();
            h = level.height();
            tiles = new int[n * n * h];
            Arrays.fill(tiles, Tile.FILLER);
            for (int cz = 0; cz < n; cz += 16) for (int cx = 0; cx < n; cx += 16) {
                level.fill(x0 + cx, z0 + cz, Math.min(16, n - cx), Math.min(16, n - cz), epochs, (x, y, z, t) -> {
                    if (y >= 0 && y < h) tiles[idx(x, y, z)] = t;
                });
            }
        }

        int idx(int x, int y, int z) {
            return (x - x0) + n * ((z - z0) + n * y);
        }

        boolean inside(int x, int y, int z) {
            return x >= x0 && x < x0 + n && z >= z0 && z < z0 + n && y >= 0 && y < h;
        }

        int at(int x, int y, int z) {
            return inside(x, y, z) ? tiles[idx(x, y, z)] : Tile.FILLER;
        }

        private BitSet open;

        boolean open(int x, int y, int z) {
            if (!inside(x, y, z)) return Tile.open(Tile.FILLER);
            if (open == null) {
                open = new BitSet(tiles.length);
                for (int i = 0; i < tiles.length; i++) if (Tile.open(tiles[i])) open.set(i);
            }
            return open.get(idx(x, y, z));
        }

        boolean water(int x, int y, int z) {
            return Tile.kind(at(x, y, z)) == Tile.WATER;
        }

        /** The walker for this world's level, made once. */
        Walk walk() {
            if (walk == null) walk = level instanceof BackroomsLayout ? new Lobby(this) : new Storeys(this);
            return walk;
        }
    }

    private static final Map<String, World> CACHE = new LinkedHashMap<>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, World> e) {
            return size() > 24;
        }
    };

    /** A world kept for the other tests that fill the same one (keyed by what it is: level, seed, epochs). */
    static synchronized World world(String key, Supplier<World> make) {
        World w = CACHE.get(key);
        if (w == null) CACHE.put(key, w = make.get());
        return w;
    }

    /** The unshuffled 3 by 3 regions round region (0, 0) of a level, cached: drawn with the new generation (rf570). */
    static World plain3(LevelPlan level, long seed) {
        return world(level.id() + "/" + seed, () -> new World(level, -1, 3, Epochs.FRESH));
    }

    /** Standing spots (ids), the plain ones (on a floor's own floor, in its halls) and the moves out of each. */
    abstract static class Walk {
        final World w;
        private BitSet plain;

        Walk(World w) {
            this.w = w;
        }

        abstract int size();

        /** The plain spots of each floor must all reach each other: which floor's this one is. */
        abstract int group(int i);

        abstract int groups();

        abstract BitSet findPlain();

        /** The spots one move away from {@code i}, into {@code out}; how many. */
        abstract int moves(int i, int[] out);

        abstract String where(int i);

        final BitSet plain() {
            if (plain == null) plain = findPlain();
            return plain;
        }
    }

    /** Everywhere reachable from {@code from}. */
    static BitSet reach(Walk g, BitSet from) {
        return reach(g, from, null);
    }

    /** Everywhere reachable from {@code from}, or (given {@code want}) as far as it takes to reach all of that. */
    static BitSet reach(Walk g, BitSet from, BitSet want) {
        BitSet seen = (BitSet) from.clone();
        int[] queue = new int[Math.max(16, from.cardinality())], out = new int[8];
        int head = 0, tail = 0, left = 0;
        if (want != null) {
            BitSet w = (BitSet) want.clone();
            w.andNot(from);
            left = w.cardinality();
        }
        for (int i = from.nextSetBit(0); i >= 0; i = from.nextSetBit(i + 1)) queue[tail++] = i;
        while (head < tail && (want == null || left > 0)) {
            int k = g.moves(queue[head++], out);
            for (int m = 0; m < k; m++) {
                int j = out[m];
                if (seen.get(j)) continue;
                seen.set(j);
                if (want != null && want.get(j)) left--;
                if (tail == queue.length) {
                    System.arraycopy(queue, head, queue, 0, tail - head);
                    tail -= head;
                    head = 0;
                    if (tail == queue.length) queue = Arrays.copyOf(queue, queue.length * 2);
                }
                queue[tail++] = j;
            }
        }
        return seen;
    }

    /**
     * From the middle plain spot of each floor you can walk to every plain spot of it; and from anywhere you can
     * reach at all (in pieces, through folds, down holes and chutes) you can get back to a plain one.
     */
    static void checkConnected(World world, String what) {
        Walk g = world.walk();
        BitSet plain = g.plain();
        assertTrue(plain.cardinality() > 1000, what + ": only " + plain.cardinality() + " plain spots");
        BitSet[] mine = new BitSet[g.groups()];
        int[] start = new int[mine.length];
        BitSet starts = new BitSet(g.size());
        for (int k = 0; k < mine.length; k++) {
            mine[k] = new BitSet(g.size());
            for (int i = plain.nextSetBit(0); i >= 0; i = plain.nextSetBit(i + 1)) if (g.group(i) == k) mine[k].set(i);
            if (mine[k].isEmpty()) continue;
            start[k] = mine[k].nextSetBit(0);
            for (int c = mine[k].cardinality() / 2; c > 0; c--) start[k] = mine[k].nextSetBit(start[k] + 1);
            starts.set(start[k]);
        }
        BitSet reached = reach(g, starts);
        for (int k = 0; k < mine.length; k++) {
            if (mine[k].isEmpty()) continue;
            BitSet from = new BitSet(g.size());
            from.set(start[k]);
            BitSet left = (BitSet) mine[k].clone();
            left.andNot(starts.cardinality() == 1 ? reached : reach(g, from, mine[k]));
            if (!left.isEmpty()) throw new AssertionError(what + ": " + left.cardinality() + " plain spots cut off, e.g. " + g.where(left.nextSetBit(0)));
        }
        // Back from the plain spots along the moves reversed: everything reached must be able to get back.
        long[] edges = new long[1 << 16];
        int ne = 0;
        int[] out = new int[8];
        for (int i = reached.nextSetBit(0); i >= 0; i = reached.nextSetBit(i + 1)) {
            int k = g.moves(i, out);
            for (int m = 0; m < k; m++) {
                if (ne == edges.length) edges = Arrays.copyOf(edges, ne * 2);
                edges[ne++] = (long) out[m] << 32 | i;
            }
        }
        Arrays.sort(edges, 0, ne);
        BitSet back = (BitSet) plain.clone();
        int[] queue = new int[reached.cardinality() + plain.cardinality()];
        int head = 0, tail = 0;
        for (int i = plain.nextSetBit(0); i >= 0; i = plain.nextSetBit(i + 1)) queue[tail++] = i;
        while (head < tail) {
            long j = queue[head++];
            int e = Arrays.binarySearch(edges, 0, ne, j << 32);
            if (e < 0) e = -e - 1;
            for (; e < ne && edges[e] >>> 32 == j; e++) {
                int p = (int) edges[e];
                if (!back.get(p)) { back.set(p); queue[tail++] = p; }
            }
        }
        BitSet trapped = (BitSet) reached.clone();
        trapped.andNot(back);
        if (!trapped.isEmpty()) throw new AssertionError(what + ": " + trapped.cardinality() + " trapped spots, e.g. " + g.where(trapped.nextSetBit(0)));
    }

    /** Level 0: a spot is a block you stand in; a step goes level, up one, or drops, then through any fold. */
    static final class Lobby extends Walk {
        final BackroomsLayout layout;
        private final BackroomsLayout.Sampler[] samplers = new BackroomsLayout.Sampler[BackroomsLayout.FLOORS];
        private static final int[] DIRS = {1, 0, -1, 0, 0, 1, 0, -1};

        Lobby(World w) {
            super(w);
            layout = (BackroomsLayout) w.level;
        }

        BackroomsLayout.Sampler sampler(int f) {
            if (samplers[f] == null) samplers[f] = layout.sampler(f, w.epochs);
            return samplers[f];
        }

        @Override
        int size() {
            return w.tiles.length;
        }

        @Override
        int groups() {
            return BackroomsLayout.FLOORS;
        }

        @Override
        int group(int i) {
            return BackroomsLayout.floorOf(i / (w.n * w.n));
        }

        boolean stand(int x, int y, int z) {
            return w.open(x, y, z) && w.open(x, y + 1, z) && !w.open(x, y - 1, z) && w.inside(x, y - 1, z);
        }

        @Override
        BitSet findPlain() {
            BitSet p = new BitSet(size());
            for (int f = 0; f < BackroomsLayout.FLOORS; f++) {
                int y = BackroomsLayout.base(f) + 1;
                for (int z = w.z0; z < w.z0 + w.n; z++) for (int x = w.x0; x < w.x0 + w.n; x++) {
                    if (!stand(x, y, z)) continue;
                    Column c = sampler(f).at(x, z);
                    if (!c.reserved() && c.solid() == Solid.AIR && !c.hole()) p.set(w.idx(x, y, z));
                }
            }
            return p;
        }

        @Override
        int moves(int i, int[] out) {
            int x = w.x0 + i % w.n, z = w.z0 + (i / w.n) % w.n, y = i / (w.n * w.n), k = 0;
            for (int d = 0; d < 4; d++) {
                int j = step(x, y, z, DIRS[2 * d], DIRS[2 * d + 1]);
                if (j >= 0) out[k++] = j;
            }
            return k;
        }

        /** Where you end up stepping from a standing spot toward (dx, dz), or -1. */
        int step(int x, int y, int z, int dx, int dz) {
            int nx = x + dx, nz = z + dz, ny;
            if (stand(nx, y, nz)) ny = y;
            else if (stand(nx, y + 1, nz) && w.open(x, y + 2, z)) ny = y + 1;
            else if (w.open(nx, y, nz) && w.open(nx, y + 1, nz)) {
                ny = y;
                while (ny > 0 && w.open(nx, ny - 1, nz)) ny--;
                if (!stand(nx, ny, nz)) return -1;
            } else return -1;
            Piece.Fold f = foldAt(nx + 0.5, ny, nz + 0.5); // one jump: foldsLandOutsideFolds rules out chains
            if (f != null) {
                nx += f.dx();
                ny += f.dy();
                nz += f.dz();
            }
            return w.inside(nx, ny, nz) && stand(nx, ny, nz) ? w.idx(nx, ny, nz) : -1;
        }

        private final Map<Long, Piece.Fold[]> folds = new java.util.HashMap<>();

        /** {@link BackroomsLayout#foldAt}, with each region's folds looked up once. */
        Piece.Fold foldAt(double x, double y, double z) {
            int rx = Math.floorDiv((int) Math.floor(x), BackroomsLayout.SPAN), rz = Math.floorDiv((int) Math.floor(z), BackroomsLayout.SPAN);
            Piece.Fold[] fs = folds.computeIfAbsent((long) rx << 32 ^ (rz & 0xFFFFFFFFL), k -> {
                java.util.List<Piece.Fold> all = new java.util.ArrayList<>();
                Placed last = null;
                for (Placed p : layout.placements(rx, rz, w.epochs.epoch(rx, rz))) {
                    if (p == null || p == last) continue;
                    last = p;
                    all.addAll(p.folds());
                }
                return all.toArray(new Piece.Fold[0]);
            });
            for (Piece.Fold f : fs) if (f.contains(x, y, z)) return f;
            return null;
        }

        @Override
        String where(int i) {
            int x = w.x0 + i % w.n, z = w.z0 + (i / w.n) % w.n, y = i / (w.n * w.n);
            Placed p = sampler(BackroomsLayout.floorOf(y)).pieceAt(x, z);
            return x + "," + y + "," + z + (p == null ? "" : " in " + p.piece().id());
        }
    }

    /**
     * The grid levels: a spot is a column and a feet height in half blocks (standing on something, on a slab, or
     * swimming); a move goes to a neighbouring column up at most a block with room to jump, or down any way open,
     * or swims up and down.
     */
    static final class Storeys extends Walk {
        final GridLevel l;
        /** Spots by column: column c holds ids colStart[c] to colStart[c + 1] - 1, at feet heights feet[id]. */
        final int[] colStart, feet, col;
        private static final int[][] DIRS = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

        Storeys(World w) {
            super(w);
            l = (GridLevel) w.level;
            colStart = new int[w.n * w.n + 1];
            int[] fs = new int[1 << 16], cs = new int[1 << 16];
            int count = 0;
            for (int c = 0; c < w.n * w.n; c++) {
                colStart[c] = count;
                int x = w.x0 + c % w.n, z = w.z0 + c / w.n;
                for (int y = 1; y < w.h - 1; y++) {
                    int hh;
                    if (slab(x, y, z) && w.open(x, y + 1, z) && w.open(x, y + 2, z)) hh = 2 * y + 1;
                    else if (w.open(x, y, z) && w.open(x, y + 1, z) && (w.water(x, y, z) || !w.open(x, y - 1, z) && !slab(x, y - 1, z))) hh = 2 * y;
                    else continue;
                    if (count == fs.length) { fs = Arrays.copyOf(fs, count * 2); cs = Arrays.copyOf(cs, count * 2); }
                    fs[count] = hh;
                    cs[count++] = c;
                }
            }
            colStart[w.n * w.n] = count;
            feet = Arrays.copyOf(fs, count);
            col = Arrays.copyOf(cs, count);
        }

        boolean slab(int x, int y, int z) {
            int t = w.at(x, y, z);
            return Tile.kind(t) == Tile.CONCRETE_SLAB && Tile.variant(t) == 0;
        }

        /** Whether everything from half-height lo up to hi (half blocks) in a column is free to stand in. */
        boolean clear(int x, int z, int lo, int hi) {
            for (int y = Math.floorDiv(lo, 2); y * 2 < hi; y++) {
                if (y * 2 + 2 <= lo) continue;
                if (w.open(x, y, z)) continue;
                if (slab(x, y, z) && lo >= y * 2 + 1) continue;
                return false;
            }
            return true;
        }

        int id(int c, int hh) {
            for (int i = colStart[c]; i < colStart[c + 1]; i++) if (feet[i] == hh) return i;
            return -1;
        }

        @Override
        int size() {
            return feet.length;
        }

        @Override
        int groups() {
            return 1;
        }

        @Override
        int group(int i) {
            return 0;
        }

        @Override
        BitSet findPlain() {
            BitSet p = new BitSet(size());
            for (int i = 0; i < feet.length; i++) {
                int y = feet[i] / 2, x = w.x0 + col[i] % w.n, z = w.z0 + col[i] / w.n;
                if (feet[i] % 2 == 0 && y == l.base(l.floorOf(y)) + 1 && !w.water(x, y, z)) p.set(i);
            }
            return p;
        }

        @Override
        int moves(int i, int[] out) {
            int c = col[i], hh = feet[i], x = w.x0 + c % w.n, z = w.z0 + c / w.n, k = 0;
            for (int[] d : DIRS) {
                int nx = x + d[0], nz = z + d[1];
                if (nx < w.x0 || nz < w.z0 || nx >= w.x0 + w.n || nz >= w.z0 + w.n) continue;
                int nc = (nz - w.z0) * w.n + (nx - w.x0);
                // The highest spot you can get to there.
                for (int j = colStart[nc + 1] - 1; j >= colStart[nc]; j--) {
                    int t = feet[j];
                    if (t > hh + 2) continue;
                    // Up a step: room to jump at both ends. Down: the way you fall is open.
                    if (t > hh ? clear(x, z, hh, t + 4) && clear(nx, nz, t, t + 4) : clear(nx, nz, t, hh + 4)) {
                        out[k++] = j;
                        break;
                    }
                }
            }
            // Swimming up and down.
            int y = hh / 2;
            if (hh % 2 == 0 && w.water(x, y, z)) {
                if (w.water(x, y + 1, z) || w.open(x, y + 1, z)) { int j = id(c, hh + 2); if (j >= 0) out[k++] = j; }
                if (w.water(x, y - 1, z)) { int j = id(c, hh - 2); if (j >= 0) out[k++] = j; }
            }
            if (hh % 2 == 0 && w.water(x, y - 1, z)) { int j = id(c, hh - 2); if (j >= 0) out[k++] = j; }
            return k;
        }

        @Override
        String where(int i) {
            return (w.x0 + col[i] % w.n) + "," + feet[i] / 2.0 + "," + (w.z0 + col[i] / w.n);
        }
    }

    /** Something to ask of a block. */
    @FunctionalInterface
    public interface Probe {
        boolean test(int x, int y, int z);
    }

    /**
     * No block {@code open} in the box (x0 to x1 by sx and so on, inclusive) has a {@code none} block (the void) on any of
     * its six sides.
     */
    public static void assertSealed(int x0, int x1, int sx, int y0, int y1, int sy, int z0, int z1, int sz, Probe open, Probe none, String what) {
        for (int x = x0; x <= x1; x += sx) for (int z = z0; z <= z1; z += sz) for (int y = y0; y <= y1; y += sy) {
            if (!open.test(x, y, z)) continue;
            for (int[] d : SIDES) assertTrue(!none.test(x + d[0], y + d[1], z + d[2]), what + ": open to the void at " + x + "," + y + "," + z);
        }
    }
}
