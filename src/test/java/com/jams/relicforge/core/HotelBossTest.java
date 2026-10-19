package com.jams.relicforge.core;

import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.DefaultAxisPool;
import com.jams.relicforge.core.backrooms.Epochs;
import com.jams.relicforge.core.backrooms.HotelLevel;
import com.jams.relicforge.core.backrooms.Tile;
import org.junit.jupiter.api.Test;

import java.util.List;

import static com.jams.relicforge.core.BossFixture.at;
import static com.jams.relicforge.core.BossFixture.explained;
import static com.jams.relicforge.core.BossFixture.relic;
import static org.junit.jupiter.api.Assertions.*;

/**
 * rf289: the Hotel's Department Head, the Night Manager: its lair (the atrium, a ring of numbered doors round its lobby),
 * its sheet and body, its five relic entries.
 */
class HotelBossTest {

    /** One region in each 4x4 group can hold a lair, open about 60% of its epochs, and its atrium is always drawn there. */
    @Test
    void lairsAreRareAndAlwaysHaveTheirAtrium() {
        HotelLevel level = new HotelLevel(1234);
        int groups = 0, open = 0, drawn = 0;
        for (int gx = -5; gx < 5; gx++) {
            for (int gz = -5; gz < 5; gz++) {
                groups++;
                int named = 0;
                for (int dx = 0; dx < HotelLevel.LAIR_GROUP; dx++)
                    for (int dz = 0; dz < HotelLevel.LAIR_GROUP; dz++) {
                        int rx = gx * HotelLevel.LAIR_GROUP + dx, rz = gz * HotelLevel.LAIR_GROUP + dz;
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
        assertEquals(open, drawn, "a lair's atrium is always drawn");
    }

    /**
     * Over a grid of regions and epochs: the arena is the atrium, lobby floor to laylight, inside its region; the lobby
     * floor is whole; its ring of doors is drawn (shut numbered doors, a corridor's floor behind and the lobby's in
     * front), at least two of them, all on the lobby floor and inside the arena.
     */
    @Test
    void arenasAreTheAtriumAndItsDoors() {
        HotelLevel level = new HotelLevel(77);
        int checked = 0, doors = 0;
        for (int rx = -10; rx < 10; rx++) {
            for (int rz = -10; rz < 10; rz++) {
                for (int ep = 0; ep < 3; ep++) {
                    int[] a = level.lairArena(rx, rz, ep);
                    if (a == null) continue;
                    checked++;
                    Epochs e = at(ep);
                    int w = a[3] - a[0] - 1, d = a[5] - a[2] - 1;
                    assertTrue(w >= 3 * HotelLevel.MIN_CELL - 2 && w <= 3 * HotelLevel.MAX_CELL + 2 && d >= 3 * HotelLevel.MIN_CELL - 2
                            && d <= 3 * HotelLevel.MAX_CELL + 2, "an atrium three cells a side: " + w + " x " + d);
                    assertEquals(level.base(0), a[1], "the lobby floor");
                    assertEquals(level.base(HotelLevel.FLOORS - 1) + HotelLevel.STOREY - 1, a[4], "the laylight");
                    assertEquals(rx, level.regionOf(a[0]));
                    assertEquals(rx, level.regionOf(a[3]));
                    assertEquals(rz, level.regionOf(a[2]));
                    assertEquals(rz, level.regionOf(a[5]));
                    for (int x = a[0] + 1; x < a[3]; x += 2)
                        for (int z = a[2] + 1; z < a[5]; z += 2) {
                            assertNotEquals(Tile.AIR, Tile.kind(level.tile(x, a[1], z, e)), "a hole in the lobby floor at " + x + "," + z);
                        }
                    // The middle of the atrium is open to the laylight (room for the tallest of it).
                    int cx = (a[0] + a[3]) / 2, cz = (a[2] + a[5]) / 2;
                    for (int y = a[1] + 1; y < a[1] + 10; y++) {
                        int k = Tile.kind(level.tile(cx, y, cz, e));
                        assertTrue(k == Tile.AIR || k == Tile.CHANDELIER || k == Tile.CHAIN || y <= a[1] + 2, "open atrium at y " + y + ": " + k);
                    }
                    List<int[]> ring = level.lairDoors(rx, rz, ep);
                    assertTrue(ring.size() >= 2, "Room Service needs two doors at least: " + ring.size());
                    for (int[] door : ring) {
                        doors++;
                        int dx = door[3] == Tile.E ? 1 : door[3] == Tile.W ? -1 : 0, dz = door[3] == Tile.S ? 1 : door[3] == Tile.N ? -1 : 0;
                        assertTrue(dx != 0 || dz != 0, "a door opens N, E, S or W");
                        assertEquals(a[1] + 1, door[1], "on the lobby floor");
                        assertTrue(door[0] > a[0] && door[0] < a[3] && door[2] > a[2] && door[2] < a[5], "inside the arena");
                        int x = door[0] - dx, z = door[2] - dz;
                        assertEquals(Tile.ROOM_DOOR, Tile.kind(level.tile(x, door[1], z, e)), "the door's lower half");
                        assertEquals(Tile.ROOM_DOOR, Tile.kind(level.tile(x, door[1] + 1, z, e)), "its upper half");
                        assertNotEquals(Tile.AIR, Tile.kind(level.tile(door[0], a[1], door[2], e)), "floor in front");
                        assertNotEquals(Tile.AIR, Tile.kind(level.tile(x - dx, a[1], z - dz, e)), "floor behind");
                        assertEquals(Tile.AIR, Tile.kind(level.tile(x - dx, door[1] + 1, z - dz, e)), "a corridor behind");
                    }
                }
            }
        }
        assertTrue(checked >= 20, "lairs checked: " + checked);
        assertTrue(doors >= checked * 3, "a few doors each: " + doors + " in " + checked);
    }

    // --- the five entries (the rest: BossContractTest) ---------------------------------------------------------

    /** Each says its own words: Room Service's door, Do Not Disturb's silence and disarm, Check Out's banish; the motifs read. */
    @Test
    void theirNewPhrasesComeUp() {
        AxisPool axes = DefaultAxisPool.create();
        assertTrue(explained(relic("room_service", "burst_damage", null, "force"), axes).contains("explain.relicforge.delivery.look.door"));
        String dnd = explained(relic("bolt", "do_not_disturb", null, "force"), axes);
        assertTrue(dnd.contains("explain.relicforge.effect.silence") && dnd.contains("explain.relicforge.effect.disarm"), dnd);
        assertTrue(explained(relic("bolt", "check_out", null, "force"), axes).contains("explain.relicforge.effect.banish"));
        for (String motif : List.of("late_check_out", "turndown")) explained(relic("bolt", "burst_damage", motif, "force"), axes);
        TestLang.assertHas("effect.relicforge.silenced", "message.relicforge.silenced");
    }
}
