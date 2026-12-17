package com.jams.relicforge.core;

import com.jams.relicforge.core.crowd.hero.ArmClear;
import org.junit.jupiter.api.Test;

import java.lang.management.ManagementFactory;

import static org.junit.jupiter.api.Assertions.*;

/** Horde rework W6: arm and head clearance steps. */
class CrowdHeroArmClearTest {

    /** Clears from a given step on (per limb). */
    static final class From implements ArmClear.Probe {
        int[] from = {0, 0, 0};
        int asks;

        @Override
        public boolean clear(int limb, int step) {
            asks++;
            return step >= from[limb];
        }
    }

    @Test
    void picksTheSmallestClearingStep() {
        From p = new From();
        for (int k = 0; k < ArmClear.STEPS.length; k++) {
            p.from[1] = k;
            assertEquals(k, ArmClear.pick(p, 1));
        }
        // Nothing clears: the last step (folded all the way).
        p.from[0] = 99;
        assertEquals(ArmClear.STEPS.length - 1, ArmClear.pick(p, 0));
        // A clear pose probes once.
        p.from[2] = 0;
        p.asks = 0;
        assertEquals(0, ArmClear.pick(p, 2));
        assertEquals(1, p.asks);
    }

    @Test
    void stepsGrowAndEaseOverFourTicks() {
        for (int k = 1; k < ArmClear.STEPS.length; k++) assertTrue(ArmClear.STEPS[k] > ArmClear.STEPS[k - 1]);
        assertEquals(0, ArmClear.STEPS[0]);
        assertEquals(6, ArmClear.STEPS.length, "the clip's pose and 5 fixed steps");
        float v = 0;
        for (int i = 0; i < 3; i++) v = ArmClear.ease(v, 1, 1);
        assertEquals(0.75f, v, 1e-6f);
        v = ArmClear.ease(v, 1, 1);
        assertEquals(1, v, 1e-6f);
        assertEquals(1, ArmClear.ease(1, 1, 1), 0f);
        assertEquals(0.5f, ArmClear.ease(0.6f, 0.5f, 1), 1e-6f, "a small step lands");
        assertEquals(0.75f, ArmClear.ease(1, 0, 1), 1e-6f, "unfolds at the same rate");
        assertEquals(0.4f, ArmClear.ease(0.4f, 1, -3), 0f, "no time, no move");
    }

    @Test
    void allocatesNothing() {
        From p = new From();
        p.from[0] = 3;
        float v = 0;
        for (int i = 0; i < 2000; i++) v += ArmClear.pick(p, 0) + ArmClear.ease(v % 1, (i % 6) / 5f, 0.5f);
        com.sun.management.ThreadMXBean mx = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        long t = Thread.currentThread().getId();
        long a0 = mx.getThreadAllocatedBytes(t);
        for (int i = 0; i < 10_000; i++) v += ArmClear.pick(p, 0) + ArmClear.ease(v % 1, (i % 6) / 5f, 0.5f);
        assertEquals(0, mx.getThreadAllocatedBytes(t) - a0);
        assertTrue(v > 0);
    }
}
