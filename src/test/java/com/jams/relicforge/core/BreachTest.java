package com.jams.relicforge.core;

import com.jams.relicforge.core.secret.Breach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Secrets step 7: the safety valve fails slowly, and the tear comes that night and goes by morning. */
class BreachTest {
    @Test
    void failsOnlyNearTheEnd() {
        assertEquals(0, Breach.failing(100, 0), "rule 0: never");
        assertEquals(0, Breach.failing(20, 30));
        assertEquals(0, Breach.failing(22.5, 30));
        assertEquals(0.5f, Breach.failing(26.25, 30), 1e-4);
        assertEquals(1, Breach.failing(40, 30));
        assertEquals(0, Breach.seeps(0));
        assertTrue(Breach.seeps(0.01f) >= 1);
        assertEquals(Breach.MOST_SEEPS, Breach.seeps(1));
    }

    @Test
    void tearWaitsForNight() {
        assertEquals(1000, Breach.tearStart(1000, 15000), "already night: now");
        assertEquals(1000 + 7000, Breach.tearStart(1000, 6000), "noon: at dusk");
        assertEquals(1000 + 13500, Breach.tearStart(1000, 23500), "just past dawn: tonight");
    }

    @Test
    void wavesOutHoldsAndMends() {
        assertFalse(Breach.dead(-1, 0, 0.5f));
        assertTrue(Breach.dead(10, 0, 0.5f), "the start dies first");
        assertFalse(Breach.dead(10, 0.9f, 0.5f), "far screens wait for the wave");
        assertTrue(Breach.dead(Breach.HOLD - 1, 0.99f, 0.01f), "all dead through the night");
        assertFalse(Breach.dead(Breach.HOLD + Breach.REPAIR / 2.0, 0.5f, 0.2f), "early ones are back by mid-morning");
        assertTrue(Breach.dead(Breach.HOLD + Breach.REPAIR / 2.0, 0.5f, 0.8f));
        assertFalse(Breach.dead(Breach.HOLD + Breach.REPAIR, 0.5f, 0.99f), "all back");
    }
}
