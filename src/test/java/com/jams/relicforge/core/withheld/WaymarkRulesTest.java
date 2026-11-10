package com.jams.relicforge.core.withheld;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** rf797: a Vault's waymarks stand one to a quarter, nearer ones taller, each leaning in. */
class WaymarkRulesTest {
    @Test
    void oneToAQuarterAndTheSameEveryTime() {
        for (long seed = 1; seed <= 200; seed++) {
            for (int suite = 0; suite < 8; suite++) {
                List<WaymarkRules.Mark> marks = WaymarkRules.marks(seed, suite);
                assertEquals(marks, WaymarkRules.marks(seed, suite));
                assertEquals(WaymarkRules.COUNT, marks.size());
                Set<Integer> quarters = new HashSet<>();
                double last = 0;
                for (WaymarkRules.Mark m : marks) {
                    quarters.add((m.dx() >= 0 ? 1 : 0) + (m.dz() >= 0 ? 2 : 0));
                    double far = Math.hypot(m.dx(), m.dz());
                    assertTrue(far > last && far >= 18 && far <= 104, seed + " " + m);
                    last = far;
                    int[] t = m.toward();
                    assertEquals(1, Math.abs(t[0]) + Math.abs(t[1]));
                    assertTrue(t[0] * m.dx() + t[1] * m.dz() < 0, "leans away: " + m);
                }
                assertEquals(4, quarters.size(), seed + " " + marks);
            }
        }
    }

    @Test
    void nearerMarksStandTaller() {
        for (int tier = 1; tier < WaymarkRules.COUNT; tier++) assertTrue(WaymarkRules.height(tier) < WaymarkRules.height(tier - 1));
    }
}
