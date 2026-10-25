package com.jams.relicforge.core;

import com.jams.relicforge.core.stats.KillXp;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** Audit 2026-10-25 (P1, Q3 A): kill XP split among strikers, a catch-up for a player behind their Crew, farmed chunks. */
class KillXpTest {
    @Test
    void splitEvenlyNeverToNothing() {
        assertEquals(120, KillXp.share(120, 1));
        assertEquals(60, KillXp.share(120, 2));
        assertEquals(40, KillXp.share(120, 3));
        assertEquals(1, KillXp.share(1, 4), "a share is never 0");
        assertEquals(120, KillXp.share(120, 0), "no strikers counts as one");
        assertEquals(0, KillXp.share(0, 3));
    }

    @Test
    void catchUpGrowsWithTheGapAndStops() {
        assertEquals(1, KillXp.catchUp(10, Double.NaN), 1e-9, "no Crew");
        assertEquals(1, KillXp.catchUp(40, 20), 1e-9, "ahead of the Crew");
        assertEquals(1, KillXp.catchUp(15, 20), 1e-9, "five behind is close enough");
        assertEquals(1.5, KillXp.catchUp(5, 20), 1e-9, "fifteen behind: +50%");
        assertEquals(KillXp.CATCH_UP_MAX, KillXp.catchUp(1, 60), 1e-9, "capped");
        assertTrue(KillXp.catchUp(10, 30) > KillXp.catchUp(20, 30));
    }

    @Test
    void farmedChunksPayLessButSomething() {
        assertEquals(120, KillXp.farmed(120, 1));
        assertEquals(60, KillXp.farmed(120, 0.5));
        assertEquals(30, KillXp.farmed(120, 0), "never under a quarter");
        assertEquals(120, KillXp.farmed(120, 3), "never more than full");
    }
}
