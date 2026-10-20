package com.jams.relicforge.client.archivist.inside.cells;

import org.junit.jupiter.api.Test;

import static com.jams.relicforge.client.archivist.inside.cells.CellModelsTest.bounds;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The ring guardians (GuardianModels): whole quads, no NaNs, within their quad budgets and bounds over a sweep of times
 * and poses (every pose input swept together and one at a time), and their poses doing what they say.
 */
class GuardianModelsTest {
    interface Build {
        void build(CellMesh m, float t, float[] p);
    }

    /** Pose vectors: all at rest, each input alone at 0.25 steps, and all of them together. */
    static float[][] poses(int n) {
        java.util.List<float[]> out = new java.util.ArrayList<>();
        out.add(new float[n]);
        for (int i = 0; i < n; i++)
            for (float v = 0.25f; v <= 1.001f; v += 0.25f) {
                float[] p = new float[n];
                p[i] = v;
                out.add(p);
            }
        for (float v = 0.2f; v <= 1.001f; v += 0.4f) {
            float[] p = new float[n];
            java.util.Arrays.fill(p, v);
            out.add(p);
        }
        return out.toArray(new float[0][]);
    }

    static void check(Build b, int inputs, int maxQuads, float minY, float maxY, float maxReach) {
        CellMesh m = new CellMesh();
        for (float t = 0; t < 400; t += 41.7f) {
            for (float[] p : poses(inputs)) {
                m.clear();
                b.build(m, t, p);
                int quads = 0;
                for (int layer = 0; layer < CellMesh.LAYERS; layer++) {
                    int n = m.vertices(layer);
                    assertEquals(0, n % 4, "whole quads");
                    quads += n / 4;
                    float[] d = m.data(layer);
                    for (int i = 0; i < n * CellMesh.STRIDE; i++) assertFalse(Float.isNaN(d[i]) || Float.isInfinite(d[i]), "finite");
                    for (int v = 0; v < n; v++) {
                        int o = v * CellMesh.STRIDE;
                        float y = d[o + 1], r = (float) Math.hypot(d[o], d[o + 2]);
                        assertTrue(y >= minY && y <= maxY, "y " + y + " in " + minY + ".." + maxY + " at t " + t + " pose " + java.util.Arrays.toString(p));
                        assertTrue(r <= maxReach, "reach " + r + " at t " + t + " pose " + java.util.Arrays.toString(p));
                    }
                }
                assertTrue(quads > 0 && quads <= maxQuads, "quads " + quads + " <= " + maxQuads);
            }
        }
    }

    @Test
    void phagocyte() {
        // roll (radians, swept a turn), charge, slam, iris, swallow
        check((m, t, p) -> GuardianModels.phagocyte(m, t, p[0] * 7, p[1], p[2], p[3], p[4], 7), 5, 2600, -0.35f, 9.5f, 7.5f);
    }

    @Test
    void curator() {
        // rail, reach, reshelve, drawer, toss, look (-1..1)
        check((m, t, p) -> GuardianModels.curator(m, t, p[0], p[1], p[2], p[3], p[4], p[5] * 2 - 1, 7), 6, 1600, -0.3f, 11.5f, 7.0f);
    }

    @Test
    void scrivener() {
        // write, dip, erase, choke; its sleeve climbs to its anchor, its dropped quill lies out by the well
        check((m, t, p) -> GuardianModels.scrivener(m, t, p[0], p[1], p[2], p[3], 7), 4, 1400, -0.35f, 15.0f, 15.5f);
    }

    @Test
    void inkwellAndLines() {
        check((m, t, p) -> GuardianModels.inkwell(m, t, p[0], 7), 1, 200, -0.01f, 4.5f, 2.3f);
        check((m, t, p) -> GuardianModels.inkLine(m, t, -4, 3, 4, 3, 0.1f + 0.9f * p[0], p[1], 7), 2, 320, -0.01f, 3.0f, 5.5f);
    }

    @Test
    void phagocyteIsAboutSevenAcrossAndStandsOnTheFloor() {
        CellMesh m = new CellMesh();
        GuardianModels.phagocyte(m, 10, 0, 0, 0, 0, 0, 7);
        float[] b = bounds(m);
        assertTrue(b[4] - b[1] > 6.0f && b[4] - b[1] < 7.5f, "about 6.8 tall: " + (b[4] - b[1]));
        assertTrue(b[1] > -0.35f && b[1] < 0.4f, "on the floor: " + b[1]);
    }

    @Test
    void irisOpensOnItsFront() {
        // shut, the shield stands proud on its front; open, its petals slide back and the lit lips show
        CellMesh m = new CellMesh();
        GuardianModels.phagocyte(m, 10, 0, 0, 0, 0, 0, 7);
        float shutZ = bounds(m)[5];
        int shutGlow = m.vertices(CellMesh.GLOW);
        m.clear();
        GuardianModels.phagocyte(m, 10, 0, 0, 0, 1, 0, 7);
        assertTrue(m.vertices(CellMesh.GLOW) > shutGlow, "lit lips round the aperture");
        float openFront = frontMost(m, 1.0f);
        assertTrue(openFront < shutZ - 0.2f, "nothing stands on its front at the middle: " + openFront + " vs " + shutZ);
    }

    /** The front-most tissue within {@code r} of its middle (x 0, the shell's mid height). */
    static float frontMost(CellMesh m, float r) {
        float best = -Float.MAX_VALUE, mid = GuardianModels.PHAGO_R + 0.15f;
        float[] d = m.data(CellMesh.TISSUE);
        for (int v = 0; v < m.vertices(CellMesh.TISSUE); v++) {
            int o = v * CellMesh.STRIDE;
            if (Math.abs(d[o]) < r && Math.abs(d[o + 1] - mid) < r) best = Math.max(best, d[o + 2]);
        }
        return best;
    }

    @Test
    void rearsUpForItsSlam() {
        CellMesh m = new CellMesh();
        GuardianModels.phagocyte(m, 10, 0, 0, 0.45f, 0, 0, 7);
        assertTrue(bounds(m)[4] > 8.0f, "reared up: " + bounds(m)[4]);
        m.clear();
        GuardianModels.phagocyte(m, 10, 0, 0, 0.68f, 0, 0, 7);
        float[] b = bounds(m);
        assertTrue(b[4] < 6.4f && b[3] - b[0] > 9, "squashed and splayed: " + b[4] + ", " + (b[3] - b[0]));
    }

    @Test
    void curatorRidesItsLadder() {
        CellMesh m = new CellMesh();
        GuardianModels.curator(m, 10, 0, 0, 0, 0, 0, 0, 7);
        float low = bounds(m)[4];
        m.clear();
        GuardianModels.curator(m, 10, 1, 0, 0, 0, 0, 0, 7);
        float high = bounds(m)[4];
        assertTrue(high > low + 1.5f, "rides up: " + low + " -> " + high);
        assertTrue(high > 9.5f && high < 11.5f, "its lamp near 10.4 at the top: " + high);
    }

    @Test
    void curatorDrawerOpensLit() {
        CellMesh m = new CellMesh();
        GuardianModels.curator(m, 10, 0.3f, 0, 0, 0, 0, 0, 7);
        int shut = m.vertices(CellMesh.GLOW);
        m.clear();
        GuardianModels.curator(m, 10, 0.3f, 0, 0, 1, 0, 0, 7);
        assertTrue(m.vertices(CellMesh.GLOW) > shut + 20, "its cards lit");
    }

    @Test
    void scrivenerWritesOnTheFloor() {
        // writing, something of it (the nib) touches down near the floor on the stroke's line; at rest it hovers
        CellMesh m = new CellMesh();
        GuardianModels.scrivener(m, 10, 0, 0, 0, 0, 7);
        assertTrue(lowestNear(m, GuardianModels.STROKE_Z) > 1.0f, "poised over the page at rest");
        m.clear();
        GuardianModels.scrivener(m, 10, 0.5f, 0, 0, 0, 7);
        assertTrue(lowestNear(m, GuardianModels.STROKE_Z) < 0.35f, "nib on the page: " + lowestNear(m, GuardianModels.STROKE_Z));
    }

    /** The lowest tissue within 1.2 of the stroke's line (its z). */
    static float lowestNear(CellMesh m, float z) {
        float best = Float.MAX_VALUE;
        float[] d = m.data(CellMesh.TISSUE);
        for (int v = 0; v < m.vertices(CellMesh.TISSUE); v++) {
            int o = v * CellMesh.STRIDE;
            if (Math.abs(d[o + 2] - z) < 1.2f) best = Math.min(best, d[o + 1]);
        }
        return best;
    }

    @Test
    void scrivenerDipsIntoItsWell() {
        CellMesh m = new CellMesh();
        GuardianModels.scrivener(m, 10, 0, 0.6f, 0, 0, 7);
        float best = Float.MAX_VALUE;
        float[] d = m.data(CellMesh.TISSUE);
        for (int v = 0; v < m.vertices(CellMesh.TISSUE); v++) {
            int o = v * CellMesh.STRIDE;
            float dx = d[o] - GuardianModels.INKWELL_X, dz = d[o + 2] - GuardianModels.INKWELL_Z;
            if (dx * dx + dz * dz < 0.6f * 0.6f) best = Math.min(best, d[o + 1]);
        }
        assertTrue(best < GuardianModels.INKWELL_MOUTH, "nib down in the well: " + best);
    }

    @Test
    void reusesItsArrays() {
        CellMesh m = new CellMesh();
        GuardianModels.phagocyte(m, 0, 0, 0, 0.7f, 1, 1, 3);
        GuardianModels.curator(m, 0, 1, 1, 1, 1, 0.5f, 1, 3);
        GuardianModels.scrivener(m, 0, 0.5f, 0.5f, 0.5f, 0.5f, 3);
        float[] a = m.data(CellMesh.TISSUE);
        for (int i = 0; i < 30; i++) {
            m.clear();
            GuardianModels.phagocyte(m, i * 3, i, 0, 0.7f, 1, 1, 3);
            GuardianModels.curator(m, i * 3, 1, 1, 1, 1, 0.5f, 1, 3);
            GuardianModels.scrivener(m, i * 3, 0.5f, 0.5f, 0.5f, 0.5f, 3);
        }
        assertTrue(a == m.data(CellMesh.TISSUE));
    }
}
