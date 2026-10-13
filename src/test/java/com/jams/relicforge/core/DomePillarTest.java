package com.jams.relicforge.core;

import com.jams.relicforge.dome.Pillar;
import com.jams.relicforge.dome.Pillar.Kind;
import org.junit.jupiter.api.Test;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** rf334: the dome wall's stair pillars, walked block by block from the doorway on the apron. */
class DomePillarTest {
    static final int TOP = 256, W = Pillar.WIDE;

    static boolean boiler = true;

    static Kind k(int a, int b, int v) {
        return Pillar.at(a, b, v, TOP, Pillar.DEPTH, boiler).kind();
    }

    static boolean open(int a, int b, int v) {
        if (a < 0 || b < 0 || a >= W || b >= W) return true;
        Kind k = k(a, b, v);
        return k == Kind.AIR || k == Kind.DOOR_GAP || k == Kind.PASSAGE || k == Kind.BOILER_DOOR;
    }

    static boolean standable(int a, int b, int v) {
        Kind k = k(a, b, v);
        return (k == Kind.STEP || k == Kind.LANDING || k == Kind.FLOOR) && open(a, b, v + 1) && open(a, b, v + 2);
    }

    /** Every place you can stand inside, reached from the doorway by walking, stepping up one or dropping down. */
    static Set<Long> walk() {
        Set<Long> seen = new HashSet<>();
        ArrayDeque<int[]> todo = new ArrayDeque<>();
        int[] door = {Pillar.SHELL + 1, Pillar.SHELL, -1};
        assertTrue(standable(door[0], door[1], door[2]), "inside the doorway");
        todo.add(door);
        while (!todo.isEmpty()) {
            int[] p = todo.poll();
            if (!seen.add(key(p[0], p[1], p[2]))) continue;
            for (int[] d : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                int a = p[0] + d[0], b = p[1] + d[1];
                if (a < Pillar.SHELL || b < Pillar.SHELL || a >= W - Pillar.SHELL || b >= W - Pillar.SHELL) continue;
                for (int v = p[2] + 1; v >= p[2] - 20; v--) {
                    if (!standable(a, b, v)) continue;
                    // the way there: headroom to step up, or a clear drop
                    boolean clear = true;
                    for (int y = Math.max(v, p[2]) + 1; y <= p[2] + 3 && clear; y++) clear = open(a, b, y) || y <= v;
                    if (v > p[2] && !open(p[0], p[1], p[2] + 3)) clear = false;
                    if (clear) todo.add(new int[] {a, b, v});
                    break;
                }
            }
        }
        return seen;
    }

    static long key(int a, int b, int v) {
        return ((long) a << 40) | ((long) b << 20) | (v & 0xFFFFF);
    }

    static int v(long key) {
        int v = (int) (key & 0xFFFFF);
        return v >= 0x80000 ? v - 0x100000 : v;
    }

    @Test
    void theStairsClimbToTheTopLanding() {
        Set<Long> reached = walk();
        int high = reached.stream().mapToInt(DomePillarTest::v).max().orElseThrow();
        int top = -1 + (TOP - 6) / Pillar.FLIGHT * Pillar.FLIGHT;
        assertEquals(top, high, "the top landing");
        assertTrue(high < TOP - 4, "under the roof with room to stand");
    }

    @Test
    void theStairsGoDownToTheBoilerRooms() {
        boiler = true;
        Set<Long> reached = walk();
        int low = reached.stream().mapToInt(DomePillarTest::v).min().orElseThrow();
        assertEquals(-1 - Pillar.DEPTH * Pillar.FLIGHT, low, "the bottom of the stair");
        int doors = 0;
        for (long p : reached) {
            int a = (int) (p >> 40), b = (int) ((p >> 20) & 0xFFFFF), v = v(p);
            if (v != low) continue;
            for (int[] d : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                if (k(a + d[0], b + d[1], v + 1) == Kind.BOILER_DOOR) doors++;
            }
        }
        assertTrue(doors >= 2, "the Boiler Rooms' doorway at the bottom: " + doors);
        boiler = false;
        int sealed = 0;
        for (int a = 0; a < W; a++) for (int b = 0; b < W; b++) for (int v = low; v < low + 5; v++) {
            assertNotEquals(Kind.BOILER_DOOR, k(a, b, v));
            if (k(a, b, v) == Kind.SEALED) sealed++;
        }
        assertTrue(sealed > 0, "the rest end at a sealed vent");
        boiler = true;
    }

    @Test
    void depthFitsAboveTheWorldsFloor() {
        assertEquals(Pillar.DEPTH, Pillar.depth(128));
        assertEquals(0, Pillar.depth(10));
        assertTrue(-1 - Pillar.depth(70) * Pillar.FLIGHT > -70);
    }

    @Test
    void theBackDoorwaysCanBeWalkedInto() {
        Set<Long> reached = walk();
        int passages = 0;
        for (long p : reached) {
            int a = (int) (p >> 40), b = (int) ((p >> 20) & 0xFFFFF), v = v(p);
            if (b + 1 < W && k(a, b + 1, v + 1) == Kind.PASSAGE) passages++;
        }
        assertTrue(passages >= 4, "doorways on the back landings: " + passages);
    }

    @Test
    void aDoorwayOnTheApronAndShellElsewhere() {
        assertEquals(Kind.DOOR_GAP, k(Pillar.SHELL + 1, 0, 0));
        assertEquals(Kind.SHELL, k(Pillar.SHELL + 1, 0, 5));
        assertEquals(Kind.ROOF, k(10, 10, TOP - 1));
        assertEquals(Kind.NONE, k(W, 0, 0));
        assertEquals(Kind.NONE, k(0, -1, 0));
    }

    @Test
    void pillarsAreRareAndClearOfTheSeam() {
        int radius = 15000, found = 0;
        int half = (int) Math.floor(Math.PI * radius);
        for (int slot = Math.floorDiv(-half, Pillar.EVERY); slot <= Math.floorDiv(half, Pillar.EVERY); slot++) {
            int s = Pillar.start(slot, radius);
            if (s == Integer.MIN_VALUE) continue;
            found++;
            assertTrue(s > -half && s + W < half, "inside the seam");
            assertEquals(s, Pillar.covering(s, radius));
            assertEquals(s, Pillar.covering(s + W - 1, radius));
            assertEquals(Integer.MIN_VALUE, Pillar.covering(s + W, radius));
            assertEquals(Integer.MIN_VALUE, Pillar.covering(s - 1, radius));
            assertEquals(0, Math.floorMod(s, 32), "on the pilaster rhythm");
        }
        int slots = 2 * half / Pillar.EVERY;
        assertTrue(found > slots / 6 && found < slots / 2, found + " of " + slots);
    }
}
