package com.jams.relicforge.core.archivist.inside;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import com.jams.relicforge.core.archivist.inside.InsidePlan.Fill;
import org.junit.jupiter.api.Test;

/** The ring worlds side by side: each column belongs to one band, and ring two repeats round its own length. */
class BandsTest {
    @Test
    void columnsBelongToOneBand() {
        assertEquals(1, Bands.ring(0));
        assertEquals(1, Bands.ring(-RingPlan.HALF));
        assertEquals(2, Bands.ring(Bands.TWO_Z));
        assertEquals(2, Bands.ring(Bands.TWO_Z + Bands.TWO_HALF + 2));
        assertEquals(0, Bands.ring(500));
        assertEquals(2, Bands.meshRing(1));
        assertEquals(1, Bands.meshRing(2));
        assertNull(InsidePlan.at(10, RingPlan.FLOOR, 500, InsidePlan.FRESH), "nothing between the bands");
    }

    @Test
    void ringTwoRepeatsRoundItsLength() {
        for (int x = -30; x < Bands.TWO_LEN + 30; x += 17) {
            for (int z = Bands.TWO_Z - 60; z <= Bands.TWO_Z + 60; z += 7) {
                for (int y = InsidePlan.BASE; y < RingPlan.FLOOR + RingPlan.WALL + 3; y += 5) {
                    assertEquals(InsidePlan.at(x, y, z, InsidePlan.FRESH), InsidePlan.at(x + Bands.TWO_LEN, y, z, InsidePlan.FRESH));
                }
            }
        }
        assertEquals(Fill.BARRIER, InsidePlan.at(5, RingPlan.FLOOR + 10, Bands.TWO_Z + Bands.TWO_HALF + RingPlan.WALL_THICK, InsidePlan.FRESH));
        assertEquals(0.5f, Bands.meshF(2, Bands.TWO_OFFSET + Bands.TWO_LEN / 2.0), 1e-4);
    }
}
