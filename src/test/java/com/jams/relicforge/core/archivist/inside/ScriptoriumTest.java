package com.jams.relicforge.core.archivist.inside;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jams.relicforge.core.archivist.inside.RingPlan.Feature;
import com.jams.relicforge.core.archivist.inside.RingPlan.Kind;
import org.junit.jupiter.api.Test;

/** Ring three's organs as features on its pages, its spoke wanting every eye, and the Gaze's clock and path. */
class ScriptoriumTest {
    @Test
    void everyFeatureIsFoundWhereItStands() {
        assertEquals(ScriptoriumPlan.DISTRICTS * (2 + ScriptoriumPlan.INKWELLS + ScriptoriumPlan.RACKS + ScriptoriumPlan.WELLS + 2),
                ScriptoriumPlan.features().size());
        for (Feature f : ScriptoriumPlan.features()) {
            double x = f.r() + 0.5, z = Bands.THREE_Z + f.z() + 0.5;
            assertEquals(f, ScriptoriumPlan.at(x, ScriptoriumPlan.STAND, z, 0.5, 2), f.toString());
            assertEquals(f, ScriptoriumPlan.at(x + Bands.THREE_LEN, ScriptoriumPlan.STAND, z, 0.5, 2), "round the seam: " + f);
        }
    }

    @Test
    void organsStandOnPagesNotOverTheDrop() {
        for (Feature f : ScriptoriumPlan.features()) {
            if (f.kind() == Kind.DOOR) continue;
            int l = ScriptoriumPlan.local(f.r());
            assertTrue(ScriptoriumPlan.footing(f.district(), l, f.z()), "footing under " + f);
            assertNotNull(InsidePlan.at(f.r(), RingPlan.FLOOR, Bands.THREE_Z + f.z(), InsidePlan.FRESH), "a page under " + f);
        }
    }

    @Test
    void spokeWantsEveryEyeToo() {
        RingProgress g = RingProgress.scriptorium();
        assertTrue(g.eyesToo);
        assertTrue(g.fresh().eyesToo);
        assertEquals(ScriptoriumPlan.INKWELLS, g.BATTERIES);
        java.util.Arrays.fill(g.battery, 1);
        assertFalse(g.spokeReady(1), "inkwells alone don't open it");
        assertFalse(g.tick(1, 1).spokeOpened());
        java.util.Arrays.fill(g.eyeOpen, true);
        assertTrue(g.spokeReady(1));
        assertTrue(g.tick(2, 1).spokeOpened());
        // rings one and two still open on batteries alone
        RingProgress two = RingProgress.stacks();
        java.util.Arrays.fill(two.battery, 1);
        assertTrue(two.spokeReady(1));
    }

    @Test
    void sealPoursLikeAnIndexStone() {
        RingProgress g = RingProgress.scriptorium();
        Feature seal = ScriptoriumPlan.feature(Kind.INDEX, 4, 0);
        assertEquals(RingProgress.Outcome.INDEX_LIT, g.pour(seal, 1, 0).outcome());
        assertTrue(g.indexLit[4]);
    }

    @Test
    void gazeOpensSweepsAndShuts() {
        long open = InsideRules.GAZE_OFFSET;
        assertTrue(Double.isNaN(InsideRules.gazeAt(open - 1)));
        assertEquals(1, InsideRules.gazeIn(open - 1));
        assertEquals(0, InsideRules.gazeAt(open), 1e-9);
        assertEquals(0, InsideRules.gazeIn(open + 5));
        assertTrue(Double.isNaN(InsideRules.gazeAt(open + InsideRules.GAZE_RUN)));
        assertEquals(InsideRules.GAZE_EVERY - InsideRules.GAZE_RUN, InsideRules.gazeIn(open + InsideRules.GAZE_RUN));
        assertEquals(0, InsideRules.gazeAt(open + InsideRules.GAZE_EVERY), 1e-9);
    }

    @Test
    void gazeRunsItsDistrictWallToWall() {
        for (int d = 0; d < ScriptoriumPlan.DISTRICTS; d++) {
            double lo = Double.MAX_VALUE, hi = -Double.MAX_VALUE;
            for (int k = 0; k <= 100; k++) {
                double[] g = ScriptoriumPlan.gaze(d, k / 100.0);
                double l = g[0] - ScriptoriumPlan.start(d);
                assertTrue(l >= ScriptoriumPlan.LANDING - 1e-9 && l <= ScriptoriumPlan.DLEN + 1e-9, "inside its district");
                assertTrue(Math.abs(g[1]) < ScriptoriumPlan.PAGE_HALF, "over the pages");
                lo = Math.min(lo, g[1]);
                hi = Math.max(hi, g[1]);
            }
            assertTrue(hi - lo > ScriptoriumPlan.PAGE_HALF, "it swings across");
        }
    }

    @Test
    void canopiesAndDoorwaysAreCover() {
        assertFalse(ScriptoriumPlan.pages(2).canopies.isEmpty(), "lecterns on the pages");
        int[] c = ScriptoriumPlan.pages(2).canopies.get(0);
        int x = ScriptoriumPlan.start(2) + c[0];
        assertTrue(ScriptoriumPlan.underCover(x + 0.5, ScriptoriumPlan.STAND, Bands.THREE_Z + c[1] + 0.5));
        assertFalse(ScriptoriumPlan.underCover(x + ScriptoriumPlan.CANOPY + 1.5, ScriptoriumPlan.STAND, Bands.THREE_Z + c[1] + 0.5), "the open page");
        assertTrue(ScriptoriumPlan.underCover(ScriptoriumPlan.start(2) + 1.5, ScriptoriumPlan.STAND, Bands.THREE_Z + 0.5));
    }
}
