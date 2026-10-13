package com.jams.relicforge.core;

import com.jams.relicforge.dome.Leak;
import com.jams.relicforge.dome.Pillar;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** rf335: Backrooms leaks in the dome wall. */
class DomeLeakTest {
    static final int R = 15000;

    @Test
    void leaksAreRareVariedAndClearOfPillars() {
        int half = (int) Math.floor(Math.PI * R), found = 0, grounded = 0;
        Set<String> levels = new HashSet<>();
        for (int slot = Math.floorDiv(-half, Leak.EVERY); slot <= Math.floorDiv(half, Leak.EVERY); slot++) {
            Leak.Site s = Leak.site(slot, R);
            if (s == null) continue;
            found++;
            levels.add(s.level());
            if (s.grounded()) grounded++;
            for (int du = -2 * s.size(); du <= 2 * s.size(); du++) {
                assertEquals(Integer.MIN_VALUE, Pillar.covering(s.u() + du, R), "a leak on a pillar");
            }
            assertEquals(s.u(), Leak.near(s.u(), R).u());
            assertTrue(Leak.covers(s, s.u(), s.v()), "its middle has gone over");
            assertFalse(Leak.covers(s, s.u() + 2 * s.size(), s.v()), "well past its edge it hasn't");
        }
        int slots = 2 * half / Leak.EVERY;
        assertTrue(found > slots / 8 && found < slots / 2, found + " of " + slots);
        assertTrue(grounded > 0 && grounded < found, grounded + " grounded");
        assertTrue(levels.size() >= 4, "levels " + levels);
    }

    @Test
    void groundedLeaksHaveADoorwayAndCreepOverTheApron() {
        int half = (int) Math.floor(Math.PI * R);
        for (int slot = Math.floorDiv(-half, Leak.EVERY); slot <= Math.floorDiv(half, Leak.EVERY); slot++) {
            Leak.Site s = Leak.site(slot, R);
            if (s == null || !s.grounded()) continue;
            for (int du = -1; du <= 1; du++) {
                for (int v = 0; v < 3; v++) {
                    assertTrue(Leak.doorway(s, s.u() + du, v));
                    assertTrue(Leak.covers(s, s.u() + du, v), "the doorway sits inside the patch: size " + s.size());
                }
            }
            assertTrue(Leak.onApron(s, s.u(), 0));
            assertFalse(Leak.onApron(s, s.u(), 3 * s.size()));
        }
    }
}
