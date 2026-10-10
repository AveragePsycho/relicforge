package com.jams.relicforge.core.blight.works;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OutpostRoomTest {
    /**
     * Two rooms 9 wide and 5 tall (x 0-8 and x 10-18, z 0-8), the wall between them at x 9 with a doorway two wide at
     * z 3-4, and a corridor three wide running off the first room's far side (z 9-20, x 3-5). Floor at y 0, so rooms
     * stand at y 1-5.
     */
    static final OutpostRoom.Grid LEVEL = new OutpostRoom.Grid() {
        boolean open(int x, int y, int z) {
            if (y < 1 || y > 5) return false;
            boolean room = z >= 0 && z <= 8 && ((x >= 0 && x <= 8) || (x >= 10 && x <= 18));
            boolean door = x == 9 && z >= 3 && z <= 4 && y <= 3;
            boolean corridor = x >= 3 && x <= 5 && z >= 9 && z <= 20 && y <= 3;
            return room || door || corridor;
        }

        @Override
        public boolean air(int x, int y, int z) {
            return open(x, y, z);
        }

        @Override
        public boolean solid(int x, int y, int z) {
            return !open(x, y, z);
        }
    };

    @Test
    void aRoomIsFoundButNotACorridor() {
        assertTrue(OutpostRoom.room(LEVEL, 4, 1, 4));
        assertFalse(OutpostRoom.room(LEVEL, 4, 1, 14), "a corridor is no room");
        assertFalse(OutpostRoom.room(LEVEL, 1, 1, 1), "too near the walls");
        assertTrue(OutpostRoom.narrow(LEVEL, 9, 1, 3), "the doorway is narrow");
        assertTrue(OutpostRoom.narrow(LEVEL, 4, 1, 15), "the corridor is narrow");
        assertFalse(OutpostRoom.narrow(LEVEL, 4, 1, 4));
    }

    @Test
    void itTakesItsOwnRoomOnly() {
        Set<Long> air = OutpostRoom.air(LEVEL, 4, 1, 4);
        for (long k : air) {
            int x = OutpostRoom.kx(k), z = OutpostRoom.kz(k);
            assertTrue(x <= 8 && z <= 8 && z >= 0 && x >= 0, "stays in its room: " + x + "," + z);
        }
        assertTrue(air.size() > 300);
    }

    @Test
    void itLinesWithoutBlockingTheWayThrough() {
        List<OutpostRoom.Spot> spots = OutpostRoom.lining(LEVEL, 4, 1, 4);
        assertFalse(spots.isEmpty());
        int ceiling = 0, comb = 0;
        for (OutpostRoom.Spot s : spots) {
            int x = s.x(), y = s.y(), z = s.z();
            assertTrue(LEVEL.air(x, y, z), "only into air");
            boolean wall = LEVEL.solid(x + 1, y, z) || LEVEL.solid(x - 1, y, z) || LEVEL.solid(x, y, z + 1) || LEVEL.solid(x, y, z - 1);
            boolean up = LEVEL.solid(x, y + 1, z);
            assertTrue(wall || up, "always against the level's own blocks: " + s);
            // The open floor stays clear: nothing low except against a wall.
            if (y <= 2) assertTrue(wall, "nothing on the open floor: " + s);
            // Two blocks clear either side of the doorway (x 8, z 3-4 inside the room) and the corridor's mouth (z 8, x 3-5).
            assertFalse(x >= 7 && z >= 1 && z <= 6 && y <= 3, "beside the doorway: " + s);
            assertFalse(z >= 7 && x >= 1 && x <= 7 && y <= 3, "beside the corridor: " + s);
            if (s.part() == Part.GLYPH || s.part() == Part.PLATE && up) ceiling++;
            if (s.part() == Part.COMB) comb++;
        }
        assertTrue(ceiling > 30, "the ceiling is lined");
        assertTrue(comb > 0, "comb in the corners");
        // Nearest the Heart first.
        OutpostRoom.Spot first = spots.get(0), last = spots.get(spots.size() - 1);
        assertTrue(Math.hypot(first.x() - 4, first.z() - 4) <= Math.hypot(last.x() - 4, last.z() - 4));
        assertEquals(spots, OutpostRoom.lining(LEVEL, 4, 1, 4), "the same room lines the same way");
    }
}
