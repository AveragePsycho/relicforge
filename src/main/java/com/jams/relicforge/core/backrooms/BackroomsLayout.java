package com.jams.relicforge.core.backrooms;

import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.random.Seeds;

import java.util.Arrays;

/**
 * The floor plan of Level 0: endless yellow halls, built as a pure function of the world seed and a
 * block column, so any chunk can be generated on its own, in any order, on any thread, and still
 * meet its neighbours exactly.
 *
 * <p>The world is a grid of cells, {@link #CELL} blocks on average but anywhere from
 * {@link #MIN_CELL} to {@link #MAX_CELL}: each region cuts its own column and row widths, so the
 * grid never reads as a grid. A cell's west and north edges are wall lines (one block thick); the
 * rest is open floor. Every edge is
 * {@link Edge#WALL}, {@link Edge#DOOR} (a wall with a gap) or {@link Edge#OPEN} (no wall at all).
 *
 * <p>Cells are grouped into {@link #REGION}-cell square regions. Inside a region a random spanning
 * tree opens enough edges to reach every cell, then the region's {@link Mood} opens more (a maze
 * barely any, an open-plan floor almost all). Between regions, each border run has at least one door,
 * chosen from the border's own seed so both sides agree. So every floor block connects to every
 * other, which {@code BackroomsTest} checks.
 */
public final class BackroomsLayout {
    /** Average blocks per cell, wall line included, and the narrowest and widest a cell gets. */
    public static final int CELL = 6, MIN_CELL = 4, MAX_CELL = 9;
    /** Cells per region side. */
    public static final int REGION = 12;
    /** Blocks per region side. */
    public static final int SPAN = CELL * REGION;

    public enum Edge { WALL, DOOR, OPEN }

    /** A region's character: how open it is and how it's lit. */
    public enum Mood {
        /** The classic: rooms and corridors, doorways, a few broken lights. */
        HALLS(0.30, 0.25, 0.08, 0.04, 26),
        /** Tight, twisting, nearly a maze. */
        MAZE(0.06, 0.05, 0.10, 0.06, 14),
        /** Open-plan: walls mostly gone, a field of pillars under humming lights. */
        OPEN(0.85, 0.80, 0.05, 0.03, 12),
        /** The lights have died here. Halls in the dark, a few flickering. */
        DARK(0.25, 0.20, 0.80, 0.12, 8);

        /** Chance a wall left by the spanning tree gets a gap anyway. */
        public final double braid;
        /** Of the opened edges, the share with no wall at all (the rest are doorways). */
        public final double open;
        /** Chance a cell's light is dead, and that it flickers. */
        public final double dead, flicker;
        final int weight;

        Mood(double braid, double open, double dead, double flicker, int weight) {
            this.braid = braid;
            this.open = open;
            this.dead = dead;
            this.flicker = flicker;
            this.weight = weight;
        }
    }

    /** What stands in a block column between floor and ceiling. */
    public enum Solid { AIR, WALL, PILLAR }

    /** Ceiling light over a column. */
    public enum Light { NONE, ON, FLICKER, DEAD }

    /**
     * One block column. {@code lintel}: an open doorway column whose top block is wall (doorways are
     * a block lower than the ceiling, walkable gaps that still read as doors).
     */
    public record Column(Solid solid, boolean lintel, Light light, Mood mood) {}

    private final long seed;

    public BackroomsLayout(long worldSeed) {
        this.seed = Seeds.combine(worldSeed, Seeds.ofString("relicforge:backrooms/level0"));
    }

    // ---- regions -------------------------------------------------------------------------

    /** The edges inside one region. Index {@code cx + cz * REGION} with region-local cells. */
    record Region(Mood mood, Edge[] west, Edge[] north) {}

    public Mood mood(int rx, int rz) {
        SeededRandom r = new SeededRandom(Seeds.combine(seed, Seeds.combine(rx, rz))).fork("mood");
        return r.pickWeighted(Arrays.asList(Mood.values()), m -> m.weight);
    }

    Region region(int rx, int rz) {
        Mood mood = mood(rx, rz);
        SeededRandom r = new SeededRandom(Seeds.combine(seed, Seeds.combine(rx, rz))).fork("edges");
        int n = REGION * REGION;
        Edge[] west = new Edge[n], north = new Edge[n];
        Arrays.fill(west, Edge.WALL);
        Arrays.fill(north, Edge.WALL);

        // Randomised Kruskal over the interior edges: every cell reachable, no loops yet.
        int[] edges = new int[2 * n];
        int count = 0;
        for (int i = 0; i < n; i++) {
            if (i % REGION > 0) edges[count++] = i * 2;      // west edge of cell i
            if (i / REGION > 0) edges[count++] = i * 2 + 1;  // north edge of cell i
        }
        for (int i = count - 1; i > 0; i--) {
            int j = r.nextInt(i + 1);
            int t = edges[i]; edges[i] = edges[j]; edges[j] = t;
        }
        int[] parent = new int[n];
        for (int i = 0; i < n; i++) parent[i] = i;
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

        // Big rooms: a rectangle of cells with every wall inside it gone.
        int rooms = mood == Mood.MAZE ? 0 : r.nextInt(0, mood == Mood.OPEN ? 1 : 3);
        for (int k = 0; k < rooms; k++) {
            int w = r.nextInt(2, 5), h = r.nextInt(2, 5);
            int x0 = r.nextInt(REGION - w), z0 = r.nextInt(REGION - h);
            for (int z = z0; z < z0 + h; z++) {
                for (int x = x0; x < x0 + w; x++) {
                    if (x > x0) west[x + z * REGION] = Edge.OPEN;
                    if (z > z0) north[x + z * REGION] = Edge.OPEN;
                }
            }
        }

        return new Region(mood, west, north);
    }

    private static int find(int[] p, int i) {
        while (p[i] != i) { p[i] = p[p[i]]; i = p[i]; }
        return i;
    }

    /**
     * A region's west (or north) border run: which of its {@link #REGION} edges are doors. At least
     * one; more where either side is open-plan. Seeded by the border alone so both regions agree.
     */
    Edge[] border(int rx, int rz, boolean westBorder) {
        SeededRandom r = new SeededRandom(Seeds.combine(seed, Seeds.combine(rx, rz)))
                .fork(westBorder ? "border-west" : "border-north");
        Mood a = mood(rx, rz), b = westBorder ? mood(rx - 1, rz) : mood(rx, rz - 1);
        double braid = Math.min(a.braid, b.braid);
        Edge[] run = new Edge[REGION];
        for (int i = 0; i < REGION; i++) run[i] = r.chance(braid) ? Edge.DOOR : Edge.WALL;
        run[r.nextInt(REGION)] = Edge.DOOR;
        if (a == Mood.OPEN && b == Mood.OPEN) {
            for (int i = 0; i < REGION; i++) if (r.chance(0.6)) run[i] = Edge.OPEN;
        }
        return run;
    }

    // ---- edges and columns ----------------------------------------------------------------

    /**
     * Where a region's wall lines fall along one axis: {@link #REGION} + 1 offsets from 0 to
     * {@link #SPAN}, every gap between {@link #MIN_CELL} and {@link #MAX_CELL}. Shared by every region
     * in that region column (or row), so the lines meet across region borders.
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

    /** Where along an edge with {@code len} open blocks a two-wide doorway starts (1 to len - 1). */
    private int doorAt(int cx, int cz, boolean west, int len) {
        long h = Seeds.combine(seed, Seeds.combine(Seeds.combine(cx, cz), west ? 1 : 2));
        return 1 + (int) Math.floorMod(h, (long) (len - 1));
    }

    /** A {@link Sampler} over one area; it caches regions, so use one per chunk. */
    public Sampler sampler() {
        return new Sampler();
    }

    /** Same as {@code sampler().at(x, z)}; slow for many columns. */
    public Column at(int x, int z) {
        return sampler().at(x, z);
    }

    /** Answers {@link #at} for many columns, keeping the few regions they touch. Not thread-safe. */
    public final class Sampler {
        private final java.util.Map<Long, Region> regions = new java.util.HashMap<>();
        private final java.util.Map<Long, Edge[]> borders = new java.util.HashMap<>();
        private final java.util.Map<Long, int[]> cutsCache = new java.util.HashMap<>();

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

        private Region regionAt(int rx, int rz) {
            return regions.computeIfAbsent(Seeds.combine(rx, rz), k -> region(rx, rz));
        }

        private Edge[] borderAt(int rx, int rz, boolean w) {
            return borders.computeIfAbsent(Seeds.combine(Seeds.combine(rx, rz), w ? 1 : 2), k -> border(rx, rz, w));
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

        public Column at(int x, int z) {
            int[] ax = locate(true, x), az = locate(false, z);
            int cx = ax[0], cz = az[0], lx = ax[1], lz = az[1];
            Mood mood = regionAt(Math.floorDiv(cx, REGION), Math.floorDiv(cz, REGION)).mood();
            Solid solid = Solid.AIR;
            boolean lintel = false;
            if (lx == 0 && lz == 0) {
                // A post where four edges meet: solid if any wall reaches it, else maybe a pillar.
                boolean any = west(cx, cz) != Edge.OPEN || west(cx, cz - 1) != Edge.OPEN
                        || north(cx, cz) != Edge.OPEN || north(cx - 1, cz) != Edge.OPEN;
                if (any) solid = Solid.WALL;
                else if (Math.floorMod(Seeds.combine(seed, Seeds.combine(cx, cz)), 3L) != 0) solid = Solid.PILLAR;
            } else if (lx == 0 || lz == 0) {
                boolean w = lx == 0;
                Edge e = w ? west(cx, cz) : north(cx, cz);
                int along = w ? lz : lx;
                int d = doorAt(cx, cz, w, (w ? az[2] : ax[2]) - 1);
                if (e == Edge.WALL) solid = Solid.WALL;
                else if (e == Edge.DOOR) {
                    if (along == d || along == d + 1) lintel = true;
                    else solid = Solid.WALL;
                }
            }
            Light light = Light.NONE;
            int mx = ax[2] / 2, mz = az[2] / 2;
            if (solid == Solid.AIR && !lintel && (lx == mx || lx == mx + 1) && lz == mz) {
                long h = Seeds.combine(seed ^ 0x5EED, Seeds.combine(cx, cz));
                double roll = (Seeds.mix(h) >>> 11) * 0x1.0p-53;
                light = roll < mood.dead ? Light.DEAD : roll < mood.dead + mood.flicker ? Light.FLICKER : Light.ON;
            }
            return new Column(solid, lintel, light, mood);
        }
    }
}
