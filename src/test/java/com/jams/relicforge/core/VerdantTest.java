package com.jams.relicforge.core;

import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.axis.DefaultAxisPool;
import com.jams.relicforge.core.effect.VerdantRules;
import com.jams.relicforge.core.stats.Stats;
import com.jams.relicforge.core.visual.VineShape;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** The verdant element (rf94): in the pool, its rules, and the shape of its vines. */
class VerdantTest {

    @Test
    void verdantIsARealElementWithItsOwnStats() {
        var pool = DefaultAxisPool.create();
        assertTrue(pool.get(AxisType.ELEMENT, "verdant").isPresent());
        assertTrue(Stats.ELEMENTS.contains("verdant"));
        assertTrue(DefaultAxisPool.synergies().score("verdant", "water") > 0);
        assertTrue(DefaultAxisPool.synergies().score("verdant", "fire") < 0);
    }

    @Test
    void vinesHoldBrieflyAndNotForever() {
        assertTrue(VerdantRules.rootTicks(0.2, false) >= 20);
        assertEquals(40, VerdantRules.rootTicks(5, false));
        assertTrue(VerdantRules.rootTicks(1, true) < VerdantRules.rootTicks(0.3, false));
        assertFalse(VerdantRules.roots(0.05));
        assertTrue(VerdantRules.IMMUNE_TICKS >= VerdantRules.rootTicks(1, false), "it gets away before it can be caught again");
        assertEquals(1, VerdantRules.growRadius(0.2));
        assertEquals(VerdantRules.GROW_RADIUS, VerdantRules.growRadius(9));
    }

    @Test
    void vinesClimbTheBodyAndTendrilsArchBackToTheGround() {
        var wrap = VineShape.wrap(7, 0.6, 1.95);
        assertTrue(wrap.size() >= 4 && wrap.size() <= 7);
        for (var s : wrap) {
            assertEquals(VineShape.SEGMENTS + 1, s.points().size());
            assertEquals(0, s.points().get(0)[1], 1e-9, "it starts at the ground");
            double top = s.points().get(VineShape.SEGMENTS)[1];
            assertTrue(top > 1.95 * 0.3 && top < 1.95 * 0.75, "up the legs, not over the head: " + top);
            double[] foot = s.points().get(0), tip = s.points().get(VineShape.SEGMENTS);
            assertTrue(Math.hypot(tip[0], tip[2]) < Math.hypot(foot[0], foot[2]), "it closes in on the body");
        }
        assertEquals(VineShape.wrap(7, 0.6, 1.95).get(0).points().get(5)[0], wrap.get(0).points().get(5)[0], "the same seed, the same vines");
        for (var s : VineShape.sprout(3, 2.5)) {
            double[] a = s.points().get(0), mid = s.points().get(VineShape.SEGMENTS / 2), b = s.points().get(VineShape.SEGMENTS);
            assertTrue(mid[1] > 0.3 && a[1] < 0.05 && b[1] < 0.05);
            assertTrue(Math.hypot(b[0], b[2]) > Math.hypot(a[0], a[2]), "it arches outward");
        }
    }

    @Test
    void aVineClimbsHoldsThenWithersAway() {
        int hold = 30;
        assertEquals(0, VineShape.reach(0, hold));
        assertTrue(VineShape.reach(2, hold) > 0.5, "it bursts up fast");
        assertEquals(1, VineShape.reach(VineShape.GROW_TICKS, hold));
        assertEquals(1, VineShape.reach(hold - 1, hold));
        assertTrue(VineShape.reach(hold + VineShape.WITHER_TICKS / 2.0, hold) < 1);
        assertEquals(0, VineShape.reach(VineShape.lifetime(hold), hold));
        assertTrue(VineShape.taper(1) < VineShape.taper(0));
    }
}
