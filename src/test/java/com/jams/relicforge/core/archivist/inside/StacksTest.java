package com.jams.relicforge.core.archivist.inside;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jams.relicforge.core.archivist.inside.RingPlan.Feature;
import com.jams.relicforge.core.archivist.inside.RingPlan.Kind;
import org.junit.jupiter.api.Test;

/** Ring two's organs as features, found where they stand, and its progress with its own counts and index stones. */
class StacksTest {
    @Test
    void everyFeatureIsFoundWhereItStands() {
        assertEquals(StacksPlan.DISTRICTS * (2 + StacksPlan.BATTERIES.length + StacksPlan.DESKS.length + StacksPlan.WELLS.length + 2),
                StacksPlan.features().size());
        for (Feature f : StacksPlan.features()) {
            double x = f.r() + 0.5, z = Bands.TWO_Z + f.z() + 0.5;
            Feature got = StacksPlan.at(x, StacksPlan.standY(f), z, 0.5, 2);
            assertNotNull(got, f.toString());
            assertEquals(f, got, f + " found as " + got);
            // and round the seam
            assertEquals(f, StacksPlan.at(x + Bands.TWO_LEN, StacksPlan.standY(f), z, 0.5, 2));
        }
        // a gallery feature isn't reached from the floor under it
        Feature high = StacksPlan.feature(Kind.WELL, 0, 0);
        assertEquals(2, StacksPlan.level(high));
        assertTrue(StacksPlan.at(high.r() + 0.5, RingPlan.FLOOR + 1, Bands.TWO_Z + high.z() + 0.5, 0, 2) != high);
    }

    @Test
    void featuresSitOnWhatTheBlocksDraw() {
        InsidePlan.View fresh = InsidePlan.FRESH;
        for (Feature f : StacksPlan.features()) {
            if (f.kind() == Kind.DOOR) continue;
            int x = f.r(), z = Bands.TWO_Z + f.z(), y = StacksPlan.levelY(StacksPlan.level(f));
            assertNotNull(InsidePlan.at(x, y, z, fresh), "a deck under " + f);
        }
    }

    @Test
    void marginsShelter() {
        int x = StacksPlan.start(1) + StacksPlan.MARGIN_AT + 1, z = Bands.TWO_Z + Bands.TWO_HALF + 1;
        assertTrue(StacksPlan.inMargin(x + 0.5, RingPlan.FLOOR + 1, z + 0.5));
        assertFalse(StacksPlan.inMargin(x + 0.5, RingPlan.FLOOR + 1, Bands.TWO_Z + 0.5), "the nave is no margin");
    }

    @Test
    void indexStoneLightsAndSaysSo() {
        RingProgress g = RingProgress.stacks();
        assertEquals(StacksPlan.BATTERIES.length, g.BATTERIES);
        assertEquals(StacksPlan.DISTRICTS * StacksPlan.BATTERIES.length, g.battery.length);
        Feature index = StacksPlan.feature(Kind.INDEX, 2, 0);
        RingProgress.Poured p = g.pour(index, InsideRules.INDEX / 2, 0);
        assertEquals(RingProgress.Outcome.POURED, p.outcome());
        p = g.pour(index, 1, 0);
        assertEquals(RingProgress.Outcome.INDEX_LIT, p.outcome());
        assertTrue(g.indexLit[2]);
        assertEquals(RingProgress.Outcome.FULL, g.pour(index, 1, 0).outcome());
        RingProgress c = g.copy();
        assertTrue(c.indexLit[2]);
        assertEquals(g.BATTERIES, c.BATTERIES);
    }

    @Test
    void spokeLiftRunsOnItsCycle() {
        long open = 1000;
        assertTrue(InsideRules.spokeGathering(open, open));
        assertFalse(InsideRules.spokeRises(open, open));
        assertTrue(InsideRules.spokeRises(open + InsideRules.SPOKE_GATHER, open));
        assertTrue(InsideRules.spokeRises(open + InsideRules.SPOKE_GATHER + InsideRules.SPOKE_EVERY, open));
        assertFalse(InsideRules.spokeRises(open + InsideRules.SPOKE_GATHER + 1, open));
    }

    @Test
    void pageSweepsTheWholeRingOnce() {
        long start = InsideRules.PAGE_OFFSET;
        assertEquals(0, InsideRules.pageIn(start));
        assertTrue(InsideRules.pageIn(start - 1) > 0);
        int passed = 0;
        double x = StacksPlan.start(3) + 40.5;
        for (long t = start; t < start + InsideRules.pageLap() + 2; t++) if (InsideRules.pagePassed(t, x)) passed++;
        assertEquals(1, passed);
    }
}
