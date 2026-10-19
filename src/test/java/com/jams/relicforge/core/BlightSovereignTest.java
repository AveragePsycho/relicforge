package com.jams.relicforge.core;

import com.jams.relicforge.core.blight.Sovereign;
import com.jams.relicforge.core.blight.ThronePlan;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** Sovereigns, Wardens and the Throne (part 2, step 2). */
class BlightSovereignTest {

    @Test
    void sovereignsGrowWithStrainAndParties() {
        assertTrue(Sovereign.height(100) > Sovereign.height(0));
        assertEquals(Sovereign.height(1000), Sovereign.height(100_000), "it stops growing");
        // A zombie stands its full height; a spider (long and low) is measured along its body.
        double tall = Sovereign.height(0);
        assertEquals(tall / 1.95, Sovereign.scale(0, 0.6, 1.95), 1e-9);
        assertTrue(Sovereign.scale(0, 1.4, 0.9) * 0.9 < tall, "a spider isn't stretched to full height");
        assertTrue(Sovereign.health(0, 1) >= 500);
        assertEquals(Sovereign.health(40, 1) * 2, Sovereign.health(40, 3), 1e-9);
        assertTrue(Sovereign.hitScale(Sovereign.Part.HEART, true) > Sovereign.hitScale(Sovereign.Part.HEART, false));
        assertTrue(Sovereign.hitScale(Sovereign.Part.TRUNK, false) < Sovereign.hitScale(Sovereign.Part.LEG, false));
        assertTrue(Sovereign.nodes(0) >= 1 && Sovereign.nodes(2) > Sovereign.nodes(0), "more nodes each phase");
        assertTrue(Sovereign.wardenGrown(0) >= 2 && Sovereign.wardenGrown(200) <= 4);
    }

    @Test
    void theThroneIsAHexHallWithRoomToFight() {
        for (int strain : new int[]{0, 40, 120, 500}) {
            ThronePlan.Plan p = ThronePlan.plan(strain);
            assertTrue(p.height() >= Sovereign.height(strain) + 4, "room over its head");
            assertTrue(p.open(2, 0), "you come in on open floor at the edge");
            assertTrue(p.open(p.cx(), p.cz()), "it stands in the open middle");
            assertEquals(6, p.pillars().size());
            for (int[] n : p.nodes()) {
                double d = p.hexDistance(n[0], n[2]);
                assertTrue(d > p.radius() && d <= p.radius() + ThronePlan.WALL, "nodes sit in the wall: " + d);
            }
            assertTrue(p.ceiling(p.cx(), p.cz()) > p.ceiling(2, 0), "the ceiling steps up to the middle");
        }
        assertEquals(1, ThronePlan.hex(1, 0), 1e-9);
        assertEquals(1, ThronePlan.hex(0.5, Math.sqrt(3) / 2), 1e-9);
        assertEquals(1, ThronePlan.hex(0, Math.sqrt(3) / 2), 1e-9);
    }
}
