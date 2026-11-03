package com.jams.relicforge.core.secret;

import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.secret.ResearchPlan.Kind;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * The alien lab's labyrinth (Jams 2026-11-02, "The Research Floor, alien lab", step 2): every wing's tile is a grown maze
 * of passages cut through rock round whatever stands in it (a department's rooms, a docked wing, nothing at all in a
 * sealed one). Pure, drawn into a {@link ResearchPlan}.
 * <p>The tile is a grid of {@link #N} x {@link #N} nodes {@link #PITCH} blocks apart: a node is a three-block square,
 * the {@link #LINK} blocks between two nodes a passage two or three wide. A randomized growing tree spans the free nodes
 * (newest-first, so passages run on and twist, with some branching back), a few loops are added back, and:
 * <ul>
 *   <li><b>Split levels</b>: one or two blobs of nodes are sunk {@link #SINK} blocks, tall and unlined; a passage
 *       between levels is a flight of three steps, and a dead end beside a sunk node may simply drop into it.</li>
 *   <li><b>Chambers</b>: where three or more passages meet, a taller octagonal chamber with a lamp.</li>
 *   <li><b>Rock and lining</b>: passages near the wing's ways in are lined with House alloy, the rest is raw rock.</li>
 *   <li><b>Gates</b>: the maze meets its neighbours at fixed gates on its tile's edges, rolled from the floor's seed and
 *       the edge alone, so a wing re-filed into a tile meets its neighbours where the old one did.</li>
 *   <li><b>Circuits</b>: a rune circuit runs from every way into a room or wing back toward the Core (Jams: A).</li>
 * </ul>
 */
final class Maze {
    static final int PITCH = 6, N = FloorLayout.TILE / PITCH, LINK = PITCH - 3, SINK = 4;
    private static final int FLOOR = ResearchPlan.FLOOR, TOP = FLOOR + 4, CEIL = FLOOR + 5, DEEP = FLOOR - SINK;
    /** Steps along each way (0 north, 1 east, 2 south, 3 west). */
    private static final int[] DX = {0, 1, 0, -1}, DZ = {-1, 0, 1, 0};

    private final ResearchPlan p;
    private final FloorLayout.Socket s;
    private final int x0, z0;
    private final SeededRandom r;
    private final boolean[] free = new boolean[N * N], sinkable = new boolean[N * N], in = new boolean[N * N], lined = new boolean[N * N];
    private final int[] level = new int[N * N];
    /** Passages: [node][way] 0 none, 2 or 3 wide; drops are one-way (from a main node into a sunk one). */
    private final int[][] link = new int[N * N][4];
    private final boolean[][] drop = new boolean[N * N][4];
    /** Per tile column: the node that carved it, +1 (0: rock), and whether it's on the main level. */
    private final int[] owner = new int[FloorLayout.TILE * FloorLayout.TILE];
    private final boolean[] main = new boolean[FloorLayout.TILE * FloorLayout.TILE];
    private final boolean[] doorway = new boolean[FloorLayout.TILE * FloorLayout.TILE];
    private final List<int[]> gates = new ArrayList<>();   // node, side, off
    private final List<Integer> attached = new ArrayList<>();
    private final List<int[]> circuit = new ArrayList<>();
    private final List<int[]> gateCuts = new ArrayList<>();

    private Maze(ResearchPlan p, FloorLayout.Socket s) {
        this.p = p;
        this.s = s;
        x0 = s.x0();
        z0 = s.z0();
        r = new SeededRandom(s.roomSeed() * 0x9E3779B97F4A7C15L + s.index() * 7919L + s.wing().ordinal());
    }

    /**
     * Grows socket {@code s}'s maze round what's already in its tile, with a way from each of {@code ports} (open spots
     * at the ground floor: room doorways) into it. A docked wing gets two or three ways dug into it from the maze.
     */
    static void build(ResearchPlan p, FloorLayout.Socket s, List<int[]> ports) {
        Maze m = new Maze(p, s);
        // The doorways out of a department's rooms count as rock to the maze: its passages may run right up to them.
        for (int[] port : ports) if (port.length >= 6)
            for (int x = port[2]; x <= port[4]; x++) for (int z = port[3]; z <= port[5]; z++) if (m.inTile(x, z)) m.doorway[m.col(x, z)] = true;
        m.survey();
        m.gates();
        m.sink();
        m.grow();
        m.carve();
        m.knitAcross();
        if (s.wing().fixed()) m.wingWays();
        // Cohesion (Jams 2026-11-02): a room's way out reaches the maze through a lined throat, framed and lit at its
        // door, so the rooms grow out of the passages instead of sitting in raw rock.
        for (int[] port : ports) if (m.connect(port[0], port[1]) && port.length >= 6) m.threshold(port);
        for (int n : m.attached) m.lineRound(n);
        if (s.wing() == FloorLayout.Wing.DEPARTMENT) m.docks(s.department() == FloorLayout.Department.ROBOTICS ? 6 : 2);
        m.circuits();
        m.walls();
    }

    // --- the grid -------------------------------------------------------------------------------------------

    private int cx(int i) { return x0 + i * PITCH + 1; }
    private int cz(int j) { return z0 + j * PITCH + 1; }
    private static int node(int i, int j) { return j * N + i; }
    private int col(int x, int z) { return (z - z0) * FloorLayout.TILE + (x - x0); }
    private boolean inTile(int x, int z) { return x >= x0 && z >= z0 && x < x0 + FloorLayout.TILE && z < z0 + FloorLayout.TILE; }

    /** Whether every block of the box is rock to be cut (y0..y1 inclusive). */
    private boolean solid(int xa, int za, int xb, int zb, int y0, int y1) {
        return solid(xa, za, xb, zb, xa, za, xb, zb, y0, y1);
    }

    /**
     * Whether the inner box (ia..ib by ja..jb) is rock to be cut and the rest of the outer box (xa..xb by za..zb) at
     * least stands solid (a wall's trim or frieze, a room's wall), y0..y1 inclusive.
     */
    private boolean solid(int xa, int za, int xb, int zb, int ia, int ja, int ib, int jb, int y0, int y1) {
        for (int x = xa; x <= xb; x++) for (int z = za; z <= zb; z++) {
            if (!inTile(x, z)) return false;
            boolean inner = x >= ia && x <= ib && z >= ja && z <= jb;
            if (doorway[col(x, z)] && y0 >= FLOOR) continue;
            for (int y = y0; y <= y1; y++) {
                Kind k = p.at(x, y, z);
                if (inner ? k != Kind.WALL : ResearchPlan.clear(k) || k == Kind.WATER || k == Kind.GLASS || k == Kind.CELL_GLASS) return false;
            }
        }
        return true;
    }

    /** Which nodes are free (their square and a block round it all rock) and which may be sunk. */
    private void survey() {
        for (int j = 0; j < N; j++) for (int i = 0; i < N; i++) {
            int n = node(i, j), x = cx(i), z = cz(j);
            free[n] = solid(x - 1, z - 1, x + 3, z + 3, x, z, x + 2, z + 2, FLOOR, CEIL + 1);
            sinkable[n] = free[n] && i >= 2 && j >= 2 && i < N - 2 && j < N - 2 && solid(x - 1, z - 1, x + 3, z + 3, x, z, x + 2, z + 2, DEEP - 1, FLOOR - 1)
                    && solid(x, z, x + 2, z + 2, DEEP - 1, FLOOR - 1);
            // (never where a room's doorway comes out: it would open onto the drop)
            for (int a = -PITCH; a <= PITCH + 2 && sinkable[n]; a++) for (int b = -PITCH; b <= PITCH + 2 && sinkable[n]; b++)
                if (inTile(x + a, z + b) && doorway[col(x + a, z + b)]) sinkable[n] = false;
        }
    }

    /** The passage between node n and its neighbour that way: free rock for it and a block either side. */
    private boolean linkable(int n, int way, int deep) {
        int i = n % N, j = n / N, ni = i + DX[way], nj = j + DZ[way];
        if (ni < 0 || nj < 0 || ni >= N || nj >= N) return false;
        int[] b = linkBox(i, j, way, 3);
        int y0 = deep < 0 ? DEEP - 1 : FLOOR;
        return solid(b[0] - (way % 2 == 0 ? 1 : 0), b[1] - (way % 2 == 1 ? 1 : 0), b[2] + (way % 2 == 0 ? 1 : 0), b[3] + (way % 2 == 1 ? 1 : 0), b[0], b[1], b[2], b[3], y0, CEIL)
                && (deep >= 0 || solid(b[0], b[1], b[2], b[3], y0, FLOOR - 1));
    }

    /** The blocks of the passage from node (i, j) that way, {@code w} wide: x0, z0, x1, z1. */
    private int[] linkBox(int i, int j, int way, int w) {
        int x = cx(i), z = cz(j);
        int lo = w == 3 ? 0 : (i + j) % 2;   // a two-wide passage keeps to one side or the other
        return switch (way) {
            case 0 -> new int[] {x + lo, z - LINK, x + lo + w - 1, z - 1};
            case 1 -> new int[] {x + 3, z + lo, x + 3 + LINK - 1, z + lo + w - 1};
            case 2 -> new int[] {x + lo, z + 3, x + lo + w - 1, z + 3 + LINK - 1};
            default -> new int[] {x - LINK, z + lo, x - 1, z + lo + w - 1};
        };
    }

    // --- gates ----------------------------------------------------------------------------------------------

    /** Where the floor's seed puts the gates on a tile edge: node indices along it. */
    static int[] gateNodes(long seed, int edge, boolean ring) {
        SeededRandom g = new SeededRandom(seed * 0x2545F4914F6CDD1DL + edge * 0x9E37L);
        int want = ring ? 3 : 2;
        List<Integer> out = new ArrayList<>();
        for (int tries = 0; out.size() < want && tries < 60; tries++) {
            int k = g.nextInt(2, N - 3);
            boolean ok = true;
            for (int o : out) ok &= Math.abs(o - k) >= 3;
            if (ok) out.add(k);
        }
        return out.stream().mapToInt(Integer::intValue).sorted().toArray();
    }

    /** The edge id between this tile and the one on side {@code side}, and whether that one is the Core (the ring). */
    private int edge(int side) {
        int c = s.col(), row = s.row();
        return switch (side) {
            case 0 -> 10 + (row - 1) * 3 + c;
            case 2 -> 10 + row * 3 + c;
            case 1 -> 50 + row * 3 + c;
            default -> 50 + row * 3 + c - 1;
        };
    }

    private boolean ring(int side) {
        return s.col() + DX[side] == 1 && s.row() + DZ[side] == 1;
    }

    private void gates() {
        long seed = p.layout == null ? 0 : p.layout.seed;
        int t = FloorLayout.TILE, w = FloorLayout.STREET;
        for (int side = 0; side < 4; side++) {
            if (!s.streets()[side]) continue;
            boolean ring = ring(side);
            for (int k : gateNodes(seed, edge(side), ring)) {
                int i = side == 1 ? N - 1 : side == 3 ? 0 : k, j = side == 0 ? 0 : side == 2 ? N - 1 : k;
                int n = node(i, j);
                free[n] = true;
                int off = k * PITCH + 2;
                gates.add(new int[] {n, side, off});
                // Out from the node to the tile's edge, three wide.
                int xa, za, xb, zb;
                switch (side) {
                    case 0 -> { xa = cx(i); xb = xa + 2; za = z0; zb = cz(j) - 1; }
                    case 2 -> { xa = cx(i); xb = xa + 2; za = cz(j) + 3; zb = z0 + t - 1; }
                    case 1 -> { za = cz(j); zb = za + 2; xa = cx(i) + 3; xb = x0 + t - 1; }
                    default -> { za = cz(j); zb = za + 2; xa = x0; xb = cx(i) - 1; }
                }
                gateCuts.add(new int[] {xa, za, xb, zb, n});
                // Across the street's rock to the next tile, five wide (the ring is open already).
                if (!ring) {
                    int ba, bb, ca, cb;
                    switch (side) {
                        case 0 -> { ba = cx(i) - 1; bb = cx(i) + 3; ca = z0 - w; cb = z0 - 1; }
                        case 2 -> { ba = cx(i) - 1; bb = cx(i) + 3; ca = z0 + t; cb = z0 + t + w - 1; }
                        case 1 -> { ba = x0 + t; bb = x0 + t + w - 1; ca = cz(j) - 1; cb = cz(j) + 3; }
                        default -> { ba = x0 - w; bb = x0 - 1; ca = cz(j) - 1; cb = cz(j) + 3; }
                    }
                    for (int x = ba; x <= bb; x++) for (int z = ca; z <= cb; z++) {
                        p.set(x, FLOOR, z, Kind.FLOOR);
                        // The far tile's plaque may already hang here; a crossing never scrubs it.
                        for (int y = FLOOR + 1; y <= TOP; y++) if (p.at(x, y, z) != Kind.HOUSE_SIGN) p.set(x, y, z, Kind.AIR);
                        p.set(x, CEIL, z, Kind.ROCK);
                    }
                }
                p.plaqueAt(s, side, off);
            }
        }
    }

    // --- levels and growth ----------------------------------------------------------------------------------

    /** One or two blobs of sinkable nodes go down to the sunk level. */
    private void sink() {
        int blobs = 1 + r.nextInt(2);
        for (int b = 0; b < blobs; b++) {
            List<Integer> seeds = new ArrayList<>();
            for (int n = 0; n < N * N; n++) if (sinkable[n] && level[n] == 0) seeds.add(n);
            if (seeds.isEmpty()) return;
            int start = seeds.get(r.nextInt(seeds.size())), want = 8 + r.nextInt(12);
            ArrayDeque<Integer> q = new ArrayDeque<>(List.of(start));
            level[start] = 1;
            int got = 1;
            while (!q.isEmpty() && got < want) {
                int n = q.poll();
                for (int way : order()) {
                    int i = n % N + DX[way], j = n / N + DZ[way];
                    if (i < 0 || j < 0 || i >= N || j >= N) continue;
                    int m = node(i, j);
                    if (!sinkable[m] || level[m] != 0 || got >= want) continue;
                    level[m] = 1;
                    got++;
                    q.add(m);
                }
            }
        }
    }

    private int[] order() {
        int[] o = {0, 1, 2, 3};
        for (int k = 3; k > 0; k--) { int q = r.nextInt(k + 1), t = o[k]; o[k] = o[q]; o[q] = t; }
        return o;
    }

    /** The growing tree from the gates: mostly the newest node (long, winding runs), sometimes any (branches). */
    private void grow() {
        // One tree from the first gate; a gate it never reaches (hemmed in) starts its own, and the trees are knitted
        // together wherever two of them touch, so the tile is one labyrinth whenever its rock allows.
        if (gates.isEmpty()) return;
        int[] tree = new int[N * N];
        java.util.Arrays.fill(tree, -1);
        // (then any stretch of free rock no gate's tree reached grows its own, to be dug through to the rest after)
        List<Integer> roots = new ArrayList<>();
        for (int[] g : gates) roots.add(g[0]);
        for (int n = 0; n < N * N; n++) if (free[n] && level[n] == 0) roots.add(n);
        for (int root : roots) {
            if (in[root]) continue;
            int id = root;
            in[id] = true;
            tree[id] = id;
            List<Integer> live = new ArrayList<>();
            live.add(id);
            while (!live.isEmpty()) {
                int pick = r.chance(0.75) ? live.size() - 1 : r.nextInt(live.size());
                int n = live.get(pick);
                boolean grew = false;
                for (int way : order()) {
                    int i = n % N + DX[way], j = n / N + DZ[way];
                    if (i < 0 || j < 0 || i >= N || j >= N) continue;
                    int m = node(i, j);
                    if (in[m] || !free[m] || !linkable(n, way, level[n] + level[m] > 0 ? -1 : 0)) continue;
                    join(n, way, r.chance(0.4) ? 2 : 3);
                    in[m] = true;
                    tree[m] = id;
                    live.add(m);
                    grew = true;
                    break;
                }
                if (!grew) live.remove(pick);
            }
        }
        for (boolean knit = true; knit; ) {
            knit = false;
            for (int n = 0; n < N * N && !knit; n++) for (int way = 1; way <= 2 && !knit; way++) {
                if (!in[n]) continue;
                int i = n % N + DX[way], j = n / N + DZ[way];
                if (i >= N || j >= N) continue;
                int m = node(i, j);
                if (!in[m] || tree[m] == tree[n] || level[n] != level[m] || !linkable(n, way, level[n] > 0 ? -1 : 0)) continue;
                join(n, way, 3);
                int from = tree[m], to = tree[n];
                for (int q = 0; q < N * N; q++) if (tree[q] == from) tree[q] = to;
                knit = true;
            }
        }
        // A few loops back, so it's a labyrinth, not a tree.
        for (int n = 0; n < N * N; n++) for (int way = 1; way <= 2; way++) {
            if (!in[n] || link[n][way] != 0) continue;
            int i = n % N + DX[way], j = n / N + DZ[way];
            if (i >= N || j >= N) continue;
            int m = node(i, j);
            if (in[m] && r.chance(0.09) && linkable(n, way, level[n] + level[m] > 0 ? -1 : 0)) join(n, way, 3);
        }
        // A dead end beside a sunk node it isn't joined to may just drop into it (one way: there's no climbing back).
        int drops = 0;
        for (int n = 0; n < N * N && drops < 2; n++) {
            if (!in[n] || level[n] != 0 || degree(n) != 1) continue;
            for (int way = 0; way < 4; way++) {
                int i = n % N + DX[way], j = n / N + DZ[way];
                if (i < 0 || j < 0 || i >= N || j >= N) continue;
                int m = node(i, j);
                if (!in[m] || level[m] != 1 || link[n][way] != 0 || !linkable(n, way, -1) || !r.chance(0.6)) continue;
                link[n][way] = 3;
                link[m][(way + 2) % 4] = 3;
                drop[n][way] = true;
                drop[m][(way + 2) % 4] = true;
                drops++;
                break;
            }
        }
        // Lining: the nodes within two passages of a way in (gate), and a third of the rest; never the sunk.
        int[] dist = distances(gateNodesHere());
        for (int n = 0; n < N * N; n++) lined[n] = in[n] && level[n] == 0 && (dist[n] <= 2 || r.chance(0.3));
    }

    private void join(int n, int way, int w) {
        int i = n % N + DX[way], j = n / N + DZ[way];
        link[n][way] = w;
        link[node(i, j)][(way + 2) % 4] = w;
    }

    private int degree(int n) {
        int d = 0;
        for (int way = 0; way < 4; way++) if (link[n][way] != 0 && !drop[n][way]) d++;
        return d;
    }

    private List<Integer> gateNodesHere() {
        List<Integer> out = new ArrayList<>();
        for (int[] g : gates) out.add(g[0]);
        return out;
    }

    /** Passages walked (both ways: no drops) from the given nodes. */
    private int[] distances(List<Integer> from) {
        int[] d = new int[N * N];
        Arrays.fill(d, Integer.MAX_VALUE);
        ArrayDeque<Integer> q = new ArrayDeque<>();
        for (int n : from) { d[n] = 0; q.add(n); }
        while (!q.isEmpty()) {
            int n = q.poll();
            for (int way = 0; way < 4; way++) {
                if (link[n][way] == 0 || drop[n][way]) continue;
                int m = node(n % N + DX[way], n / N + DZ[way]);
                if (d[m] != Integer.MAX_VALUE) continue;
                d[m] = d[n] + 1;
                q.add(m);
            }
        }
        return d;
    }

    // --- carving --------------------------------------------------------------------------------------------

    /** Cuts a box of passage at node n's level (main: the ground floor; sunk: four down and tall). */
    private void cut(int xa, int za, int xb, int zb, int n, boolean mainLevel) {
        boolean sunk = !mainLevel && level[n] == 1;
        for (int x = xa; x <= xb; x++) for (int z = za; z <= zb; z++) {
            int f = sunk ? DEEP : FLOOR;
            p.set(x, f, z, lined[n] ? Kind.FLOOR : Kind.ROCK);
            for (int y = f + 1; y <= TOP; y++) p.set(x, y, z, Kind.AIR);
            p.set(x, CEIL, z, Kind.ROCK);
            if (inTile(x, z)) { owner[col(x, z)] = n + 1; main[col(x, z)] = !sunk; }
        }
    }

    private void carve() {
        for (int[] g : gateCuts) cut(g[0], g[1], g[2], g[3], g[4], true);
        for (int n = 0; n < N * N; n++) {
            if (!in[n]) continue;
            int i = n % N, j = n / N;
            cut(cx(i), cz(j), cx(i) + 2, cz(j) + 2, n, false);
            for (int way = 1; way <= 2; way++) {   // each passage once, from its north-west end
                if (link[n][way] == 0) continue;
                int m = node(i + DX[way], j + DZ[way]);
                int[] b = linkBox(i, j, way, link[n][way]);
                if (drop[n][way]) cut(b[0], b[1], b[2], b[3], level[n] == 1 ? n : m, false);
                else if (level[n] == level[m]) cut(b[0], b[1], b[2], b[3], lined[n] ? n : m, false);
                else stairs(n, m, way, b);
            }
        }
        // Chambers where three or more meet, lamps in pools.
        for (int n = 0; n < N * N; n++) {
            if (!in[n] || level[n] != 0) continue;
            int x = cx(n % N), z = cz(n / N), d = degree(n);
            if (d >= 3 && chamberRoom(n, x, z)) {
                for (int a = -1; a <= 3; a++) for (int b = -1; b <= 3; b++) {
                    if ((a == -1 || a == 3) && (b == -1 || b == 3)) continue;
                    p.set(x + a, FLOOR, z + b, lined[n] ? Kind.FLOOR : Kind.ROCK);
                    for (int y = FLOOR + 1; y <= CEIL; y++) p.set(x + a, y, z + b, Kind.AIR);
                    p.set(x + a, CEIL + 1, z + b, Kind.ROCK);
                    owner[col(x + a, z + b)] = n + 1;
                    main[col(x + a, z + b)] = true;
                }
                p.set(x + 1, CEIL + 1, z + 1, Kind.LIGHT);
            } else if (lined[n] && (d == 1 || Math.floorMod(n * 7, 5) == 0)) p.set(x + 1, CEIL, z + 1, Kind.LIGHT);
        }
    }

    /** Room for a chamber round node n: rock two blocks out, or this maze's own passages. */
    private boolean chamberRoom(int n, int x, int z) {
        for (int a = -2; a <= 4; a++) for (int b = -2; b <= 4; b++) {
            int bx = x + a, bz = z + b;
            if (!inTile(bx, bz)) return false;
            int o = owner[col(bx, bz)];
            for (int y = FLOOR; y <= CEIL + 1; y++) {
                Kind k = p.at(bx, y, bz);
                if (k == Kind.WALL || k == Kind.ROCK || k == Kind.LIGHT) continue;
                if (o != 0 && main[col(bx, bz)]) continue;
                return false;
            }
        }
        return true;
    }

    /** A flight of three steps in the passage from main node to sunk node. */
    private void stairs(int n, int m, int way, int[] b) {
        int hi = level[n] == 0 ? n : m;
        int up = level[n] == 0 ? (way + 2) % 4 : way;   // the way the flight climbs: toward the main node
        for (int x = b[0]; x <= b[2]; x++) for (int z = b[1]; z <= b[3]; z++) {
            // Steps counted from the main end: 0 next to it, stands one lower each.
            int along = switch (up) {
                case 0 -> z - b[1];
                case 2 -> b[3] - z;
                case 1 -> b[2] - x;
                default -> x - b[0];
            };
            int top = FLOOR - 1 - along;   // the step's own block
            p.stepAt(x, top, z, up);
            for (int y = DEEP; y < top; y++) p.set(x, y, z, Kind.WALL);
            for (int y = top + 1; y <= TOP; y++) p.set(x, y, z, Kind.AIR);
            p.set(x, CEIL, z, Kind.ROCK);
            owner[col(x, z)] = hi + 1;
            main[col(x, z)] = false;
        }
    }

    // --- the ways in ----------------------------------------------------------------------------------------

    private static final int[][] FOUR = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

    /**
     * A short hall from an open spot (a doorway's far end) through rock to the nearest passage on the main level: a
     * one-wide search that never brushes anything but rock, this maze, or the spot itself; cut two wide where there's
     * rock for it, five tall.
     */
    boolean connect(int sx, int sz) {
        int t = FloorLayout.TILE;
        int[] prev = new int[t * t];
        Arrays.fill(prev, -2);
        ArrayDeque<int[]> q = new ArrayDeque<>();
        q.add(new int[] {sx, sz});
        prev[col(sx, sz)] = -1;
        int[] goal = null;
        int goalNode = -1;
        while (!q.isEmpty() && goal == null) {
            int[] c = q.poll();
            for (int[] d : FOUR) {
                int x = c[0] + d[0], z = c[1] + d[1];
                if (!inTile(x, z)) continue;
                int o = owner[col(x, z)];
                if (o != 0 && main[col(x, z)]) {
                    goal = c;
                    goalNode = o - 1;
                    break;
                }
                if (prev[col(x, z)] != -2 || !passable(x, z, sx, sz)) continue;
                prev[col(x, z)] = col(c[0], c[1]);
                q.add(new int[] {x, z});
            }
        }
        if (goal == null) return false;
        List<int[]> path = new ArrayList<>();
        for (int k = col(goal[0], goal[1]); k >= 0; k = prev[k]) path.add(new int[] {x0 + k % t, z0 + k / t});
        int lastDx = 0, lastDz = 0;
        for (int i = 0; i < path.size(); i++) {
            int[] c = path.get(i);
            if (isOpen(c[0], c[1])) continue;   // the spot itself
            hall(c[0], c[1], goalNode);
            if (i + 1 < path.size()) { lastDx = path.get(i + 1)[0] - c[0]; lastDz = path.get(i + 1)[1] - c[1]; }
            // Two wide: the block to its right, if that's rock with nothing behind it.
            int ox = c[0] + (lastDz != 0 ? 1 : 0), oz = c[1] + (lastDx != 0 ? 1 : 0);
            if (inTile(ox, oz) && owner[col(ox, oz)] == 0 && passable(ox, oz, sx, sz) && neighbourhoodRock(ox, oz, c)) hall(ox, oz, goalNode);
            circuit.add(c);
        }
        attached.add(goalNode);
        return true;
    }

    private boolean isOpen(int x, int z) {
        return ResearchPlan.clear(p.at(x, FLOOR + 1, z)) && owner[col(x, z)] == 0;
    }

    private void hall(int x, int z, int n) {
        p.set(x, FLOOR, z, Kind.FLOOR);
        for (int y = FLOOR + 1; y <= TOP; y++) p.set(x, y, z, Kind.AIR);
        p.set(x, CEIL, z, Kind.ROCK);
        owner[col(x, z)] = n + 1;
        main[col(x, z)] = true;
    }

    /** Rock all round (but for this maze, and the block it widens). */
    private boolean neighbourhoodRock(int x, int z, int[] from) {
        for (int a = -1; a <= 1; a++) for (int b = -1; b <= 1; b++) {
            int bx = x + a, bz = z + b;
            if (bx == from[0] && bz == from[1]) continue;
            if (!inTile(bx, bz)) return false;
            if (owner[col(bx, bz)] != 0) continue;
            for (int y = FLOOR; y <= CEIL; y++) { Kind k = p.at(bx, y, bz); if (k != Kind.WALL && k != Kind.ROCK) return false; }
        }
        return true;
    }

    /** A block a connecting hall may run through: rock floor to ceiling, and only rock, this maze or the start round it. */
    private boolean passable(int x, int z, int sx, int sz) {
        for (int y = FLOOR; y <= CEIL; y++) if (p.at(x, y, z) != Kind.WALL) return false;
        for (int a = -1; a <= 1; a++) for (int b = -1; b <= 1; b++) {
            int bx = x + a, bz = z + b;
            if (Math.abs(bx - sx) <= 1 && Math.abs(bz - sz) <= 1) continue;
            if (!inTile(bx, bz)) return false;
            if (owner[col(bx, bz)] != 0) continue;
            for (int y = FLOOR + 1; y <= TOP; y++) if (p.at(bx, y, bz) != Kind.WALL) return false;
        }
        return true;
    }

    /**
     * A docked wing's ways in: its built extent found, then halls dug in from the rock beside it on two or three of its
     * sides (never into a cell), each joined to the maze. Security's first is its checkpoint.
     */
    private void wingWays() {
        int t = FloorLayout.TILE;
        int ax = Integer.MAX_VALUE, az = Integer.MAX_VALUE, bx = Integer.MIN_VALUE, bz = Integer.MIN_VALUE;
        for (int x = x0; x < x0 + t; x++) for (int z = z0; z < z0 + t; z++) {
            if (owner[col(x, z)] != 0 || p.at(x, FLOOR + 1, z) == Kind.WALL) continue;
            ax = Math.min(ax, x); az = Math.min(az, z); bx = Math.max(bx, x); bz = Math.max(bz, z);
        }
        if (ax > bx) return;
        // Jams 2026-11-02: the Archive and the Office are human rooms the House kept as exhibits, set in an alloy vault.
        boolean exhibit = s.wing() == FloorLayout.Wing.ARCHIVE || s.wing() == FloorLayout.Wing.OFFICE;
        int got = 0;
        for (int side : order()) {
            if (got >= 3) break;
            int len = side % 2 == 0 ? bx - ax + 1 : bz - az + 1;
            for (int k = 0; k < len - 4; k++) {
                int off = len / 2 + (k % 2 == 0 ? k / 2 : -(k / 2 + 1));
                int sx, sz;
                switch (side) {
                    case 0 -> { sx = ax + off; sz = az - 1; }
                    case 2 -> { sx = ax + off; sz = bz + 1; }
                    case 1 -> { sx = bx + 1; sz = az + off; }
                    default -> { sx = ax - 1; sz = az + off; }
                }
                int[] h = p.digFrom(sx, sz, -DX[side], -DZ[side]);
                if (h == null) continue;
                if (!connect(sx, sz)) continue;
                p.wingDoor(h, side, s);
                if (exhibit) threshold(new int[] {sx, sz, h[0], h[1], h[2], h[3]});
                got++;
                break;
            }
        }
        if (exhibit) {
            vault(ax - 1, az - 1, bx + 1, bz + 1);
            if (s.wing() == FloorLayout.Wing.OFFICE) for (int side = 0; side < 4; side++) window(ax - 1, az - 1, bx + 1, bz + 1, side);
        }
    }

    // --- docks, circuits, walls -----------------------------------------------------------------------------

    /** Defender docks let into the end walls of dead ends. */
    private void docks(int want) {
        List<Integer> ends = new ArrayList<>();
        for (int n = 0; n < N * N; n++) if (in[n] && level[n] == 0 && degree(n) == 1 && !gateNodesHere().contains(n)) ends.add(n);
        for (int k = ends.size() - 1; k > 0; k--) { int q = r.nextInt(k + 1); int t = ends.get(k); ends.set(k, ends.get(q)); ends.set(q, t); }
        int made = 0;
        for (int n : ends) {
            if (made >= want) break;
            int way = -1;
            for (int w = 0; w < 4; w++) if (link[n][w] != 0) way = w;
            int back = (way + 2) % 4, x = cx(n % N) + 1, z = cz(n / N) + 1;
            int wx = x + DX[back] * 2, wz = z + DZ[back] * 2;
            boolean room = true;
            for (int d = 0; d <= 2 && room; d++) for (int a = -1; a <= 1 && room; a++) {
                int bx = wx + DX[back] * d + (way % 2 == 0 ? a : 0), bz = wz + DZ[back] * d + (way % 2 == 1 ? a : 0);
                room = inTile(bx, bz) && owner[col(bx, bz)] == 0;
                for (int y = FLOOR; y <= CEIL && room; y++) room = p.at(bx, y, bz) == Kind.WALL;
            }
            if (!room) continue;
            p.dockAt(wx, wz, way, "dept_" + s.department().name().toLowerCase());
            for (int d = 0; d <= 1; d++) for (int a = -1; a <= 1; a++) {
                int bx = wx + DX[back] * d + (way % 2 == 0 ? a : 0), bz = wz + DZ[back] * d + (way % 2 == 1 ? a : 0);
                owner[col(bx, bz)] = n + 1;
                main[col(bx, bz)] = true;
            }
            made++;
        }
    }

    /** Rune circuits from every way in back along the passages to the gate nearest the Core. */
    private void circuits() {
        List<Integer> home = new ArrayList<>();
        for (int[] g : gates) if (ring(g[1]) || !anyRing()) home.add(g[0]);
        if (home.isEmpty()) return;
        int[] d = distances(home);
        for (int start : attached) {
            int n = start;
            for (int guard = 0; guard < N * N && d[n] != Integer.MAX_VALUE && d[n] > 0; guard++) {
                int next = -1, way = -1;
                for (int w = 0; w < 4; w++) {
                    if (link[n][w] == 0 || drop[n][w]) continue;
                    int m = node(n % N + DX[w], n / N + DZ[w]);
                    if (d[m] == d[n] - 1) { next = m; way = w; break; }
                }
                if (next < 0) break;
                line(n, way);
                n = next;
            }
            if (d[n] == 0) for (int[] g : gates) if (g[0] == n) line(n, g[1]);
        }
        for (int[] c : circuit) p.glowAt(c[0], c[1], Kind.GLOW_INLAY);
    }

    private boolean anyRing() {
        for (int[] g : gates) if (ring(g[1])) return true;
        return false;
    }

    /** The circuit down the middle of node n and out of it that way (to the next node, or out to the tile edge). */
    private void line(int n, int way) {
        if (level[n] != 0) return;
        int x = cx(n % N) + 1, z = cz(n / N) + 1;
        for (int k = 0; k <= PITCH; k++) {
            int bx = x + DX[way] * k, bz = z + DZ[way] * k;
            if (!inTile(bx, bz) || owner[col(bx, bz)] == 0 || !main[col(bx, bz)]) break;
            p.glowAt(bx, bz, Kind.GLOW_INLAY);
        }
    }

    /** Raw rock round the unlined passages (where the lining stops), alloy round the lined. */
    private void walls() {
        int t = FloorLayout.TILE;
        for (int x = x0; x < x0 + t; x++) for (int z = z0; z < z0 + t; z++) {
            int o = owner[col(x, z)];
            if (o == 0 || lined[o - 1]) continue;
            for (int[] d : FOUR) {
                int bx = x + d[0], bz = z + d[1];
                // Only solid rock goes raw: a wall with a room behind it keeps its lining on the room's side.
                for (int y = DEEP; y <= CEIL + 1; y++) {
                    if (p.at(bx, y, bz) != Kind.WALL) continue;
                    Kind behind = p.at(bx + d[0], y, bz + d[1]);
                    if (behind == Kind.WALL || behind == Kind.ROCK || behind == Kind.VOID) p.set(bx, y, bz, Kind.ROCK);
                }
            }
        }
    }

    /** The passages round a node a room opens onto are lined (main level only). */
    private void lineRound(int n) {
        for (int a = -1; a <= 1; a++) for (int b = -1; b <= 1; b++) {
            int i = n % N + a, j = n / N + b;
            if (i < 0 || j < 0 || i >= N || j >= N) continue;
            int q = node(i, j);
            if (in[q] && level[q] == 0) lined[q] = true;
        }
    }

    /** A room's doorway seen from the maze: trim down both jambs and a lamp in the rock just outside. */
    private void threshold(int[] port) {
        int ax0 = port[2], az0 = port[3], ax1 = port[4], az1 = port[5];
        boolean alongZ = ax1 - ax0 <= az1 - az0;   // the opening's long axis
        for (int y = FLOOR + 1; y <= FLOOR + 4; y++) {
            if (alongZ) for (int z = az0; z <= az1; z++) { jamb(ax0 - 1, y, z); jamb(ax1 + 1, y, z); }
            else for (int x = ax0; x <= ax1; x++) { jamb(x, y, az0 - 1); jamb(x, y, az1 + 1); }
        }
        int lx = port[0], lz = port[1];
        if (p.at(lx, CEIL, lz) == Kind.ROCK || p.at(lx, CEIL, lz) == Kind.CEILING) p.set(lx, CEIL, lz, Kind.LIGHT);
    }

    private void jamb(int x, int y, int z) {
        if (p.at(x, y, z) == Kind.WALL || p.at(x, y, z) == Kind.ROCK) p.set(x, y, z, Kind.TRIM);
    }

    /**
     * The vault round an exhibit: its rock shell (the ring ax..bx, az..bz, a block out from the room) turned to alloy that
     * stays lined, trim pillars at its corners and a trim band along its top.
     */
    private void vault(int ax, int az, int bx, int bz) {
        for (int x = ax; x <= bx; x++) for (int z = az; z <= bz; z++) {
            if (!inTile(x, z) || !(x == ax || x == bx || z == az || z == bz)) continue;
            boolean corner = (x == ax || x == bx) && (z == az || z == bz);
            for (int y = FLOOR; y <= CEIL + 1; y++) {
                if (p.at(x, y, z) != Kind.WALL) continue;
                p.set(x, y, z, corner || y == CEIL ? Kind.TRIM : Kind.VAULT);
            }
        }
    }

    /**
     * One viewing window on {@code side} of an exhibit's vault (shell box ax..bx, az..bz) where a passage runs along it:
     * three wide, two high, glass through the vault and the room's own wall.
     */
    private void window(int ax, int az, int bx, int bz, int side) {
        int len = side % 2 == 0 ? bx - ax : bz - az;
        int run = 0;
        for (int k = 2; k < len - 1; k++) {
            int x = side == 1 ? bx : side == 3 ? ax : ax + k, z = side == 0 ? az : side == 2 ? bz : az + k;
            int ox = DX[side], oz = DZ[side];   // outward
            boolean ok = inTile(x + ox, z + oz) && inTile(x - 2 * ox, z - 2 * oz);
            for (int y = FLOOR + 2; y <= FLOOR + 3 && ok; y++) {
                ok = ResearchPlan.clear(p.at(x + ox, y, z + oz)) && p.at(x + ox, y, z + oz) != Kind.HOUSE_SIGN
                        && p.at(x, y, z) == Kind.VAULT && wallish(p.at(x - ox, y, z - oz)) && ResearchPlan.clear(p.at(x - 2 * ox, y, z - 2 * oz));
            }
            run = ok ? run + 1 : 0;
            if (run == 3) {
                for (int b = 0; b < 3; b++) {
                    int wx = side % 2 == 0 ? x - b : x, wz = side % 2 == 0 ? z : z - b;
                    for (int y = FLOOR + 2; y <= FLOOR + 3; y++) { p.set(wx, y, wz, Kind.GLASS); p.set(wx - ox, y, wz - oz, Kind.GLASS); }
                }
                return;
            }
        }
    }

    private static boolean wallish(Kind k) {
        return k == Kind.WALL || k == Kind.PANEL || k == Kind.BOOKSHELF || k == Kind.VAULT;
    }

    /**
     * Whatever parts of the maze the growth left apart (a gate hemmed in by rooms, a stretch of rock no gate reached) are
     * dug through to the biggest part, each by the shortest hall through solid rock that keeps clear of the rooms.
     */
    private void knitAcross() {
        int[] comp = new int[N * N];
        java.util.Arrays.fill(comp, -1);
        int[] size = new int[N * N];
        for (int n = 0; n < N * N; n++) {
            if (!in[n] || comp[n] >= 0) continue;
            ArrayDeque<Integer> q = new ArrayDeque<>();
            q.add(n);
            comp[n] = n;
            while (!q.isEmpty()) {
                int c = q.poll();
                size[n]++;
                for (int way = 0; way < 4; way++) {
                    if (link[c][way] == 0) continue;
                    int m = node(c % N + DX[way], c / N + DZ[way]);
                    if (comp[m] < 0) { comp[m] = n; q.add(m); }
                }
            }
        }
        int big = -1;
        for (int n = 0; n < N * N; n++) if (comp[n] == n && (big < 0 || size[n] > size[big])) big = n;
        if (big < 0) return;
        int t = FloorLayout.TILE;
        for (int c = 0; c < N * N; c++) {
            if (comp[c] != c || c == big) continue;
            final int from = c;
            // Out from every main-level cell of this part, through rock, to a cell beside the main part.
            int[] prev = new int[t * t];
            Arrays.fill(prev, -2);
            ArrayDeque<int[]> q = new ArrayDeque<>();
            for (int x = x0; x < x0 + t; x++) for (int z = z0; z < z0 + t; z++) {
                int o = owner[col(x, z)];
                if (o != 0 && main[col(x, z)] && comp[o - 1] == from) { prev[col(x, z)] = -1; q.add(new int[] {x, z}); }
            }
            int[] goal = null;
            int goalNode = -1;
            while (!q.isEmpty() && goal == null) {
                int[] cell = q.poll();
                for (int[] d : FOUR) {
                    int x = cell[0] + d[0], z = cell[1] + d[1];
                    if (!inTile(x, z) || prev[col(x, z)] != -2) continue;
                    int o = owner[col(x, z)];
                    if (o != 0 && main[col(x, z)] && comp[o - 1] == big) { goal = cell; goalNode = o - 1; break; }
                    if (!passable(x, z, Integer.MIN_VALUE / 2, Integer.MIN_VALUE / 2)) continue;
                    prev[col(x, z)] = col(cell[0], cell[1]);
                    q.add(new int[] {x, z});
                }
            }
            if (goal == null) {
                // Walled in for good: with no gate of its own nobody could ever reach it, so it's filled in again.
                boolean gated = false;
                for (int[] g : gates) gated |= comp[g[0]] == from;
                if (!gated) fill(comp, from);
                continue;
            }
            for (int k = col(goal[0], goal[1]); k >= 0 && prev[k] != -1; k = prev[k]) {
                int x = x0 + k % t, z = z0 + k / t;
                hall(x, z, goalNode);
                circuit.add(new int[] {x, z});
            }
            for (int n = 0; n < N * N; n++) if (comp[n] == from) comp[n] = big;
            size[big] += size[from];
        }
    }

    /** Puts the rock back where component {@code which} of the maze was carved. */
    private void fill(int[] comp, int which) {
        int t = FloorLayout.TILE;
        for (int x = x0; x < x0 + t; x++) for (int z = z0; z < z0 + t; z++) {
            int o = owner[col(x, z)];
            if (o == 0 || comp[o - 1] != which) continue;
            for (int y = DEEP - 1; y <= CEIL + 2; y++) p.set(x, y, z, Kind.WALL);
            owner[col(x, z)] = 0;
            main[col(x, z)] = false;
        }
        for (int n = 0; n < N * N; n++) if (comp[n] == which) {
            in[n] = false;
            lined[n] = false;
            for (int way = 0; way < 4; way++) {
                if (link[n][way] == 0) continue;
                int i = n % N + DX[way], j = n / N + DZ[way];
                if (i >= 0 && j >= 0 && i < N && j < N) link[node(i, j)][(way + 2) % 4] = 0;
                link[n][way] = 0;
            }
        }
    }
}
