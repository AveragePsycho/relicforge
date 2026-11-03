package com.jams.relicforge.core;

import com.jams.relicforge.core.facsimile.BodyStats;
import com.jams.relicforge.core.facsimile.Chase;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** Closing the distance (2026-11-03): a burst when the gap won't close, a pounce at the end, a winded spell after. */
class ChaseTest {
    private static Chase.Sense at(double d) {
        return new Chase.Sense(true, d, true, true, true, 0);
    }

    @Test
    void theNumbersOutrunAPlayerOnlyInABurst() {
        // A body at the base speed walks slower than a player; its hunting pace is a walking player's; a burst beats a sprint-jump.
        assertTrue(Chase.blocksPerSecond(BodyStats.BASE_SPEED) < 3);
        assertTrue(Chase.HUNT_PACE >= 4.0 && Chase.HUNT_PACE < 5.6, "hunting: about a walk, under a sprint");
        assertTrue(Chase.BURST_PACE > 7.0, "a burst outruns a sprint-jump");
        assertEquals(Chase.BURST_PACE, Chase.blocksPerSecond(Chase.speedFor(Chase.BURST_PACE)), 1e-9);
    }

    @Test
    void aGapThatWontCloseBringsABurstThenAPounceThenWinded() {
        Chase c = new Chase();
        Chase.Result r = null;
        boolean burst = false, crouch = false, pounce = false, winded = false;
        double d = 14;
        for (int t = 0; t < 400; t++) {
            // Prey keeps its distance until the burst, then it closes.
            if (c.state() == Chase.State.BURST) d = Math.max(4, d - 0.35);
            r = c.tick(at(d));
            burst |= r.event() == Chase.Event.BURST;
            crouch |= r.crouching();
            pounce |= r.pounce();
            winded |= r.state() == Chase.State.WINDED;
            if (r.crouching()) assertEquals(0, r.pace(), "crouched, it stops");
        }
        assertTrue(burst && crouch && pounce && winded, "burst " + burst + " crouch " + crouch + " pounce " + pounce + " winded " + winded);
    }

    @Test
    void closingByItselfItNeverBursts() {
        Chase c = new Chase();
        double d = 25;
        for (int t = 0; t < 300; t++) {
            d = Math.max(3, d - 0.1); // two blocks a second closer
            Chase.Result r = c.tick(at(d));
            assertNotEquals(Chase.Event.BURST, r.event());
        }
    }

    @Test
    void windedItCannotBurstAgainAtOnce() {
        Chase c = new Chase();
        int bursts = 0, firstBurst = -1, secondBurst = -1;
        for (int t = 0; t < 600; t++) {
            Chase.Result r = c.tick(new Chase.Sense(true, 12, true, false, true, 0)); // prey just out of reach, never closer
            if (r.event() == Chase.Event.BURST) {
                if (bursts == 0) firstBurst = t;
                else if (bursts == 1) secondBurst = t;
                bursts++;
            }
        }
        assertTrue(bursts >= 2, "it tries again in the end");
        assertTrue(secondBurst - firstBurst >= Chase.BURST_MAX + Chase.WINDED + Chase.COOLDOWN, "with a real gap between");
    }

    @Test
    void aLeapLandsAheadOfMovingPrey() {
        double[] still = Chase.leap(6, 0, 0, 0), running = Chase.leap(6, 0, 0, 0.2);
        assertEquals(0, still[2], 1e-9);
        assertTrue(running[2] > 0, "leads its prey");
        assertTrue(Math.hypot(running[0], running[2]) <= 1.2 + 1e-9, "capped");
    }
}
