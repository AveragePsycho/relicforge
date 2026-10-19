package com.jams.relicforge.core;

import com.jams.relicforge.core.backrooms.BackroomsLayout;
import com.jams.relicforge.core.backrooms.BackroomsLayout.Placed;
import com.jams.relicforge.core.backrooms.pieces.UnfinishedRoom;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertTrue;

/** rf279: the Lobby's Department Head lairs (its sheet and body: BossContractTest). */
class DepartmentHeadTest {

    /** One region in each 4x4 group can hold a lair; it's open at about 60% of its epochs, and drawn when it is. */
    @Test
    void lairsAreRareAndDrawnWhereNamed() {
        BackroomsLayout layout = new BackroomsLayout(1234);
        int groups = 0, open = 0, drawn = 0, regions = 0;
        for (int gx = -6; gx < 6; gx++) {
            for (int gz = -6; gz < 6; gz++) {
                groups++;
                int named = 0;
                for (int dx = 0; dx < BackroomsLayout.LAIR_GROUP; dx++)
                    for (int dz = 0; dz < BackroomsLayout.LAIR_GROUP; dz++) {
                        int rx = gx * BackroomsLayout.LAIR_GROUP + dx, rz = gz * BackroomsLayout.LAIR_GROUP + dz;
                        boolean any = false;
                        for (int ep = 0; ep < 5; ep++) {
                            if (!layout.lair(rx, rz, ep)) continue;
                            any = true;
                            open++;
                            regions++;
                            if (hasRoom(layout.placements(rx, rz, ep))) drawn++;
                        }
                        if (any) named++;
                    }
                assertTrue(named <= 1, "at most one lair region per group");
            }
        }
        double rate = open / (double) (groups * 5);
        assertTrue(rate > 0.35 && rate < 0.85, "lair epochs open about 60% of the time: " + rate);
        assertTrue(drawn >= regions * 0.9, "a named lair is nearly always drawn: " + drawn + "/" + regions);
    }

    @Test
    void lairOnlyWhereNamed() {
        BackroomsLayout layout = new BackroomsLayout(99);
        for (int rx = -10; rx < 10; rx++)
            for (int rz = -10; rz < 10; rz++)
                if (!layout.lair(rx, rz, 0)) assertTrue(!hasRoom(layout.placements(rx, rz, 0)), "no lair room at " + rx + "," + rz);
    }

    private static boolean hasRoom(Placed[] ps) {
        for (Placed p : ps) if (p != null && p.piece() instanceof UnfinishedRoom) return true;
        return false;
    }
}
