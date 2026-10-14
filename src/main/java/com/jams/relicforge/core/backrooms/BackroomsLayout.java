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
    public static final int REGION = 12;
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
        return new SeededRandom(regionSeed(rx, rz, epoch, floor, "mood")).pickWeighted(Arrays.asList(Mood.values()), m -> m.weight);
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
            for (int tries = 0; tries < 4 && !lair; tries++) {
                int floor = rl.nextInt(FLOORS - pc.span() + 1);
                Placed pl = fit(pc, rx, rz, epoch, floor, cx, cz, rl.fork("fit" + tries));
                if (pl != null) {
                    for (int f = floor; f < floor + pc.span(); f++) out[f] = pl;
                    lair = true;
                }
            }
        }
        // One tall piece at most, then a chance of a one-floor piece on each floor left.
        if (r.chance(0.5) && !mimic && !lair) {
            List<Piece> tall = Pieces.ALL.stream().filter(pc -> pc.span() > 1).toList();
            int f0 = r.nextInt(FLOORS);
            Piece pc = r.pickWeighted(tall, x -> (int) Math.round(100 * x.weight(mood(rx, rz, epoch, f0))));
            if (pc != null && pc.span() <= FLOORS) {
                int floor = r.nextInt(FLOORS - pc.span() + 1);
                Placed pl = fit(pc, rx, rz, epoch, floor, cx, cz, r.fork("tall"));
                if (pl != null) for (int f = floor; f < floor + pc.span(); f++) out[f] = pl;
            }
        }
        List<Piece> single = Pieces.ALL.stream().filter(pc -> pc.span() == 1).toList();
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
    record Region(Mood mood, int pattern, Edge[] west, Edge[] north, Placed piece, int epoch) {}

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
        return new Region(mood, pattern(rx, rz, epoch, floor), west, north, piece, epoch);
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
            boolean low = hashE(ep, cx, cz, floor, 11) < mood.low;
            Light light = Light.NONE;
            int mx = ax[2] / 2, mz = az[2] / 2;
            if (solid == Solid.AIR && !lintel && (lx == mx || lx == mx + 1) && lz == mz) {
                double roll = hashE(ep, cx, cz, floor, 13);
                light = roll < mood.dead ? Light.DEAD : roll < mood.dead + mood.flicker ? Light.FLICKER : Light.ON;
            }
            return new Column(solid, lintel, light, mood, door, facing, false, low, reg.pattern(), false);
        }

        public Column at(int x, int z) {
            Column c = plan(x, z);
            if (floor == 0 || c.reserved() || c.solid() != Solid.AIR || c.lintel()) return c;
            // A hole: two by two in the middle of a roomy cell (so there's floor all round it), over
            // open floor below with a normal ceiling.
            int[] ax = locate(true, x), az = locate(false, z);
            if (ax[2] < 6 || az[2] < 6 || ax[1] < 2 || ax[1] > 3 || az[1] < 2 || az[1] > 3) return c;
            if (hashE(epochAt(x, z), ax[0], az[0], floor, 17) >= 0.03) return c;
            if (below == null) below = new Sampler(floor - 1, epochs);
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
            // rf370: a tear is one strip down two or three blocks of the wall (it used to be a scrap per block, which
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
        double leak = 0.66 - n;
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
    public int[] arrival(long salt, Epochs epochs) {
        SeededRandom r = new SeededRandom(Seeds.combine(seed, salt)).fork("arrival");
        for (int attempt = 0; attempt < 64; attempt++) {
            int floor = r.nextInt(1, FLOORS - 2);
            int x = r.nextInt(-400 * SPAN, 400 * SPAN), z = r.nextInt(-400 * SPAN, 400 * SPAN);
            Sampler s = sampler(floor, epochs);
            for (int i = 0; i < 40; i++) {
                int px = x + r.nextInt(-12, 12), pz = z + r.nextInt(-12, 12);
                Column c = s.at(px, pz);
                if (c.reserved() || c.solid() != Solid.AIR || c.lintel() || c.hole() || c.mood() == Mood.DARK) continue;
                if (floor + 1 < FLOORS && sampler(floor + 1, epochs).at(px, pz).hole()) continue;
                return new int[] {px, base(floor) + 1, pz};
            }
        }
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
