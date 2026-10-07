package com.jams.relicforge.core;

import com.jams.relicforge.core.visual.ConjureMotion;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** Conjured blocks arriving and leaving (rf82): the rise, its overshoot, and the crack stages. */
class ConjureMotionTest {

    @Test
    void aBlockRisesPastItsMarkThenSettlesInPlace() {
        assertEquals(0, ConjureMotion.progress(-3));
        assertEquals(0, ConjureMotion.progress(0));
        assertEquals(1, ConjureMotion.progress(ConjureMotion.ARRIVE_TICKS));
        assertEquals(1, ConjureMotion.progress(ConjureMotion.ARRIVE_TICKS + 10));
        float peak = 0, prev = 0;
        boolean rising = true;
        for (float age = 0.25f; age < ConjureMotion.ARRIVE_TICKS; age += 0.25f) {
            float p = ConjureMotion.progress(age);
            if (rising && p < prev) rising = false;
            assertTrue(rising || p <= prev + 1e-6, "once it turns back it only settles");
            peak = Math.max(peak, p);
            prev = p;
        }
        assertTrue(peak > 1.02 && peak < 1 + ConjureMotion.OVERSHOOT + 0.02, "a small overshoot: " + peak);
        // Most of the way there early: stone shoves up fast, then grinds to a stop.
        assertTrue(ConjureMotion.progress(ConjureMotion.ARRIVE_TICKS * 0.4f) > 0.7);
        assertEquals(3f, ConjureMotion.offset(0, 3), 1e-6);
        assertEquals(0f, ConjureMotion.offset(ConjureMotion.ARRIVE_TICKS, 3), 1e-6);
        assertTrue(ConjureMotion.scale(0) > 0);
    }

    @Test
    void wallsRippleOutwardAndClimbRowByRow() {
        assertEquals(0, ConjureMotion.riseDelay(0, 0));
        assertTrue(ConjureMotion.riseDelay(2, 0) > ConjureMotion.riseDelay(1, 0));
        assertEquals(ConjureMotion.riseDelay(-2, 1), ConjureMotion.riseDelay(2, 1));
        assertTrue(ConjureMotion.riseDelay(0, 2) > ConjureMotion.riseDelay(0, 1));
        // The real block only goes in once its ghost has arrived.
        assertEquals(ConjureMotion.ARRIVE_TICKS + 4, ConjureMotion.placeDelay(4));
        // A 7-wide, 3-high wall is fully standing in about a second.
        assertTrue(ConjureMotion.placeDelay(ConjureMotion.riseDelay(3, 2)) <= 20);
        assertTrue(ConjureMotion.extrudeDelay(3) > ConjureMotion.extrudeDelay(2));
        assertTrue(ConjureMotion.growDelay(2) > ConjureMotion.growDelay(1));
    }

    @Test
    void blocksCrackThroughEveryStageBeforeTheyMelt() {
        assertEquals(-1, ConjureMotion.crackStage(ConjureMotion.CRACK_TICKS + 40));
        assertEquals(-1, ConjureMotion.crackStage(ConjureMotion.CRACK_TICKS));
        assertEquals(0, ConjureMotion.crackStage(ConjureMotion.CRACK_TICKS - 1));
        assertEquals(9, ConjureMotion.crackStage(0));
        assertEquals(9, ConjureMotion.crackStage(-5));
        int last = -1;
        boolean[] seen = new boolean[10];
        for (int r = ConjureMotion.CRACK_TICKS; r >= 0; r--) {
            int s = ConjureMotion.crackStage(r);
            assertTrue(s >= last);
            last = s;
            if (s >= 0) seen[s] = true;
        }
        for (boolean b : seen) assertTrue(b, "every crack stage shows");
    }
}
