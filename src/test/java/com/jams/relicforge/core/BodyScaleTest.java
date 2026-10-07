package com.jams.relicforge.core;

import com.jams.relicforge.core.form.BodyScale;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Shrink and Grow (rf88): sizes by tier, easing, and what a size changes. */
class BodyScaleTest {

    @Test
    void sizesGrowAndShrinkWithTier() {
        for (int t = 1; t < BodyScale.GROW.length; t++) {
            assertTrue(BodyScale.grown(t) > BodyScale.grown(t - 1));
            assertTrue(BodyScale.shrunk(t) < BodyScale.shrunk(t - 1));
        }
        assertTrue(BodyScale.grown(0) > 1 && BodyScale.shrunk(0) < 1);
        assertEquals(3.0, BodyScale.grown(99), 1e-9, "tiers past Mythic clamp");
        assertEquals(1.0, BodyScale.target(-1, -1), 1e-9);
        assertEquals(BodyScale.grown(2) * BodyScale.shrunk(2), BodyScale.target(2, 2), 1e-9, "both at once partly cancel");
    }

    @Test
    void easingArrivesAndNeverOvershoots() {
        for (double target : new double[]{0.25, 0.6, 1.0, 2.0, 3.0}) {
            double s = 1;
            int ticks = 0;
            while (s != target && ticks < 100) {
                double next = BodyScale.ease(s, target);
                assertTrue((target - next) * (target - s) >= 0, "no overshoot");
                s = next;
                ticks++;
            }
            assertEquals(target, s, 0.0);
            assertTrue(ticks <= 30, "settles in about a second and a half: " + ticks);
        }
    }

    @Test
    void sizeChangesBodyNumbersTheRightWay() {
        assertEquals(1, BodyScale.speed(1), 1e-9);
        assertEquals(1, BodyScale.damage(1), 1e-9);
        assertEquals(0, BodyScale.reach(1), 1e-9);
        assertTrue(BodyScale.speed(3) > 1 && BodyScale.speed(0.25) < 1);
        assertTrue(BodyScale.damage(3) > BodyScale.damage(2));
        assertTrue(BodyScale.reach(0.25) < 0 && BodyScale.reach(0.25) > -2, "a tiny body still reaches a little");
        assertEquals(0, BodyScale.step(0.5), 1e-9);
        assertTrue(BodyScale.knockbackResist(3) <= 1);
        assertTrue(BodyScale.fall(0.25) < 0.3 && BodyScale.fall(2) == 1);
        assertTrue(BodyScale.tramples(2.5, 0.9, 4.5));
        assertFalse(BodyScale.tramples(1.5, 0.5, 2.7), "only giants trample");
        assertFalse(BodyScale.tramples(2.5, 2.4, 4.5), "not what reaches past its knee");
    }

    @Test
    void elementPicksTheWay() {
        assertTrue(BodyScale.grows(List.of("earth")));
        assertFalse(BodyScale.grows(List.of("void")));
        assertTrue(BodyScale.grows(List.of()));
    }

    @Test
    void giantsStrideSlowlyAndTinyBodiesPatter() {
        assertEquals(1.0, BodyScale.cadence(1), 1e-9);
        assertTrue(BodyScale.cadence(3) < 0.5, "a giant's legs swing slowly");
        assertTrue(BodyScale.cadence(0.25) > 2, "a tiny body's legs patter");
        assertTrue(BodyScale.cadence(2) < BodyScale.cadence(1.5));
    }
}
