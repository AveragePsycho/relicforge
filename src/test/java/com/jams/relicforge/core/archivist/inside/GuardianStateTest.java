package com.jams.relicforge.core.archivist.inside;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** A ring's guardian as rules (G5A/G7A): woken by the last battery, holding the ring while it stands, paying out when beaten. */
class GuardianStateTest {
    /** Lights the first {@code n} batteries of {@code g}. */
    private static void light(RingProgress g, int n) {
        for (int i = 0; i < n; i++) g.battery[i] = 1;
    }

    @Test
    void lastBatteryWakesItAndTheRingIsHeld() {
        RingProgress g = new RingProgress();
        GuardianState s = new GuardianState(g.battery.length);
        s.apply(g);
        int need = InsideRules.spokeNeeds(1, g.battery.length);
        light(g, need - 2);
        assertEquals(GuardianState.Meets.POUR, s.pour(g, need - 2, 1), "two short of the spoke, batteries take Font");
        light(g, need - 1);
        assertEquals(GuardianState.Meets.POUR, s.pour(g, 0, 1), "a battery already lit can be topped up");
        assertEquals(GuardianState.Meets.WAKE, s.pour(g, need - 1, 1), "the last battery wakes it");
        s.wake(g, need - 1);
        assertEquals(GuardianState.Meets.HELD, s.pour(g, need, 1), "while it stands no battery takes Font");
        g.battery[need - 1] = 1;
        assertFalse(g.spokeReady(1), "the spoke stays shut past an unbeaten guardian");
    }

    @Test
    void wakeLitBatteriesHoldAndBeatingLightsTheGuarded() {
        RingProgress g = new RingProgress();
        GuardianState s = new GuardianState(g.battery.length);
        s.apply(g);
        int need = InsideRules.spokeNeeds(1, g.battery.length);
        light(g, need - 1);
        s.wake(g, need - 1);
        for (int t = 0; t < 20 * 60 * 10; t++) {
            g.tick(t, 1);
            s.hold(g);
        }
        assertEquals(need - 1, g.lit(), "the batteries lit at its waking stay lit through the fight");
        s.beat(g, 1000);
        assertTrue(s.beaten());
        assertEquals(need, g.lit(), "its battery lights at once");
        assertTrue(s.calm(1000 + GuardianState.CALM - 1));
        assertFalse(s.calm(1000 + GuardianState.CALM));
        assertTrue(g.tick(1001, 1).spokeOpened(), "with it beaten the spoke opens");
        assertEquals(GuardianState.Meets.POUR, s.pour(g, 0, 1), "beaten, it never wakes again");
    }

    @Test
    void ringThreeWaitsForTheEyes() {
        RingProgress g = RingProgress.scriptorium();
        GuardianState s = new GuardianState(g.battery.length);
        int need = InsideRules.spokeNeeds(1, g.battery.length);
        light(g, need - 1);
        assertEquals(GuardianState.Meets.EYES_FIRST, s.pour(g, need - 1, 1));
        java.util.Arrays.fill(g.eyeOpen, true);
        assertEquals(GuardianState.Meets.WAKE, s.pour(g, need - 1, 1));
    }
}
