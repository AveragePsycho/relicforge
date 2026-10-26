package com.jams.relicforge.core;

import com.jams.relicforge.core.LevelWalk.World;
import com.jams.relicforge.core.backrooms.BackroomsLayout;
import com.jams.relicforge.core.backrooms.BoilerLevel;
import com.jams.relicforge.core.backrooms.Epochs;
import com.jams.relicforge.core.backrooms.GridLevel;
import com.jams.relicforge.core.backrooms.HotelLevel;
import com.jams.relicforge.core.backrooms.LevelPlan;
import com.jams.relicforge.core.backrooms.LibraryLevel;
import com.jams.relicforge.core.backrooms.MallLevel;
import com.jams.relicforge.core.backrooms.ParkadeLevel;
import com.jams.relicforge.core.backrooms.PoolLevel;
import com.jams.relicforge.core.backrooms.SchoolLevel;
import com.jams.relicforge.core.backrooms.Tile;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.LongFunction;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Level 0 (the Lobby) and the grid levels: the Parkade, the Boiler Rooms and the Pool Rooms (rf150), the Mall, the Hotel,
 * the School and the Library (rf158). Every storey's floor joined up (ramps and stairs between storeys, folds, holes,
 * chutes down and back up through the water), nowhere you can get to but not leave, a shuffled region that changes
 * nothing outside itself, no seams, open floor to arrive on; and each grid level's water and signature things.
 */
class BackroomsLevelsTest {
    static final List<LongFunction<GridLevel>> GRID = List.of(ParkadeLevel::new, BoilerLevel::new, PoolLevel::new,
            MallLevel::new, HotelLevel::new, SchoolLevel::new, LibraryLevel::new);

    /** Level 0 and the grid levels: the invariants every walkable level keeps. */
    static final List<LongFunction<LevelPlan>> WALKABLE = List.of(BackroomsLayout::new, ParkadeLevel::new, BoilerLevel::new, PoolLevel::new,
            MallLevel::new, HotelLevel::new, SchoolLevel::new, LibraryLevel::new);

    /** A shuffle of the 3 by 3 regions round (0, 0): some at new epochs. */
    static Epochs shuffled(long seed) {
        // Epoch 0 is the old generation, the others the new one (rf570), so old and new regions meet too.
        return (rx, rz) -> {
            int e = (int) Math.floorMod(rx * 31 + rz * 17 + seed * 5, 4);
            return e == 0 ? 0 : e | Epochs.MODERN;
        };
    }

    @Test
    void connectedAndNoTraps() {
        for (LongFunction<LevelPlan> make : WALKABLE) {
            for (long seed = 1; seed <= 2; seed++) {
                LevelPlan l = make.apply(seed);
                LevelWalk.checkConnected(LevelWalk.plain3(l, seed), l.id() + " seed " + seed);
            }
        }
    }

    /** Shuffled regions (some of the nine at a new epoch) still join up with each other and the rest. */
    @Test
    void connectedAfterShuffles() {
        for (LongFunction<LevelPlan> make : WALKABLE) {
            for (long seed = 1; seed <= 2; seed++) {
                LevelPlan l = make.apply(seed);
                LevelWalk.checkConnected(new World(l, -1, 3, shuffled(seed)), l.id() + " shuffled seed " + seed);
            }
        }
    }

    /**
     * A region at a new epoch draws new rooms, and nothing outside it changes but the wall lines along its east and
     * south sides (whose corner posts look at its walls).
     */
    @Test
    void shuffleStaysInItsRegion() {
        for (LongFunction<LevelPlan> make : WALKABLE) {
            for (int seed = 1; seed <= 2; seed++) {
                LevelPlan l = make.apply(seed);
                int span = l.span(), epoch = seed;
                World a = new World(l, -1, 3, Epochs.NONE), b = new World(l, -1, 3, (rx, rz) -> rx == 0 && rz == 0 ? epoch | Epochs.MODERN : 0);
                int inside = 0, changed = 0;
                for (int y = 0; y < a.h; y++) for (int z = a.z0; z < a.z0 + a.n; z++) for (int x = a.x0; x < a.x0 + a.n; x++) {
                    boolean mine = x >= 0 && x <= span && z >= 0 && z <= span;
                    int i = a.idx(x, y, z), ta = a.tiles[i], tb = b.tiles[i];
                    // Open sky (the parkade's roof) is the same at any epoch: count only what is built.
                    if (mine && x < span && z < span && (ta != Tile.AIR || tb != Tile.AIR)) { inside++; if (ta != tb) changed++; }
                    if (!mine && ta != tb) throw new AssertionError(l.id() + " seed " + seed + " epoch " + epoch + ": changed outside at " + x + "," + y + "," + z);
                }
                assertTrue(changed > inside / 20, l.id() + " seed " + seed + " epoch " + epoch + ": only " + changed + " of " + inside + " changed");
            }
        }
    }

    /** A chunk generated alone sees exactly what the slow single-block query sees: no seams. */
    @Test
    void fillAndTileAgree() {
        for (LongFunction<LevelPlan> make : WALKABLE) {
            LevelPlan l = make.apply(9);
            Map<Long, Integer> filled = new HashMap<>();
            l.fill(-40, 70, 16, 16, Epochs.FRESH, (x, y, z, t) -> filled.put(((long) x << 40) ^ ((long) z << 20) ^ y, t));
            LevelPlan fresh = make.apply(9);
            for (int y = 0; y < l.height(); y += 2) for (int z = 70; z < 86; z += 3) for (int x = -40; x < -24; x += 5)
                assertEquals(filled.get(((long) x << 40) ^ ((long) z << 20) ^ y), Integer.valueOf(fresh.tile(x, y, z, Epochs.FRESH)), l.id() + " at " + x + "," + y + "," + z);
        }
    }

    @Test
    void arrivalIsOpenFloor() {
        for (LongFunction<LevelPlan> make : WALKABLE) {
            LevelPlan l = make.apply(3);
            for (long salt = 0; salt < 20; salt++) {
                int[] a = l.arrival(salt, Epochs.FRESH);
                assertTrue(Tile.open(l.tile(a[0], a[1], a[2], Epochs.FRESH)) && Tile.open(l.tile(a[0], a[1] + 1, a[2], Epochs.FRESH))
                        && !Tile.open(l.tile(a[0], a[1] - 1, a[2], Epochs.FRESH)), l.id() + " arrival " + java.util.Arrays.toString(a));
            }
        }
    }

    /** Polish audit P8: an arrival asked for near somewhere lands in that area, on open floor (and anywhere still works). */
    @Test
    void arrivalNearLandsInTheArea() {
        for (LongFunction<LevelPlan> make : WALKABLE) {
            LevelPlan l = make.apply(3);
            for (long salt = 0; salt < 10; salt++) {
                com.jams.relicforge.core.backrooms.Arrivals.Area near =
                        new com.jams.relicforge.core.backrooms.Arrivals.Area(4000, -2500, l.span() / 2);
                int[] a = l.arrival(salt, Epochs.FRESH, near);
                assertTrue(Tile.open(l.tile(a[0], a[1], a[2], Epochs.FRESH)) && Tile.open(l.tile(a[0], a[1] + 1, a[2], Epochs.FRESH))
                        && !Tile.open(l.tile(a[0], a[1] - 1, a[2], Epochs.FRESH)), l.id() + " near arrival " + java.util.Arrays.toString(a));
                // The Lobby looks a few blocks round each spot it tries; the grid levels at the spot itself.
                int slack = near.reach() + 13;
                assertTrue(Math.abs(a[0] - near.x()) <= slack && Math.abs(a[2] - near.z()) <= slack,
                        l.id() + " near arrival out of the area " + java.util.Arrays.toString(a));
            }
        }
    }

    /** Water never sits beside air or over it (it would flow), except the open surface. */
    @Test
    void waterStaysPut() {
        for (LongFunction<GridLevel> make : GRID) {
            for (long seed = 1; seed <= 3; seed++) {
                World w = LevelWalk.plain3(make.apply(seed), seed);
                int count = 0;
                for (int y = 1; y < w.h; y++) for (int z = w.z0 + 1; z < w.z0 + w.n - 1; z++) for (int x = w.x0 + 1; x < w.x0 + w.n - 1; x++) {
                    if (!w.water(x, y, z)) continue;
                    count++;
                    for (int[] d : LevelWalk.SIDES) {
                        if (d[1] != 0) continue;
                        assertTrue(Tile.kind(w.at(x + d[0], y, z + d[2])) != Tile.AIR, w.level.id() + ": water flows sideways at " + x + "," + y + "," + z);
                    }
                    assertTrue(Tile.kind(w.at(x, y - 1, z)) != Tile.AIR, w.level.id() + ": water falls at " + x + "," + y + "," + z);
                }
                if (w.level instanceof PoolLevel) assertTrue(count > 500, "pools: only " + count + " water");
            }
        }
    }

    /** Every level shows its signature things: cars and ramps, boilers and catwalks, pools and chutes, doors. */
    @Test
    void everythingShowsUp() {
        for (LongFunction<GridLevel> make : GRID) {
            World w = new World(make.apply(2), -2, 4, Epochs.FRESH);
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
            World w = new World(e.getValue().apply(2), -3, 6, Epochs.FRESH);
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
        l.fill(-64, -64, 128, 128, Epochs.FRESH, (x, y, z, t) -> {
            if (Tile.kind(t) == Tile.MALL_SIGN) signs.put(((long) x << 40) ^ ((long) y << 20) ^ (z & 0xFFFFF), t);
        });
        assertTrue(signs.size() > 20, "too few signs: " + signs.size());
        int[] checked = {0};
        l.fill(-64, -64, 128, 128, Epochs.FRESH, (x, y, z, t) -> {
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
