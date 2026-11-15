package com.jams.relicforge.core;

import com.jams.relicforge.core.living.LivingSpec;
import com.jams.relicforge.core.living.LivingSpecs;
import com.jams.relicforge.core.living.PartSpec;
import com.jams.relicforge.core.living.PartState;
import com.jams.relicforge.core.visual.StationMove;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** Plan 01 (living blocks): the motion rules every moving workshop part follows. */
class LivingMotionTest {

    private static PartState state(PartSpec p) {
        return new PartState(p, PartState.seed(10, 64, -3));
    }

    @Test
    void anImpulseReturnsToRestWithinThreeSettlesAndNeverOvershootsMuch() {
        int checked = 0;
        for (LivingSpec s : LivingSpecs.all()) {
            for (PartSpec p : s.parts()) {
                if (p.kind() != PartSpec.Kind.IMPULSE) continue;
                PartState st = state(p);
                st.kick();
                double amp = Math.abs(p.amount()), peak = 0, under = 0;
                int quiet = -1;
                for (int t = 1; t <= p.attack() + p.settle() * 3; t++) {
                    st.tick();
                    double v = st.value(1);
                    peak = Math.max(peak, Math.abs(v));
                    if (t > p.attack()) under = Math.max(under, -v * Math.signum(p.amount()));
                    if (t >= p.attack() && quiet < 0 && Math.abs(v) < amp * 0.01) quiet = t;
                    if (Math.abs(v) >= amp * 0.01) quiet = -1;
                }
                assertTrue(peak <= amp * 1.25 + 1e-9, p.model() + " peaks at " + peak + " of " + amp);
                assertTrue(peak >= amp * 0.99, p.model() + " reaches full: " + peak);
                assertTrue(quiet > 0, p.model() + " is back at rest within its settle times 3");
                assertTrue(under > 0, p.model() + " swings past rest once");
                assertTrue(under <= amp * Math.max(0.3, p.overshoot() * 2), p.model() + " overshoots only a little: " + under);
                checked++;
            }
        }
        assertTrue(checked > 0);
    }

    @Test
    void anImpulseKickedAgainMidSwingStaysInBounds() {
        PartSpec p = LivingSpecs.of("kiln_bellows").parts().get(0);
        PartState st = state(p);
        for (int t = 0; t < 400; t++) {
            if (t % 5 == 0) st.kick();
            st.tick();
            assertTrue(Math.abs(st.value(0.5f)) <= Math.abs(p.amount()) * 1.25 + 1e-9);
        }
    }

    @Test
    void aRunReachesTopSpeedHoldsWhileSustainedAndStopsWithinItsSpinDown() {
        PartSpec p = LivingSpecs.of("grindstone_mill").parts().get(0);
        PartState st = state(p);
        double top = Math.abs(p.amount());
        for (int t = 0; t < p.attack(); t++) {
            st.kick();
            st.tick();
        }
        assertEquals(top, Math.abs(st.speed()), 1e-9, "top speed after the spin-up");
        for (int t = 0; t < 200; t++) {
            if (t % 10 == 0) st.kick(); // a beat every 10 ticks, as the screens send them
            st.tick();
            assertEquals(top, Math.abs(st.speed()), 1e-9, "holds while beats come, tick " + t);
        }
        int stopped = -1;
        for (int t = 1; t <= PartState.RUN_HOLD + p.settle() + 1; t++) {
            st.tick();
            if (st.speed() == 0 && stopped < 0) stopped = t;
        }
        assertTrue(stopped > 0 && stopped <= PartState.RUN_HOLD + p.settle() + 1, "stops, at " + stopped);
        // The speed eases out: it falls slower near the end than in the middle.
        PartState d = state(p);
        for (int t = 0; t < p.attack(); t++) {
            d.kick();
            d.tick();
        }
        for (int t = 0; t < PartState.RUN_HOLD; t++) d.tick();
        double[] sp = new double[p.settle() + 1];
        for (int t = 0; t <= p.settle(); t++) {
            sp[t] = Math.abs(d.speed());
            d.tick();
        }
        double mid = sp[p.settle() / 2 - 1] - sp[p.settle() / 2 + 1], end = sp[p.settle() - 2] - sp[p.settle()];
        assertTrue(end < mid, "eases out: " + end + " < " + mid);
    }

    @Test
    void valuesStayFiniteForTenThousandTicks() {
        for (LivingSpec s : LivingSpecs.all()) {
            for (PartSpec p : s.parts()) {
                PartState st = state(p);
                st.idle(true);
                for (int t = 0; t < 10_000; t++) {
                    if (t % 7 == 0) st.kick();
                    st.tick();
                    double v = st.value(0.37f);
                    assertTrue(Double.isFinite(v) && Math.abs(v) < 1e5, p.model() + " at " + t + ": " + v);
                }
            }
        }
    }

    @Test
    void twoPositionsGetDifferentIdlePhases() {
        PartSpec p = LivingSpecs.of("water_wheel").parts().get(0);
        Set<Long> seen = new HashSet<>();
        for (int x = 0; x < 4; x++) {
            PartState st = new PartState(p, PartState.seed(x, 70, 5));
            seen.add(Math.round(st.value(0) * 1000));
        }
        assertEquals(4, seen.size(), "neighbours are out of step");
    }

    @Test
    void aWaterWheelTurnsOnlyInWater() {
        PartSpec p = LivingSpecs.of("water_wheel").parts().get(0);
        PartState st = state(p);
        double a0 = st.value(1);
        for (int t = 0; t < 100; t++) st.tick();
        assertEquals(a0, st.value(1), 1e-9, "still when dry");
        st.idle(true);
        for (int t = 0; t < 100; t++) st.tick();
        assertEquals(Math.abs(p.amount()), Math.abs(st.speed()), 1e-9);
        st.idle(false);
        for (int t = 0; t <= p.settle(); t++) st.tick();
        assertEquals(0, st.speed(), 1e-12);
    }

    @Test
    void listenersAndModelsAreWired() {
        assertTrue(LivingSpecs.of("kiln_bellows").listensFor(StationMove.PUMP));
        assertFalse(LivingSpecs.of("kiln_bellows").listensFor(StationMove.GRIND));
        assertTrue(LivingSpecs.of("grinding_wheel").listensFor(StationMove.GRIND));
        assertTrue(LivingSpecs.of("water_wheel").wantsWater());
        for (String m : LivingSpecs.models()) {
            assertTrue(m.contains("__"), m + " is a part model");
            assertNotNull(LivingMotionTest.class.getResource("/assets/relicforge/models/block/" + m + ".json"), m + " is generated");
        }
    }
}
