package com.jams.relicforge.core;

import com.jams.relicforge.core.backrooms.AbyssLevel;
import com.jams.relicforge.core.backrooms.Epochs;
import com.jams.relicforge.core.backrooms.Piece;
import com.jams.relicforge.core.backrooms.Tile;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The Abyss (Abyss step 1): the loop repeats exactly, so its folds show nothing changing; every pocket of air is sealed
 * but for the water under it (so no water ever runs into it); you arrive two strokes from air; everything stays in its
 * region (a shuffle changes nothing outside it); air thins out going away from the middle.
 *
 * <p>Step 2: every kind of thing turns up; the Riser's and the pump halls' air is sealed as the bells' is; the Riser's
 * lift car is in the same place at every landing (the ride is a jump of one landing); a sunken floor is all under water.
 */
class AbyssLevelTest {
    static final int S = AbyssLevel.SPAN, H = AbyssLevel.HEIGHT, P = AbyssLevel.PERIOD;

    /** One region, filled. */
    static int[] region(AbyssLevel l, int rx, int rz, Epochs e) {
        int[] t = new int[S * S * H];
        l.fill(rx * S, rz * S, S, S, e, (x, y, z, tile) -> t[idx(x - rx * S, y, z - rz * S)] = tile);
        return t;
    }

    static int idx(int x, int y, int z) {
        return (y * S + z) * S + x;
    }

    @Test
    void theLoopRepeats() {
        for (long seed : new long[] {1, 77, 9001}) {
            AbyssLevel l = new AbyssLevel(seed);
            int[] t = region(l, 0, 0, Epochs.NONE);
            for (int y = 0; y < AbyssLevel.OVERLAP; y++)
                for (int z = 0; z < S; z++) for (int x = 0; x < S; x++)
                    assertEquals(t[idx(x, y, z)], t[idx(x, y + P, z)], "the bands differ at " + x + " " + y + " " + z);
        }
    }

    @Test
    void foldLinesWrapAndSitDeepInsideTheBands() {
        AbyssLevel l = new AbyssLevel(5);
        assertNull(l.foldAt(0, AbyssLevel.LOW, 0, Epochs.NONE));
        assertNull(l.foldAt(0, AbyssLevel.HIGH - 0.01, 0, Epochs.NONE));
        Piece.Fold up = l.foldAt(3, AbyssLevel.LOW - 0.01, 4, Epochs.NONE), down = l.foldAt(3, AbyssLevel.HIGH, 4, Epochs.NONE);
        assertNotNull(up);
        assertNotNull(down);
        assertEquals(P, up.dy());
        assertEquals(-P, down.dy());
        double after = AbyssLevel.LOW - 0.01 + up.dy();
        assertTrue(after >= AbyssLevel.LOW && after < AbyssLevel.HIGH);
        // Nobody between the lines can see past the world's top or bottom through the fog.
        assertTrue(AbyssLevel.LOW - AbyssLevel.FOG >= 0);
        assertTrue(AbyssLevel.HIGH + AbyssLevel.FOG <= H);
        assertEquals(1.0, AbyssLevel.dy(AbyssLevel.HIGH - 0.5, AbyssLevel.LOW + 0.5), 1e-9);
    }

    @Test
    void airIsSealedButForTheWaterUnderIt() {
        for (long seed : new long[] {3, 41}) {
            AbyssLevel l = new AbyssLevel(seed);
            assertTrue(sealed(region(l, 0, -1, Epochs.NONE)) > 100, "hardly any air near the middle");
        }
    }

    /** Checks no air touches water but from below (nor leaves the region, nor sits in a prop that holds water); the air blocks. */
    static int sealed(int[] t) {
        int pockets = 0;
        for (int y = 0; y < H; y++) for (int z = 0; z < S; z++) for (int x = 0; x < S; x++) {
            if (t[idx(x, y, z)] != Tile.AIR) continue;
            pockets++;
            int[][] sides = {{1, 0, 0}, {-1, 0, 0}, {0, 0, 1}, {0, 0, -1}, {0, 1, 0}};
            for (int[] d : sides) {
                int nx = x + d[0], ny = y + d[1], nz = z + d[2];
                if (ny >= H) continue;
                assertTrue(nx >= 0 && nx < S && nz >= 0 && nz < S, "air at the edge of the region");
                int n = t[idx(nx, ny, nz)];
                assertNotEquals(Tile.WATER, Tile.kind(n), "water beside air at " + x + " " + y + " " + z);
                assertFalse(Tile.isSunk(n), "a block under water beside air at " + x + " " + y + " " + z);
                if (Tile.kind(n) == Tile.ABYSS_PROP) {
                    int v = Tile.variant(n);
                    assertTrue(Tile.propSolid(v & 15) || (v & Tile.PROP_DRY) != 0, "a prop holding water beside air at " + x + " " + y + " " + z);
                }
            }
        }
        return pockets;
    }

    /** The first region (searching out from the middle) holding a thing of this kind, as {rx, rz}. */
    static int[] find(AbyssLevel l, AbyssLevel.Kind kind) {
        for (int ring = 0; ring < 40; ring++)
            for (int rx = -ring; rx <= ring; rx++) for (int rz = -ring; rz <= ring; rz++) {
                if (Math.max(Math.abs(rx), Math.abs(rz)) != ring) continue;
                for (AbyssLevel.Thing t : l.things(rx, rz, 0)) if (t.kind() == kind) return new int[] {rx, rz};
            }
        return null;
    }

    @Test
    void everyKindTurnsUp() {
        AbyssLevel l = new AbyssLevel(6);
        for (AbyssLevel.Kind k : AbyssLevel.Kind.values()) assertNotNull(find(l, k), k + " never turns up");
    }

    @Test
    void theRisersAndPumpHallsAirIsSealedToo() {
        for (long seed : new long[] {6, 23}) {
            AbyssLevel l = new AbyssLevel(seed);
            for (AbyssLevel.Kind k : new AbyssLevel.Kind[] {AbyssLevel.Kind.RISER, AbyssLevel.Kind.PUMP_HALL}) {
                int[] r = find(l, k);
                assertTrue(sealed(region(l, r[0], r[1], Epochs.NONE)) > 200, k + " holds hardly any air");
            }
        }
    }

    @Test
    void theLiftCarWaitsAtEveryLanding() {
        AbyssLevel l = new AbyssLevel(23);
        int[] r = find(l, AbyssLevel.Kind.RISER);
        AbyssLevel.Thing riser = l.things(r[0], r[1], 0).stream().filter(t -> t.kind() == AbyssLevel.Kind.RISER).findFirst().orElseThrow();
        int cars = 0;
        for (int y = 0; y < H; y++) {
            int at = l.tile(riser.x() + 1, y, riser.z() + 6, Epochs.NONE);
            if (Tile.kind(at) != Tile.ABYSS_PROP || (Tile.variant(at) & 15) != Tile.PROP_LIFT) continue;
            cars++;
            // A ride is a jump of one landing, up or down (round the loop): there's a car there too, with room to stand.
            for (int dir : new int[] {1, -1}) {
                int to = y + dir * AbyssLevel.LAYER;
                to += AbyssLevel.wrap(to);
                int there = l.tile(riser.x() + 1, to, riser.z() + 6, Epochs.NONE);
                assertEquals(Tile.PROP_LIFT, Tile.variant(there) & 15, "no car a landing from " + y);
                assertEquals(Tile.AIR, l.tile(riser.x() + 2, to + 1, riser.z() + 6, Epochs.NONE));
                assertEquals(Tile.GRATE, Tile.kind(l.tile(riser.x() + 2, to - 1, riser.z() + 6, Epochs.NONE)));
            }
        }
        assertTrue(cars >= AbyssLevel.LAYERS, "only " + cars + " landings");
    }

    @Test
    void aSunkenFloorIsAllUnderWater() {
        AbyssLevel l = new AbyssLevel(6);
        int floors = 0;
        for (int rx = -4; rx <= 4; rx++) for (int rz = -4; rz <= 4; rz++) for (AbyssLevel.Thing th : l.things(rx, rz, 0)) {
            if (th.kind() != AbyssLevel.Kind.SUNKEN) continue;
            floors++;
            int[] counts = new int[2];
            l.draw(th, (dx, dy, dz, tile) -> {
                assertNotEquals(Tile.AIR, tile);
                int k = Tile.kind(tile);
                assertTrue(k != Tile.DOOR_LOWER && k != Tile.DOOR_UPPER && k != Tile.ROOM_DOOR, "a door in a sunken floor");
                if (Tile.isSunk(tile)) counts[0]++;
                else assertEquals(Tile.CONCRETE, k, "not under water: " + tile);
                counts[1]++;
            });
            assertTrue(counts[0] > 40, "a sunken floor with hardly anything of its level: " + counts[0]);
        }
        assertTrue(floors > 3);
    }

    @Test
    void youArriveUnderABellTwoStrokesFromAir() {
        AbyssLevel l = new AbyssLevel(12);
        for (long salt = 0; salt < 20; salt++) {
            int[] a = l.arrival(salt, Epochs.NONE);
            assertTrue(a[1] >= AbyssLevel.LOW && a[1] < AbyssLevel.HIGH);
            assertEquals(Tile.WATER, Tile.kind(l.tile(a[0], a[1], a[2], Epochs.NONE)));
            assertEquals(Tile.WATER, Tile.kind(l.tile(a[0], a[1] + 1, a[2], Epochs.NONE)));
            boolean air = false;
            for (int dy = 2; dy <= 6; dy++) air |= l.tile(a[0], a[1] + dy, a[2], Epochs.NONE) == Tile.AIR;
            assertTrue(air, "no air over the arrival");
        }
    }

    @Test
    void aShuffleChangesNothingOutsideItsRegion() {
        AbyssLevel l = new AbyssLevel(8);
        for (int rx = -2; rx <= 2; rx++) for (int rz = -2; rz <= 2; rz++) {
            int frx = rx, frz = rz;
            Epochs neighboursMoved = (x, z) -> x == frx && z == frz ? 0 : 5;
            assertArrayEquals(region(l, rx, rz, Epochs.NONE), region(l, rx, rz, neighboursMoved), "region " + rx + " " + rz);
            for (AbyssLevel.Thing th : l.things(rx, rz, 0)) assertTrue(th.y() >= 0 && th.y() < P);
        }
    }

    @Test
    void fillAndTileAgree() {
        AbyssLevel l = new AbyssLevel(31);
        java.util.Random r = new java.util.Random(4);
        for (AbyssLevel.Kind k : new AbyssLevel.Kind[] {null, AbyssLevel.Kind.RISER, AbyssLevel.Kind.ANCHOR, AbyssLevel.Kind.SUNKEN,
                AbyssLevel.Kind.CABLES, AbyssLevel.Kind.PUMP_HALL}) {
            int[] at = k == null ? new int[] {1, 1} : find(l, k);
            int[] t = region(l, at[0], at[1], Epochs.NONE);
            for (int i = 0; i < 400; i++) {
                int x = r.nextInt(S), y = r.nextInt(H), z = r.nextInt(S);
                assertEquals(t[idx(x, y, z)], l.tile(at[0] * S + x, y, at[1] * S + z, Epochs.NONE), k + " at " + x + " " + y + " " + z);
            }
        }
    }

    @Test
    void bellHatchesHaveRoomToStandInFront() {
        AbyssLevel l = new AbyssLevel(2);
        int doors = 0;
        for (int rx = -2; rx <= 2; rx++) for (int rz = -2; rz <= 2; rz++) for (AbyssLevel.Thing th : l.things(rx, rz, 0)) {
            if (th.kind() != AbyssLevel.Kind.BELL || th.facing() == AbyssLevel.HATCH_NONE) continue;
            if (AbyssLevel.under(th) < 0) continue; // its only copies straddle a fold line: drawn, but not arrived at
            int x = th.x(), y = AbyssLevel.under(th) + 3, z = th.z() + 3;
            assertEquals(Tile.DOOR_LOWER, Tile.kind(l.tile(x, y + 1, z, Epochs.NONE)));
            assertEquals(Tile.DOOR_UPPER, Tile.kind(l.tile(x, y + 2, z, Epochs.NONE)));
            assertEquals(Tile.AIR, l.tile(x + 1, y + 1, z, Epochs.NONE));
            assertEquals(Tile.AIR, l.tile(x + 1, y + 2, z, Epochs.NONE));
            assertNotEquals(Tile.AIR, l.tile(x + 1, y, z, Epochs.NONE), "nothing to stand on in front of a hatch");
            assertEquals(th.facing() == AbyssLevel.HATCH_PASSAGE, Tile.passage(l.tile(x, y + 1, z, Epochs.NONE)));
            doors++;
        }
        assertTrue(doors > 5);
    }

    @Test
    void airThinsAwayFromTheMiddle() {
        AbyssLevel l = new AbyssLevel(19);
        int near = 0, far = 0;
        for (int rx = -2; rx < 2; rx++) for (int rz = -2; rz < 2; rz++) {
            near += air(l, rx, rz);
            far += air(l, rx + 60, rz + 60);
        }
        assertTrue(far * 2 < near, "near " + near + ", far " + far);
    }

    private static int air(AbyssLevel l, int rx, int rz) {
        int n = 0;
        for (AbyssLevel.Thing t : l.things(rx, rz, 0))
            if (t.kind() == AbyssLevel.Kind.BELL || t.kind() == AbyssLevel.Kind.LIFEBOAT) n++;
        return n;
    }
}
