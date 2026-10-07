package com.jams.relicforge.core;

import com.jams.relicforge.core.visual.CrystalShape;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/** Ice crystal layout, growth and facet shading (rf76). */
class CrystalShapeTest {

    @Test
    void clustersHaveOneTallUprightSpikeAndSmallerOnesLeaningOut() {
        for (long seed = 0; seed < 200; seed++) {
            List<CrystalShape.Spike> c = CrystalShape.cluster(new Random(seed), 1.2);
            assertTrue(c.size() >= 4 && c.size() <= 8);
            CrystalShape.Spike main = c.get(0);
            assertEquals(1.2, main.height(), 1e-9);
            for (CrystalShape.Spike s : c) {
                assertTrue(s.height() <= main.height() + 1e-9);
                assertTrue(Math.hypot(s.leanX(), s.leanZ()) <= CrystalShape.MAX_LEAN + 1e-9);
                assertTrue(s.radius() > 0 && s.radius() < s.height());
                if (s != main) {
                    // Leans away from the centre it stands off.
                    assertTrue(s.ox() * s.leanX() + s.oz() * s.leanZ() >= 0);
                }
            }
        }
    }

    @Test
    void anEncasingRingsTheCreatureAndLeansIn() {
        List<CrystalShape.Spike> e = CrystalShape.encasing(new Random(3), 0.6, 1.95);
        assertTrue(e.size() >= 8);
        for (CrystalShape.Spike s : e) {
            assertTrue(Math.hypot(s.ox(), s.oz()) >= 0.3, "outside the body");
            assertTrue(s.ox() * s.leanX() + s.oz() * s.leanZ() < 0, "leans in");
            assertTrue(s.height() > 1.95 * 0.5);
        }
    }

    @Test
    void growthOvershootsThenSettlesAtFullSize() {
        assertEquals(0, CrystalShape.grow(0));
        assertEquals(1, CrystalShape.grow(CrystalShape.GROW_TICKS));
        double peak = 0;
        for (double t = 0; t <= CrystalShape.GROW_TICKS; t += 0.1) peak = Math.max(peak, CrystalShape.grow(t));
        assertTrue(peak > 1.02 && peak < 1.2, "overshoot " + peak);
    }

    @Test
    void facetsGlintTowardTheKeyLightAndBrightenEdgeOn() {
        int ice = 0x9ED8FF;
        // Facing the eye straight on, no glint: plain ice at its own alpha.
        float[] flat = CrystalShape.shade(0, 0, 1, 0, 0, 1, ice, 0.7f);
        // The half-vector between key light and eye: full glint.
        double[] k = {0.5, 0.9, -0.6};
        double kl = Math.sqrt(0.25 + 0.81 + 0.36);
        double hx = k[0] / kl, hy = k[1] / kl + 1, hz = k[2] / kl, hl = Math.sqrt(hx * hx + hy * hy + hz * hz);
        float[] glint = CrystalShape.shade(hx / hl, hy / hl, hz / hl, 0, 1, 0, ice, 0.7f);
        assertTrue(glint[0] > flat[0] && glint[3] > flat[3]);
        // Nearly edge-on: a bright rim.
        float[] edge = CrystalShape.shade(1, 0, 0.05, 0, 0, 1, ice, 0.7f);
        assertTrue(edge[3] > flat[3]);
        // A facet facing away is shaded as its front.
        assertArrayEquals(flat, CrystalShape.shade(0, 0, -1, 0, 0, 1, ice, 0.7f));
        for (float ch : glint) assertTrue(ch >= 0 && ch <= 1);
    }
}
