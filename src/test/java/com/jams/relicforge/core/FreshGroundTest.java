package com.jams.relicforge.core;

import com.jams.relicforge.core.backrooms.Tile;
import com.jams.relicforge.core.realm.FreshGround;
import com.jams.relicforge.core.relic.Rarity;
import org.junit.jupiter.api.Test;


import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Fold-taken ground growing back as new ground, or now and then as the Backrooms (rf153). */
class FreshGroundTest {
    @Test
    void donorsAreFarAndChunkAligned() {
        for (long seed = 0; seed < 50; seed++) {
            int[][] d = FreshGround.donors(seed);
            assertEquals(FreshGround.TRIES, d.length);
            for (int[] o : d) {
                assertEquals(0, Math.floorMod(o[0], 16));
                assertEquals(0, Math.floorMod(o[1], 16));
                double dist = Math.hypot(o[0], o[1]);
                assertTrue(dist > FreshGround.NEAR - 16 && dist < FreshGround.FAR + 16, "distance " + dist);
            }
        }
    }

    @Test
    void rimRingsTheBox() {
        // A 3x2 box: the ring around it is 5x4 minus the 6 inside = 14 columns.
        assertEquals(14, FreshGround.rim(0, 0, 2, 1).size());
    }

    @Test
    void matchShiftsToTheRimAndPrefersTheCloseFit() {
        int[] here = {70, 71, 72, 70, 69, 70};
        FreshGround.Match same = FreshGround.match(here, new int[] {64, 65, 66, 64, 63, 64});
        assertEquals(6, same.dy());
        assertTrue(same.score() < 1.0, "score " + same.score());
        FreshGround.Match rough = FreshGround.match(here, new int[] {60, 80, 55, 90, 64, 70});
        assertTrue(rough.score() > same.score());
        assertEquals(0, FreshGround.best(new FreshGround.Match[] {same, rough}));
        // A cliff can't be matched by a huge shift: it's clamped.
        assertEquals(FreshGround.MAX_SHIFT, FreshGround.match(new int[] {120, 120}, new int[] {60, 60}).dy());
    }

    @Test
    void seepageIsRareAndMostlyHighTiers() {
        assertTrue(FreshGround.seepChance(Rarity.COMMON) < 0.01);
        assertTrue(FreshGround.seepChance(Rarity.FABLED) > 4 * FreshGround.seepChance(Rarity.RARE));
        assertTrue(FreshGround.seepChance(Rarity.MYTHIC) >= FreshGround.seepChance(Rarity.FABLED));
    }

    static boolean[] box(int sx, int sy, int sz) {
        boolean[] in = new boolean[sx * sy * sz];
        java.util.Arrays.fill(in, true);
        return in;
    }

    /** A hillside in a box with a ring of world round it: ground to y 3, a bank to y 5 for x >= 7; the fold took the middle. */
    static byte[] hill(int sx, int sy, int sz) {
        byte[] was = new byte[sx * sy * sz];
        for (int y = 0; y < sy; y++) for (int z = 0; z < sz; z++) for (int x = 0; x < sx; x++)
            was[x + sx * (z + sz * y)] = y <= 3 || x >= 7 && y <= 5 ? FreshGround.SOLID : FreshGround.OPEN;
        return was;
    }

    static boolean[] taken(int sx, int sy, int sz) {
        boolean[] in = new boolean[sx * sy * sz];
        for (int y = 1; y < sy - 1; y++) for (int z = 1; z < sz - 1; z++) for (int x = 1; x < sx - 1; x++) in[x + sx * (z + sz * y)] = true;
        return in;
    }

    @Test
    void seepCopiesTheGroundInTheBackroomsWithADoor() {
        int sx = 14, sy = 9, sz = 14;
        byte[] was = hill(sx, sy, sz);
        boolean[] in = taken(sx, sy, sz);
        for (long seed = 0; seed < 30; seed++) {
            int[] t = FreshGround.seep(was, in, sx, sy, sz, seed);
            assertNotNull(t, "seed " + seed);
            int doors = 0, carpet = 0;
            for (int y = 0; y < sy; y++) for (int z = 0; z < sz; z++) for (int x = 0; x < sx; x++) {
                int i = x + sx * (z + sz * y), c = t[i];
                if (!in[i]) { assertEquals(FreshGround.OUTSIDE, c); continue; }
                if (Tile.kind(c) == Tile.CARPET) carpet++;
                if (Tile.kind(c) == Tile.DOOR_LOWER) {
                    doors++;
                    assertTrue(Tile.passage(c));
                    assertEquals(Tile.DOOR_UPPER, Tile.kind(t[x + sx * (z + sz * (y + 1))]));
                    int f = Tile.variant(c) & 3, fx = x + new int[] {0, 1, 0, -1}[f], fz = z + new int[] {-1, 0, 1, 0}[f];
                    int front = t[fx + sx * (fz + sz * y)], above = t[fx + sx * (fz + sz * (y + 1))];
                    assertTrue(front == Tile.AIR || front == FreshGround.OUTSIDE && was[fx + sx * (fz + sz * y)] == FreshGround.OPEN, "open in front");
                    assertTrue(above == Tile.AIR || above == FreshGround.OUTSIDE, "two high");
                }
                // Nothing of the world's own: only Backrooms tiles.
                int k = Tile.kind(c);
                assertTrue(k == Tile.AIR || k == Tile.CARPET || k == Tile.CEILING || k == Tile.LIGHT || k == Tile.WALL
                        || k == Tile.BASEBOARD || k == Tile.DOOR_LOWER || k == Tile.DOOR_UPPER, "tile " + k);
            }
            assertEquals(1, doors);
            assertTrue(carpet > 20, "the ground's top is carpet");
        }
    }

    @Test
    void seepIsWrong() {
        int sx = 14, sy = 9, sz = 14;
        byte[] was = hill(sx, sy, sz);
        boolean[] in = taken(sx, sy, sz);
        int differ = 0;
        for (long seed = 0; seed < 10; seed++) {
            int[] t = FreshGround.seep(was, in, sx, sy, sz, seed);
            // The bank moved: somewhere solid copy stands where it was open, or the other way round.
            for (int i = 0; i < t.length; i++) {
                if (!in[i] || Tile.kind(t[i]) == Tile.DOOR_LOWER || Tile.kind(t[i]) == Tile.DOOR_UPPER) continue;
                if ((t[i] == Tile.AIR) != (was[i] == FreshGround.OPEN)) { differ++; break; }
            }
            assertEquals(2, FreshGround.faults(seed).size());
        }
        assertEquals(10, differ, "every copy is off somewhere");
    }

    @Test
    void flatGroundWithNowhereToStandIsNoSeep() {
        int sx = 6, sy = 4, sz = 6;
        byte[] was = new byte[sx * sy * sz];
        java.util.Arrays.fill(was, FreshGround.SOLID);
        assertNull(FreshGround.seep(was, taken(sx, sy, sz), sx, sy, sz, 1));
    }
}
