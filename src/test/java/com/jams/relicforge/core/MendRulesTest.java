package com.jams.relicforge.core;

import com.jams.relicforge.core.compose.MendRules;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** rf226: mend, undying and revive. */
class MendRulesTest {
    @Test
    void aMendHealsItsWholeAmountAcrossItsPulses() {
        assertEquals(10, MendRules.pulses(10));
        assertEquals(1, MendRules.pulses(0.2), "at least once");
        double total = 0;
        int n = MendRules.pulses(8);
        for (int i = 0; i < n; i++) total += MendRules.perSecond(24, n);
        assertEquals(24, total, 1e-9);
    }

    @Test
    void undyingLeavesAtLeastAPointAndNeverMoreThanAll() {
        assertEquals(6, MendRules.leftOn(20, 0.3), 1e-6);
        assertEquals(1, MendRules.leftOn(20, 0.01), 1e-6);
        assertEquals(20, MendRules.leftOn(20, 1), 1e-6);
    }

    @Test
    void theFallenWaitOnlyAsLongAsTheWindow() {
        assertTrue(MendRules.withinWindow(0, 60));
        assertTrue(MendRules.withinWindow(1200, 60));
        assertFalse(MendRules.withinWindow(1201, 60));
        assertFalse(MendRules.withinWindow(-5, 60));
    }
}
