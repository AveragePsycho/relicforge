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
                if (p.kind() != PartSpec.Kind.IMPULSE || p.motion() == PartSpec.Motion.STEP) continue;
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

    // ---- phase B --------------------------------------------------------------------------------------------------

    @Test
    void aRockStaysWithinItsSwingAndComesLevelWhenTheWorkStops() {
        for (String block : new String[]{"treadle"}) {
            for (PartSpec p : LivingSpecs.of(block).parts()) {
                PartState st = state(p);
                double amp = Math.abs(p.amount()), peak = 0;
                boolean crossed = false;
                for (int t = 0; t < 120; t++) {
                    if (t % 10 == 0) st.kick();
                    st.tick();
                    double v = st.value(0.5f);
                    peak = Math.max(peak, Math.abs(v));
                    if (t > 30 && v < 0) crossed = true;
                    assertTrue(Math.abs(v) <= amp + 1e-9, p.model() + " stays within its swing: " + v);
                }
                assertTrue(peak > amp * 0.95 && crossed, p.model() + " rocks both ways at full swing");
                for (int t = 0; t < PartState.RUN_HOLD + p.settle() + 1; t++) st.tick();
                assertEquals(0, st.value(1), 1e-12, p.model() + " is level again");
                assertTrue(st.atRest());
            }
        }
    }

    @Test
    void theTreadlesRodRidesWithItsPedal() {
        PartSpec[] parts = LivingSpecs.of("treadle").parts().toArray(new PartSpec[0]);
        PartState pedal = state(parts[0]), rod = state(parts[1]);
        for (int t = 0; t < 60; t++) {
            if (t % 10 == 0) {
                pedal.kick();
                rod.kick();
            }
            pedal.tick();
            rod.tick();
            // The pedal down (positive about x lowers its far end) brings the rod down with it.
            double down = -LivingSpecs.treadleRodTravel() * pedal.value(1) / LivingSpecs.TREADLE_ROCK;
            assertEquals(down, rod.value(1), 1e-9, "tick " + t);
        }
    }

    @Test
    void aHoistLetsDownWhileDippedAndComesUpWhenTheWorkIsDone() {
        PartSpec p = LivingSpecs.of("quench_hoist").parts().get(0);
        PartState st = state(p);
        for (int t = 0; t < 40; t++) {
            if (t % 10 == 0) st.kick();
            st.tick();
            assertTrue(st.value(1) <= 1e-12 && st.value(1) >= -LivingSpecs.HOIST_DROP - 1e-9);
        }
        assertEquals(-LivingSpecs.HOIST_DROP, st.value(1), 1e-9, "all the way down while beats come");
        assertTrue(p.listensFor(StationMove.FINISH) && p.stops().contains(StationMove.FINISH));
        st.release();
        for (int t = 0; t < p.settle(); t++) st.tick();
        assertEquals(0, st.value(1), 1e-12, "up again within its rise, the hold ended by the finish");
    }

    @Test
    void aRatchetStepsOneToothABeatAndStopsOnIt() {
        for (String block : new String[]{"wire_ratchet", "resonance_altar"}) {
            PartSpec p = LivingSpecs.of(block).parts().get(0);
            PartState st = state(p);
            double step = p.amount();
            for (int beat = 1; beat <= 20; beat++) {
                st.kick();
                double peak = 0;
                for (int t = 0; t < p.settle() * 4; t++) {
                    st.tick();
                    double v = st.value(0.5f);
                    assertTrue(Double.isFinite(v));
                    peak = Math.max(peak, Math.abs(v));
                }
                double expect = (beat % Math.round(360 / Math.abs(step))) * step;
                assertEquals(expect, st.value(1), Math.abs(step) * 0.01, block + " stops on tooth " + beat);
                assertTrue(peak <= Math.abs(expect) + Math.abs(step) * (1 + Math.max(0.3, p.overshoot() * 2)) + 1e-9,
                        block + " overshoots a tooth only a little");
            }
        }
    }

    @Test
    void aPerfectBlowDropsTheHeadFurtherAndABalanceTipsEitherWay() {
        PartSpec head = LivingSpecs.of("forge_anvil").parts().get(0);
        PartState good = state(head), perfect = state(head);
        good.kick(head.gainOf(StationMove.STRIKE_GOOD));
        perfect.kick(head.gainOf(StationMove.STRIKE_PERFECT));
        good.tick();
        perfect.tick();
        assertEquals(-0.4, good.value(1), 1e-9);
        assertEquals(-0.6, perfect.value(1), 1e-9);
        PartSpec beam = LivingSpecs.of("balance_beam").parts().get(0);
        assertTrue(beam.randomSide());
        PartState left = state(beam), right = state(beam);
        left.kick(-1);
        right.kick(1);
        for (int t = 0; t < beam.attack(); t++) {
            left.tick();
            right.tick();
        }
        assertEquals(-right.value(1), left.value(1), 1e-9);
    }

    @Test
    void tieredStationsDrawEachTiersOwnParts() {
        LivingSpec lathe = LivingSpecs.of("lathe");
        assertTrue(lathe.tiered());
        assertEquals("lathe_tempered__spindle", lathe.model(lathe.parts().get(0), "_tempered"));
        assertEquals(3, lathe.models().size());
        LivingSpec treadle = LivingSpecs.of("treadle");
        assertEquals("treadle__pedal", treadle.model(treadle.parts().get(0), "_resonant"));
        assertNotNull(LivingSpecs.of("alembic").emit());
        assertTrue(LivingSpecs.of("alembic").parts().isEmpty());
    }
}
