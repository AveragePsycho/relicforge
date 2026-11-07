package com.jams.relicforge.core.withheld;

import com.jams.relicforge.core.secret.ActRules;
import com.jams.relicforge.core.secret.FloorLayout;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ReservesTest {
    @AfterEach
    void clear() {
        Reserves.clear();
    }

    @Test
    void aBoxClaimsItsGroundAndItsChunks() {
        Reserves.Box b = new Reserves.Box(-14, 200, 10, 14, 240, 38);
        assertTrue(b.contains(0, 220, 20));
        assertFalse(b.contains(0, 199, 20));
        assertTrue(b.inChunk(-1, 0));
        assertTrue(b.inChunk(0, 2));
        assertFalse(b.inChunk(1, 0));
        assertEquals(29 * 41 * 29, b.volume());
        assertThrows(IllegalArgumentException.class, () -> new Reserves.Box(1, 0, 0, 0, 0, 0));
    }

    @Test
    void claimsAreByDimensionAndMoveWithTheirOwner() {
        Reserves.put("relicforge:abyss", "BALLAST", new Reserves.Box(0, 0, 0, 10, 10, 10));
        assertTrue(Reserves.covers("relicforge:abyss", 5, 5, 5));
        assertFalse(Reserves.covers("minecraft:overworld", 5, 5, 5));
        assertTrue(Reserves.anyInChunk("relicforge:abyss", 0, 0));
        assertTrue(Reserves.overlaps("relicforge:abyss", 8, 8, 23, 23));
        // The same Vault claimed somewhere else lets the old ground go.
        Reserves.put("relicforge:abyss", "BALLAST", new Reserves.Box(100, 0, 100, 110, 10, 110));
        assertFalse(Reserves.covers("relicforge:abyss", 5, 5, 5));
        assertTrue(Reserves.covers("relicforge:abyss", 105, 5, 105));
        Reserves.remove("BALLAST");
        assertTrue(Reserves.in("relicforge:abyss").isEmpty());
    }

    /** Cell Zero, wherever its way points, stands clear of the whole Research Floor plan (and its own box does too). */
    @Test
    void cellZeroIsNeverInsideTheFloorPlan() {
        int ox = -40, oz = -29, n = FloorLayout.SIZE;
        for (int dir = 0; dir < 4; dir++)
            for (int dist = 0; dist <= 99; dist++) {
                int d = dist * ActRules.PLACE_UNIT;
                int[] way = switch (dir) {
                    case 0 -> new int[] {0, -d};
                    case 1 -> new int[] {d, 0};
                    case 2 -> new int[] {0, d};
                    default -> new int[] {-d, 0};
                };
                int[] at = RefilingRules.cellZero(way, ox, oz, n, n);
                // Cell Zero's box: 8 either side, 16 north of its door, 15 south.
                boolean clear = at[0] + 8 < ox || at[0] - 8 >= ox + n || at[1] + 15 < oz || at[1] - 16 >= oz + n;
                assertTrue(clear, "dir " + dir + " dist " + d + " at " + at[0] + "," + at[1]);
            }
    }

    @Test
    void theWayStillCountsItsDistanceFromTheEdge() {
        int[] a = RefilingRules.cellZero(new int[] {0, 0}, 0, 0, 100, 100);
        int[] b = RefilingRules.cellZero(new int[] {50, 0}, 0, 0, 100, 100);
        assertEquals(50, b[0] - a[0]);
        assertEquals(a[1], b[1]);
    }
}
