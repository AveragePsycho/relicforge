package com.jams.relicforge.core.archivist.inside;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Ring two's falling stacks: set off only by someone come up to them, and the shelf they fell from torn out. */
class StacksFallTest {
    @Test
    void onlySomeoneCloseOnTheFloorSetsAStackOff() {
        int[] g = {20, 23, -11, -6, 0, -1, 0};
        // in the fall zone, and a few blocks short of it down the way
        assertTrue(StacksPlan.fallSetOff(g, 0, 21, -8));
        assertTrue(StacksPlan.fallSetOff(g, 0, 20 - StacksPlan.FALL_REACH, -8));
        assertTrue(StacksPlan.fallSetOff(g, 0, 23 + StacksPlan.FALL_REACH, -6 + StacksPlan.FALL_ACROSS));
        // farther down the hall, off its line across the nave, or on a gallery over it: nothing
        assertFalse(StacksPlan.fallSetOff(g, 0, 20 - StacksPlan.FALL_REACH - 1, -8));
        assertFalse(StacksPlan.fallSetOff(g, 0, 60, -8));
        assertFalse(StacksPlan.fallSetOff(g, 0, 21, -6 + StacksPlan.FALL_ACROSS + 1));
        assertFalse(StacksPlan.fallSetOff(g, 1, 21, -8));
        assertTrue(StacksPlan.FALL_REACH <= 6);
    }

    @Test
    void aFallenStacksShelfIsTornOutAndRefillsWhenItStands() {
        int[] nave = null;
        int d = 0;
        for (; d < StacksPlan.DISTRICTS && nave == null; d++) for (int[] g : StacksPlan.parts(d).groups) if (g[4] == 0) { nave = g; break; }
        assertTrue(nave != null, "a district has a nave stack");
        d--;
        Map<Long, Integer> up = blocks(d, nave, false), down = blocks(d, nave, true);
        int torn = 0, tornUp = 0;
        for (int t : down.values()) if ((t & Looks.TORN) != 0) torn++;
        for (int t : up.values()) if ((t & Looks.TORN) != 0) tornUp++;
        assertTrue(torn >= (nave[1] - nave[0] + 1) * 6, "the wall it fell from is torn out: " + torn);
        assertEquals(0, tornUp, "standing, nothing is torn");
        // the run's two ends show a board's broken end; turned toward the way
        for (Map.Entry<Long, Integer> e : down.entrySet()) {
            int t = e.getValue();
            if ((t & Looks.TORN) != 0) assertEquals(nave[6] == 0 ? 2 : 0, Looks.looseFacing(t));
        }
    }

    /** The shelf blocks (Fill tags) at the nave's edge over the run, standing or fallen. */
    private static Map<Long, Integer> blocks(int d, int[] g, boolean fallen) {
        StacksPlan.View v = new StacksPlan.View() {
            public boolean fallen(int dd, int i) { return fallen; }
        };
        int zl = StacksPlan.zOf(g[6], StacksPlan.NAVE);
        int x0 = StacksPlan.start(d) + g[0], x1 = StacksPlan.start(d) + g[1] + 1;
        Map<Long, Integer> out = new HashMap<>();
        for (int x = x0; x < x1; x++) {
            StacksPlan.column(x, Bands.TWO_Z + zl, RingPlan.FLOOR + 1, RingPlan.FLOOR + StacksPlan.SHELF_H + 1, v, (xx, y, z, f, t) -> {
                if (f == InsidePlan.Fill.SHELF || f == InsidePlan.Fill.BOOKS) out.put((long) xx << 32 | y, t);
            });
        }
        return out;
    }
}
