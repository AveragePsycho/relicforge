package com.jams.relicforge.core.backrooms;

import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.random.Seeds;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Level 0: endless yellow halls, {@link #FLOORS} storeys deep, built as a pure function of the world
 * seed and a block position. Any chunk can be generated on its own, in any order, on any thread,
 * and still meet its neighbours exactly.
 *
 * <p><b>Floor plan.</b> Each floor is a grid of cells, {@link #CELL} blocks on average but anywhere
 * from {@link #MIN_CELL} to {@link #MAX_CELL}: each region cuts its own column and row widths, so
 * the grid never reads as a grid. A cell's west and north edges are wall lines (one block thick);
 * every edge is {@link Edge#WALL}, {@link Edge#DOOR} (a gap) or {@link Edge#OPEN}. Cells are grouped
 * into {@link #REGION}-cell regions; inside one, a random spanning tree opens enough edges to reach
 * every cell, then the region's {@link Mood} opens more. Each region border run has at least one
 * door, seeded by the border so both sides agree. So every floor is connected end to end.
 *
 * <p><b>Strangeness.</b> Each floor of each region has its own mood and wallpaper. Walls hold office
 * doors that won't open (and, rarely, one that does: the way out). Holes in the carpet drop you a
 * floor; some cells have a ceiling a block too low. And each region may make room for a
 * {@link Piece}: impossible architecture, some of it with {@link Piece.Fold folds} that move you
 * without anything in view changing.
 */
public final class BackroomsLayout implements LevelPlan {
    /** Average blocks per cell, wall line included, and the narrowest and widest a cell gets. */
    public static final int CELL = 6, MIN_CELL = 4, MAX_CELL = 9;
    /** Cells per region side. */
    public static final int REGION = 10;
    /** Blocks per region side. */
    public static final int SPAN = CELL * REGION;
    /** Storeys, blocks per storey (carpet, four of air, ceiling) and the dimension's height. */
    public static final int FLOORS = 8, STOREY = 6, HEIGHT = 64;

    public static int base(int floor) {
        return floor * STOREY;
    }

    public static int floorOf(int y) {
        return Math.max(0, Math.min(FLOORS - 1, Math.floorDiv(y, STOREY)));
    }

    public enum Edge { WALL, DOOR, OPEN }

    /** A region floor's character: how open it is, how it's lit, how low its ceilings hang. */
    public enum Mood {
        /** The classic: rooms and corridors, doorways, a few broken lights. */
        HALLS(0.30, 0.25, 0.08, 0.04, 0.03, 24),
        /** Tight, twisting, nearly a maze. */
        MAZE(0.06, 0.05, 0.10, 0.06, 0.08, 12),
        /** Open-plan: walls mostly gone, a field of pillars under humming lights. */
        OPEN(0.85, 0.80, 0.05, 0.03, 0.0, 12),
        /** The lights have died here. Halls in the dark, a few flickering. */
        DARK(0.25, 0.20, 0.80, 0.12, 0.05, 8),
        /** Ceilings a block too low, close walls. */
        CRAMPED(0.15, 0.10, 0.12, 0.08, 0.85, 8);

        public final double braid, open, dead, flicker, low;
        final int weight;

        Mood(double braid, double open, double dead, double flicker, double low, int weight) {
            this.braid = braid;
            this.open = open;
            this.dead = dead;
            this.flicker = flicker;
            this.low = low;
            this.weight = weight;
        }
    }

    /** A cell's shape inside its walls (generation step 1): see {@link Sampler#shape}. */
    static final int SHAPE_NONE = 0, SHAPE_STUB = 1, SHAPE_CORNER = 2, SHAPE_NICHES = 3, SHAPE_PILLARS = 4, SHAPE_BOX = 5;

    /** Which wall fitting hangs where one does ({@link Sampler#decor}): whiteboards in the open-plan offices, more prints in the halls. */
    static int hungPart(Mood mood, double roll) {
        int[] parts = {Tile.OFF_CLOCK, Tile.OFF_POSTER, Tile.OFF_PRINT, Tile.OFF_CORK, Tile.OFF_WHITEBOARD, Tile.OFF_PLAN, Tile.OFF_ALARM,
                Tile.OFF_EXTINGUISHER, Tile.OFF_THERMOSTAT};
        int[] w = mood == Mood.OPEN ? new int[] {8, 14, 10, 14, 18, 8, 6, 6, 8} : new int[] {10, 18, 16, 14, 6, 8, 7, 5, 8};
        int total = 0;
        for (int v : w) total += v;
        int at = (int) (roll * total);
        for (int i = 0; i < parts.length; i++) {
            at -= w[i];
            if (at < 0) return parts[i];
        }
        return parts[parts.length - 1];
    }

    /** How a cell is furnished (generation step 2): see {@link Sampler#furnishing}. Runs stand along a wall, islands in the middle. */
    static final int FURN_NONE = 0, RUN_FILING = 1, RUN_VENDING = 2, RUN_COOLER = 3, RUN_COPIER = 4, RUN_WAITING = 5, RUN_STORAGE = 6,
            RUN_COATS = 7, RUN_DESKS = 8, ISLAND_CIRCLE = 20, ISLAND_DESKS = 21, ISLAND_CHAIR = 22, ISLAND_FERN = 23, ISLAND_BOXES = 24;
    private static final int[] WALL_RUNS = {RUN_FILING, RUN_FILING, RUN_VENDING, RUN_COOLER, RUN_COPIER, RUN_WAITING, RUN_STORAGE, RUN_STORAGE,
            RUN_COATS, RUN_DESKS, RUN_DESKS};

    /** What stands in a block column between floor and ceiling. */
    public enum Solid { AIR, WALL, PILLAR }

    /** Ceiling light over a column. */
    public enum Light { NONE, ON, FLICKER, DEAD }

    /** A door set in a wall: one that won't open, the way out, or a way into another level (rf150). */
    public enum Door { NONE, FAKE, EXIT, PASSAGE }

    /**
     * One block column of one floor. {@code lintel}: a doorway column whose top block is wall.
     * {@code reserved}: a piece draws this column. {@code hole}: the carpet is gone (a drop to the floor
     * below). {@code low}: the ceiling hangs a block lower. {@code doorFacing}: which way a door faces (a {@link Tile} direction).
     */
    public record Column(Solid solid, boolean lintel, Light light, Mood mood, Door door, int doorFacing,
                         boolean hole, boolean low, int pattern, boolean reserved) {}

    private final long worldSeed, seed;
    private final Map<Long, Placed[]> placements = new ConcurrentHashMap<>();
    /** Which regions hold a copy of somewhere a player spends time (rf151); the game side sets it. */
    private volatile Mimics mimics = Mimics.NONE;

    public void mimics(Mimics m) {
        mimics = m == null ? Mimics.NONE : m;
    }

    /** Forgets a region's pieces at an epoch (a copy was just put there, before anything was drawn). */
    public void forget(int rx, int rz, int epoch) {
        placements.remove(Seeds.combine(Seeds.combine(rx, rz), epoch));
    }

    /** Mixed into a region's seeds once it has shuffled ({@link Epochs}); epoch 0 is the original draw. */
    private static final long EPOCH_SALT = 0x5EED_E90C_0000L;

    public BackroomsLayout(long worldSeed) {
        this.worldSeed = worldSeed;
        this.seed = Seeds.combine(worldSeed, Seeds.ofString("relicforge:backrooms/level0"));
    }

    /** The world seed this layout was built from. */
    public long worldSeed() {
        return worldSeed;
    }

    @Override
    public String id() {
        return "lobby";
    }

    @Override
    public int height() {
        return HEIGHT;
    }

    @Override
    public int span() {
        return SPAN;
    }

    /** The seed a region's insides are drawn from at an epoch. */
    private long eseed(int epoch) {
        return epoch == 0 ? seed : Seeds.combine(seed, EPOCH_SALT + epoch);
    }

    private long regionSeed(int rx, int rz, int epoch, int floor, String what) {
        return new SeededRandom(Seeds.combine(eseed(epoch), Seeds.combine(Seeds.combine(rx, rz), floor))).fork(what).nextLong();
    }

    private long regionSeed(int rx, int rz, int floor, String what) {
        return regionSeed(rx, rz, 0, floor, what);
    }

    /** A region floor's mood as first drawn (what its borders are built from). */
    public Mood mood(int rx, int rz, int floor) {
        return mood(rx, rz, 0, floor);
    }

    public Mood mood(int rx, int rz, int epoch, int floor) {
        if (!Epochs.modern(epoch))
            return new SeededRandom(regionSeed(rx, rz, epoch, floor, "mood")).pickWeighted(Arrays.asList(Mood.values()), m -> m.weight);
        // Generation G6: the zone a region sits in leans its mood (dark districts, open-plan ones, tight warrens).
        double dark = zone(rx, rz, 61), open = zone(rx, rz, 62);
        return new SeededRandom(regionSeed(rx, rz, epoch, floor, "mood")).pickWeighted(Arrays.asList(Mood.values()), m -> {
            double lean = switch (m) {
                case DARK -> lean(dark);
                case OPEN -> lean(open);
                case MAZE, CRAMPED -> lean(1 - open);
                default -> 1;
            };
            return (int) Math.round(m.weight * lean * 10);
        });
    }

    /**
     * Generation G6: zones across the Lobby. A slow field over region coordinates (about {@link #ZONE} regions from one
     * zone to the next), 0 to 1, the same at every epoch and on every floor, so a district keeps its character as its
     * regions shuffle and walking a long way takes you somewhere different. Static, so region-local.
     */
    double zone(int rx, int rz, int salt) {
        return smooth(0, rx, rz, -1, ZONE, salt);
    }

    public static final int ZONE = 5;

    /** How hard a zone at {@code z} (0 to 1) leans its kind of mood: a tenth as likely at 0, six times at 1. */
    private static double lean(double z) {
        return 0.1 + 6 * z * z * z;
    }

    /** Wallpaper pattern (0 to 2) for a region floor. */
    public int pattern(int rx, int rz, int epoch, int floor) {
        return new SeededRandom(regionSeed(rx, rz, epoch, floor, "pattern")).nextInt(3);
    }

    /**
     * Where a region's wall lines fall along one axis: {@link #REGION} + 1 offsets from 0 to
     * {@link #SPAN}, every gap between {@link #MIN_CELL} and {@link #MAX_CELL}. Shared by every region
     * in that region column (or row) and every floor, so lines meet across borders and pieces that
     * span floors fit the cells on all of them.
     */
    int[] cuts(boolean xAxis, int r) {
        SeededRandom rand = new SeededRandom(Seeds.combine(seed, Seeds.combine(r, xAxis ? 3 : 4))).fork("cuts");
        int[] w = new int[REGION];
        Arrays.fill(w, CELL);
        for (int k = 0; k < REGION * 6; k++) {
            int i = rand.nextInt(REGION), j = rand.nextInt(REGION);
            if (i != j && w[i] > MIN_CELL && w[j] < MAX_CELL) { w[i]--; w[j]++; }
        }
        int[] at = new int[REGION + 1];
        for (int i = 0; i < REGION; i++) at[i + 1] = at[i] + w[i];
        return at;
    }

    // ---- set pieces -------------------------------------------------------------------------

    /** A piece placed in a region: its cell rectangle (end exclusive, region-local), floors and context. */
    public record Placed(Piece piece, int floor, int cx0, int cz0, int cx1, int cz1, Piece.Ctx ctx, List<Piece.Fold> folds) {
        public boolean covers(int f) {
            return f >= floor && f < floor + piece.span();
        }

        boolean inRect(int lx, int lz) {
            return lx >= cx0 && lx < cx1 && lz >= cz0 && lz < cz1;
        }
    }

    /** The piece on each floor of a region as first drawn, or null. A piece spanning floors fills every one of them. */
    public Placed[] placements(int rx, int rz) {
        return placements(rx, rz, 0);
    }

    public Placed[] placements(int rx, int rz, int epoch) {
        long key = Seeds.combine(Seeds.combine(rx, rz), epoch);
        Placed[] p = placements.get(key);
        if (p != null) return p;
        if (placements.size() > 4096) placements.clear();
        p = place(rx, rz, epoch);
        placements.put(key, p);
        return p;
    }

    private Placed[] place(int rx, int rz, int epoch) {
        Placed[] out = new Placed[FLOORS];
        SeededRandom r = new SeededRandom(regionSeed(rx, rz, epoch, 0, "pieces"));
        int[] cx = cuts(true, rx), cz = cuts(false, rz);
        // A copy of somewhere a player spends time, if the region holds one at this epoch (rf151): it takes the
        // place of the tall piece.
        boolean mimic = false;
        Mimic m = mimics.at(rx, rz, epoch);
        if (m != null) {
            SeededRandom rm = new SeededRandom(regionSeed(rx, rz, epoch, 0, "mimic"));
            Mimic made = m.wrong(rm.nextLong()).opened().sealed();
            Piece pc = new com.jams.relicforge.core.backrooms.pieces.MimicRoom(made);
            if (pc.span() <= FLOORS) {
                int floor = rm.nextInt(FLOORS - pc.span() + 1);
                int dealt = mimics.floor(rx, rz, epoch);
                if (dealt >= 0) floor = Math.min(dealt, FLOORS - pc.span()); // secrets step 2: on the watcher's storey
                Placed pl = fit(pc, rx, rz, epoch, floor, cx, cz, rm.fork("fit"));
                if (pl != null) {
                    for (int f = floor; f < floor + pc.span(); f++) out[f] = pl;
                    mimic = true;
                }
            }
        }
        // A Department Head's lair (Backrooms bosses, step 1), if the region holds one at this epoch: it takes the
        // tall piece's place too.
        boolean lair = false;
        if (!mimic && lair(rx, rz, epoch)) {
            SeededRandom rl = new SeededRandom(regionSeed(rx, rz, epoch, 0, "lair"));
            Piece pc = new com.jams.relicforge.core.backrooms.pieces.UnfinishedRoom();
            int dealt = mimics.floor(rx, rz, epoch);
            for (int tries = 0; tries < 4 && !lair; tries++) {
                int floor = rl.nextInt(FLOORS - pc.span() + 1);
                // secrets step 2: a dealt lair tries the watcher's storey first (the storey under it if it's the top)
                if (tries == 0 && dealt >= 0) floor = Math.min(dealt, FLOORS - pc.span());
                Placed pl = fit(pc, rx, rz, epoch, floor, cx, cz, rl.fork("fit" + tries));
                if (pl != null) {
                    for (int f = floor; f < floor + pc.span(); f++) out[f] = pl;
                    lair = true;
                }
            }
        }
        // One tall piece at most, then a chance of a one-floor piece on each floor left.
        if (r.chance(0.5) && !mimic && !lair) {
            List<Piece> tall = Pieces.rolled(epoch).stream().filter(pc -> pc.span() > 1).toList();
            int f0 = r.nextInt(FLOORS);
            Piece pc = r.pickWeighted(tall, x -> (int) Math.round(100 * x.weight(mood(rx, rz, epoch, f0))));
            if (pc != null && pc.span() <= FLOORS) {
                int floor = r.nextInt(FLOORS - pc.span() + 1);
                Placed pl = fit(pc, rx, rz, epoch, floor, cx, cz, r.fork("tall"));
                if (pl != null) for (int f = floor; f < floor + pc.span(); f++) out[f] = pl;
            }
        }
        List<Piece> single = Pieces.rolled(epoch).stream().filter(pc -> pc.span() == 1).toList();
        for (int f = 0; f < FLOORS; f++) {
            if (out[f] != null) continue;
            SeededRandom rf = r.fork("floor" + f);
            if (!rf.chance(0.26)) continue;
            Mood mood = mood(rx, rz, epoch, f);
            Piece pc = rf.pickWeighted(single, x -> (int) Math.round(100 * x.weight(mood)));
            if (pc != null) out[f] = fit(pc, rx, rz, epoch, f, cx, cz, rf);
        }
        return out;
    }

    /** Regions are grouped LAIR_GROUP by LAIR_GROUP; one region of each group can hold a lair. */
    public static final int LAIR_GROUP = 4;
    /** The chance that group's region holds its lair at a given epoch (it comes and goes as the region shuffles). */
    public static final double LAIR_OPEN = 0.6;

    /**
     * Whether a region holds a Department Head's lair (the Unfinished Room) at an epoch: one region in each 4 by 4
     * group of regions (288 blocks a side) is the group's, and it is open at 60% of its epochs. So lairs stay at least
     * a region apart and rare, and after a kill the room shuffles away and may come back as a fresh lair later.
     */
    public boolean lair(int rx, int rz, int epoch) {
        if (mimics.lair(rx, rz, epoch)) return true; // secrets step 2: dealt to someone in sight
        int gx = Math.floorDiv(rx, LAIR_GROUP), gz = Math.floorDiv(rz, LAIR_GROUP);
        SeededRandom g = new SeededRandom(Seeds.combine(Seeds.combine(seed, Seeds.ofString("lair")), Seeds.combine(gx, gz)));
        int pick = g.nextInt(LAIR_GROUP * LAIR_GROUP);
        if (rx != gx * LAIR_GROUP + pick % LAIR_GROUP || rz != gz * LAIR_GROUP + pick / LAIR_GROUP) return false;
        return new SeededRandom(regionSeed(rx, rz, epoch, 0, "lair_open")).chance(LAIR_OPEN);
    }

    /** The Unfinished Room's interior, carpet to ceiling, when the region holds it. */
    @Override
    public int[] lairArena(int rx, int rz, int epoch) {
        if (!lair(rx, rz, epoch)) return null;
        for (Placed p : placements(rx, rz, epoch)) {
            if (p == null || !(p.piece() instanceof com.jams.relicforge.core.backrooms.pieces.UnfinishedRoom)) continue;
            Piece.Ctx c = p.ctx();
            return new int[] {c.ix0, c.base(0), c.iz0, c.ix1, c.top(), c.iz1};
        }
        return null;
    }

    /** Grows a cell rectangle from a random corner until the piece fits, keeping a cell clear of the region's edge. */
    private Placed fit(Piece pc, int rx, int rz, int epoch, int floor, int[] cx, int[] cz, SeededRandom r) {
        for (int attempt = 0; attempt < (pc instanceof com.jams.relicforge.core.backrooms.pieces.MimicRoom ? 30 : 6); attempt++) {
            int x0 = r.nextInt(1, REGION / 2), z0 = r.nextInt(1, REGION / 2);
            int x1 = grow(cx, x0, pc.minWidth(), pc.maxWidth());
            int z1 = grow(cz, z0, pc.minDepth(), pc.maxDepth());
            if (x1 < 0 || z1 < 0) continue;
            int ox = rx * SPAN, oz = rz * SPAN;
            int[] colX = new int[x1 - x0], rowZ = new int[z1 - z0];
            for (int i = 0; i < colX.length; i++) colX[i] = ox + cx[x0 + i] + 1;
            for (int i = 0; i < rowZ.length; i++) rowZ[i] = oz + cz[z0 + i] + 1;
            Piece.Ctx ctx = new Piece.Ctx(r.nextLong(), mood(rx, rz, epoch, floor), pattern(rx, rz, epoch, floor), floor, pc.span(),
                    ox + cx[x0], oz + cz[z0], ox + cx[x1], oz + cz[z1], colX, rowZ, pc.entrances());
            List<Piece.Fold> folds = new ArrayList<>();
            pc.folds(ctx, folds);
            return new Placed(pc, floor, x0, z0, x1, z1, ctx, List.copyOf(folds));
        }
        return null;
    }

    /** The first end cell (exclusive) whose interior fits {@code min}, or -1 if it can't fit within bounds. */
    private static int grow(int[] cuts, int start, int min, int max) {
        for (int end = start + 1; end <= REGION - 1; end++) {
            int interior = cuts[end] - cuts[start] - 1;
            if (interior > max) return -1;
            if (interior >= min) return end;
        }
        return -1;
    }

    // ---- the maze -------------------------------------------------------------------------

    /** The edges inside one region floor. Index {@code cx + cz * REGION} with region-local cells. */
    /** {@code hall}: a great hall's cell rectangle (region-local, end exclusive), or null (generation step 3). */
    record Region(Mood mood, int pattern, Edge[] west, Edge[] north, Placed piece, int epoch, int[] hall) {
        boolean inHall(int lx, int lz) {
            return hall != null && lx >= hall[0] && lx < hall[2] && lz >= hall[1] && lz < hall[3];
        }
    }

    Region region(int rx, int rz, int epoch, int floor) {
        Mood mood = mood(rx, rz, epoch, floor);
        Placed piece = placements(rx, rz, epoch)[floor];
        SeededRandom r = new SeededRandom(regionSeed(rx, rz, epoch, floor, "edges"));
        int n = REGION * REGION;
        Edge[] west = new Edge[n], north = new Edge[n];
        Arrays.fill(west, Edge.WALL);
        Arrays.fill(north, Edge.WALL);
        int[] parent = new int[n];
        for (int i = 0; i < n; i++) parent[i] = i;

        // A piece's rectangle counts as one room, joined to the cells outside its doorways.
        int rect = -1;
        if (piece != null) {
            for (int i = 0; i < n; i++) {
                if (!piece.inRect(i % REGION, i / REGION)) continue;
                if (rect < 0) rect = i; else parent[find(parent, i)] = find(parent, rect);
            }
            for (Piece.Entrance e : piece.piece().entrances()) {
                if (!piece.covers(floor) || e.floor() != floor - piece.floor()) continue;
                int outside = outsideCell(piece, e);
                parent[find(parent, outside)] = find(parent, rect);
            }
        }

        // Randomised Kruskal over the other interior edges: every cell reachable, no loops yet.
        int[] edges = new int[2 * n];
        int count = 0;
        for (int i = 0; i < n; i++) {
            int lx = i % REGION, lz = i / REGION;
            boolean here = piece != null && piece.inRect(lx, lz);
            if (lx > 0 && !here && !(piece != null && piece.inRect(lx - 1, lz))) edges[count++] = i * 2;
            if (lz > 0 && !here && !(piece != null && piece.inRect(lx, lz - 1))) edges[count++] = i * 2 + 1;
        }
        for (int i = count - 1; i > 0; i--) {
            int j = r.nextInt(i + 1);
            int t = edges[i]; edges[i] = edges[j]; edges[j] = t;
        }
        for (int k = 0; k < count; k++) {
            int cell = edges[k] >> 1;
            boolean isWest = (edges[k] & 1) == 0;
            int other = isWest ? cell - 1 : cell - REGION;
            int a = find(parent, cell), b = find(parent, other);
            boolean tree = a != b;
            if (tree) parent[a] = b;
            if (tree || r.chance(mood.braid)) {
                Edge e = r.chance(mood.open) ? Edge.OPEN : Edge.DOOR;
                if (isWest) west[cell] = e; else north[cell] = e;
            }
        }

        // Big rooms: a rectangle of cells with every wall inside it gone (clear of any piece).
        int rooms = mood == Mood.MAZE || mood == Mood.CRAMPED ? 0 : r.nextInt(0, mood == Mood.OPEN ? 1 : 3);
        for (int k = 0; k < rooms; k++) {
            int w = r.nextInt(2, 5), h = r.nextInt(2, 5);
            int x0 = r.nextInt(REGION - w), z0 = r.nextInt(REGION - h);
            if (piece != null && x0 <= piece.cx1() && x0 + w >= piece.cx0() && z0 <= piece.cz1() && z0 + h >= piece.cz0()) continue;
            for (int z = z0; z < z0 + h; z++) {
                for (int x = x0; x < x0 + w; x++) {
                    if (x > x0) west[x + z * REGION] = Edge.OPEN;
                    if (z > z0) north[x + z * REGION] = Edge.OPEN;
                }
            }
        }
        int[] hall = rooms(rx, rz, epoch, floor, mood, piece, west, north);
        return new Region(mood, pattern(rx, rz, epoch, floor), west, north, piece, epoch, hall);
    }

    /**
     * Generation step 3 (2026-10-25): rooms that aren't rectangles, and now and then a great hall or a corridor the length
     * of the region. All of it only opens edges (never closes one), so every floor stays connected; none of it touches a
     * set piece. Drawn from its own seed, so the edges above are drawn exactly as before. Returns the hall, or null.
     */
    private int[] rooms(int rx, int rz, int epoch, int floor, Mood mood, Placed piece, Edge[] west, Edge[] north) {
        SeededRandom r = new SeededRandom(regionSeed(rx, rz, epoch, floor, "rooms2"));
        boolean tight = mood == Mood.MAZE || mood == Mood.CRAMPED;
        // Odd rooms: a few cells joined in a crooked line, an L, a T, a snake.
        int odd = tight ? r.nextInt(0, 2) : r.nextInt(1, 4);
        for (int k = 0; k < odd; k++) {
            int x = r.nextInt(REGION), z = r.nextInt(REGION), steps = r.nextInt(2, 6);
            for (int s = 0; s < steps; s++) {
                int d = r.nextInt(4);
                int nx = x + (d == 1 ? 1 : d == 3 ? -1 : 0), nz = z + (d == 2 ? 1 : d == 0 ? -1 : 0);
                if (nx < 0 || nz < 0 || nx >= REGION || nz >= REGION) continue;
                if (piece != null && (piece.inRect(x, z) || piece.inRect(nx, nz))) break;
                open(west, north, x, z, nx, nz);
                x = nx;
                z = nz;
            }
        }
        // A corridor straight through the region along its narrowest row (or column) of cells. Jams 2026-10-26 (the new
        // generation): far more of them, and in a stretched district (a zone) they run the same way region after region
        // (the narrowest row is shared along a row of regions, so they line up), corridors that go on and on.
        boolean modern = Epochs.modern(epoch);
        double stretch = modern ? zone(rx, rz, 64) : 0;
        double corridorOdds = !modern ? (tight ? 0 : 0.1) : 0.15 + 0.7 * stretch * stretch;
        if (r.chance(corridorOdds)) {
            boolean alongX = modern && stretch > 0.45 ? zone(rx, rz, 65) < 0.5 : r.chance(0.5);
            int[] cut = cuts(!alongX, alongX ? rz : rx);
            int row = 1;
            for (int i = 1; i < REGION - 1; i++) if (cut[i + 1] - cut[i] < cut[row + 1] - cut[row]) row = i;
            for (int i = 1; i < REGION; i++) {
                int x = alongX ? i : row, z = alongX ? row : i, px = alongX ? i - 1 : row, pz = alongX ? row : i - 1;
                if (piece != null && (piece.inRect(x, z) || piece.inRect(px, pz))) continue;
                open(west, north, px, pz, x, z);
            }
        }
        // A great hall: a field of pillars under lights that mostly don't work, as far as you can see in the fog.
        double hallOdds = Epochs.modern(epoch) ? (mood == Mood.OPEN ? 0.4 : tight ? 0.05 : 0.2) : mood == Mood.OPEN ? 0.25 : tight ? 0.0 : 0.1;
        if (r.chance(hallOdds)) {
            int w = r.nextInt(3, 6), h = r.nextInt(5, 9);
            if (r.chance(0.5)) { int t = w; w = h; h = t; }
            int x0 = r.nextInt(REGION - w + 1), z0 = r.nextInt(REGION - h + 1);
            boolean clear = piece == null || x0 >= piece.cx1() + 1 || x0 + w + 1 <= piece.cx0() || z0 >= piece.cz1() + 1 || z0 + h + 1 <= piece.cz0();
            if (clear) {
                for (int z = z0; z < z0 + h; z++) {
                    for (int x = x0; x < x0 + w; x++) {
                        if (x > x0) west[x + z * REGION] = Edge.OPEN;
                        if (z > z0) north[x + z * REGION] = Edge.OPEN;
                    }
                }
                return new int[] {x0, z0, x0 + w, z0 + h};
            }
        }
        return null;
    }

    /** Opens the edge between two neighbouring region-local cells. */
    private static void open(Edge[] west, Edge[] north, int ax, int az, int bx, int bz) {
        if (ax == bx) north[ax + Math.max(az, bz) * REGION] = Edge.OPEN;
        else west[Math.max(ax, bx) + az * REGION] = Edge.OPEN;
    }

    /** The region-local cell just outside a piece's doorway. */
    private static int outsideCell(Placed p, Piece.Entrance e) {
        int along = e.side() == Tile.W || e.side() == Tile.E ? p.cz1() - p.cz0() : p.cx1() - p.cx0();
        int row = e.row() < 0 ? along + e.row() : e.row();
        return switch (e.side()) {
            case Tile.W -> (p.cx0() - 1) + (p.cz0() + row) * REGION;
            case Tile.E -> p.cx1() + (p.cz0() + row) * REGION;
            case Tile.N -> (p.cx0() + row) + (p.cz0() - 1) * REGION;
            default -> (p.cx0() + row) + p.cz1() * REGION;
        };
    }

    private static int find(int[] p, int i) {
        while (p[i] != i) { p[i] = p[p[i]]; i = p[i]; }
        return i;
    }

    /**
     * A region's west (or north) border run on one floor: which of its {@link #REGION} edges are doors.
     * At least one; more where either side is open-plan. Seeded by the border alone so both regions agree.
     */
    Edge[] border(int rx, int rz, boolean westBorder, int floor) {
        SeededRandom r = new SeededRandom(regionSeed(rx, rz, floor, westBorder ? "border-west" : "border-north"));
        Mood a = mood(rx, rz, floor), b = westBorder ? mood(rx - 1, rz, floor) : mood(rx, rz - 1, floor);
        double braid = Math.min(a.braid, b.braid);
        Edge[] run = new Edge[REGION];
        for (int i = 0; i < REGION; i++) run[i] = r.chance(braid) ? Edge.DOOR : Edge.WALL;
        run[r.nextInt(REGION)] = Edge.DOOR;
        if (a == Mood.OPEN && b == Mood.OPEN) {
            for (int i = 0; i < REGION; i++) if (r.chance(0.6)) run[i] = Edge.OPEN;
        }
        return run;
    }

    private double hash01(long... parts) {
        return hashE(0, parts);
    }

    /** A stable roll from a region's seed at an epoch. */
    private double hashE(int epoch, long... parts) {
        long h = eseed(epoch);
        for (long p : parts) h = Seeds.combine(h, p);
        return (h >>> 11) * 0x1.0p-53;
    }

    /** Where along an edge with {@code len} open blocks something two wide starts (1 to len - 1). */
    private int along(int epoch, int cx, int cz, int floor, boolean west, int len, int salt) {
        return 1 + (int) Math.floor(hashE(epoch, cx, cz, floor, west ? 1 : 2, salt) * (len - 1));
    }

    // ---- sampling -------------------------------------------------------------------------

    /** A {@link Sampler} for one floor as first drawn; it caches regions, so use one per chunk. Not thread-safe. */
    public Sampler sampler(int floor) {
        return new Sampler(floor, Epochs.NONE);
    }

    /** A {@link Sampler} for one floor with regions at their {@code epochs}. */
    public Sampler sampler(int floor, Epochs epochs) {
        return new Sampler(floor, epochs);
    }

    /** One floor's columns, keeping the few regions they touch. */
    public final class Sampler {
        public final int floor;
        private final Epochs epochs;
        private final Map<Long, Region> regions = new HashMap<>();
        private final Map<Long, Edge[]> borders = new HashMap<>();
        private final Map<Long, int[]> cutsCache = new HashMap<>();
        private Sampler below;

        Sampler(int floor, Epochs epochs) {
            this.floor = floor;
            this.epochs = epochs;
        }

        private Region regionAt(int rx, int rz) {
            return regions.computeIfAbsent(Seeds.combine(rx, rz), k -> region(rx, rz, epochs.epoch(rx, rz), floor));
        }

        /** The epoch of the region holding block (x, z). */
        int epochAt(int x, int z) {
            return regionAt(Math.floorDiv(x, SPAN), Math.floorDiv(z, SPAN)).epoch();
        }

        private Edge[] borderAt(int rx, int rz, boolean w) {
            return borders.computeIfAbsent(Seeds.combine(Seeds.combine(rx, rz), w ? 1 : 2), k -> border(rx, rz, w, floor));
        }

        private int[] cutsAt(boolean xAxis, int r) {
            return cutsCache.computeIfAbsent(Seeds.combine(r, xAxis ? 3 : 4), k -> cuts(xAxis, r));
        }

        /** Block coordinate to {cell, offset inside it, cell width} along one axis. */
        private int[] locate(boolean xAxis, int v) {
            int r = Math.floorDiv(v, SPAN), off = Math.floorMod(v, SPAN);
            int[] at = cutsAt(xAxis, r);
            int i = 0;
            while (at[i + 1] <= off) i++;
            return new int[] {r * REGION + i, off - at[i], at[i + 1] - at[i]};
        }

        /** The west edge of cell (cx, cz), in world cell coordinates. */
        public Edge west(int cx, int cz) {
            int rx = Math.floorDiv(cx, REGION), rz = Math.floorDiv(cz, REGION);
            int lx = Math.floorMod(cx, REGION), lz = Math.floorMod(cz, REGION);
            return lx == 0 ? borderAt(rx, rz, true)[lz] : regionAt(rx, rz).west()[lx + lz * REGION];
        }

        /** The north edge of cell (cx, cz), in world cell coordinates. */
        public Edge north(int cx, int cz) {
            int rx = Math.floorDiv(cx, REGION), rz = Math.floorDiv(cz, REGION);
            int lx = Math.floorMod(cx, REGION), lz = Math.floorMod(cz, REGION);
            return lz == 0 ? borderAt(rx, rz, false)[lx] : regionAt(rx, rz).north()[lx + lz * REGION];
        }

        /** The piece drawing (x, z) on this floor, or null. */
        public Placed pieceAt(int x, int z) {
            Placed p = regionAt(Math.floorDiv(x, SPAN), Math.floorDiv(z, SPAN)).piece();
            if (p == null) return null;
            Piece.Ctx c = p.ctx();
            return x >= c.bx0 && x <= c.bx1 && z >= c.bz0 && z <= c.bz1 ? p : null;
        }

        /** The column without holes (which need the floor below). */
        Column plan(int x, int z) {
            int[] ax = locate(true, x), az = locate(false, z);
            int cx = ax[0], cz = az[0], lx = ax[1], lz = az[1];
            Region reg = regionAt(Math.floorDiv(cx, REGION), Math.floorDiv(cz, REGION));
            Mood mood = reg.mood();
            int ep = reg.epoch();
            if (pieceAt(x, z) != null) return new Column(Solid.WALL, false, Light.NONE, mood, Door.NONE, 0, false, false, reg.pattern(), true);
            Solid solid = Solid.AIR;
            boolean lintel = false;
            int facing = 0;
            Door door = Door.NONE;
            if (lx == 0 && lz == 0) {
                // A post where four edges meet: solid if any wall reaches it, else maybe a pillar.
                boolean any = west(cx, cz) != Edge.OPEN || west(cx, cz - 1) != Edge.OPEN
                        || north(cx, cz) != Edge.OPEN || north(cx - 1, cz) != Edge.OPEN;
                if (any) solid = Solid.WALL;
                else if (hashE(ep, cx, cz, 77) < 0.67) solid = Solid.PILLAR;
            } else if (lx == 0 || lz == 0) {
                boolean w = lx == 0;
                Edge e = w ? west(cx, cz) : north(cx, cz);
                int pos = w ? lz : lx, len = (w ? az[2] : ax[2]) - 1;
                // A doorway in a region's border stays where it is whatever the region's epoch.
                boolean border = Math.floorMod(w ? cx : cz, REGION) == 0;
                if (e == Edge.WALL) {
                    solid = Solid.WALL;
                    // Now and then, an office door in the wall. Rarely, it opens.
                    if (hashE(ep, cx, cz, floor, w ? 5 : 6) < 0.035 && pos == along(ep, cx, cz, floor, w, len, 9)) {
                        door = hashE(ep, cx, cz, floor, w ? 7 : 8) < 0.12 ? Door.EXIT : Door.FAKE;
                        if (door == Door.FAKE && hashE(ep, cx, cz, floor, w ? 19 : 20) < 0.2) door = Door.PASSAGE;
                        // It faces one of the two rooms (never a set piece's wall); the other side is plain wallpaper.
                        boolean back = hashE(ep, cx, cz, floor, w ? 15 : 16) < 0.5;
                        if (pieceAt(w ? x - 1 : x, w ? z : z - 1) != null) back = false;
                        facing = w ? (back ? Tile.W : Tile.E) : (back ? Tile.N : Tile.S);
                    }
                } else if (e == Edge.DOOR) {
                    int d = along(border ? 0 : ep, cx, cz, floor, w, len, 0);
                    if (pos == d || pos == d + 1) lintel = true;
                    else solid = Solid.WALL;
                }
            }
            // The cell's shape inside its walls (generation step 1): a stub of wall, a corner boxed in, niches, pillars.
            if (solid == Solid.AIR && lx > 0 && lz > 0) {
                int[] sh = shape(cx, cz, ax[2], az[2]);
                if (shapeSolid(sh, lx, lz, ax[2], az[2])) {
                    solid = Solid.WALL;
                    if (sh[0] == SHAPE_BOX && lx == 3 && lz == az[2] / 2) {
                        door = Door.FAKE; // a sealed office in the middle of the room; its door doesn't open either
                        facing = Tile.W;
                    }
                }
            }
            boolean low = hashE(ep, cx, cz, floor, 11) < mood.low;
            Light light = Light.NONE;
            int mx = ax[2] / 2, mz = az[2] / 2;
            if (solid == Solid.AIR && !lintel && (lx == mx || lx == mx + 1) && lz == mz) {
                double roll = hashE(ep, cx, cz, floor, 13);
                double dead = mood.dead, flicker = mood.flicker;
                if (reg.inHall(Math.floorMod(cx, REGION), Math.floorMod(cz, REGION))) { dead = Math.max(dead, 0.55); flicker = Math.max(flicker, 0.15); }
                light = roll < dead ? Light.DEAD : roll < dead + flicker ? Light.FLICKER : Light.ON;
            }
            return new Column(solid, lintel, light, mood, door, facing, false, low, reg.pattern(), false);
        }

        // ---- cell shapes (generation step 1, 2026-10-25) ----

        private final Map<Long, int[]> shapes = new HashMap<>();

        /**
         * Whether a cell's edge on one side is plain wall: a wall line with no door in it (no doorway, no office door),
         * and inside this cell's region (a neighbour region's doors move with its epoch). {@code side} a Tile direction.
         */
        private boolean plainWall(int cx, int cz, int side) {
            int ox = side == Tile.E ? 1 : 0, oz = side == Tile.S ? 1 : 0;
            int ex = cx + ox, ez = cz + oz;
            if (Math.floorDiv(ex, REGION) != Math.floorDiv(cx, REGION) || Math.floorDiv(ez, REGION) != Math.floorDiv(cz, REGION)) return false;
            boolean w = side == Tile.W || side == Tile.E;
            if ((w ? west(ex, ez) : north(ex, ez)) != Edge.WALL) return false;
            // A set piece draws its own walls, its entrances in them: never up against one.
            Placed p = regionAt(Math.floorDiv(cx, REGION), Math.floorDiv(cz, REGION)).piece();
            if (p != null) {
                int lx = Math.floorMod(cx, REGION), lz = Math.floorMod(cz, REGION);
                int ax = side == Tile.E ? 1 : side == Tile.W ? -1 : 0, az = side == Tile.S ? 1 : side == Tile.N ? -1 : 0;
                if (p.inRect(lx + ax, lz + az) || p.inRect(lx, lz)) return false;
            }
            int ep = regionAt(Math.floorDiv(ex, REGION), Math.floorDiv(ez, REGION)).epoch();
            return hashE(ep, ex, ez, floor, w ? 5 : 6) >= 0.035;
        }

        /**
         * A cell's shape: {kind, a, b, c}. Stub: a wall grows from side a at b blocks along, c long. Corner: corner a
         * (0 north-west, 1 north-east, 2 south-east, 3 south-west) boxed in b by c. Niches: the wall on side a thickened
         * a block, with niches left in it. Pillars: two either side of the light. Box: a sealed office in the middle.
         * Each leaves every way in and out of the cell clear and the cell in one piece.
         */
        int[] shape(int cx, int cz, int wx, int wz) {
            return shapes.computeIfAbsent(Seeds.combine(cx, cz), k -> drawShape(cx, cz, wx, wz));
        }

        private int[] drawShape(int cx, int cz, int wx, int wz) {
            int[] none = {SHAPE_NONE, 0, 0, 0};
            Region reg = regionAt(Math.floorDiv(cx, REGION), Math.floorDiv(cz, REGION));
            int ep = reg.epoch();
            int nx = wx - 1, nz = wz - 1; // blocks inside the walls
            double roll = hashE(ep, cx, cz, floor, 101);
            double odds = switch (reg.mood()) {
                case MAZE, CRAMPED -> 0.3;
                case OPEN -> 0.35;
                default -> 0.5;
            };
            if (roll >= odds) return none;
            double pick = hashE(ep, cx, cz, floor, 102);
            int side = (int) (hashE(ep, cx, cz, floor, 103) * 4);
            double size = hashE(ep, cx, cz, floor, 104);
            if (pick < 0.1 && nx >= 7 && nz >= 7) return new int[] {SHAPE_BOX, 0, 0, 0};
            if (pick < 0.3 && wx >= 7 && nz >= 4) return new int[] {SHAPE_PILLARS, 0, 0, 0};
            if (pick < 0.45) {
                // Niches: along a plain wall at least five blocks long, with room left in front.
                for (int t = 0; t < 4; t++) {
                    int sd = (side + t) & 3;
                    boolean alongX = sd == Tile.N || sd == Tile.S;
                    int len = alongX ? nx : nz, depth = alongX ? nz : nx;
                    if (len >= 5 && depth >= 4 && plainWall(cx, cz, sd)) return new int[] {SHAPE_NICHES, sd, 0, 0};
                }
                return none;
            }
            if (pick < 0.7) {
                for (int t = 0; t < 4; t++) {
                    int corner = (side + t) & 3;
                    int sa = corner == 0 || corner == 1 ? Tile.N : Tile.S, sb = corner == 0 || corner == 3 ? Tile.W : Tile.E;
                    if (nx < 3 || nz < 3 || !plainWall(cx, cz, sa) || !plainWall(cx, cz, sb)) continue;
                    int a = Math.min(nx - 2, size < 0.5 ? 1 : 2), b = Math.min(nz - 2, size < 0.25 || size > 0.75 ? 2 : 1);
                    return new int[] {SHAPE_CORNER, corner, a, b};
                }
                return none;
            }
            for (int t = 0; t < 4; t++) {
                int sd = (side + t) & 3;
                boolean alongX = sd == Tile.N || sd == Tile.S;
                int len = alongX ? nx : nz, depth = alongX ? nz : nx;
                if (len < 3 || depth < 3 || !plainWall(cx, cz, sd)) continue;
                int at = 2 + (int) (size * (len - 2)); // 2 to len - 1
                int reach = Math.max(1, Math.min(depth - 2, (depth - 1) / 2 + (hashE(ep, cx, cz, floor, 105) < 0.3 ? 1 : 0)));
                return new int[] {SHAPE_STUB, sd, at, reach};
            }
            return none;
        }

        /** Whether a shape fills cell-local column (lx, lz) (both 1 or more: inside the walls). */
        boolean shapeSolid(int[] sh, int lx, int lz, int wx, int wz) {
            int nx = wx - 1, nz = wz - 1;
            switch (sh[0]) {
                case SHAPE_STUB -> {
                    int along = sh[1] == Tile.N || sh[1] == Tile.S ? lx : lz;
                    int depth = switch (sh[1]) {
                        case Tile.N -> lz;
                        case Tile.S -> nz + 1 - lz;
                        case Tile.W -> lx;
                        default -> nx + 1 - lx;
                    };
                    return along == sh[2] && depth <= sh[3];
                }
                case SHAPE_CORNER -> {
                    int dx = sh[1] == 0 || sh[1] == 3 ? lx : nx + 1 - lx, dz = sh[1] == 0 || sh[1] == 1 ? lz : nz + 1 - lz;
                    return dx <= sh[2] && dz <= sh[3];
                }
                case SHAPE_NICHES -> {
                    boolean alongX = sh[1] == Tile.N || sh[1] == Tile.S;
                    int along = alongX ? lx : lz, len = alongX ? nx : nz;
                    int depth = switch (sh[1]) {
                        case Tile.N -> lz;
                        case Tile.S -> nz + 1 - lz;
                        case Tile.W -> lx;
                        default -> nx + 1 - lx;
                    };
                    return depth == 1 && along >= 2 && along <= len - 1 && (along - 2) % 3 != 1;
                }
                case SHAPE_PILLARS -> {
                    int mx = wx / 2, mz = wz / 2;
                    return lz == mz && (lx == mx - 1 || lx == mx + 2);
                }
                case SHAPE_BOX -> {
                    return lx >= 3 && lx <= wx - 3 && lz >= 3 && lz <= wz - 3;
                }
                default -> {
                    return false;
                }
            }
        }

        // ---- furniture (generation step 2, 2026-10-25) ----

        private final Map<Long, int[]> furnishings = new HashMap<>();

        /**
         * What a cell is furnished with: {kind, side, start, length, salt}. A run stands along one plain wall, a block
         * out from it, from {@code start} for {@code length} blocks (never in the wall's end blocks, so the corners and
         * every way in stay clear); an island stands in the middle with a block clear all round it. Only plain cells
         * (no shape), so nothing shuts a corner off.
         */
        int[] furnishing(int cx, int cz, int wx, int wz) {
            return furnishings.computeIfAbsent(Seeds.combine(cx, cz), k -> drawFurnishing(cx, cz, wx, wz));
        }

        private int[] drawFurnishing(int cx, int cz, int wx, int wz) {
            int[] none = {FURN_NONE, 0, 0, 0, 0};
            if (shape(cx, cz, wx, wz)[0] != SHAPE_NONE) return none;
            Region reg = regionAt(Math.floorDiv(cx, REGION), Math.floorDiv(cz, REGION));
            int ep = reg.epoch(), nx = wx - 1, nz = wz - 1;
            double odds = switch (reg.mood()) {
                case OPEN -> 0.55;
                case DARK -> 0.3;
                case MAZE, CRAMPED -> 0.25;
                default -> 0.4;
            };
            // Jams 2026-10-26: the new generation is barer (it read cluttered); the space itself does the work.
            if (Epochs.modern(ep)) odds *= 0.4;
            if (hashE(ep, cx, cz, floor, 121) >= odds) return none;
            double pick = hashE(ep, cx, cz, floor, 122);
            int salt = (int) (hashE(ep, cx, cz, floor, 123) * 1_000_000);
            if (pick < 0.3 && nx >= 3 && nz >= 3) {
                double which = hashE(ep, cx, cz, floor, 124);
                int kind = which < 0.06 && wx >= 8 && wz >= 8 ? ISLAND_CIRCLE
                        : which < 0.4 && nx >= 4 && nz >= 4 ? ISLAND_DESKS
                        : which < 0.6 ? ISLAND_CHAIR : which < 0.8 ? ISLAND_FERN : ISLAND_BOXES;
                return new int[] {kind, 0, 0, 0, salt};
            }
            int side = (int) (hashE(ep, cx, cz, floor, 125) * 4);
            for (int t = 0; t < 4; t++) {
                int sd = (side + t) & 3;
                boolean alongX = sd == Tile.N || sd == Tile.S;
                int len = alongX ? nx : nz, depth = alongX ? nz : nx;
                if (len < 3 || depth < 3 || !plainWall(cx, cz, sd)) continue;
                int room = len - 2; // positions 2 to len - 1
                int kind = WALL_RUNS[(int) (hashE(ep, cx, cz, floor, 126) * WALL_RUNS.length)];
                int want = switch (kind) {
                    case RUN_FILING -> 2 + (int) (hashE(ep, cx, cz, floor, 127) * 3);
                    case RUN_VENDING -> 1 + (hashE(ep, cx, cz, floor, 127) < 0.4 ? 1 : 0);
                    case RUN_WAITING -> 3;
                    case RUN_DESKS -> depth >= 4 ? 1 + (hashE(ep, cx, cz, floor, 127) < 0.5 ? 1 : 0) : 0;
                    default -> 2;
                };
                int length = Math.min(room, want);
                if (length <= 0) continue;
                int start = 2 + (int) (hashE(ep, cx, cz, floor, 128) * (room - length + 1));
                return new int[] {kind, sd, start, length, salt};
            }
            return none;
        }

        /**
         * The furniture in a cell-local column (lx, lz both 1 or more), as {tile at the carpet's height + 1, tile a block over
         * it}, 0 for nothing; null if there's none at all.
         */
        int[] furniture(int[] fu, int lx, int lz, int wx, int wz) {
            int kind = fu[0];
            if (kind == FURN_NONE) return null;
            int nx = wx - 1, nz = wz - 1, salt = fu[4];
            if (kind >= ISLAND_CIRCLE) {
                int mx = wx / 2, mz = wz / 2;
                int du = lx - mx, dv = lz - mz;
                return switch (kind) {
                    case ISLAND_CHAIR -> du == 0 && dv == 0 ? new int[] {Tile.of(Tile.CHAIR, salt & 3), 0} : null;
                    case ISLAND_FERN -> du == 0 && dv == 0 ? new int[] {Tile.piece(Tile.LOBBY_FURNITURE, salt & 3, Tile.OFU_FERN), 0} : null;
                    case ISLAND_BOXES -> du == 0 && dv == 0 ? new int[] {Tile.piece(Tile.LOBBY_FURNITURE, salt & 3, Tile.OFU_BOXES),
                            (salt & 4) != 0 ? Tile.piece(Tile.LOBBY_FURNITURE, salt & 3, Tile.OFU_BOXES) : 0} : null;
                    case ISLAND_DESKS -> {
                        // A pod of four desks back to back, the screens facing out (one still on).
                        if (du < 0 || du > 1 || dv < 0 || dv > 1) yield null;
                        int facing = dv == 0 ? Tile.N : Tile.S;
                        boolean on = ((salt >> 2) & 3) == du * 2 + dv && (salt & 32) != 0;
                        yield new int[] {Tile.of(Tile.DESK, facing | Tile.DESK_SINGLE * Tile.DESK_SECTION), Tile.of(Tile.MONITOR, facing | (on ? 4 : 0))};
                    }
                    case ISLAND_CIRCLE -> {
                        // Four chairs round nothing, facing in.
                        if (du == 0 && dv == -1) yield new int[] {Tile.of(Tile.CHAIR, Tile.S), 0};
                        if (du == 1 && dv == 2) yield new int[] {Tile.of(Tile.CHAIR, Tile.N), 0};
                        if (du == -1 && dv == 1) yield new int[] {Tile.of(Tile.CHAIR, Tile.E), 0};
                        if (du == 2 && dv == 0) yield new int[] {Tile.of(Tile.CHAIR, Tile.W), 0};
                        yield null;
                    }
                    default -> null;
                };
            }
            int sd = fu[1];
            boolean alongX = sd == Tile.N || sd == Tile.S;
            int along = alongX ? lx : lz;
            int depth = switch (sd) {
                case Tile.N -> lz;
                case Tile.S -> nz + 1 - lz;
                case Tile.W -> lx;
                default -> nx + 1 - lx;
            };
            int i = along - fu[2];
            if (i < 0 || i >= fu[3]) return null;
            int face = (sd + 2) & 3, roll = (salt >> (i * 3)) & 7;
            if (kind == RUN_DESKS) {
                // A desk against the wall, the screen on it facing the wall, the chair pushed back from it.
                if (depth == 1) return new int[] {Tile.of(Tile.DESK, face | Tile.DESK_SINGLE * Tile.DESK_SECTION), Tile.of(Tile.MONITOR, face | (roll == 0 ? 4 : 0))};
                if (depth == 2) return new int[] {Tile.of(Tile.CHAIR, roll < 2 ? (face + 1) & 3 : sd), 0};
                return null;
            }
            if (depth != 1) return null;
            return switch (kind) {
                case RUN_FILING -> new int[] {Tile.piece(Tile.LOBBY_FURNITURE, face, Tile.OFU_FILING), roll < 2 ? Tile.piece(Tile.LOBBY_FURNITURE, face, Tile.OFU_BOXES) : 0};
                case RUN_VENDING -> new int[] {Tile.piece(Tile.LOBBY_FURNITURE, face, Tile.OFU_VENDING), Tile.piece(Tile.LOBBY_FURNITURE, face, Tile.OFU_VENDING_TOP)};
                case RUN_COOLER -> new int[] {Tile.piece(Tile.LOBBY_FURNITURE, face, i == 0 ? Tile.OFU_COOLER : Tile.OFU_BIN), 0};
                case RUN_COPIER -> new int[] {Tile.piece(Tile.LOBBY_FURNITURE, face, i == 0 ? Tile.OFU_COPIER : Tile.OFU_BOXES), 0};
                case RUN_WAITING -> new int[] {Tile.of(Tile.CHAIR, face), 0};
                case RUN_STORAGE -> new int[] {Tile.piece(Tile.LOBBY_FURNITURE, face, roll < 4 ? Tile.OFU_BOXES : Tile.OFU_FILING),
                        roll < 2 ? Tile.piece(Tile.LOBBY_FURNITURE, face, Tile.OFU_BOXES) : 0};
                case RUN_COATS -> new int[] {Tile.piece(Tile.LOBBY_FURNITURE, face, i == 0 ? Tile.OFU_COAT : Tile.OFU_BIN), 0};
                default -> null;
            };
        }

        /** The furniture at a block column, or null: {low, high} as {@link #furniture}. */
        int[] furnitureAt(int x, int z) {
            int[] ax = locate(true, x), az = locate(false, z);
            if (ax[1] == 0 || az[1] == 0) return null;
            return furniture(furnishing(ax[0], az[0], ax[2], az[2]), ax[1], az[1], ax[2], az[2]);
        }

        // ---- wall decor (generation step 1, 2026-10-25) ----

        /**
         * What hangs on a wall in front of an open column, as {tile, blocks over the carpet}, or null: a clock up high, a
         * poster, a print, a corkboard, a whiteboard, an evacuation plan, a fire alarm, an extinguisher, a thermostat, and a
         * light switch beside a doorway. Only on plain wall of this column's own region (nothing on a door, a doorway or a
         * set piece), and only where the column in front is open too, so it can be seen.
         */
        int[] decor(int x, int z, Column c) {
            if (c.reserved() || c.solid() != Solid.AIR || c.lintel()) return null;
            int rx = Math.floorDiv(x, SPAN), rz = Math.floorDiv(z, SPAN);
            Region reg = regionAt(rx, rz);
            int ep = reg.epoch();
            double odds = switch (reg.mood()) {
                case DARK -> 0.02;
                case MAZE, CRAMPED -> 0.03;
                case OPEN -> 0.05;
                default -> 0.045;
            };
            if (Epochs.modern(ep)) odds *= 0.5;   // barer (Jams 2026-10-26)
            boolean hung = hashE(ep, x, z, floor, 111) < odds;
            boolean light = !hung && hashE(ep, x, z, floor, 112) < 0.05;
            if (!hung && !light) return null;
            int start = (int) (hashE(ep, x, z, floor, 113) * 4);
            for (int t = 0; t < 4; t++) {
                int side = (start + t) & 3;
                int dx = side == Tile.E ? 1 : side == Tile.W ? -1 : 0, dz = side == Tile.S ? 1 : side == Tile.N ? -1 : 0;
                if (!mine(rx, rz, x + dx, z + dz) || !mine(rx, rz, x - dx, z - dz)) continue;
                Column wall = plan(x + dx, z + dz), front = plan(x - dx, z - dz);
                if (wall.solid() == Solid.AIR || wall.reserved() || wall.door() != Door.NONE || wall.lintel()) continue;
                if (front.solid() != Solid.AIR || front.reserved()) continue;
                int[] here = furnitureAt(x, z), ahead = furnitureAt(x - dx, z - dz);
                if (here != null && here[1] != 0 || ahead != null && ahead[1] != 0) continue;
                int face = (side + 2) & 3;
                if (light) {
                    // A light switch on the wall beside a doorway, at the room's side of it.
                    for (int sgn = -1; sgn <= 1; sgn += 2) {
                        int ux = dz != 0 ? sgn : 0, uz = dx != 0 ? sgn : 0;
                        if (!mine(rx, rz, x + dx + ux, z + dz + uz)) continue;
                        if (plan(x + dx + ux, z + dz + uz).lintel()) return new int[] {Tile.piece(Tile.OFFICE_FIXTURE, face, Tile.OFF_SWITCH), 2};
                    }
                    continue;
                }
                int part = hungPart(reg.mood(), hashE(ep, x, z, floor, 114));
                return new int[] {Tile.piece(Tile.OFFICE_FIXTURE, face, part), part == Tile.OFF_CLOCK ? 3 : 2};
            }
            return null;
        }

        private static boolean mine(int rx, int rz, int x, int z) {
            return Math.floorDiv(x, SPAN) == rx && Math.floorDiv(z, SPAN) == rz;
        }

        private final Map<Long, Boolean> mezzanines = new HashMap<>();

        /**
         * Whether a cell on this floor is a mezzanine over the same cell a floor down (generation step 4, 2026-10-25): a
         * plain roomy cell (no shape, no furniture, not a set piece's) over a plain cell with a full-height ceiling that
         * isn't a mezzanine itself. Its floor is gone but for a ledge a block wide round the walls, which joins every way
         * in, so the floor stays connected; below, it's a room two storeys tall lit from far overhead.
         */
        boolean mezzanine(int cx, int cz, int wx, int wz) {
            if (floor == 0 || wx < 5 || wz < 5) return false;
            Boolean got = mezzanines.get(Seeds.combine(cx, cz));
            if (got != null) return got;
            boolean m = drawMezzanine(cx, cz, wx, wz);
            mezzanines.put(Seeds.combine(cx, cz), m);
            return m;
        }

        private boolean drawMezzanine(int cx, int cz, int wx, int wz) {
            int rx = Math.floorDiv(cx, REGION), rz = Math.floorDiv(cz, REGION), lx = Math.floorMod(cx, REGION), lz = Math.floorMod(cz, REGION);
            Region reg = regionAt(rx, rz);
            // Jams 2026-10-26 (the new generation): a great hall a floor down is open to this one, every cell of it, so
            // the floor here is a grid of catwalks over a hall two storeys tall; and plain mezzanines come more often.
            boolean overHall = false;
            if (Epochs.modern(reg.epoch())) {
                if (below == null) below = new Sampler(floor - 1, epochs);
                int[] h = below.regionAt(rx, rz).hall();
                overHall = h != null && lx >= h[0] && lx < h[2] && lz >= h[1] && lz < h[3] && hashE(reg.epoch(), rx, rz, floor, 132) < 0.6;
            }
            double odds = !Epochs.modern(reg.epoch()) ? (reg.mood() == Mood.OPEN ? 0.06 : 0.035) : reg.mood() == Mood.OPEN ? 0.1 : 0.06;
            if (!overHall && hashE(reg.epoch(), cx, cz, floor, 131) >= odds) return false;
            if (reg.piece() != null && reg.piece().inRect(lx, lz)) return false;
            if (shape(cx, cz, wx, wz)[0] != SHAPE_NONE || furnishing(cx, cz, wx, wz)[0] != FURN_NONE) return false;
            if (below == null) below = new Sampler(floor - 1, epochs);
            Region under = below.regionAt(rx, rz);
            if (under.piece() != null && under.piece().inRect(lx, lz)) return false;
            if (below.shape(cx, cz, wx, wz)[0] != SHAPE_NONE) return false;
            if (hashE(under.epoch(), cx, cz, floor - 1, 11) < under.mood().low) return false;
            return !below.mezzanine(cx, cz, wx, wz);
        }

        public Column at(int x, int z) {
            Column c = plan(x, z);
            if (floor == 0 || c.reserved() || c.solid() != Solid.AIR || c.lintel()) return c;
            // A hole: two by two in the middle of a roomy cell (so there's floor all round it), over
            // open floor below with a normal ceiling.
            int[] ax = locate(true, x), az = locate(false, z);
            // A mezzanine (generation step 4): the room's floor gone but a block round its walls, open to the room below.
            if (mezzanine(ax[0], az[0], ax[2], az[2])) {
                boolean ledge = ax[1] <= 1 || az[1] <= 1 || ax[1] >= ax[2] - 1 || az[1] >= az[2] - 1;
                return ledge ? c : new Column(c.solid(), false, c.light(), c.mood(), Door.NONE, 0, true, c.low(), c.pattern(), false);
            }
            if (ax[2] < 6 || az[2] < 6 || ax[1] < 2 || ax[1] > 3 || az[1] < 2 || az[1] > 3) return c;
            // Not in a shaped cell (a niche or a corner by the hole would have no floor to step out onto).
            if (shape(ax[0], az[0], ax[2], az[2])[0] != SHAPE_NONE || furnishing(ax[0], az[0], ax[2], az[2])[0] != FURN_NONE) return c;
            if (hashE(epochAt(x, z), ax[0], az[0], floor, 17) >= 0.03) return c;
            if (below == null) below = new Sampler(floor - 1, epochs);
            if (below.mezzanine(ax[0], az[0], ax[2], az[2])) return c; // never a drop of two storeys
            int x0 = x - ax[1] + 2, z0 = z - az[1] + 2;
            for (int dz = 0; dz < 2; dz++) {
                for (int dx = 0; dx < 2; dx++) {
                    Column u = below.plan(x0 + dx, z0 + dz), here = plan(x0 + dx, z0 + dz);
                    if (u.reserved() || u.solid() != Solid.AIR || u.lintel() || u.low() || here.solid() != Solid.AIR) return c;
                }
            }
            return new Column(c.solid(), false, c.light(), c.mood(), Door.NONE, 0, true, c.low(), c.pattern(), false);
        }
    }

    // ---- blocks ---------------------------------------------------------------------------

    /**
     * Draws a box of columns as first drawn, every floor, into {@code out} (y 0 to {@link #HEIGHT} - 1; air
     * is written too). One chunk at a time is the intended use.
     */
    public void fill(int x0, int z0, int sizeX, int sizeZ, Out out) {
        fill(x0, z0, sizeX, sizeZ, Epochs.NONE, out);
    }

    @Override
    public void fill(int x0, int z0, int sizeX, int sizeZ, Epochs epochs, Out out) {
        Sampler[] floors = new Sampler[FLOORS];
        for (int f = 0; f < FLOORS; f++) floors[f] = sampler(f, epochs);
        for (int z = z0; z < z0 + sizeZ; z++) {
            for (int x = x0; x < x0 + sizeX; x++) {
                for (int f = 0; f < FLOORS; f++) column(floors[f], x, z, out);
                for (int y = base(FLOORS); y < HEIGHT; y++) out.set(x, y, z, Tile.FILLER);
            }
        }
    }

    /** The tile at one block. Slow (builds samplers); for tests and previews. */
    public int tile(int x, int y, int z) {
        return tile(x, y, z, Epochs.NONE);
    }

    @Override
    public int tile(int x, int y, int z, Epochs epochs) {
        if (y < 0 || y >= HEIGHT) return Tile.FILLER;
        if (y >= base(FLOORS)) return Tile.FILLER;
        int[] got = {Tile.FILLER};
        int f = floorOf(y);
        Sampler s = sampler(f, epochs);
        column(s, x, z, (bx, by, bz, t) -> { if (by == y) got[0] = t; });
        // A hole in the floor above opens this floor's ceiling.
        if (f + 1 < FLOORS && y == base(f + 1) - 1) {
            Column up = sampler(f + 1, epochs).at(x, z);
            if (up.hole()) got[0] = Tile.AIR;
        }
        return got[0];
    }

    private void column(Sampler s, int x, int z, Out out) {
        int f = s.floor, b = base(f);
        Placed p = s.pieceAt(x, z);
        if (p != null) {
            for (int y = b; y < b + STOREY; y++) out.set(x, y, z, p.piece().tile(p.ctx(), x, y, z));
            return;
        }
        Column c = s.at(x, z);
        int ceiling = c.low() ? b + 4 : b + 5;
        Wear wear = wear(s, x, z, c);
        if (c.hole()) {
            out.set(x, b, z, Tile.AIR);
            out.set(x, b - 1, z, Tile.AIR); // the ceiling of the floor below
        } else {
            out.set(x, b, z, Tile.of(Tile.CARPET, wear.carpet));
        }
        for (int y = b + 1; y < ceiling; y++) {
            int t = Tile.AIR;
            if (c.solid() != Solid.AIR) t = Tile.wall(y == b + 1 ? Tile.BASEBOARD : Tile.WALL, c.pattern(), wear.wall(y - b, ceiling - b), wear.alongZ, wear.tear());
            else if (c.lintel() && y == b + 4) t = Tile.of(Tile.WALL, c.pattern());
            if (c.door() != Door.NONE && (y == b + 1 || y == b + 2)) {
                t = Tile.door(y == b + 2, c.doorFacing(), c.door() == Door.EXIT, c.pattern(), false);
                if (c.door() == Door.PASSAGE) t |= 64 << 8;
            }
            out.set(x, y, z, t);
        }
        int wall = Tile.of(Tile.WALL, c.pattern());
        if (c.low()) {
            out.set(x, b + 5, z, Tile.FILLER);
            if (c.solid() != Solid.AIR) out.set(x, b + 4, z, wall);
        }
        int light = switch (c.light()) {
            case ON -> Tile.of(Tile.LIGHT, Tile.DOWN);
            case FLICKER -> Tile.of(Tile.LIGHT_FLICKER, Tile.DOWN);
            case DEAD -> Tile.of(Tile.LIGHT_DEAD, Tile.DOWN);
            case NONE -> Tile.of(Tile.CEILING, wear.ceiling);
        };
        if (c.solid() != Solid.AIR) light = c.low() ? wall : Tile.CEILING;
        out.set(x, ceiling, z, light);
        if (c.solid() == Solid.AIR && !c.lintel() && !c.hole()) {
            int[] fu = s.furnitureAt(x, z);
            if (fu != null) {
                if (fu[0] != 0) out.set(x, b + 1, z, fu[0]);
                if (fu[1] != 0 && b + 2 < ceiling) out.set(x, b + 2, z, fu[1]);
            }
        }
        int[] hung = s.decor(x, z, c);
        if (hung != null && b + hung[1] < ceiling) out.set(x, b + hung[1], z, hung[0]);
    }

    // ---- wear ------------------------------------------------------------------------------

    /**
     * The age of the place, one column at a time: leaks (a stained ceiling tile, a streak down the
     * wall, the carpet damp underneath, darkest at the middle), ceiling tiles gone, air vents, outlets
     * and peeling paper. Plain halls only (pieces draw their own); dark and cramped regions are the
     * worst kept, open plan the best.
     *
     * @param carpet  a carpet variant
     * @param ceiling a ceiling variant (only used where the ceiling is a plain tile)
     */
    record Wear(int carpet, int ceiling, boolean alongZ, int outlet, int vent, boolean streak, double peel, long salt) {
        /** The wall decor at {@code ly} blocks over the carpet, under a ceiling {@code top} over it. */
        int wall(int ly, int top) {
            if (ly == 1 && outlet != Tile.PLAIN) return outlet;
            if (ly == top - 1 && (vent != Tile.PLAIN || streak)) return vent != Tile.PLAIN ? vent : Tile.STREAK;
            if (streak && ly == top - 2) return Tile.STREAK_END;
            // rf371: a tear is one strip down two or three blocks of the wall (it used to be a scrap per block, which
            // read as patches), clear of the outlet, vent and streak.
            if (peel > 0 && unit(salt) < peel * 0.5) {
                int lo = outlet != Tile.PLAIN ? 2 : 1, hi = top - 1 - (vent != Tile.PLAIN ? 1 : streak ? 2 : 0);
                int room = hi - lo + 1;
                if (room >= 2) {
                    int length = Math.min(room, unit(salt + 1) < 0.4 ? 3 : 2);
                    int start = hi - (int) (unit(salt + 2) * (room - length + 1));
                    if (ly == start) return Tile.PEEL;
                    if (ly == start - length + 1) return Tile.PEEL_END;
                    if (ly < start && ly > start - length + 1) return Tile.PEEL_MID;
                }
            }
            return Tile.PLAIN;
        }

        /** Which face a tear is on and which way it leans (Tile.tear). */
        int tear() {
            return (unit(salt + 3) < 0.5 ? 1 : 0) | (unit(salt + 4) < 0.5 ? 2 : 0);
        }

        private static double unit(long v) {
            v = (v ^ (v >>> 33)) * 0xff51afd7ed558ccdL;
            v = (v ^ (v >>> 33)) * 0xc4ceb9fe1a85ec53L;
            return ((v ^ (v >>> 33)) >>> 11) * 0x1.0p-53;
        }
    }

    /** How far a mood shifts the leak threshold down (more leaks) and scales peeling. */
    private static double neglect(Mood m) {
        return switch (m) {
            case DARK -> 0.09;
            case CRAMPED -> 0.06;
            case MAZE -> 0.03;
            case OPEN -> -0.05;
            default -> 0.0;
        };
    }

    /** Smooth value noise over (x, z) on one floor: about {@code scale} blocks from blob to blob, 0 to 1. */
    double smooth(int ep, int x, int z, int floor, int scale, int salt) {
        int gx = Math.floorDiv(x, scale), gz = Math.floorDiv(z, scale);
        double fx = (Math.floorMod(x, scale) + 0.5) / scale, fz = (Math.floorMod(z, scale) + 0.5) / scale;
        fx = fx * fx * (3 - 2 * fx);
        fz = fz * fz * (3 - 2 * fz);
        double a = hashE(ep, gx, gz, floor, salt), b2 = hashE(ep, gx + 1, gz, floor, salt);
        double c = hashE(ep, gx, gz + 1, floor, salt), d = hashE(ep, gx + 1, gz + 1, floor, salt);
        return (a + (b2 - a) * fx) + ((c + (d - c) * fx) - (a + (b2 - a) * fx)) * fz;
    }

    Wear wear(Sampler s, int x, int z, Column c) {
        int floor = s.floor, ep = s.epochAt(x, z);
        double n = neglect(c.mood());
        // Leaks: the wettest blobs of a slow noise field. Two octaves so they don't come out round.
        double wet = 0.7 * smooth(ep, x, z, floor, 9, 21) + 0.3 * smooth(ep, x, z, floor, 4, 22);
        // Generation G6: damp districts, where the leaks run further.
        double leak = 0.66 - n - (Epochs.modern(ep) ? 0.16 * (zone(Math.floorDiv(x, SPAN), Math.floorDiv(z, SPAN), 63) - 0.5) : 0);
        int carpet = wet > leak + 0.07 ? Tile.MOLD : wet > leak ? Tile.DAMP : 0;
        int ceiling = 0;
        if (wet > leak + 0.03 && hashE(ep, x, z, floor, 31) < 0.55) ceiling = Tile.STAINED;
        else if (hashE(ep, x, z, floor, 32) < 0.004 + n * 0.12) ceiling = Tile.MISSING;
        else if (hashE(ep, x, z, floor, 33) < 0.012) ceiling = Tile.VENT;
        boolean alongZ = false;
        int outlet = Tile.PLAIN, vent = Tile.PLAIN;
        boolean streak = false;
        double peel = 0;
        long salt = 0;
        if (c.solid() == Solid.WALL && c.door() == Door.NONE) {
            int lx = s.locate(true, x)[1], lz = s.locate(false, z)[1];
            if (lx == 0 ^ lz == 0) { // not a post
                alongZ = lx == 0;
                if (hashE(ep, x, z, floor, 41) < 0.03) outlet = Tile.OUTLET;
                if (hashE(ep, x, z, floor, 42) < 0.01) vent = Tile.WALL_VENT;
                streak = wet > leak - 0.03 && hashE(ep, x, z, floor, 43) < 0.4;
                double p = smooth(ep, x, z, floor, 6, 44) - (0.8 - n * 1.5);
                if (p > 0) peel = Math.min(0.5, p * 4);
                salt = (long) (hashE(ep, x, z, floor, 45) * (1L << 40));
            }
        }
        return new Wear(carpet, ceiling, alongZ, outlet, vent, streak, peel, salt);
    }

    // ---- folds and arrival ----------------------------------------------------------------

    /** The fold whose trigger holds this feet position, or null. */
    public Piece.Fold foldAt(double x, double y, double z) {
        return foldAt(x, y, z, Epochs.NONE);
    }

    @Override
    public boolean hasFolds() {
        return true;
    }

    @Override
    public Piece.Fold foldAt(double x, double y, double z, Epochs epochs) {
        int rx = Math.floorDiv((int) Math.floor(x), SPAN), rz = Math.floorDiv((int) Math.floor(z), SPAN);
        Placed[] ps = placements(rx, rz, epochs.epoch(rx, rz));
        Placed last = null;
        for (Placed p : ps) {
            if (p == null || p == last) continue;
            last = p;
            for (Piece.Fold f : p.folds()) if (f.contains(x, y, z)) return f;
        }
        return null;
    }

    /**
     * Somewhere to arrive: an open, lit spot in the plain halls (not in a piece, not over a hole) on a
     * middle floor, picked by {@code salt}. Returns {x, feet y, z}.
     */
    public int[] arrival(long salt) {
        return arrival(salt, Epochs.NONE);
    }

    @Override
    public int[] arrival(long salt, Epochs epochs, Arrivals.Area near) {
        SeededRandom r = new SeededRandom(Seeds.combine(seed, salt)).fork("arrival");
        for (int attempt = 0; attempt < 64; attempt++) {
            int floor = r.nextInt(1, FLOORS - 2);
            int x, z;
            if (near == null) {
                x = r.nextInt(-400 * SPAN, 400 * SPAN);
                z = r.nextInt(-400 * SPAN, 400 * SPAN);
            } else {
                x = near.x() + r.nextInt(-near.reach(), near.reach());
                z = near.z() + r.nextInt(-near.reach(), near.reach());
            }
            Sampler s = sampler(floor, epochs);
            for (int i = 0; i < 40; i++) {
                int px = x + r.nextInt(-12, 12), pz = z + r.nextInt(-12, 12);
                Column c = s.at(px, pz);
                if (c.reserved() || c.solid() != Solid.AIR || c.lintel() || c.hole() || c.mood() == Mood.DARK) continue;
                if (s.furnitureAt(px, pz) != null) continue;
                if (floor + 1 < FLOORS && sampler(floor + 1, epochs).at(px, pz).hole()) continue;
                return new int[] {px, base(floor) + 1, pz};
            }
        }
        if (near != null) return arrival(salt, epochs, null);
        return new int[] {3, base(1) + 1, 3};
    }

    @Override
    public String describe(int x, int y, int z, Epochs epochs) {
        int floor = floorOf(y);
        Sampler s = sampler(floor, epochs);
        Placed p = s.pieceAt(x, z);
        int rx = Math.floorDiv(x, SPAN), rz = Math.floorDiv(z, SPAN);
        return "Lobby: floor " + floor + ", " + s.at(x, z).mood().name().toLowerCase() + ", region " + rx + " " + rz
                + " epoch " + epochs.epoch(rx, rz) + (p == null ? "" : ", " + p.piece().id());
    }

    @Override
    public boolean shiftable(int x, int y, int z, Epochs epochs) {
        Sampler s = sampler(floorOf(y), epochs);
        for (int dz = -2; dz <= 2; dz++) for (int dx = -2; dx <= 2; dx++) if (s.pieceAt(x + dx, z + dz) != null) return false;
        return true;
    }
}
