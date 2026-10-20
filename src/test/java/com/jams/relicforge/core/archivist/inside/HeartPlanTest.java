package com.jams.relicforge.core.archivist.inside;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import com.jams.relicforge.core.archivist.inside.InsidePlan.Fill;
import org.junit.jupiter.api.Test;

/** The Heart's chamber: its own place, a floor to stand on, walled, vaulted, and clear of the rings. */
class HeartPlanTest {
    @Test
    void chamberIsItsOwnPlace() {
        assertEquals(4, Bands.ring(Bands.HEART_Z));
        assertEquals(4, Bands.ring(Bands.HEART_Z + Bands.HEART_R));
        assertEquals(0, Bands.ring(Bands.HEART_Z - Bands.HEART_R - 10));
        assertEquals(3, Bands.ring(Bands.THREE_Z));
    }

    @Test
    void ledgesHaveABatteryAndAStairUp() {
        for (int i = 0; i < HeartPlan.RIBS; i++) {
            double[] c = HeartPlan.cell(i);
            int x = (int) Math.floor(c[0]), z = (int) Math.floor(c[1]);
            assertEquals(Fill.BATTERY_CORE, InsidePlan.at(x, HeartPlan.LEDGE_STAND, z, InsidePlan.FRESH), "rib " + i + "'s battery");
        }
        // the cage's bars stand until it's cracked
        HeartPlan.View cracked = new HeartPlan.View() {
            public boolean caged() { return false; }
        };
        int bars = 0, gone = 0;
        for (int dx = -HeartPlan.CAGE_R - 1; dx <= HeartPlan.CAGE_R + 1; dx++) for (int dz = -HeartPlan.CAGE_R - 1; dz <= HeartPlan.CAGE_R + 1; dz++) {
            int x = Bands.HEART_X + dx, z = Bands.HEART_Z + dz, y = RingPlan.FLOOR + HeartPlan.HANG;
            if (InsidePlan.at(x, y, z, InsidePlan.FRESH) == Fill.CRUST) bars++;
            Fill[] f = new Fill[1];
            HeartPlan.column(x, z, y, y + 1, cracked, (bx, by, bz, ff, t) -> f[0] = ff);
            if (f[0] == Fill.CRUST) gone++;
        }
        assertEquals(true, bars >= HeartPlan.BARS, "bars round the Heart: " + bars);
        assertEquals(0, gone);
    }

    @Test
    void floorWallsAndVault() {
        int x = Bands.HEART_X, z = Bands.HEART_Z;
        assertEquals(Fill.LENS, InsidePlan.at(x, RingPlan.FLOOR, z, InsidePlan.FRESH), "the pupil");
        assertEquals(Fill.PLATE, InsidePlan.at(x + 30, RingPlan.FLOOR, z + 1, InsidePlan.FRESH), "the iris");
        assertNull(InsidePlan.at(x + 30, RingPlan.FLOOR + 2, z + 1, InsidePlan.FRESH), "room to stand");
        assertNull(InsidePlan.at(x, RingPlan.FLOOR + HeartPlan.CAGE_LO - 8, z, InsidePlan.FRESH), "open air under the cage");
        assertNull(InsidePlan.at(x, RingPlan.FLOOR + HeartPlan.HANG, z, InsidePlan.FRESH), "room for the Heart in its cage");
        assertEquals(Fill.TISSUE_DEEP, InsidePlan.at(x, RingPlan.FLOOR + Bands.HEART_HIGH - 5, z, InsidePlan.FRESH), "the root at the crown");
        Fill wall = InsidePlan.at(x + Bands.HEART_R + 1, RingPlan.FLOOR + 10, z, InsidePlan.FRESH);
        assertEquals(true, wall == Fill.TISSUE_DEEP || wall == Fill.PLATE_RIB, "the wall");
        assertEquals(Fill.BARRIER, InsidePlan.at(x + Bands.HEART_R + 3, RingPlan.FLOOR + 10, z, InsidePlan.FRESH));
        assertNull(InsidePlan.at(x + Bands.HEART_R + 8, RingPlan.FLOOR, z, InsidePlan.FRESH), "nothing past it");
    }
}
