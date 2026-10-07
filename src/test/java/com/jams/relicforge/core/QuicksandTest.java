package com.jams.relicforge.core;

import com.jams.relicforge.core.control.QuicksandRules;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** Quicksand's numbers (rf96d). */
class QuicksandTest {

    @Test
    void deepPitsAreDeeperAndDragHarder() {
        assertTrue(QuicksandRules.depth(true) > QuicksandRules.depth(false));
        assertTrue(QuicksandRules.DEEP_SINK > QuicksandRules.SINK);
    }

    @Test
    void mightHelpsYouClimbOut() {
        assertTrue(QuicksandRules.climb(40) > QuicksandRules.climb(0));
        // Even with none, a jumping player out-climbs the sinking (gravity 0.08 a tick times SINK).
        assertTrue(QuicksandRules.climb(0) > 0.08 * QuicksandRules.SINK);
    }

    @Test
    void theSurfaceSlumpsButNeverRises() {
        for (int x = -3; x <= 3; x++) for (int z = -3; z <= 3; z++) for (int t = 0; t < 200; t += 7) {
            double s = QuicksandRules.slump(x, z, t, 30);
            assertTrue(s > 0 && s < 0.25, "slump " + s);
        }
        assertEquals(0, QuicksandRules.slump(0, 0, 0, 0), 1e-9);
    }

    @Test
    void itSpreadsFromTheMiddle() {
        assertEquals(0, QuicksandRules.turnDelay(0));
        assertTrue(QuicksandRules.turnDelay(3) > QuicksandRules.turnDelay(1));
        assertEquals(40, QuicksandRules.ticks(2));
        assertEquals(40, QuicksandRules.ticks(0.5));
    }
}
