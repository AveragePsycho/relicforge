package com.jams.relicforge.core;

import com.jams.relicforge.core.control.NullRules;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Nullification zones (rf94e). */
class NullZoneTest {

    @Test
    void insideIsACylinder() {
        assertTrue(NullRules.inside(2, 0, 2, 3));
        assertFalse(NullRules.inside(3, 0, 3, 3));
        assertFalse(NullRules.inside(0, 5, 0, 3));
        assertFalse(NullRules.inside(0, -2, 0, 3));
    }

    @Test
    void theRingIsIrregularButComplete() {
        List<NullRules.Stone> ring = NullRules.ring(4, 99);
        assertTrue(ring.size() >= 15 && ring.size() <= 20, "stones " + ring.size());
        assertEquals(ring, NullRules.ring(4, 99), "same seed, same ring");
        double minH = 9, maxH = 0;
        for (int i = 0; i < ring.size(); i++) {
            NullRules.Stone s = ring.get(i);
            minH = Math.min(minH, s.height());
            maxH = Math.max(maxH, s.height());
            if (i > 0) assertTrue(s.angle() > ring.get(i - 1).angle(), "in order round the ring");
        }
        assertTrue(maxH - minH > 0.3, "heights vary");
        assertEquals(6, NullRules.ring(0.5, 1).size());
    }

    @Test
    void stonesRiseHoldAndCrumble() {
        assertEquals(0, NullRules.risen(0, 160), 1e-9);
        assertEquals(1, NullRules.risen(50, 160), 1e-9);
        assertEquals(0, NullRules.risen(160, 160), 1e-9);
        assertTrue(NullRules.risen(155, 160) < 1);
    }
}
