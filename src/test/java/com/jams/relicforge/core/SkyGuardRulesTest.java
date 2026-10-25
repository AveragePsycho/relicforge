package com.jams.relicforge.core;

import com.jams.relicforge.core.motion.SkyGuardRules;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SkyGuardRulesTest {
    @Test
    void brokenNumbersAreCaught() {
        assertFalse(SkyGuardRules.finite(0, Double.NaN, 0));
        assertFalse(SkyGuardRules.finite(Double.POSITIVE_INFINITY, 0, 0));
        assertTrue(SkyGuardRules.finite(1, 2, 3));
    }

    @Test
    void speedIsHeldOnEachAxis() {
        assertEquals(0, SkyGuardRules.clamp(Double.NaN));
        assertEquals(SkyGuardRules.MAX_SPEED, SkyGuardRules.clamp(Double.POSITIVE_INFINITY));
        assertEquals(-SkyGuardRules.MAX_SPEED, SkyGuardRules.clamp(-1e9));
        assertEquals(1.5, SkyGuardRules.clamp(1.5));
        assertTrue(SkyGuardRules.tooFast(0, 5e7, 0));
        assertTrue(SkyGuardRules.tooFast(0, Double.NaN, 0));
        assertFalse(SkyGuardRules.tooFast(3.9, -3.9, 2));
    }

    @Test
    void fiftyMillionUpIsTooHighButAHighFlightIsNot() {
        assertTrue(SkyGuardRules.tooHigh(5e7, 320));
        assertFalse(SkyGuardRules.tooHigh(2000, 320));
        assertFalse(SkyGuardRules.safeHeight(5e7, -64, 320));
        assertTrue(SkyGuardRules.safeHeight(70, -64, 320));
    }
}
