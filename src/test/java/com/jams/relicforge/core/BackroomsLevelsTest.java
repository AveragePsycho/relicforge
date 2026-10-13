package com.jams.relicforge.core;

import com.jams.relicforge.core.backrooms.BoilerLevel;
import com.jams.relicforge.core.backrooms.HotelLevel;
import com.jams.relicforge.core.backrooms.LibraryLevel;
import com.jams.relicforge.core.backrooms.MallLevel;
import com.jams.relicforge.core.backrooms.SchoolLevel;
import com.jams.relicforge.core.backrooms.Epochs;
import com.jams.relicforge.core.backrooms.GridLevel;
import com.jams.relicforge.core.backrooms.ParkadeLevel;
import com.jams.relicforge.core.backrooms.PoolLevel;
import com.jams.relicforge.core.backrooms.Tile;
import org.junit.jupiter.api.Test;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.LongFunction;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The Parkade, the Boiler Rooms and the Pool Rooms (rf150), the Mall, the Hotel, the School and the Library (rf158): every storey's floor joined up (ramps and stairs
 * between storeys, chutes down and back up through the water), nowhere you can get to but not leave, water
 * that stays put, and a shuffled region that changes nothing outside itself.
 */
class BackroomsLevelsTest {
    static final List<LongFunction<GridLevel>> LEVELS = List.of(ParkadeLevel::new, BoilerLevel::new, PoolLevel::new,
            MallLevel::new, HotelLevel::new, SchoolLevel::new, LibraryLevel::new);

    /** A block of whole regions, filled. */
    static final class World {
        final GridLevel level;
        final Epochs epochs;
        final int x0, z0, n, h;
        final int[] tiles;

        World(GridLevel level, int r0, int regions, Epochs epochs) {
            this.level = level;
            this.epochs = epochs;
            x0 = r0 * level.span();
            z0 = r0 * level.span();
            n = regions * level.span();
            h = level.height();
            tiles = new int[n * n * h];
            for (int cz = 0; cz < n; cz += 16) for (int cx = 0; cx < n; cx += 16) {
                level.fill(x0 + cx, z0 + cz, Math.min(16, n - cx), Math.min(16, n - cz), epochs, (x, y, z, t) -> {
                    if (y >= 0 && y < h) tiles[idx(x, y, z)] = t;
                });
            }
        }

        int idx(int x, int y, int z) {
            return (x - x0) + n * ((z - z0) + n * y);
        }

        int at(int x, int y, int z) {
            if (x < x0 || z < z0 || x >= x0 + n || z >= z0 + n || y < 0 || y >= h) return Tile.FILLER;
            return tiles[idx(x, y, z)];
        }

        boolean passable(int x, int y, int z) {
            return Tile.open(at(x, y, z));
        }

        boolean water(int x, int y, int z) {
            return Tile.kind(at(x, y, z)) == Tile.WATER;
        }

        boolean slab(int x, int y, int z) {
            return Tile.kind(at(x, y, z)) == Tile.CONCRETE_SLAB && Tile.variant(at(x, y, z)) == 0;
        }

        /** Whether everything from half-height lo up to hi (half blocks) in a column is free to stand in. */
        boolean clear(int x, int z, int lo, int hi) {
            for (int y = Math.floorDiv(lo, 2); y * 2 < hi; y++) {
                if (y * 2 + 2 <= lo) continue;
                if (passable(x, y, z)) continue;
                if (slab(x, y, z) && lo >= y * 2 + 1) continue;
                return false;
            }
            return true;
        }

        /** Feet heights (half blocks) you can be at in a column: standing on something, on a slab, or swimming. */
        List<Integer> nodes(int x, int z) {
            List<Integer> out = new ArrayList<>();
            for (int y = 1; y < h - 1; y++) {
                if (slab(x, y, z) && passable(x, y + 1, z) && passable(x, y + 2, z)) out.add(2 * y + 1);
                else if (passable(x, y, z) && passable(x, y + 1, z)
                        && (water(x, y, z) || !passable(x, y - 1, z) && !slab(x, y - 1, z))) out.add(2 * y);
            }
            return out;
        }

        long key(int x, int z, int hh) {
            return ((long) (x - x0) * n + (z - z0)) * 128 + hh;
        }

        /** Where you can get to in one move from (x, z, hh). */
        List<long[]> moves(int x, int z, int hh) {
            List<long[]> out = new ArrayList<>();
            int[][] dirs = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
            for (int[] d : dirs) {
                int nx = x + d[0], nz = z + d[1];
                if (nx < x0 || nz < z0 || nx >= x0 + n || nz >= z0 + n) continue;
                int best = -1;
                for (int t : nodes(nx, nz)) {
                    if (t > hh + 2) continue;
                    // Up a step: room to jump at both ends. Down: the way you fall is open.
                    boolean ok = t > hh ? clear(x, z, hh, t + 4) && clear(nx, nz, t, t + 4) : clear(nx, nz, t, hh + 4);
                    if (ok && t > best) best = t;
                }
                if (best >= 0) out.add(new long[] {nx, nz, best});
            }
            // Swimming up and down.
            int y = hh / 2;
            if (hh % 2 == 0 && water(x, y, z)) {
                if (water(x, y + 1, z) || passable(x, y + 1, z)) for (int t : nodes(x, z)) if (t == hh + 2) out.add(new long[] {x, z, t});
                if (water(x, y - 1, z)) out.add(new long[] {x, z, hh - 2});
            }
            if (hh % 2 == 0 && water(x, y - 1, z)) out.add(new long[] {x, z, hh - 2});
            return out;
        }
    }

    /**
     * Every spot standing on a storey's own floor reaches every other in the block of regions, and everywhere
     * reachable at all can get back to one.
     */
    static void checkConnected(World w, String what) {
        GridLevel l = w.level;
        Map<Long, Integer> index = new HashMap<>();
        List<int[]> all = new ArrayList<>();
        for (int z = w.z0; z < w.z0 + w.n; z++) for (int x = w.x0; x < w.x0 + w.n; x++)
            for (int hh : w.nodes(x, z)) { index.put(w.key(x, z, hh), all.size()); all.add(new int[] {x, z, hh}); }
        List<List<Integer>> fwd = new ArrayList<>(), back = new ArrayList<>();
        for (int i = 0; i < all.size(); i++) { fwd.add(new ArrayList<>()); back.add(new ArrayList<>()); }
        for (int i = 0; i < all.size(); i++) {
            int[] a = all.get(i);
            for (long[] m : w.moves(a[0], a[1], a[2])) {
                Integer j = index.get(w.key((int) m[0], (int) m[1], (int) m[2]));
                if (j == null) continue;
                fwd.get(i).add(j);
                back.get(j).add(i);
            }
        }
        List<Integer> plain = new ArrayList<>();
        for (int i = 0; i < all.size(); i++) {
            int[] a = all.get(i);
            int y = a[2] / 2;
            if (a[2] % 2 == 0 && y == l.base(l.floorOf(y)) + 1 && !w.water(a[0], y, a[1])) plain.add(i);
        }
        assertTrue(plain.size() > 1000, what + ": only " + plain.size() + " plain spots");
        boolean[] reached = bfs(fwd, List.of(plain.get(plain.size() / 2)));
        for (int i : plain) {
            int[] a = all.get(i);
            assertTrue(reached[i], what + ": cut off at " + a[0] + "," + (a[2] / 2) + "," + a[1]);
        }
        boolean[] canReturn = bfs(back, plain);
        for (int i = 0; i < all.size(); i++) {
            int[] a = all.get(i);
            if (reached[i]) assertTrue(canReturn[i], what + ": trapped at " + a[0] + "," + (a[2] / 2.0) + "," + a[1]);
        }
    }

    static boolean[] bfs(List<List<Integer>> g, List<Integer> start) {
        boolean[] seen = new boolean[g.size()];
        ArrayDeque<Integer> q = new ArrayDeque<>();
        for (int s : start) { seen[s] = true; q.add(s); }
        while (!q.isEmpty()) for (int j : g.get(q.poll())) if (!seen[j]) { seen[j] = true; q.add(j); }
        return seen;
    }

    @Test
    void connectedAndNoTraps() {
        for (LongFunction<GridLevel> make : LEVELS) {
            for (long seed = 1; seed <= 3; seed++) {
                GridLevel l = make.apply(seed);
                checkConnected(new World(l, -1, 3, Epochs.NONE), l.id() + " seed " + seed);
            }
        }
    }

    @Test
    void connectedAfterShuffles() {
        for (LongFunction<GridLevel> make : LEVELS) {
            for (long seed = 1; seed <= 2; seed++) {
                long s = seed;
                GridLevel l = make.apply(seed);
                checkConnected(new World(l, -1, 3, (rx, rz) -> (int) Math.floorMod(rx * 31 + rz * 17 + s * 5, 4)), l.id() + " shuffled seed " + seed);
            }
        }
    }

    /** A region at a new epoch changes, and nothing outside it but the wall lines along its east and south sides. */
    @Test
    void shuffleStaysInItsRegion() {
        for (LongFunction<GridLevel> make : LEVELS) {
            GridLevel l = make.apply(5);
            int span = l.span();
            World a = new World(l, -1, 3, Epochs.NONE);
            World b = new World(l, -1, 3, (rx, rz) -> rx == 0 && rz == 0 ? 1 : 0);
            int inside = 0, changed = 0;
            for (int y = 0; y < a.h; y++) for (int z = a.z0; z < a.z0 + a.n; z++) for (int x = a.x0; x < a.x0 + a.n; x++) {
                boolean mine = x >= 0 && x <= span && z >= 0 && z <= span;
                boolean diff = a.at(x, y, z) != b.at(x, y, z);
                // Open sky (the parkade's roof) is the same at any epoch: count only what is built.
                boolean built = a.at(x, y, z) != Tile.AIR || b.at(x, y, z) != Tile.AIR;
                if (mine && x < span && z < span && built) { inside++; if (diff) changed++; }
                if (!mine) assertTrue(!diff, l.id() + ": changed outside at " + x + "," + y + "," + z);
            }
            assertTrue(changed > inside / 20, l.id() + ": only " + changed + " of " + inside + " changed");
        }
    }

    /** Water never sits beside air or over it (it would flow), except the open surface. */
    @Test
    void waterStaysPut() {
        for (LongFunction<GridLevel> make : LEVELS) {
            for (long seed = 1; seed <= 3; seed++) {
                World w = new World(make.apply(seed), -1, 2, Epochs.NONE);
                int count = 0;
                for (int y = 1; y < w.h; y++) for (int z = w.z0 + 1; z < w.z0 + w.n - 1; z++) for (int x = w.x0 + 1; x < w.x0 + w.n - 1; x++) {
                    if (!w.water(x, y, z)) continue;
                    count++;
                    int[][] side = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
                    for (int[] d : side) {
                        int t = Tile.kind(w.at(x + d[0], y, z + d[1]));
                        assertTrue(t != Tile.AIR, w.level.id() + ": water flows sideways at " + x + "," + y + "," + z);
                    }
                    assertTrue(Tile.kind(w.at(x, y - 1, z)) != Tile.AIR, w.level.id() + ": water falls at " + x + "," + y + "," + z);
                }
                if (w.level instanceof PoolLevel) assertTrue(count > 500, "pools: only " + count + " water");
            }
        }
    }

    @Test
    void fillAndTileAgree() {
        for (LongFunction<GridLevel> make : LEVELS) {
            GridLevel l = make.apply(9);
            Map<Long, Integer> filled = new HashMap<>();
            l.fill(-40, 70, 16, 16, Epochs.NONE, (x, y, z, t) -> filled.put(((long) x << 40) ^ ((long) z << 20) ^ y, t));
            GridLevel fresh = make.apply(9);
            for (int y = 0; y < l.height(); y += 3) for (int z = 70; z < 86; z += 5) for (int x = -40; x < -24; x += 5)
                assertEquals(filled.get(((long) x << 40) ^ ((long) z << 20) ^ y), Integer.valueOf(fresh.tile(x, y, z, Epochs.NONE)), l.id());
        }
    }

    @Test
    void arrivalIsOpenFloor() {
        for (LongFunction<GridLevel> make : LEVELS) {
            GridLevel l = make.apply(3);
            for (long salt = 0; salt < 20; salt++) {
                int[] a = l.arrival(salt, Epochs.NONE);
                assertTrue(Tile.open(l.tile(a[0], a[1], a[2], Epochs.NONE)) && Tile.open(l.tile(a[0], a[1] + 1, a[2], Epochs.NONE))
                        && !Tile.open(l.tile(a[0], a[1] - 1, a[2], Epochs.NONE)), l.id() + " arrival " + java.util.Arrays.toString(a));
            }
        }
    }

    /** Every level shows its signature things: cars and ramps, boilers and catwalks, pools and chutes, doors. */
    @Test
    void everythingShowsUp() {
        for (LongFunction<GridLevel> make : LEVELS) {
            World w = new World(make.apply(2), -2, 4, Epochs.NONE);
            Map<Integer, Integer> kinds = new HashMap<>();
            int passages = 0, exits = 0;
            for (int t : w.tiles) {
                kinds.merge(Tile.kind(t), 1, Integer::sum);
                if (Tile.kind(t) == Tile.DOOR_LOWER) {
                    if (Tile.passage(t)) passages++;
                    if ((Tile.variant(t) & 4) != 0) exits++;
                }
            }
            int[] want = w.level instanceof ParkadeLevel ? new int[] {Tile.CAR, Tile.CONCRETE_SLAB, Tile.PILLAR, Tile.SODIUM_LAMP, Tile.DOOR_LOWER, Tile.PARKADE_FIXTURE}
                    : w.level instanceof BoilerLevel ? new int[] {Tile.BOILER, Tile.GRATE, Tile.RAILING, Tile.PIPES, Tile.CAGED_LAMP, Tile.STEEL_STAIR, Tile.STEAM_VENT, Tile.VALVE, Tile.DOOR_LOWER}
                    : w.level instanceof PoolLevel ? new int[] {Tile.WATER, Tile.POOL_STAIR, Tile.POOL_LIGHT, Tile.POOL_FIXTURE, Tile.POOL_LADDER, Tile.GLASS_RAIL, Tile.CHAIN, Tile.DOOR_LOWER}
                    : w.level instanceof MallLevel ? new int[] {Tile.STOREFRONT, Tile.SHUTTER, Tile.MALL_LIGHT, Tile.PLANTER, Tile.DEAD_PLANT, Tile.GLASS_RAIL, Tile.WATER, Tile.STEEL_STAIR, Tile.DOOR_LOWER,
                            Tile.MALL_SIGN, Tile.MALL_DECOR}
                    : w.level instanceof HotelLevel ? new int[] {Tile.HOTEL_CARPET, Tile.SCONCE, Tile.CHANDELIER, Tile.HOTEL_STAIR, Tile.WOOD_RAIL, Tile.DOOR_LOWER}
                    : w.level instanceof SchoolLevel ? new int[] {Tile.LOCKER, Tile.CHALKBOARD, Tile.SCHOOL_FIXTURE, Tile.GYM_FLOOR, Tile.SCHOOL_STAIR, Tile.LIGHT, Tile.DOOR_LOWER}
                    : new int[] {Tile.BOOKSHELF, Tile.READING_LAMP, Tile.PENDANT, Tile.WOOD_RAIL, Tile.LIBRARY_STAIR, Tile.LIBRARY_FIXTURE, Tile.DOOR_LOWER};
            for (int k : want) assertTrue(kinds.getOrDefault(k, 0) > 0, w.level.id() + ": no tile kind " + k);
            System.out.println("  " + w.level.id() + ": doors to other levels " + passages + ", exits " + exits + ", kinds " + kinds.keySet());
        }
    }

    /** The polish pass: every piece of the School's, the Library's and the Parkade's own furniture turns up somewhere. */
    @Test
    void ownFurnitureShowsUp() {
        Map<Integer, LongFunction<GridLevel>> levels = Map.of(Tile.SCHOOL_FIXTURE, SchoolLevel::new, Tile.LIBRARY_FIXTURE, LibraryLevel::new,
                Tile.PARKADE_FIXTURE, ParkadeLevel::new);
        for (Map.Entry<Integer, LongFunction<GridLevel>> e : levels.entrySet()) {
            World w = new World(e.getValue().apply(2), -3, 6, Epochs.NONE);
            int[] parts = new int[16];
            for (int t : w.tiles) if (Tile.kind(t) == e.getKey()) parts[Tile.piecePart(t)]++;
            System.out.println("  " + w.level.id() + ": furniture parts " + java.util.Arrays.toString(java.util.Arrays.copyOf(parts, 10)));
            for (int p = 0; p < 10; p++) assertTrue(parts[p] > 0, w.level.id() + ": no furniture part " + p);
        }
    }

    /** The Mall's polish: each shop sign is two blocks side by side, the same word, one of each end, lit or dead together. */
    @Test
    void mallSignsComeInPairs() {
        MallLevel l = new MallLevel(7);
        java.util.Map<Long, Integer> signs = new java.util.HashMap<>();
        l.fill(-64, -64, 128, 128, Epochs.NONE, (x, y, z, t) -> {
            if (Tile.kind(t) == Tile.MALL_SIGN) signs.put(((long) x << 40) ^ ((long) y << 20) ^ (z & 0xFFFFF), t);
        });
        assertTrue(signs.size() > 20, "too few signs: " + signs.size());
        int[] checked = {0};
        l.fill(-64, -64, 128, 128, Epochs.NONE, (x, y, z, t) -> {
            if (Tile.kind(t) != Tile.MALL_SIGN || Tile.piecePart(t) % 2 != 0) return;
            boolean alongZ = (Tile.variant(t) & 3) == Tile.E;
            int nx = alongZ ? x : x + 1, nz = alongZ ? z + 1 : z;
            if (nx >= 64 || nz >= 64) return;
            Integer o = signs.get(((long) nx << 40) ^ ((long) y << 20) ^ (nz & 0xFFFFF));
            assertTrue(o != null, "a sign's low end with no high end beside it at " + x + " " + y + " " + z);
            assertEquals(Tile.piecePart(t) + 1, Tile.piecePart(o), "the two ends say different words at " + x + " " + y + " " + z);
            assertEquals(Tile.signLit(t), Tile.signLit(o), "one end lit, the other dead at " + x + " " + y + " " + z);
            checked[0]++;
        });
        assertTrue(checked[0] > 10);
    }
}
