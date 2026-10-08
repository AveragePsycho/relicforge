package com.jams.relicforge.core.backrooms;

import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.random.Seeds;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The skeleton the newer levels share (the Parkade, the Boiler Rooms, the Pool Rooms): storeys of cells
 * in square regions, every storey of every region a connected maze, and stairs or ramps joining each
 * storey to the next in every region. A level only says how its cells look (its "dresser").
 *
 * <p><b>What never moves.</b> Where wall lines fall ({@link #cuts}) and which border edges are doorways
 * ({@link #border}) don't depend on the epoch, so a shuffled region always meets its neighbours. Everything
 * inside a region (its maze, its rooms, its flights, its dressing) is drawn from the region's epoch.
 *
 * <p><b>Connected.</b> Inside a region floor, a randomised Kruskal over the edges reaches every cell
 * (merged rooms count as one); every border run has at least one doorway; each region has a flight from
 * every storey to the next, so you can always get back up the way you came down.
 */
public abstract class GridLevel implements LevelPlan {
    public enum Edge { WALL, DOOR, OPEN }

    protected final long worldSeed, seed;
    /** Cells per region side, the average and the range of a cell's width (wall line included). */
    protected final int cells, cell, minCell, maxCell;
    protected final int floors, storey;
    private final String id;
    private final Map<Long, int[]> cutsCache = new ConcurrentHashMap<>();
    private static final long EPOCH_SALT = 0x5EED_E90C_0000L;

    protected GridLevel(long worldSeed, String id, int cells, int cell, int minCell, int maxCell, int floors, int storey) {
        this.worldSeed = worldSeed;
        this.id = id;
        this.seed = Seeds.combine(worldSeed, Seeds.ofString("relicforge:backrooms/" + id));
        this.cells = cells;
        this.cell = cell;
        this.minCell = minCell;
        this.maxCell = maxCell;
        this.floors = floors;
        this.storey = storey;
    }

    @Override
    public String id() {
        return id;
    }

    @Override
    public int span() {
        return cells * cell;
    }

    public int floors() {
        return floors;
    }

    public int storey() {
        return storey;
    }

    /** The y of a storey's floor block. */
    public int base(int floor) {
        return floor * storey;
    }

    public int floorOf(int y) {
        return Math.max(0, Math.min(floors - 1, Math.floorDiv(y, storey)));
    }

    // ---- randomness ------------------------------------------------------------------------

    protected long eseed(int epoch) {
        return epoch == 0 ? seed : Seeds.combine(seed, EPOCH_SALT + epoch);
    }

    /** A stable 0..1 roll from the level's seed at an epoch (0 for things that never move). */
    protected double hash(int epoch, long... parts) {
        long h = eseed(epoch);
        for (long p : parts) h = Seeds.combine(h, p);
        return (h >>> 11) * 0x1.0p-53;
    }

    protected SeededRandom rand(int rx, int rz, int epoch, int floor, String what) {
        return new SeededRandom(Seeds.combine(eseed(epoch), Seeds.combine(Seeds.combine(rx, rz), floor))).fork(what);
    }

    // ---- the grid ----------------------------------------------------------------------------

    /**
     * Where a region's wall lines fall along one axis: {@link #cells} + 1 offsets from 0 to {@link #span()},
     * every gap between {@link #minCell} and {@link #maxCell}. Never depends on the epoch.
     */
    public int[] cuts(boolean xAxis, int r) {
        return cutsCache.computeIfAbsent(Seeds.combine(r, xAxis ? 3 : 4), k -> {
            if (cutsCache.size() > 4096) cutsCache.clear();
            SeededRandom rand = new SeededRandom(Seeds.combine(seed, Seeds.combine(r, xAxis ? 3 : 4))).fork("cuts");
            int[] w = new int[cells];
            Arrays.fill(w, cell);
            for (int i = 0; i < cells * 6 && minCell < maxCell; i++) {
                int a = rand.nextInt(cells), b = rand.nextInt(cells);
                if (a != b && w[a] > minCell && w[b] < maxCell) { w[a]--; w[b]++; }
            }
            int[] at = new int[cells + 1];
            for (int i = 0; i < cells; i++) at[i + 1] = at[i] + w[i];
            return at;
        });
    }

    /** Block coordinate to {world cell, offset in it (0 = its wall line), cell width} along one axis. */
    public int[] locate(boolean xAxis, int v) {
        int span = span(), r = Math.floorDiv(v, span), off = Math.floorMod(v, span);
        int[] at = cuts(xAxis, r);
        int i = 0;
        while (at[i + 1] <= off) i++;
        return new int[] {r * cells + i, off - at[i], at[i + 1] - at[i]};
    }

    /** The first block (its wall line) of world cell {@code c} along an axis. */
    public int cellStart(boolean xAxis, int c) {
        int r = Math.floorDiv(c, cells);
        return r * span() + cuts(xAxis, r)[Math.floorMod(c, cells)];
    }

    public int cellWidth(boolean xAxis, int c) {
        int r = Math.floorDiv(c, cells), i = Math.floorMod(c, cells);
        int[] at = cuts(xAxis, r);
        return at[i + 1] - at[i];
    }

    /**
     * A region's west (or north) border run on a floor: which of its edges are doorways. At least one;
     * more with {@link #borderBraid}. Seeded by the border alone, never the epoch, so both sides agree.
     */
    public Edge[] border(int rx, int rz, boolean west, int floor) {
        SeededRandom r = rand(rx, rz, 0, floor, west ? "border-west" : "border-north");
        Edge[] run = new Edge[cells];
        double braid = borderBraid(floor);
        for (int i = 0; i < cells; i++) run[i] = r.chance(braid) ? (r.chance(borderOpen(floor)) ? Edge.OPEN : Edge.DOOR) : Edge.WALL;
        run[r.nextInt(cells)] = Edge.DOOR;
        return run;
    }

    /** Chance each border edge is a way through, and how often a way through is wide open. */
    protected abstract double borderBraid(int floor);

    protected double borderOpen(int floor) {
        return 0.3;
    }

    /** Where a doorway two wide sits along an edge {@code len} open blocks long (1 to len - 1). Fixed on borders. */
    protected int along(int epoch, int cx, int cz, int floor, boolean west, int len) {
        return 1 + (int) Math.floor(hash(epoch, cx, cz, floor, west ? 1 : 2, 0) * Math.max(1, len - 1));
    }

    // ---- a region floor's maze ---------------------------------------------------------------

    /** What a level wants of one region floor's maze. */
    public record MazeSpec(double braid, double open, List<int[]> rooms, List<int[]> forced) {}

    /**
     * Interior edges of a region floor (index {@code lx + lz * cells}; lx or lz 0 are border edges, left
     * WALL here). {@code rooms}: cell rectangles {x0, z0, x1, z1} (end exclusive) opened up into one room
     * each. {@code forced}: edges {lx, lz, west ? 1 : 0} that must be open.
     */
    protected Edge[][] maze(SeededRandom r, MazeSpec spec) {
        int n = cells * cells;
        Edge[] west = new Edge[n], north = new Edge[n];
        Arrays.fill(west, Edge.WALL);
        Arrays.fill(north, Edge.WALL);
        int[] parent = new int[n];
        for (int i = 0; i < n; i++) parent[i] = i;
        for (int[] room : spec.rooms()) {
            for (int z = room[1]; z < room[3]; z++) {
                for (int x = room[0]; x < room[2]; x++) {
                    if (x > room[0]) { west[x + z * cells] = Edge.OPEN; union(parent, x + z * cells, x - 1 + z * cells); }
                    if (z > room[1]) { north[x + z * cells] = Edge.OPEN; union(parent, x + z * cells, x + (z - 1) * cells); }
                }
            }
        }
        for (int[] f : spec.forced()) {
            int i = f[0] + f[1] * cells;
            if (f[2] == 1 && f[0] > 0) { west[i] = Edge.OPEN; union(parent, i, i - 1); }
            if (f[2] == 0 && f[1] > 0) { north[i] = Edge.OPEN; union(parent, i, i - cells); }
        }
        int[] edges = new int[2 * n];
        int count = 0;
        for (int i = 0; i < n; i++) {
            if (i % cells > 0 && west[i] == Edge.WALL) edges[count++] = i * 2;
            if (i / cells > 0 && north[i] == Edge.WALL) edges[count++] = i * 2 + 1;
        }
        for (int i = count - 1; i > 0; i--) {
            int j = r.nextInt(i + 1);
            int t = edges[i]; edges[i] = edges[j]; edges[j] = t;
        }
        for (int k = 0; k < count; k++) {
            int c = edges[k] >> 1;
            boolean isWest = (edges[k] & 1) == 0;
            int other = isWest ? c - 1 : c - cells;
            int a = find(parent, c), b = find(parent, other);
            boolean tree = a != b;
            if (tree) parent[a] = b;
            if (tree || r.chance(spec.braid())) {
                Edge e = r.chance(spec.open()) ? Edge.OPEN : Edge.DOOR;
                if (isWest) west[c] = e; else north[c] = e;
            }
        }
        return new Edge[][] {west, north};
    }

    private static void union(int[] p, int a, int b) {
        p[find(p, a)] = find(p, b);
    }

    private static int find(int[] p, int i) {
        while (p[i] != i) { p[i] = p[p[i]]; i = p[i]; }
        return i;
    }

    // ---- flights between storeys -------------------------------------------------------------

    /**
     * A straight flight from one storey up to the next, inside one region: it starts in region-local cell
     * (cx, cz) and runs {@code run} blocks along x (or z) into the next cell, {@code width} blocks wide,
     * starting {@code off} blocks across the cell from its wall line. The edge it crosses is open on both
     * storeys; the upper storey's floor is cut away over it where your head would hit it.
     */
    public record Flight(int floor, int cx, int cz, boolean alongX, int off, int start, int width, int run) {
        /** Region-local cells it touches (the start cell and the next along). */
        public boolean touches(int lx, int lz) {
            return (lx == cx && lz == cz) || (alongX ? lx == cx + 1 && lz == cz : lx == cx && lz == cz + 1);
        }
    }

    /**
     * Picks a flight for each storey pair of a region: a pair of neighbouring cells wide enough, in a row
     * or column clear of the region's border. Returns one per lower floor (null where none fit).
     */
    protected Flight[] flights(int rx, int rz, int epoch, int width, int run, int margin) {
        Flight[] out = new Flight[floors];
        int[] cx = cuts(true, rx), cz = cuts(false, rz);
        for (int f = 0; f + 1 < floors; f++) {
            SeededRandom r = rand(rx, rz, epoch, f, "flight");
            for (int attempt = 0; attempt < 24 && out[f] == null; attempt++) {
                boolean alongX = r.chance(0.5);
                int a = r.nextInt(1, cells - 2), b = r.nextInt(1, cells - 1);
                int lx = alongX ? a : b, lz = alongX ? b : a;
                int w0 = alongX ? cx[lx + 1] - cx[lx] : cz[lz + 1] - cz[lz];
                int w1 = alongX ? cx[lx + 2] - cx[lx + 1] : cz[lz + 2] - cz[lz + 1];
                int across = alongX ? cz[lz + 1] - cz[lz] : cx[lx + 1] - cx[lx];
                if (across < width + 2 * margin + 1) continue;
                // The run starts inside the first cell and ends inside the second, a margin from both far walls.
                int start = w0 + w1 - run - margin;
                if (start < margin + 1 || start >= w0) continue;
                int off = 1 + margin + r.nextInt(Math.max(1, across - width - 2 * margin));
                Flight fl = new Flight(f, lx, lz, alongX, off, start, width, run);
                // Flights on the storeys above and below don't share cells (one stack per cell pair at most).
                boolean clash = f > 0 && out[f - 1] != null
                        && (out[f - 1].touches(lx, lz) || out[f - 1].touches(alongX ? lx + 1 : lx, alongX ? lz : lz + 1));
                if (!clash) out[f] = fl;
            }
        }
        return out;
    }

    /** The forced-open edge a flight crosses, as {@link MazeSpec#forced} wants it. */
    protected static int[] crossing(Flight f) {
        return f.alongX() ? new int[] {f.cx() + 1, f.cz(), 1} : new int[] {f.cx(), f.cz() + 1, 0};
    }

    /**
     * Where block column (x, z) is on a flight, as steps from its foot (0 to run - 1), or -1. {@code x0, z0}:
     * the region's first block.
     */
    protected int flightStep(Flight f, int rx, int rz, int x, int z) {
        int[] cx = cuts(true, rx), cz = cuts(false, rz);
        int ox = rx * span(), oz = rz * span();
        int along, across;
        if (f.alongX()) {
            along = x - (ox + cx[f.cx()] + f.start());
            across = z - (oz + cz[f.cz()] + f.off());
        } else {
            along = z - (oz + cz[f.cz()] + f.start());
            across = x - (ox + cx[f.cx()] + f.off());
        }
        if (across < 0 || across >= f.width() || along < 0 || along >= f.run()) return -1;
        return along;
    }

    /** Whether (x, z) is a rail post's spot round a flight's opening on the storey above it: just outside it. */
    protected boolean flightRim(Flight f, int rx, int rz, int x, int z, int openFrom) {
        int[] cx = cuts(true, rx), cz = cuts(false, rz);
        int ox = rx * span(), oz = rz * span();
        int along, across;
        if (f.alongX()) {
            along = x - (ox + cx[f.cx()] + f.start());
            across = z - (oz + cz[f.cz()] + f.off());
        } else {
            along = z - (oz + cz[f.cz()] + f.start());
            across = x - (ox + cx[f.cx()] + f.off());
        }
        boolean sides = (across == -1 || across == f.width()) && along >= openFrom - 1 && along < f.run() - 1;
        boolean end = along == openFrom - 1 && across >= 0 && across < f.width();
        return sides || end;
    }

    // ---- sampling ----------------------------------------------------------------------------

    /** A per-fill cache of region floors; not thread-safe, one per fill. */
    protected final class Cache<R> {
        private final Map<Long, R> map = new HashMap<>();
        private final Epochs epochs;
        private final RegionMaker<R> maker;

        public Cache(Epochs epochs, RegionMaker<R> maker) {
            this.epochs = epochs;
            this.maker = maker;
        }

        public R get(int rx, int rz, int floor) {
            return map.computeIfAbsent(Seeds.combine(Seeds.combine(rx, rz), floor), k -> maker.make(rx, rz, epochs.epoch(rx, rz), floor));
        }

        public int epoch(int rx, int rz) {
            return epochs.epoch(rx, rz);
        }
    }

    @FunctionalInterface
    public interface RegionMaker<R> {
        R make(int rx, int rz, int epoch, int floor);
    }

    /** The edges of a region floor and its region coordinates, as every level keeps them. */
    public interface Mazed {
        Edge[] west();

        Edge[] north();
    }

    /** The west edge of world cell (cx, cz) on a floor. */
    protected <R extends Mazed> Edge west(Cache<R> c, int cx, int cz, int floor) {
        int rx = Math.floorDiv(cx, cells), rz = Math.floorDiv(cz, cells);
        int lx = Math.floorMod(cx, cells), lz = Math.floorMod(cz, cells);
        return lx == 0 ? border(rx, rz, true, floor)[lz] : c.get(rx, rz, floor).west()[lx + lz * cells];
    }

    protected <R extends Mazed> Edge north(Cache<R> c, int cx, int cz, int floor) {
        int rx = Math.floorDiv(cx, cells), rz = Math.floorDiv(cz, cells);
        int lx = Math.floorMod(cx, cells), lz = Math.floorMod(cz, cells);
        return lz == 0 ? border(rx, rz, false, floor)[lx] : c.get(rx, rz, floor).north()[lx + lz * cells];
    }

    /** The common shape of a column on a floor: a corner post, a wall line (its edge), or a cell's inside. */
    public enum Part { POST, WALL_X, WALL_Z, INSIDE }

    /** Where a block column sits on the grid. {@code ax}/{@code az}: {@link #locate} results. */
    protected static Part part(int[] ax, int[] az) {
        if (ax[1] == 0 && az[1] == 0) return Part.POST;
        if (ax[1] == 0) return Part.WALL_Z; // a west wall line runs along z
        if (az[1] == 0) return Part.WALL_X;
        return Part.INSIDE;
    }

    /** The default arrival: an open, plain spot on a middle storey, found by sampling the level's tiles. */
    @Override
    public int[] arrival(long salt, Epochs epochs) {
        SeededRandom r = new SeededRandom(Seeds.combine(seed, salt)).fork("arrival");
        for (int attempt = 0; attempt < 200; attempt++) {
            int floor = floors > 2 ? r.nextInt(1, floors - 1) : 0;
            int x = r.nextInt(-300 * span(), 300 * span()), z = r.nextInt(-300 * span(), 300 * span());
            int y = base(floor) + 1;
            int[] ax = locate(true, x), az = locate(false, z);
            if (ax[1] < 2 || az[1] < 2) continue;
            if (Tile.open(tile(x, y - 1, z, epochs)) || Tile.kind(tile(x, y, z, epochs)) != Tile.AIR
                    || Tile.kind(tile(x, y + 1, z, epochs)) != Tile.AIR) continue;
            if (Tile.kind(tile(x, y - 1, z, epochs)) == Tile.WATER) continue;
            return new int[] {x, y, z};
        }
        return new int[] {3, base(Math.min(1, floors - 1)) + 1, 3};
    }
}
