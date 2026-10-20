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
    void floorWallsAndVault() {
        int x = Bands.HEART_X, z = Bands.HEART_Z;
        assertEquals(Fill.LENS, InsidePlan.at(x, RingPlan.FLOOR, z, InsidePlan.FRESH), "the pupil");
        assertEquals(Fill.PLATE, InsidePlan.at(x + 30, RingPlan.FLOOR, z + 1, InsidePlan.FRESH), "the iris");
        assertNull(InsidePlan.at(x + 30, RingPlan.FLOOR + 2, z + 1, InsidePlan.FRESH), "room to stand");
        assertNull(InsidePlan.at(x, RingPlan.FLOOR + Bands.HEART_HIGH - 5, z, InsidePlan.FRESH), "high open air at the middle");
        assertEquals(Fill.PLATE_DARK, InsidePlan.at(x, RingPlan.FLOOR + Bands.HEART_HIGH, z, InsidePlan.FRESH), "the vault's crown");
        Fill wall = InsidePlan.at(x + Bands.HEART_R + 1, RingPlan.FLOOR + 10, z, InsidePlan.FRESH);
        assertEquals(true, wall == Fill.TISSUE_DEEP || wall == Fill.PLATE_RIB, "the wall");
        assertEquals(Fill.BARRIER, InsidePlan.at(x + Bands.HEART_R + 3, RingPlan.FLOOR + 10, z, InsidePlan.FRESH));
        assertNull(InsidePlan.at(x + Bands.HEART_R + 8, RingPlan.FLOOR, z, InsidePlan.FRESH), "nothing past it");
    }
}
