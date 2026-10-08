package com.jams.relicforge.core;

import com.jams.relicforge.core.backrooms.Tile;
import com.jams.relicforge.core.realm.FreshGround;
import com.jams.relicforge.core.relic.Rarity;
import org.junit.jupiter.api.Test;

import java.util.ArrayDeque;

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

    @Test
    void seepIsARoomWithAWayInAndADoor() {
        int sx = 7, sy = 5, sz = 7;
        for (long seed = 0; seed < 20; seed++) {
            int[] t = FreshGround.seep(box(sx, sy, sz), sx, sy, sz, seed);
            assertNotNull(t);
            int doors = 0, light = 0;
            int[] doorAt = null, gapAt = null;
            for (int y = 0; y < sy; y++) for (int z = 0; z < sz; z++) for (int x = 0; x < sx; x++) {
                int c = t[x + sx * (z + sz * y)];
                if (y == 0) assertEquals(Tile.CARPET, Tile.kind(c));
                if (Tile.kind(c) == Tile.LIGHT) light++;
                if (Tile.kind(c) == Tile.DOOR_LOWER) {
                    doors++;
                    assertTrue(Tile.passage(c));
                    doorAt = new int[] {x, y, z};
                }
                boolean edge = x == 0 || z == 0 || x == sx - 1 || z == sz - 1;
                if (edge && y == 1 && c == Tile.AIR) gapAt = new int[] {x, y, z};
            }
            assertEquals(1, doors);
            assertTrue(light > 0);
            assertNotNull(gapAt, "a way in");
            assertTrue(reach(t, sx, sy, sz, gapAt, doorAt), "the door can be reached from the way in");
        }
    }

    @Test
    void tooSmallToStandInIsNoSeep() {
        assertNull(FreshGround.seep(box(3, 3, 3), 3, 3, 3, 1));
    }

    /** Walks open air (two high) from {@code from} to a spot beside {@code door}. */
    static boolean reach(int[] t, int sx, int sy, int sz, int[] from, int[] door) {
        boolean[] seen = new boolean[t.length];
        ArrayDeque<int[]> q = new ArrayDeque<>();
        q.add(from);
        seen[from[0] + sx * (from[2] + sz * from[1])] = true;
        while (!q.isEmpty()) {
            int[] p = q.poll();
            if (Math.abs(p[0] - door[0]) + Math.abs(p[2] - door[2]) == 1 && p[1] == door[1]) return true;
            for (int[] d : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                int x = p[0] + d[0], z = p[2] + d[1], y = p[1];
                if (x < 0 || z < 0 || x >= sx || z >= sz) continue;
                int i = x + sx * (z + sz * y);
                if (seen[i] || t[i] != Tile.AIR || t[x + sx * (z + sz * (y + 1))] != Tile.AIR) continue;
                seen[i] = true;
                q.add(new int[] {x, y, z});
            }
        }
        return false;
    }
}
