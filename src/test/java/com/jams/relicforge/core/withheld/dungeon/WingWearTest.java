package com.jams.relicforge.core.withheld.dungeon;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class WingWearTest {
    @Test
    void theFirstGrowthIsFresh() {
        assertEquals(0.0, WingWear.lightsOut(1, false));
        assertEquals(0, WingWear.webs(1));
        for (int x = 0; x < 50; x++) assertFalse(WingWear.out(7L, 3, x, 5, x * 2, 1, false));
    }

    @Test
    void wearGrowsAndStops() {
        double last = 0;
        for (int g = 1; g < 30; g++) {
            double f = WingWear.lightsOut(g, false);
            assertTrue(f >= last);
            assertTrue(f <= WingWear.MOST_OUT);
            assertTrue(WingWear.lightsOut(g, true) <= f / 2 + 1e-9);
            assertTrue(WingWear.webs(g) <= WingWear.MOST_WEBS);
            last = f;
        }
        assertEquals(WingWear.MOST_OUT, WingWear.lightsOut(29, false), 1e-9);
        assertEquals(WingWear.MOST_WEBS, WingWear.webs(29));
    }

    @Test
    void aLightOutStaysOut() {
        int seen = 0;
        for (int x = 0; x < 200; x++) {
            boolean was = false;
            for (int g = 1; g < 15; g++) {
                boolean now = WingWear.out(42L, 1, x, 6, -x, g, false);
                if (was) assertTrue(now, "a light came back on");
                was = now;
            }
            if (was) seen++;
        }
        assertTrue(seen > 40 && seen < 120, "about 40% out at the cap: " + seen);
    }
}
