package com.jams.relicforge.core;

import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.DefaultAxisPool;
import com.jams.relicforge.core.backrooms.Epochs;
import com.jams.relicforge.core.backrooms.PoolLevel;
import com.jams.relicforge.core.backrooms.Tile;
import com.jams.relicforge.core.facsimile.BodyPart;
import org.junit.jupiter.api.Test;

import java.io.IOException;

import static com.jams.relicforge.core.BossFixture.at;
import static com.jams.relicforge.core.BossFixture.explained;
import static com.jams.relicforge.core.BossFixture.relic;
import static org.junit.jupiter.api.Assertions.*;

/** rf282: the Pool Rooms' Department Head, the Lifeguard: its lair (a hall), its sheet and body, its five relic entries. */
class PoolBossTest {

    /** One region in each 4x4 group can hold a lair, open about 60% of its epochs, and its hall is drawn there. */
    @Test
    void lairsAreRareAndAlwaysHaveTheirHall() {
        PoolLevel level = new PoolLevel(1234);
        int groups = 0, open = 0, drawn = 0;
        for (int gx = -5; gx < 5; gx++) {
            for (int gz = -5; gz < 5; gz++) {
                groups++;
                int named = 0;
                for (int dx = 0; dx < PoolLevel.LAIR_GROUP; dx++)
                    for (int dz = 0; dz < PoolLevel.LAIR_GROUP; dz++) {
                        int rx = gx * PoolLevel.LAIR_GROUP + dx, rz = gz * PoolLevel.LAIR_GROUP + dz;
                        boolean any = false;
                        for (int ep = 0; ep < 5; ep++) {
                            if (!level.lair(rx, rz, ep)) {
                                assertNull(level.lairArena(rx, rz, ep), "an arena where there's no lair");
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
        assertTrue(drawn >= open * 0.97, "a lair's hall is nearly always drawn: " + drawn + "/" + open);
    }

    /**
     * Over many lairs: the arena is the hall, deck to skylight, inside its region; the deep end is water down to its tank;
     * the deck has no hole the risen water could drain through; the wall ring is wall, door or arch (kerbed when it floods).
     */
    @Test
    void arenasAreTheHall() {
        PoolLevel level = new PoolLevel(77);
        int checked = 0;
        for (int rx = -12; rx < 12 && checked < 40; rx++) {
            for (int rz = -12; rz < 12 && checked < 40; rz++) {
                for (int ep = 0; ep < 3; ep++) {
                    int[] a = level.lairArena(rx, rz, ep);
                    if (a == null) continue;
                    checked++;
                    Epochs e = at(ep);
                    int w = a[3] - a[0] - 1, d = a[5] - a[2] - 1;
                    int least = 3 * PoolLevel.MIN_CELL - 1;   // three of the narrowest cells, inside the walls
                    assertTrue(w >= least && w <= 46 && d >= least && d <= 46, "a hall three or four cells a side: " + w + " x " + d);
                    assertEquals(level.base(1), a[1], "the deck");
                    assertEquals(level.height() - 2, a[4], "the skylit ceiling");
                    assertEquals(rx, level.regionOf(a[0]));
                    assertEquals(rx, level.regionOf(a[3]));
                    assertEquals(rz, level.regionOf(a[2]));
                    assertEquals(rz, level.regionOf(a[5]));
                    int[] deep = PoolLevel.deepEnd(a);
                    for (int y = deep[1]; y <= a[1]; y++) {
                        assertEquals(Tile.WATER, Tile.kind(level.tile(deep[0], y, deep[2], e)), "the deep end is water at y " + y);
                    }
                    assertNotEquals(Tile.WATER, Tile.kind(level.tile(deep[0], deep[1] - 1, deep[2], e)), "the tank has a floor");
                    // Nothing under the deck to drain into: every inside column's deck block is floor or pool water.
                    for (int x = a[0] + 1; x < a[3]; x += 2)
                        for (int z = a[2] + 1; z < a[5]; z += 2) {
                            int k = Tile.kind(level.tile(x, a[1], z, e));
                            assertNotEquals(Tile.AIR, k, "a hole in the deck at " + x + "," + z);
                        }
                    // The ring stands on solid floor, so a kerb laid in its arches holds the water in.
                    for (int x = a[0]; x <= a[3]; x++) {
                        for (int z : new int[] {a[2], a[5]}) {
                            assertNotEquals(Tile.AIR, Tile.kind(level.tile(x, a[1], z, e)));
                            assertNotEquals(Tile.WATER, Tile.kind(level.tile(x, a[1], z, e)));
                        }
                    }
                }
            }
        }
        assertTrue(checked >= 10, "lairs checked: " + checked);
    }

    /** rf290 (Jams): it walks on the water (DepartmentHead.walkOnWater); its own gills are only for show. */
    @Test
    void itsGillsAreForShow() throws IOException {
        assertFalse(FacsimileTest.pool().get(BodyPart.Slot.FIXTURE, "gills").orElseThrow().provides().contains("aquatic"));
    }

    // --- the five entries (the rest: BossContractTest) ---------------------------------------------------------

    /** The rope is a chain, Undertow's well says what it does in water, Deep End says so too and refunds; Wet Floor reads. */
    @Test
    void theirNewPhrasesComeUp() {
        AxisPool axes = DefaultAxisPool.create();
        String rope = explained(relic("lane_rope", "burst_damage", null, "water"), axes);
        assertTrue(rope.contains("explain.relicforge.delivery.look.rope") && rope.contains("delivery.chain"), rope);
        assertTrue(explained(relic("bolt", "undertow", null, "water"), axes).contains("explain.relicforge.effect.gravity_well.drown"));
        String deep = explained(relic("bolt", "burst_damage", "deep_end", "water"), axes);
        assertTrue(deep.contains("in_water") && deep.contains("explain.relicforge.do.refund"), deep);
        explained(relic("bolt", "chlorine", "wet_floor", "water"), axes);
    }
}
