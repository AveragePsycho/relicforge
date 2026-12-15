package com.jams.relicforge.core;

import com.jams.relicforge.core.struggle.Struggle;
import com.jams.relicforge.core.struggle.StruggleRules;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class StruggleTest {
    @Test
    void mashingFreesAfterNeedPresses() {
        Struggle s = new Struggle(StruggleRules.GRASP);
        for (int i = 0; i < StruggleRules.GRASP - 1; i++) {
            assertFalse(s.press());
            s.tick();
        }
        assertTrue(s.press());
        assertTrue(s.free());
        assertFalse(s.press(), "frees once");
    }

    @Test
    void aLullDrainsTheRing() {
        Struggle s = new Struggle(10);
        for (int i = 0; i < 5; i++) s.press();
        double half = s.share();
        for (int i = 0; i < StruggleRules.LULL_TICKS; i++) s.tick();
        assertEquals(half, s.share(), 1e-9, "no drain inside the lull");
        for (int i = 0; i < 20; i++) s.tick();
        assertTrue(s.share() < half);
        for (int i = 0; i < 200; i++) s.tick();
        assertEquals(0, s.share(), 1e-9);
    }

    @Test
    void steadyMashingBeatsTheDrain() {
        // a slow masher (4 presses a second) still gets out of the longest hold
        Struggle s = new Struggle(StruggleRules.LEVIATHAN);
        int ticks = 0;
        while (!s.free() && ticks < 20 * 60) {
            if (ticks % 5 == 0) s.press();
            s.tick();
            ticks++;
        }
        assertTrue(s.free(), "4 presses a second frees within a minute");
    }

    @Test
    void hitsFeedTheSameRing() {
        Struggle s = new Struggle(10);
        assertFalse(s.add(StruggleRules.OWN_HIT));
        assertEquals(StruggleRules.OWN_HIT / 10, s.share(), 1e-9);
        assertTrue(s.add(100));
    }
}
