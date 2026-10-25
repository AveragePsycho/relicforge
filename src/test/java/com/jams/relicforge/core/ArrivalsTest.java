package com.jams.relicforge.core;

import com.jams.relicforge.core.backrooms.Arrivals;
import com.jams.relicforge.core.fight.PartyHealth;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Polish audit 2026-10-25 P8: arrivals near someone already on the level, and a Head's health for a party. */
class ArrivalsTest {
    static final int SPAN = 72;

    @Test
    void mostArrivalsLandNearTheOneAlreadyThere() {
        int far = 0, n = 2000;
        int[] there = {12_000, -7_000};
        for (long salt = 0; salt < n; salt++) {
            Arrivals.Area a = Arrivals.pick(salt, SPAN, List.of(there));
            if (a == null) {
                far++;
                continue;
            }
            double d = Math.hypot(a.x() - there[0], a.z() - there[1]);
            assertTrue(d >= Arrivals.NEAR_MIN * SPAN - 1 && d <= Arrivals.NEAR_MAX * SPAN + 1, "out of the band: " + d);
            assertEquals(SPAN / 2, a.reach());
        }
        // About one in ten lands anywhere (the lost-and-alone feel).
        assertTrue(far > n * 0.06 && far < n * 0.14, "far arrivals " + far);
    }

    @Test
    void nobodyThereMeansTheMiddle() {
        for (long salt = 0; salt < 200; salt++) {
            Arrivals.Area a = Arrivals.pick(salt, SPAN, List.of());
            if (a == null) continue;
            assertEquals(0, a.x());
            assertEquals(0, a.z());
            assertEquals(Arrivals.MIDDLE * SPAN, a.reach());
        }
    }

    @Test
    void everyOccupantGetsVisitors() {
        int[] a = {0, 0}, b = {50_000, 50_000};
        int nearA = 0, nearB = 0;
        for (long salt = 0; salt < 400; salt++) {
            Arrivals.Area p = Arrivals.pick(salt, SPAN, List.of(a, b));
            if (p == null) continue;
            if (Math.hypot(p.x(), p.z()) < 10 * SPAN) nearA++;
            else nearB++;
        }
        assertTrue(nearA > 100 && nearB > 100, nearA + " / " + nearB);
    }

    @Test
    void pickIsStableForASalt() {
        Arrivals.Area a = Arrivals.pick(42, SPAN, List.of(new int[] {100, 100}));
        Arrivals.Area b = Arrivals.pick(42, SPAN, List.of(new int[] {100, 100}));
        assertEquals(a, b);
    }

    @Test
    void partyHealth() {
        assertEquals(1.0, PartyHealth.multiplier(0), 1e-9);
        assertEquals(1.0, PartyHealth.multiplier(1), 1e-9);
        assertEquals(1.35, PartyHealth.multiplier(2), 1e-9);
        assertEquals(2.05, PartyHealth.multiplier(4), 1e-9);
        assertEquals(2.05, PartyHealth.multiplier(9), 1e-9);   // capped at four
    }
}
