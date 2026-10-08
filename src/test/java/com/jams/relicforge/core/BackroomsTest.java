package com.jams.relicforge.core;

import com.jams.relicforge.core.backrooms.BackroomsLayout;
import com.jams.relicforge.core.backrooms.BackroomsLayout.Column;
import com.jams.relicforge.core.backrooms.BackroomsLayout.Mood;
import com.jams.relicforge.core.backrooms.BackroomsLayout.Placed;
import com.jams.relicforge.core.backrooms.BackroomsLayout.Solid;
import com.jams.relicforge.core.backrooms.Epochs;
import com.jams.relicforge.core.backrooms.Piece;
import com.jams.relicforge.core.backrooms.Pieces;
import com.jams.relicforge.core.backrooms.Tile;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.EnumSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Level 0: every floor connected, no spot you can reach but never leave, folds you can't see happen,
 * the same blocks whichever way it's sampled, and every mood and piece turning up.
 */
class BackroomsTest {
    static final int SPAN = BackroomsLayout.SPAN, H = BackroomsLayout.HEIGHT;

    /** A filled block of whole regions, every floor. */
    static final class World {
        final BackroomsLayout layout;
        final Epochs epochs;
        final int x0, z0, n;
        final int[] tiles;

        World(long seed, int r0, int regions) {
            this(seed, r0, regions, Epochs.NONE);
        }

        World(long seed, int r0, int regions, Epochs epochs) {
            this(new BackroomsLayout(seed), r0, regions, epochs);
        }

        World(BackroomsLayout layout, int r0, int regions, Epochs epochs) {
            this.layout = layout;
            this.epochs = epochs;
            x0 = r0 * SPAN;
            z0 = r0 * SPAN;
            n = regions * SPAN;
            tiles = new int[n * n * H];
            java.util.Arrays.fill(tiles, Tile.FILLER);
            for (int cz = 0; cz < n; cz += 16) {
                for (int cx = 0; cx < n; cx += 16) {
                    layout.fill(x0 + cx, z0 + cz, Math.min(16, n - cx), Math.min(16, n - cz), epochs, (x, y, z, t) -> {
                        if (y >= 0 && y < H) tiles[idx(x, y, z)] = t;
                    });
                }
            }
        }

        int idx(int x, int y, int z) {
            return (x - x0) + n * ((z - z0) + n * y);
        }

        boolean inside(int x, int y, int z) {
            return x >= x0 && x < x0 + n && z >= z0 && z < z0 + n && y >= 0 && y < H;
        }

        int at(int x, int y, int z) {
            return inside(x, y, z) ? tiles[idx(x, y, z)] : Tile.FILLER;
        }

        boolean open(int x, int y, int z) {
            return Tile.open(at(x, y, z));
        }

        boolean stand(int x, int y, int z) {
            return open(x, y, z) && open(x, y + 1, z) && !open(x, y - 1, z) && inside(x, y - 1, z);
        }

        /** Where you end up stepping from a standing spot toward (dx, dz), or -1. */
        int step(int x, int y, int z, int dx, int dz) {
            int nx = x + dx, nz = z + dz, ny;
            if (stand(nx, y, nz)) ny = y;
            else if (stand(nx, y + 1, nz) && open(x, y + 2, z)) ny = y + 1;
            else if (open(nx, y, nz) && open(nx, y + 1, nz)) {
                ny = y;
                while (ny > 0 && open(nx, ny - 1, nz)) ny--;
                if (!stand(nx, ny, nz)) return -1;
            } else return -1;
            Piece.Fold f = layout.foldAt(nx + 0.5, ny, nz + 0.5, epochs); // one jump: foldsLandOutsideFolds rules out chains
            if (f != null) {
                nx += f.dx();
                ny += f.dy();
                nz += f.dz();
            }
            return inside(nx, ny, nz) && stand(nx, ny, nz) ? idx(nx, ny, nz) : -1;
        }

        private BitSet reachable;

        /** Every standing spot you can walk to from the plain halls (through doors, folds and holes). */
        boolean reachable(int x, int y, int z) {
            if (!inside(x, y, z)) return false;
            if (reachable == null) {
                reachable = new BitSet(tiles.length);
                int[] queue = new int[tiles.length];
                int head = 0, tail = 0;
                for (int f = 0; f < BackroomsLayout.FLOORS; f++) {
                    int yy = BackroomsLayout.base(f) + 1;
                    for (int zz = z0; zz < z0 + n; zz++) for (int xx = x0; xx < x0 + n; xx++)
                        if (plain(xx, yy, zz)) { reachable.set(idx(xx, yy, zz)); queue[tail++] = idx(xx, yy, zz); }
                }
                int[] dirs = {1, 0, -1, 0, 0, 1, 0, -1};
                while (head < tail) {
                    int i = queue[head++];
                    int xx = x0 + i % n, zz = z0 + (i / n) % n, yy = i / (n * n);
                    for (int d = 0; d < 4; d++) {
                        int j = step(xx, yy, zz, dirs[2 * d], dirs[2 * d + 1]);
                        if (j >= 0 && !reachable.get(j)) { reachable.set(j); queue[tail++] = j; }
                    }
                }
            }
            return reachable.get(idx(x, y, z));
        }

        /** A standing spot in the plain halls of a floor (not a piece, not a hole). */
        boolean plain(int x, int y, int z) {
            int f = BackroomsLayout.floorOf(y);
            if (y != BackroomsLayout.base(f) + 1 || !stand(x, y, z)) return false;
            Column c = layout.sampler(f, epochs).at(x, z);
            return !c.reserved() && c.solid() == Solid.AIR && !c.hole();
        }
    }

    /**
     * From anywhere on a floor you can walk anywhere else on it; and from anywhere you can reach at
     * all (in pieces, through folds, down holes) you can get back to plain halls.
     */
    @Test
    void connectedAndNoTraps() {
        Set<String> seenPieces = new java.util.TreeSet<>();
        for (long seed = 1; seed <= 4; seed++) checkConnected(new World(seed, -1, 3), seed, seenPieces);
        System.out.println("  pieces checked: " + seenPieces);
    }

    /** Shuffled regions (some of the nine at a new epoch) still join up with each other and the rest. */
    @Test
    void connectedAfterShuffles() {
        Set<String> seenPieces = new java.util.TreeSet<>();
        for (long seed = 1; seed <= 4; seed++) {
            long s = seed;
            Epochs e = (rx, rz) -> (int) Math.floorMod(rx * 31 + rz * 17 + s * 5, 4);
            checkConnected(new World(seed, -1, 3, e), seed, seenPieces);
        }
        System.out.println("  pieces checked after shuffles: " + seenPieces);
    }

    /**
     * A region at a new epoch draws new rooms, and nothing outside it changes but the wall lines along its
     * east and south sides (whose corner posts look at its walls).
     */
    @Test
    void shuffleStaysInItsRegion() {
        for (long seed = 1; seed <= 4; seed++) {
            World a = new World(seed, -1, 3);
            for (int ep = 1; ep <= 3; ep++) {
                int epoch = ep;
                World b = new World(seed, -1, 3, (rx, rz) -> rx == 0 && rz == 0 ? epoch : 0);
                int inside = 0, changed = 0;
                for (int y = 0; y < H; y++) for (int z = a.z0; z < a.z0 + a.n; z++) for (int x = a.x0; x < a.x0 + a.n; x++) {
                    boolean mine = x >= 0 && x <= SPAN && z >= 0 && z <= SPAN;
                    boolean diff = a.at(x, y, z) != b.at(x, y, z);
                    if (mine && x < SPAN && z < SPAN) { inside++; if (diff) changed++; }
                    if (!mine) assertTrue(!diff, "seed " + seed + " epoch " + ep + ": changed outside at " + x + "," + y + "," + z);
                }
                assertTrue(changed > inside / 20, "seed " + seed + " epoch " + ep + ": only " + changed + " of " + inside + " changed");
            }
        }
    }

    static void checkConnected(World w, long seed, Set<String> seenPieces) {
        {
            int[] dirs = {1, 0, -1, 0, 0, 1, 0, -1};
            BitSet reached = new BitSet(w.tiles.length);
            List<int[]> edges = new ArrayList<>();
            int[] queue = new int[w.tiles.length];
            for (int f = 0; f < BackroomsLayout.FLOORS; f++) {
                int y = BackroomsLayout.base(f) + 1, start = -1;
                for (int z = w.z0 + SPAN; z < w.z0 + 2 * SPAN && start < 0; z++)
                    for (int x = w.x0 + SPAN; x < w.x0 + 2 * SPAN && start < 0; x++)
                        if (w.plain(x, y, z)) start = w.idx(x, y, z);
                BitSet mine = new BitSet(w.tiles.length);
                int head = 0, tail = 0;
                queue[tail++] = start;
                mine.set(start);
                while (head < tail) {
                    int i = queue[head++];
                    int x = w.x0 + i % w.n, z = w.z0 + (i / w.n) % w.n, yy = i / (w.n * w.n);
                    for (int d = 0; d < 4; d++) {
                        int j = w.step(x, yy, z, dirs[2 * d], dirs[2 * d + 1]);
                        if (j < 0) continue;
                        if (!reached.get(i) || !reached.get(j)) edges.add(new int[] {i, j});
                        if (!mine.get(j)) { mine.set(j); queue[tail++] = j; }
                    }
                }
                // Everything plain on this floor was reached.
                for (int z = w.z0; z < w.z0 + w.n; z++)
                    for (int x = w.x0; x < w.x0 + w.n; x++)
                        if (w.plain(x, y, z)) assertTrue(mine.get(w.idx(x, y, z)), "seed " + seed + " floor " + f + ": cut off at " + x + "," + z);
                reached.or(mine);
            }
            // Walk the edges backwards from every plain spot: everything reached must be able to get back.
            Map<Integer, List<Integer>> back = new java.util.HashMap<>();
            for (int[] e : edges) back.computeIfAbsent(e[1], k -> new ArrayList<>()).add(e[0]);
            BitSet out = new BitSet(w.tiles.length);
            int head = 0, tail = 0;
            for (int i = reached.nextSetBit(0); i >= 0; i = reached.nextSetBit(i + 1)) {
                int x = w.x0 + i % w.n, z = w.z0 + (i / w.n) % w.n, yy = i / (w.n * w.n);
                if (w.plain(x, yy, z)) { out.set(i); queue[tail++] = i; }
            }
            while (head < tail) {
                for (int p : back.getOrDefault(queue[head++], List.of())) if (!out.get(p)) { out.set(p); queue[tail++] = p; }
            }
            BitSet trapped = (BitSet) reached.clone();
            trapped.andNot(out);
            if (!trapped.isEmpty()) {
                int i = trapped.nextSetBit(0);
                int x = w.x0 + i % w.n, z = w.z0 + (i / w.n) % w.n, yy = i / (w.n * w.n);
                Placed p = w.layout.sampler(BackroomsLayout.floorOf(yy), w.epochs).pieceAt(x, z);
                throw new AssertionError("seed " + seed + ": " + trapped.cardinality() + " trapped spots, e.g. " + x + "," + yy + "," + z
                        + (p == null ? "" : " in " + p.piece().id()));
            }
            for (int rz = -1; rz < 2; rz++) for (int rx = -1; rx < 2; rx++)
                for (Placed p : w.layout.placements(rx, rz, w.epochs.epoch(rx, rz))) if (p != null) seenPieces.add(p.piece().id());
        }
    }

    /** A fold never drops you inside another fold's trigger, so one step is one jump, never a chain. */
    @Test
    void foldsLandOutsideFolds() {
        int checked = 0;
        for (long seed = 1; seed <= 12; seed++) {
            World w = new World(seed, -1, 3);
            Map<Placed, Boolean> done = new IdentityHashMap<>();
            for (int rz = -1; rz < 2; rz++) for (int rx = -1; rx < 2; rx++) for (Placed p : w.layout.placements(rx, rz)) {
                if (p == null || done.put(p, true) != null) continue;
                for (Piece.Fold f : p.folds()) {
                    for (double y = f.y0(); y < f.y1(); y += 0.5) {
                        for (double z = f.z0() + 0.01; z < f.z1(); z += 0.245) {
                            for (double x = f.x0() + 0.01; x < f.x1(); x += 0.245) {
                                Piece.Fold g = w.layout.foldAt(x + f.dx(), y + f.dy(), z + f.dz());
                                assertTrue(g == null, "seed " + seed + " " + p.piece().id() + ": a fold at " + x + "," + y + "," + z
                                        + " lands in another fold");
                                checked++;
                            }
                        }
                    }
                }
            }
        }
        System.out.println("  fold landing points checked: " + checked);
    }

    /** Nothing in view changes when a fold moves you: every block you can see matches its twin. */
    @Test
    void foldsAreSeamless() {
        Map<String, Integer> checked = new TreeMap<>();
        for (long seed = 1; seed <= 12; seed++) {
            World w = new World(seed, -1, 3);
            Map<Placed, Boolean> done = new IdentityHashMap<>();
            for (int rz = -1; rz < 2; rz++) for (int rx = -1; rx < 2; rx++) for (Placed p : w.layout.placements(rx, rz)) {
                if (p == null || done.put(p, true) != null) continue;
                for (Piece.Fold f : p.folds()) {
                    int y = (int) Math.floor(f.y0());
                    for (int z = (int) Math.floor(f.z0()); z < f.z1(); z++) {
                        for (int x = (int) Math.floor(f.x0()); x < f.x1(); x++) {
                            if (!w.stand(x, y, z)) continue;
                            // Only where you step in from outside the trigger.
                            boolean entry = false;
                            for (int[] d : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                                for (int dy = -1; dy <= 1; dy++) {
                                    if (w.layout.foldAt(x + d[0] + 0.5, y + dy, z + d[1] + 0.5) == null && w.reachable(x + d[0], y + dy, z + d[1])) entry = true;
                                }
                            }
                            if (!entry) continue;
                            String bad = compareView(w, x + 0.513, y + 1.62, z + 0.507, f); // off-centre a hair: no ray through an exact corner
                            assertTrue(bad == null, "seed " + seed + " " + p.piece().id() + " fold at " + x + "," + y + "," + z + ": " + bad);
                            checked.merge(p.piece().id(), 1, Integer::sum);
                        }
                    }
                }
            }
        }
        System.out.println("  fold entry spots checked: " + checked);
        assertTrue(checked.size() >= 3, "too few folds placed: " + checked);
    }

    static String compareView(World w, double ex, double ey, double ez, Piece.Fold f) {
        int r = 12;
        for (int y = (int) ey - r; y <= ey + r; y++) {
            for (int z = (int) ez - r; z <= ez + r; z++) {
                for (int x = (int) ex - r; x <= ex + r; x++) {
                    if (!w.inside(x, y, z) || !visible(w, ex, ey, ez, x, y, z)) continue;
                    int a = w.at(x, y, z), b = w.at(x + f.dx(), y + f.dy(), z + f.dz());
                    if (a != b && !(Tile.open(a) && Tile.open(b))) {
                        return "block " + x + "," + y + "," + z + " is " + a + " but its twin is " + b;
                    }
                }
            }
        }
        return null;
    }

    /** Whether the block's centre can be seen from the eye: nothing solid on the way (voxel traversal). */
    static boolean visible(World w, double ex, double ey, double ez, int tx, int ty, int tz) {
        double dx = tx + 0.5 - ex, dy = ty + 0.5 - ey, dz = tz + 0.5 - ez;
        double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (len > 12) return false;
        int x = (int) Math.floor(ex), y = (int) Math.floor(ey), z = (int) Math.floor(ez);
        int sx = dx > 0 ? 1 : -1, sy = dy > 0 ? 1 : -1, sz = dz > 0 ? 1 : -1;
        double ix = dx == 0 ? Double.MAX_VALUE : Math.abs(1 / dx), iy = dy == 0 ? Double.MAX_VALUE : Math.abs(1 / dy),
                iz = dz == 0 ? Double.MAX_VALUE : Math.abs(1 / dz);
        double mx = dx == 0 ? Double.MAX_VALUE : (sx > 0 ? x + 1 - ex : ex - x) * ix;
        double my = dy == 0 ? Double.MAX_VALUE : (sy > 0 ? y + 1 - ey : ey - y) * iy;
        double mz = dz == 0 ? Double.MAX_VALUE : (sz > 0 ? z + 1 - ez : ez - z) * iz;
        for (int i = 0; i < 100; i++) {
            if (x == tx && y == ty && z == tz) return true;
            if (i > 0 && !w.open(x, y, z)) return false;
            if (mx < my && mx < mz) { x += sx; mx += ix; }
            else if (my < mz) { y += sy; my += iy; }
            else { z += sz; mz += iz; }
        }
        return false;
    }

    /** A chunk generated alone sees exactly what the slow single-block query sees: no seams. */
    @Test
    void fillAndTileAgree() {
        BackroomsLayout layout = new BackroomsLayout(42);
        Map<Long, Integer> filled = new java.util.HashMap<>();
        layout.fill(-40, 70, 16, 16, (x, y, z, t) -> filled.put(((long) x << 40) ^ ((long) z << 20) ^ y, t));
        BackroomsLayout fresh = new BackroomsLayout(42);
        for (int y = 0; y < H; y += 1) {
            for (int z = 70; z < 86; z += 3) {
                for (int x = -40; x < -24; x += 5) {
                    assertEquals(filled.get(((long) x << 40) ^ ((long) z << 20) ^ y), Integer.valueOf(fresh.tile(x, y, z)), "block " + x + "," + y + "," + z);
                }
            }
        }
    }

    @Test
    void everyMoodAndPieceShowsUp() {
        BackroomsLayout layout = new BackroomsLayout(7);
        Set<Mood> moods = EnumSet.noneOf(Mood.class);
        Map<String, Integer> pieces = new TreeMap<>();
        for (int rz = -8; rz < 8; rz++) {
            for (int rx = -8; rx < 8; rx++) {
                for (int f = 0; f < BackroomsLayout.FLOORS; f++) moods.add(layout.mood(rx, rz, f));
                Placed last = null;
                for (Placed p : layout.placements(rx, rz)) {
                    if (p != null && p != last) pieces.merge(p.piece().id(), 1, Integer::sum);
                    last = p;
                }
            }
        }
        System.out.println("  pieces in 256 regions: " + pieces);
        assertEquals(EnumSet.allOf(Mood.class), moods);
        for (Piece p : Pieces.ALL) assertTrue(pieces.getOrDefault(p.id(), 0) > 0, p.id() + " never placed");
    }

    @Test
    void showcaseSpotsAreStandable() {
        BackroomsLayout layout = new BackroomsLayout(11);
        Set<String> seen = new java.util.TreeSet<>();
        for (int rz = -6; rz < 6; rz++) for (int rx = -6; rx < 6; rx++) for (Placed p : layout.placements(rx, rz)) {
            if (p == null) continue;
            int[] a = p.piece().showcase(p.ctx());
            assertTrue(Tile.open(layout.tile(a[0], a[1], a[2])) && Tile.open(layout.tile(a[0], a[1] + 1, a[2]))
                    && !Tile.open(layout.tile(a[0], a[1] - 1, a[2])), p.piece().id() + " showcase " + java.util.Arrays.toString(a));
            seen.add(p.piece().id());
        }
        assertEquals(Pieces.ALL.size(), seen.size());
    }

    /**
     * The flooded room's water stays put (nothing it could pour into beside or under it), partitions join
     * exactly the partitions beside them, and the halls' wear never lands in a piece or on a door.
     */
    @Test
    void waterHoldsAndPartitionsJoin() {
        int water = 0, partitions = 0, worn = 0, furniture = 0;
        for (long seed = 1; seed <= 6; seed++) {
            World w = new World(seed, -1, 3);
            for (int y = 1; y < H - 1; y++) for (int z = w.z0 + 1; z < w.z0 + w.n - 1; z++) for (int x = w.x0 + 1; x < w.x0 + w.n - 1; x++) {
                int t = w.at(x, y, z), k = Tile.kind(t);
                if (k == Tile.WATER) {
                    water++;
                    assertTrue(!w.open(x, y - 1, z), "water over nothing at " + x + "," + y + "," + z);
                    for (int[] d : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                        int n = w.at(x + d[0], y, z + d[1]);
                        assertTrue(Tile.kind(n) == Tile.WATER || !Tile.open(n), "water runs out at " + x + "," + y + "," + z);
                    }
                } else if (k == Tile.PARTITION) {
                    partitions++;
                    int[][] d = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};
                    for (int i = 0; i < 4; i++) {
                        boolean joined = (Tile.variant(t) & (1 << i)) != 0;
                        assertEquals(Tile.kind(w.at(x + d[i][0], y, z + d[i][1])) == Tile.PARTITION, joined, "partition join at " + x + "," + y + "," + z);
                    }
                } else if (k == Tile.DESK || k == Tile.CHAIR) {
                    furniture++;
                    boolean inWater = false;
                    for (int[] d : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) inWater |= Tile.kind(w.at(x + d[0], y, z + d[1])) == Tile.WATER;
                    if (inWater) assertTrue((Tile.variant(t) & Tile.WET) != 0, "dry furniture in water at " + x + "," + y + "," + z);
                    int sec = k == Tile.DESK ? Tile.deskSection(Tile.variant(t)) : Tile.DESK_SINGLE;
                    if (sec == Tile.DESK_LEG || sec == Tile.DESK_MIDDLE) {
                        // A long desk runs on from its leg end to its pedestal end (east of the leg, facing north).
                        int[][] step = {{1, 0}, {0, 1}, {-1, 0}, {0, -1}};
                        int[] s = step[Tile.variant(t) & 3];
                        int next = w.at(x + s[0], y, z + s[1]);
                        assertTrue(Tile.kind(next) == Tile.DESK && (Tile.variant(next) & 3) == (Tile.variant(t) & 3)
                                && (Tile.deskSection(Tile.variant(next)) == Tile.DESK_MIDDLE || Tile.deskSection(Tile.variant(next)) == Tile.DESK_PEDESTAL),
                                "long desk breaks off at " + x + "," + y + "," + z);
                    }
                } else if ((k == Tile.WALL || k == Tile.BASEBOARD) && Tile.decor(t) != Tile.PLAIN) {
                    worn++;
                    assertTrue(w.layout.sampler(BackroomsLayout.floorOf(y)).pieceAt(x, z) == null, "wear inside a piece at " + x + "," + y + "," + z);
                }
            }
        }
        System.out.println("  water " + water + ", partitions " + partitions + ", furniture " + furniture + ", worn wall blocks " + worn);
        assertTrue(water > 0 && partitions > 0 && furniture > 0 && worn > 0);
    }

    @Test
    void arrivalIsOpenFloor() {
        BackroomsLayout layout = new BackroomsLayout(3);
        for (long salt = 0; salt < 40; salt++) {
            int[] a = layout.arrival(salt);
            assertTrue(Tile.open(layout.tile(a[0], a[1], a[2])) && Tile.open(layout.tile(a[0], a[1] + 1, a[2]))
                    && !Tile.open(layout.tile(a[0], a[1] - 1, a[2])), "arrival " + java.util.Arrays.toString(a));
        }
    }
}
