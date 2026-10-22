package com.jams.relicforge.core;

import com.jams.relicforge.core.backrooms.SlipMap;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** The slipstream's landing loops back inside the dome instead of running past the wall. */
class SlipMapTest {
    private static final double R = 14804;

    @Test
    void insideTheDomeIsLeftAlone() {
        assertArrayEquals(new double[] {1000, -2000}, SlipMap.loop(0, 0, 1000, -2000, R), 1e-9);
    }

    @Test
    void aStepPastTheEdgeComesInAStepFromTheFarEdge() {
        double[] at = SlipMap.loop(14000, 0, R + 100, 0, R);
        assertEquals(-R + 100, at[0], 1e-6);
        assertEquals(0, at[1], 1e-6);
    }

    @Test
    void aWholeLapComesBackWhereItStarted() {
        double[] at = SlipMap.loop(0, 0, 0, 500 + 2 * R, R);
        assertEquals(0, at[0], 1e-6);
        assertEquals(500, at[1], 1e-6);
    }

    @Test
    void neverLandsPastTheEdge() {
        java.util.Random r = new java.util.Random(7);
        for (int i = 0; i < 10_000; i++) {
            double a = r.nextDouble() * Math.PI * 2, in = r.nextDouble() * R, far = r.nextDouble() * 1_000_000;
            double[] at = SlipMap.loop(Math.cos(a) * in, Math.sin(a) * in, Math.cos(a) * far, Math.sin(a) * far, R);
            assertTrue(Math.hypot(at[0], at[1]) <= R + 1e-6);
        }
    }

    @Test
    void aWayInOnTheApronIsPulledInRatherThanLooped() {
        double[] at = SlipMap.loop(R + 50, 0, R + 60, 0, R);
        assertEquals(R, at[0], 1e-6);
    }
}
