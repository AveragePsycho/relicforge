package com.jams.relicforge.client.archivist.inside.cells;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The cells' meshes: whole quads, no NaNs, within their quad budgets, standing where their hitboxes are. */
class CellModelsTest {
    interface Build {
        void build(CellMesh m, boolean gold, float t, float pose);
    }

    /** Builds the cell over a spread of times, poses and both looks; checks each frame. */
    static void check(Build b, int maxQuads, float minY, float maxY, float maxReach) {
        CellMesh m = new CellMesh();
        for (int g = 0; g < 2; g++) {
            for (float t = 0; t < 400; t += 37.3f) {
                for (float pose = 0; pose <= 1; pose += 0.5f) {
                    m.clear();
                    b.build(m, g == 1, t, pose);
                    int quads = 0;
                    for (int layer = 0; layer < CellMesh.LAYERS; layer++) {
                        int n = m.vertices(layer);
                        assertEquals(0, n % 4, "whole quads");
                        quads += n / 4;
                        float[] d = m.data(layer);
                        for (int i = 0; i < n * CellMesh.STRIDE; i++) assertFalse(Float.isNaN(d[i]), "no NaN");
                        for (int v = 0; v < n; v++) {
                            int o = v * CellMesh.STRIDE;
                            float y = d[o + 1], r = (float) Math.hypot(d[o], d[o + 2]);
                            assertTrue(y >= minY && y <= maxY, "y " + y + " in " + minY + ".." + maxY);
                            assertTrue(r <= maxReach, "reach " + r);
                        }
                    }
                    assertTrue(quads > 0 && quads <= maxQuads, "quads " + quads + " <= " + maxQuads);
                }
            }
        }
    }

    @Test
    void engulfer() {
        check((m, g, t, p) -> CellModels.engulfer(m, g, t, p, 7), 1500, -0.05f, 6.0f, 4.5f);
    }

    @Test
    void swarmer() {
        check((m, g, t, p) -> CellModels.swarmer(m, g, t, t * 0.4f, p, 7), 300, -0.05f, 1.3f, 1.2f);
    }

    @Test
    void marker() {
        check((m, g, t, p) -> CellModels.marker(m, g, t, 7), 600, 0f, 2.6f, 1.4f);
    }

    @Test
    void lancer() {
        check((m, g, t, p) -> CellModels.lancer(m, g, t, t * 0.3f, 0.4f, p, p, 7), 900, -0.05f, 4.3f, 4.2f);
    }

    @Test
    void mender() {
        check((m, g, t, p) -> CellModels.mender(m, g, t, p, 7), 900, -0.1f, 1.0f, 2.2f);
    }

    @Test
    void scribe() {
        check((m, g, t, p) -> CellModels.scribe(m, g, t, p, 7), 1200, -0.05f, 3.0f, 2.2f);
    }

    /** Built again and again, the mesh stops growing: no allocation per frame once warm. */
    @Test
    void reusesItsArrays() {
        CellMesh m = new CellMesh();
        CellModels.engulfer(m, false, 0, 1, 3);
        float[] a = m.data(CellMesh.MEMBRANE);
        for (int i = 0; i < 50; i++) {
            m.clear();
            CellModels.engulfer(m, false, i * 3, 1, 3);
        }
        assertTrue(a == m.data(CellMesh.MEMBRANE));
    }
}
