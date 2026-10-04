package com.jams.relicforge.core;

import com.jams.relicforge.core.effect.AfflictionState;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** Beams, auras and zones build stacks by continuous contact. Regression: the first contact must count. */
class ExposureTest {
    private static int hold(AfflictionState s, long start, int pulses, int pulseTicks, int perStack) {
        int total = 0;
        for (int i = 0; i < pulses; i++) {
            int earned = s.contact(start + (long) i * pulseTicks, pulseTicks, perStack);
            if (earned > 0) s.add(earned, 5, 5, 160);
            total += earned;
        }
        return total;
    }

    @Test
    void firstContactEarnsAStackEvenAtGameTimeZero() {
        assertEquals(1, new AfflictionState().contact(0, 5, 60));
        assertEquals(1, new AfflictionState().contact(123456789L, 5, 60));
        assertFalse(AfflictionState.continuous(AfflictionState.NEVER, 0, 5));
    }

    @Test
    void beamHeldThreeSecondsEarnsTwoStacks() {
        // 4 pulses a second for 3 seconds: one on contact, one more after 60 ticks of exposure.
        assertEquals(2, hold(new AfflictionState(), 1000, 13, 5, 60));
    }

    @Test
    void breakingContactStartsAFreshExposure() {
        AfflictionState s = new AfflictionState();
        assertEquals(1, hold(s, 1000, 4, 5, 60));
        // Look away for a second, then hit again: a new exposure, so a new opening stack.
        assertEquals(1, s.contact(1000 + 3 * 5 + 20, 5, 60));
    }

    @Test
    void aurasPulsingOncePerSecondStack() {
        assertEquals(2, hold(new AfflictionState(), 50, 4, 20, 60));
    }
}
