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
        // Worked out outside the map (rf318): clearing a ConcurrentHashMap from inside its own computeIfAbsent can throw
        // or deadlock. Two threads may both work one out; they get the same answer.
        long k = Seeds.combine(r, xAxis ? 3 : 4);
        int[] cached = cutsCache.get(k);
        if (cached != null) return cached;
        SeededRandom rand = new SeededRandom(Seeds.combine(seed, k)).fork("cuts");
        int[] w = new int[cells];
        Arrays.fill(w, cell);
        for (int i = 0; i < cells * 6 && minCell < maxCell; i++) {
            int a = rand.nextInt(cells), b = rand.nextInt(cells);
            if (a != b && w[a] > minCell && w[b] < maxCell) { w[a]--; w[b]++; }
        }
        int[] at = new int[cells + 1];
        for (int i = 0; i < cells; i++) at[i + 1] = at[i] + w[i];
        if (cutsCache.size() > 4096) cutsCache.clear();
        cutsCache.put(k, at);
        return at;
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

    /** Which region-local cells a level lets {@link #crooked} open into odd rooms. */
    protected interface CellOk {
        boolean ok(int lx, int lz);
    }

    /**
     * Generation step 3 for the grid levels: opens {@code runs} crooked walks of 2-5 cells into odd rooms. It only
     * ever turns an interior WALL edge between two cells {@code ok} allows into OPEN (never a border edge, never a
     * door), so every way through stays and the maze's own rolls are drawn exactly as before.
     */
    protected void crooked(Edge[][] m, SeededRandom r, int runs, CellOk ok) {
        Edge[] west = m[0], north = m[1];
        for (int k = 0; k < runs; k++) {
            int x = 1 + r.nextInt(cells - 2), z = 1 + r.nextInt(cells - 2), len = 2 + r.nextInt(4);
            if (!ok.ok(x, z)) continue;
            for (int step = 1; step < len; step++) {
                int d = r.nextInt(4), nx = x + (d == 1 ? 1 : d == 3 ? -1 : 0), nz = z + (d == 2 ? 1 : d == 0 ? -1 : 0);
                if (nx < 1 || nz < 1 || nx >= cells || nz >= cells || !ok.ok(nx, nz)) break;
                // The edge between the two: the west edge of the eastern cell, or the north edge of the southern.
                if (nx != x) { int i = Math.max(x, nx) + z * cells; if (west[i] == Edge.WALL) west[i] = Edge.OPEN; }
                else { int i = x + Math.max(z, nz) * cells; if (north[i] == Edge.WALL) north[i] = Edge.OPEN; }
                x = nx;
                z = nz;
            }
        }
    }

    /** {@link #crooked} clear of a level's big rooms ({x0, z0, x1, z1} cell rectangles) and of the stairs up and down. */
    protected void crooked(Edge[][] m, SeededRandom r, int runs, List<int[]> rooms, Flight up, Flight down) {
        crooked(m, r, runs, (lx, lz) -> {
            for (int[] q : rooms) if (lx >= q[0] && lx < q[2] && lz >= q[1] && lz < q[3]) return false;
            return !(up != null && up.touches(lx, lz)) && !(down != null && down.touches(lx, lz));
        });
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

    // ---- spans: rooms open through more than one storey (rf158) --------------------------------

    /**
     * A room of region-local cells {@code cx0..cx1, cz0..cz1} (end exclusive) open from storey {@code floor} up
     * through {@code storeys} storeys: the storeys above its first have only a gallery round its walls.
     */
    public record Span(int floor, int storeys, int cx0, int cz0, int cx1, int cz1) {
        public boolean covers(int f) {
            return f >= floor && f < floor + storeys;
        }

        public boolean in(int lx, int lz) {
            return lx >= cx0 && lx < cx1 && lz >= cz0 && lz < cz1;
        }

        public boolean top(int f) {
            return f == floor + storeys - 1;
        }

        /** As {@link MazeSpec#rooms} wants it. */
        public int[] cells() {
            return new int[] {cx0, cz0, cx1, cz1};
        }
    }

    /**
     * A region's span ({@code w} by {@code d} cells, {@code storeys} high), if the roll gives it one: a cell in
     * from the region's border and clear of the flights that reach any storey it covers.
     */
    protected Span span(int rx, int rz, int epoch, Flight[] flights, int w, int d, int storeys, double chance, String what) {
        SeededRandom r = rand(rx, rz, epoch, 0, what);
        if (!r.chance(chance) || storeys > floors) return null;
        for (int attempt = 0; attempt < 16; attempt++) {
            int f = r.nextInt(floors - storeys + 1);
            int x0 = r.nextInt(1, cells - w - 1), z0 = r.nextInt(1, cells - d - 1);
            Span s = new Span(f, storeys, x0, z0, x0 + w, z0 + d);
            boolean clash = false;
            for (Flight fl : flights) {
                if (fl == null || fl.floor() < f - 1 || fl.floor() > f + storeys - 1) continue;
                for (int z = z0 - 1; z <= z0 + d; z++) for (int x = x0 - 1; x <= x0 + w; x++) if (fl.touches(x, z)) clash = true;
            }
            if (!clash) return s;
        }
        return null;
    }

    /**
     * Generation G8 (Jams 2026-12-06): a level's set piece, a rare one-storey room of {@code w} by {@code d} cells (turned
     * a quarter at random) with its own fit-out. Only on new-generation epochs ({@link Epochs#MODERN}), so rooms already
     * built keep their plan and set pieces appear as regions shuffle and regrow; never in a lair region. Like any span it
     * is a pure function of the region and its epoch, a cell in from the region's border, clear of the flights reaching
     * its storey and a cell clear of every room in {@code clear} on that storey. {@code floors} limits the storeys it may
     * take (null: any).
     */
    protected Span setPiece(int rx, int rz, int epoch, Flight[] flights, int w, int d, double chance, String what, int[] onFloors,
                            boolean lair, Span... clear) {
        if (!Epochs.modern(epoch) || lair) return null;
        SeededRandom r = rand(rx, rz, epoch, 0, "set piece " + what);
        if (!r.chance(chance)) return null;
        if (r.chance(0.5)) {
            int t = w;
            w = d;
            d = t;
        }
        if (w > cells - 2 || d > cells - 2) return null;
        for (int attempt = 0; attempt < 24; attempt++) {
            int f = onFloors == null ? r.nextInt(floors) : onFloors[r.nextInt(onFloors.length)];
            int x0 = r.nextInt(1, cells - w - 1), z0 = r.nextInt(1, cells - d - 1);
            boolean clash = false;
            for (Flight fl : flights) {
                if (fl == null || fl.floor() < f - 1 || fl.floor() > f) continue;
                for (int z = z0 - 1; z <= z0 + d; z++) for (int x = x0 - 1; x <= x0 + w; x++) if (fl.touches(x, z)) clash = true;
            }
            for (Span s : clear) {
                if (s == null || !s.covers(f)) continue;
                if (x0 <= s.cx1() && x0 + w >= s.cx0() && z0 <= s.cz1() && z0 + d >= s.cz0()) clash = true;
            }
            if (!clash) return new Span(f, 1, x0, z0, x0 + w, z0 + d);
        }
        return null;
    }

    /** Span-local offsets {x, z, width, depth} of a column, from the span's first inside block. */
    protected int[] spanLocal(Span s, int rx, int rz, int x, int z) {
        int[] cx = cuts(true, rx), cz = cuts(false, rz);
        int ox = rx * span() + cx[s.cx0()] + 1, oz = rz * span() + cz[s.cz0()] + 1;
        return new int[] {x - ox, z - oz, cx[s.cx1()] - cx[s.cx0()] - 1, cz[s.cz1()] - cz[s.cz0()] - 1};
    }

    /** Whether a column is inside a span (its outer west and north wall lines aren't). */
    protected static boolean inSpan(Span s, int f, int[] ax, int[] az, int lxc, int lzc) {
        if (s == null || !s.covers(f) || !s.in(lxc, lzc)) return false;
        return !((ax[1] == 0 && lxc == s.cx0()) || (az[1] == 0 && lzc == s.cz0()));
    }

    /** Whether a span's post is inside it (not on its rim). */
    protected static boolean spanPost(Span s, int lx, int lz) {
        return s != null && lx > s.cx0() && lx < s.cx1() && lz > s.cz0() && lz < s.cz1();
    }

    /** Whether a span column is on its gallery ({@code width} blocks round its walls). */
    protected boolean gallery(Span s, int rx, int rz, int x, int z, int width) {
        int[] l = spanLocal(s, rx, rz, x, z);
        return l[0] < width || l[0] >= l[2] - width || l[1] < width || l[1] >= l[3] - width;
    }

    /** The side toward the drop of a gallery's edge column (where its rail stands), or -1. */
    protected int galleryEdge(Span s, int rx, int rz, int x, int z, int width) {
        if (!gallery(s, rx, rz, x, z, width)) return -1;
        for (int d = 0; d < 4; d++) {
            int dx = d == Tile.E ? 1 : d == Tile.W ? -1 : 0, dz = d == Tile.S ? 1 : d == Tile.N ? -1 : 0;
            int[] l = spanLocal(s, rx, rz, x + dx, z + dz);
            boolean inside = l[0] >= 0 && l[0] < l[2] && l[1] >= 0 && l[1] < l[3];
            if (inside && !gallery(s, rx, rz, x + dx, z + dz, width)) return d;
        }
        return -1;
    }

    /**
     * The Lobby's wall fittings in another level (generation step 7, rolled out 2026-10-25): {@code roll} under
     * {@code odds} hangs one, {@code pick} chooses it from {@code parts} by {@code weights}, facing {@code face}. Returns
     * {tile, blocks over the floor} (a clock a block higher), or null. The level checks the wall behind is plain and in
     * its own region, and that nothing else hangs there.
     */
    protected static int[] wallFitting(double roll, double pick, double odds, int face, int[] parts, int[] weights) {
        if (roll >= odds) return null;
        int total = 0;
        for (int w : weights) total += w;
        int at = (int) (pick * total);
        for (int i = 0; i < parts.length; i++) {
            at -= weights[i];
            if (at < 0) return new int[] {Tile.piece(Tile.OFFICE_FIXTURE, face, parts[i]), parts[i] == Tile.OFF_CLOCK ? 3 : 2};
        }
        return null;
    }

    /** Which full wall (a Tile direction) a cell's inside column stands against, or -1; west and north first. */
    protected <R extends Mazed> int againstWall(Cache<R> cache, int f, int[] ax, int[] az) {
        int cx = ax[0], cz = az[0];
        if (ax[1] == 1 && west(cache, cx, cz, f) == Edge.WALL) return Tile.W;
        if (az[1] == 1 && north(cache, cx, cz, f) == Edge.WALL) return Tile.N;
        if (ax[1] == ax[2] - 1 && west(cache, cx + 1, cz, f) == Edge.WALL) return Tile.E;
        if (az[1] == az[2] - 1 && north(cache, cx, cz + 1, f) == Edge.WALL) return Tile.S;
        return -1;
    }

    /**
     * rf161: a dead-end room's own frame, given the side it opens on ({@code e}, a Tile direction): {depth from
     * the entrance wall (1 the row against it), offset across (1 the row against side {@code (e + 3) & 3}), the
     * room's depth, its width}.
     * On the entrance wall's own line the offset across is right too (the depth there is 0 or past the end).
     */
    protected static int[] roomLocal(int e, int[] ax, int[] az) {
        return switch (e) {
            case Tile.N -> new int[] {az[1], ax[1], az[2] - 1, ax[2] - 1};
            case Tile.S -> new int[] {az[2] - az[1], ax[2] - ax[1], az[2] - 1, ax[2] - 1};
            case Tile.W -> new int[] {ax[1], az[2] - az[1], ax[2] - 1, az[2] - 1};
            default -> new int[] {ax[2] - ax[1], az[1], ax[2] - 1, az[2] - 1};
        };
    }

    /** The side of a dead-end cell its one way out is on, or -1 if it has more (or none). */
    protected <R extends Mazed> int deadEnd(Cache<R> cache, int f, int cx, int cz) {
        if (ways(cache, f, cx, cz) != 1) return -1;
        if (west(cache, cx, cz, f) != Edge.WALL) return Tile.W;
        if (west(cache, cx + 1, cz, f) != Edge.WALL) return Tile.E;
        if (north(cache, cx, cz, f) != Edge.WALL) return Tile.N;
        return Tile.S;
    }

    /** How many of a cell's four edges are ways through (1: a dead end, a room off the corridor). */
    protected <R extends Mazed> int ways(Cache<R> cache, int f, int cx, int cz) {
        int n = 0;
        if (west(cache, cx, cz, f) != Edge.WALL) n++;
        if (west(cache, cx + 1, cz, f) != Edge.WALL) n++;
        if (north(cache, cx, cz, f) != Edge.WALL) n++;
        if (north(cache, cx, cz + 1, f) != Edge.WALL) n++;
        return n;
    }

    /** Where column (x, z) is on a flight's rim on the storey above: the side toward the hole, or -1 (corners too). */
    protected int rimSide(Flight fl, int rx, int rz, int x, int z, int open) {
        if (!flightRim(fl, rx, rz, x, z, open)) return -1;
        for (int d = 0; d < 4; d++) {
            int dx = d == Tile.E ? 1 : d == Tile.W ? -1 : 0, dz = d == Tile.S ? 1 : d == Tile.N ? -1 : 0;
            if (flightStep(fl, rx, rz, x + dx, z + dz) >= open) return d;
        }
        return -1; // a corner: the rails either side of it meet there, it needs none of its own
    }

    /** A wall-line door now and then (a passage or a way out, sometimes): {@code kind | facing << 2}, or -1. */
    protected int wallDoor(int ep, int cx, int cz, int f, boolean alongZ, int pos, int len, double chance, double passage) {
        return wallDoor(ep, cx, cz, f, alongZ, pos, len, chance, 0.07, passage);
    }

    /** As above, with the share of doors that are a way out given too. */
    protected int wallDoor(int ep, int cx, int cz, int f, boolean alongZ, int pos, int len, double chance, double exit, double passage) {
        if (hash(ep, cx, cz, f, alongZ ? 5 : 6) >= chance || pos != along(ep, cx, cz, f, alongZ, len)) return -1;
        double roll = hash(ep, cx, cz, f, alongZ ? 7 : 8);
        int kind = roll < exit ? 1 : roll < exit + passage ? 2 : 0;
        boolean back = hash(ep, cx, cz, f, alongZ ? 15 : 16) < 0.5;
        int facing = alongZ ? (back ? Tile.W : Tile.E) : (back ? Tile.N : Tile.S);
        return kind | facing << 2;
    }

    /** A lamp state from a roll and a mood's dead and flickering shares. */
    protected static int lampState(double roll, double dead, double flicker) {
        return roll < dead ? Tile.LAMP_DEAD : roll < dead + flicker ? Tile.LAMP_FLICKER : Tile.LAMP_ON;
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

    /**
     * Generation G1 on the grid levels: now and then a plain cell big enough has a pillar standing in its middle (one
     * column, or two by two in a big cell), drawn as the level's wall, with a clear way at least two wide all round it, so
     * it never shuts a way through. Region-local (the cell's own epoch). {@code odds}: the share of big cells with one.
     */
    protected boolean pillar(int ep, int f, int[] ax, int[] az, double odds) {
        int w = ax[2], d = az[2];
        if (!Epochs.modern(ep) || w < 7 || d < 7 || hash(ep, ax[0], az[0], f, 171) >= odds) return false;
        int size = w >= 9 && d >= 9 && hash(ep, ax[0], az[0], f, 172) < 0.5 ? 2 : 1;
        int u0 = (w - size + 1) / 2, v0 = (d - size + 1) / 2;
        return ax[1] >= u0 && ax[1] < u0 + size && az[1] >= v0 && az[1] < v0 + size;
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
    public int[] arrival(long salt, Epochs epochs, Arrivals.Area near) {
        SeededRandom r = new SeededRandom(Seeds.combine(seed, salt)).fork("arrival");
        for (int attempt = 0; attempt < 200; attempt++) {
            int floor = floors > 2 ? r.nextInt(1, floors - 1) : 0;
            int reach = near == null ? 300 * span() : near.reach();
            int x = (near == null ? 0 : near.x()) + r.nextInt(-reach, reach), z = (near == null ? 0 : near.z()) + r.nextInt(-reach, reach);
            int y = base(floor) + 1;
            int[] ax = locate(true, x), az = locate(false, z);
            if (ax[1] < 2 || az[1] < 2) continue;
            if (Tile.open(tile(x, y - 1, z, epochs)) || Tile.kind(tile(x, y, z, epochs)) != Tile.AIR
                    || Tile.kind(tile(x, y + 1, z, epochs)) != Tile.AIR) continue;
            if (Tile.kind(tile(x, y - 1, z, epochs)) == Tile.WATER) continue;
            return new int[] {x, y, z};
        }
        if (near != null) return arrival(salt, epochs, null);
        return new int[] {3, base(Math.min(1, floors - 1)) + 1, 3};
    }
}
