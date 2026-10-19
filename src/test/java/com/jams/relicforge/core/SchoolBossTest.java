package com.jams.relicforge.core;

import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.DefaultAxisPool;
import com.jams.relicforge.core.backrooms.Epochs;
import com.jams.relicforge.core.backrooms.SchoolLevel;
import com.jams.relicforge.core.backrooms.Tile;
import org.junit.jupiter.api.Test;

import java.util.List;

import static com.jams.relicforge.core.BossFixture.at;
import static com.jams.relicforge.core.BossFixture.explained;
import static com.jams.relicforge.core.BossFixture.relic;
import static org.junit.jupiter.api.Assertions.*;

/**
 * rf291: the School's Department Head, the Principal: its lair (the gym, two storeys with its balcony, lockers, bleachers
 * and a scoreboard), its sheet and body, its five relic entries.
 */
class SchoolBossTest {

    /** One region in each 4x4 group can hold a lair, open about 60% of its epochs, and its gym is always drawn there. */
    @Test
    void lairsAreRareAndAlwaysHaveTheirGym() {
        SchoolLevel level = new SchoolLevel(1234);
        int groups = 0, open = 0, drawn = 0;
        for (int gx = -5; gx < 5; gx++) {
            for (int gz = -5; gz < 5; gz++) {
                groups++;
                int named = 0;
                for (int dx = 0; dx < SchoolLevel.LAIR_GROUP; dx++)
                    for (int dz = 0; dz < SchoolLevel.LAIR_GROUP; dz++) {
                        int rx = gx * SchoolLevel.LAIR_GROUP + dx, rz = gz * SchoolLevel.LAIR_GROUP + dz;
                        boolean any = false;
                        for (int ep = 0; ep < 5; ep++) {
                            if (!level.lair(rx, rz, ep)) {
                                assertNull(level.lairArena(rx, rz, ep), "an arena where there's no lair");
                                assertTrue(level.lairDoors(rx, rz, ep).isEmpty());
                                continue;
                            }
                            any = true;
                            open++;
                            if (level.lairArena(rx, rz, ep) != null) drawn++;
                        }
                        if (any) named++;
                    }
                assertTrue(named <= 1, "at most one lair region per group");
            }
        }
        double rate = open / (double) (groups * 5);
        assertTrue(rate > 0.4 && rate < 0.8, "lair epochs open about 60% of the time: " + rate);
        assertEquals(open, drawn, "a lair's gym is always drawn");
    }

    /**
     * Over a grid of regions and epochs: the arena is the gym, court to roof, three cells a side, inside its region; the
     * court is whole and open to the roof in the middle; it has two ways in at least, on the court, and its lockers,
     * bleachers and scoreboard are there.
     */
    @Test
    void arenasAreTheGymAndItsFittings() {
        SchoolLevel level = new SchoolLevel(77);
        int checked = 0, doors = 0, scoreboards = 0, bleachers = 0;
        for (int rx = -10; rx < 10; rx++) {
            for (int rz = -10; rz < 10; rz++) {
                for (int ep = 0; ep < 3; ep++) {
                    int[] a = level.lairArena(rx, rz, ep);
                    if (a == null) continue;
                    checked++;
                    Epochs e = at(ep);
                    int w = a[3] - a[0] - 1, d = a[5] - a[2] - 1;
                    assertTrue(w >= 3 * SchoolLevel.MIN_CELL - 2 && w <= 3 * SchoolLevel.MAX_CELL + 2 && d >= 3 * SchoolLevel.MIN_CELL - 2
                            && d <= 3 * SchoolLevel.MAX_CELL + 2, "a gym three cells a side: " + w + " x " + d);
                    int floor = level.floorOf(a[1]);
                    assertEquals(level.base(floor), a[1], "the court");
                    assertTrue(floor + 1 < SchoolLevel.FLOORS, "two storeys");
                    assertEquals(level.base(floor + 1) + SchoolLevel.STOREY - 1, a[4], "the roof over the balcony");
                    assertEquals(rx, level.regionOf(a[0]));
                    assertEquals(rx, level.regionOf(a[3]));
                    assertEquals(rz, level.regionOf(a[2]));
                    assertEquals(rz, level.regionOf(a[5]));
                    for (int x = a[0] + 1; x < a[3]; x += 2)
                        for (int z = a[2] + 1; z < a[5]; z += 2)
                            assertNotEquals(Tile.AIR, Tile.kind(level.tile(x, a[1], z, e)), "a hole in the court at " + x + "," + z);
                    int cx = (a[0] + a[3]) / 2, cz = (a[2] + a[5]) / 2;
                    for (int y = a[1] + 1; y < a[4]; y++)
                        assertEquals(Tile.AIR, Tile.kind(level.tile(cx, y, cz, e)), "open court at y " + y);
                    // The fittings, on the court.
                    int lockers = 0, steps = 0;
                    for (int x = a[0] + 1; x < a[3]; x++)
                        for (int z = a[2] + 1; z < a[5]; z++) {
                            for (int y = a[1] + 1; y <= a[1] + 2; y++) {
                                int k = Tile.kind(level.tile(x, y, z, e));
                                if (k == Tile.LOCKER) lockers++;
                                if (k == Tile.SCHOOL_STAIR) steps++;
                            }
                        }
                    assertTrue(lockers >= 8, "banks of lockers: " + lockers);
                    if (steps >= 6) bleachers++;
                    int up = level.base(floor + 1);
                    for (int x = a[0]; x <= a[3]; x++)
                        if (Tile.kind(level.tile(x, up + 2, a[2], e)) == Tile.CHALKBOARD
                                && Tile.kind(level.tile(x, up + 3, a[2], e)) == Tile.CHALKBOARD) {
                            scoreboards++;
                            break;
                        }
                    List<int[]> ways = level.lairDoors(rx, rz, ep);
                    assertTrue(ways.size() >= 2, "The Bell needs two doors at least: " + ways.size() + " at " + rx + "," + rz + " ep " + ep + " " + java.util.Arrays.toString(a));
                    for (int[] door : ways) {
                        doors++;
                        assertEquals(a[1] + 1, door[1], "on the court");
                        assertTrue(door[0] > a[0] && door[0] < a[3] && door[2] > a[2] && door[2] < a[5], "inside the arena");
                        assertTrue(door[3] == Tile.N || door[3] == Tile.E || door[3] == Tile.S || door[3] == Tile.W);
                        assertNotEquals(Tile.AIR, Tile.kind(level.tile(door[0], a[1], door[2], e)), "floor under it");
                        int k = Tile.kind(level.tile(door[0], door[1], door[2], e));
                        assertNotEquals(Tile.LOCKER, k, "a locker in a doorway");
                        assertNotEquals(Tile.SCHOOL_STAIR, k, "a bleacher in a doorway");
                    }
                }
            }
        }
        assertTrue(checked >= 20, "lairs checked: " + checked);
        assertTrue(doors >= checked * 2, "a few doors each: " + doors + " in " + checked);
        assertTrue(bleachers >= checked * 3 / 4, "bleachers, nearly always: " + bleachers + " in " + checked);
        assertTrue(scoreboards >= checked * 3 / 4, "the scoreboard is up, nearly always: " + scoreboards + " in " + checked);
    }

    // --- the five entries (the rest: BossContractTest) ---------------------------------------------------------

    /** Each reads on its own, and the Principal's own calls have their words. */
    @Test
    void eachReadsAndThePrincipalSpeaks() {
        AxisPool axes = DefaultAxisPool.create();
        explained(relic("dodgeball", "detention", "the_bell", "force"), axes);
        explained(relic("bolt", "hall_pass", "pop_quiz", "force"), axes);
        TestLang.assertHas("message.relicforge.backrooms.boss.principal.pop_quiz", "message.relicforge.backrooms.boss.principal.detention",
                "message.relicforge.backrooms.boss.principal.roll_call", "message.relicforge.backrooms.boss.principal.shape.circle",
                "message.relicforge.backrooms.boss.principal.shape.square", "message.relicforge.backrooms.boss.principal.shape.triangle");
    }
}
