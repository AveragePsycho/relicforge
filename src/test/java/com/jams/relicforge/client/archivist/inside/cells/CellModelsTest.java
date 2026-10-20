package com.jams.relicforge.client.archivist.inside.cells;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The cells' meshes: whole quads, no NaNs, within their quad budgets, standing where their hitboxes are; and their IK. */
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
        check((m, g, t, p) -> CellModels.swarmer(m, g, t, t * 0.07f, 7), 300, -0.05f, 1.3f, 1.2f);
    }

    @Test
    void marker() {
        check((m, g, t, p) -> CellModels.marker(m, g, t, 7), 600, 0f, 2.6f, 1.4f);
    }

    @Test
    void lancer() {
        check((m, g, t, p) -> CellModels.lancer(m, g, t, t * 0.15f, p, p, 7), 900, -0.05f, 4.3f, 4.2f);
    }

    @Test
    void mender() {
        check((m, g, t, p) -> CellModels.mender(m, g, t, p, 7), 900, -0.1f, 1.0f, 2.2f);
    }

    @Test
    void scribe() {
        check((m, g, t, p) -> CellModels.scribe(m, g, t, p, 7), 1200, -0.05f, 3.0f, 2.2f);
    }

    @Test
    void echo() {
        // whole, then fading (all of it see-through, nothing solid left)
        check((m, g, t, p) -> CellModels.echo(m, t, t * 0.1f, 1, p, 0xB06BFF, 1, 7), 300, -0.05f, 2.1f, 1.6f);
        check((m, g, t, p) -> CellModels.echo(m, t, 0, 0, p, 0xFF7A2E, 0.5f, 7), 300, -0.05f, 2.1f, 1.6f);
        CellMesh m = new CellMesh();
        CellModels.echo(m, 10, 0, 0, 0, 0xFF7A2E, 0.5f, 7);
        assertEquals(0, m.vertices(CellMesh.TISSUE) + m.vertices(CellMesh.GLOW), "a fading Echo is all see-through");
    }

    @Test
    void censor() {
        check((m, g, t, p) -> CellModels.censor(m, g, t, 0, 7), 400, 0f, 2.45f, 1.6f);
        // with its blank drawn round it, 6 out
        check((m, g, t, p) -> CellModels.censor(m, g, t, 6, 7), 1500, -4.6f, 7.8f, 6.3f);
    }

    @Test
    void redactor() {
        // gliding, and striking (pose is the strike): taller than a player, wider than tall, never into the page
        check((m, g, t, p) -> CellModels.redactor(m, g, t, 1, p, 7), 600, 0f, 3.4f, 2.6f);
        check((m, g, t, p) -> CellModels.redactor(m, g, t, 0, 0, 7), 600, 0f, 3.4f, 2.6f);
        CellMesh m = new CellMesh();
        CellModels.redactor(m, false, 10, 0, 0, 7);
        float[] box = bounds(m);
        assertTrue(box[4] - box[1] > 1.95f, "taller than a player: " + (box[4] - box[1]));
        assertTrue(box[3] - box[0] > box[4] - box[1], "wider than tall");
    }

    @Test
    void quill() {
        // flying, then diving (pose is the dive, its ink stroke streaming out behind)
        check((m, g, t, p) -> CellModels.quill(m, g, t, p, 7), 500, -0.05f, 5.2f, 3.4f);
        // stooped, its nib leads low and forward
        CellMesh m = new CellMesh();
        CellModels.quill(m, false, 10, 1, 7);
        float[] box = bounds(m);
        assertTrue(box[1] < 0.5f, "the dive brings its nib down: " + box[1]);
    }

    @Test
    void inkPool() {
        check((m, g, t, p) -> CellModels.inkPool(m, t, 0.2f + 0.8f * p, 7), 200, 0f, 0.05f, 2.7f);
    }

    /** The mesh's extent: min x y z, max x y z. */
    static float[] bounds(CellMesh m) {
        float[] b = {Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE};
        for (int layer = 0; layer < CellMesh.LAYERS; layer++) {
            float[] d = m.data(layer);
            for (int v = 0; v < m.vertices(layer); v++)
                for (int k = 0; k < 3; k++) {
                    b[k] = Math.min(b[k], d[v * CellMesh.STRIDE + k]);
                    b[k + 3] = Math.max(b[k + 3], d[v * CellMesh.STRIDE + k]);
                }
        }
        return b;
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

    /** A planted foot stays put on the ground: its place in the world (body travel plus its place in the body) holds still. */
    @Test
    void plantedFeetDontSlide() {
        float[] f = new float[3];
        for (float phase : new float[] {0, 0.5f, 0.27f}) {
            float worldZ = Float.NaN;
            boolean was = false;
            for (float s = 0; s < 6; s += 0.01f) {
                CellIK.foot(f, 0, 0.6f, 0.2f, s, 0.6f, 0.55f, phase, 0.13f);
                boolean on = CellIK.planted(s, 0.6f, 0.55f, phase);
                if (on) {
                    assertEquals(0, f[1], 1e-6, "on the ground");
                    float w = s + f[2];
                    if (was) assertEquals(worldZ, w, 1e-3, "planted foot slid at " + s);
                    worldZ = w;
                } else assertTrue(f[1] >= -1e-6, "a stepping foot never sinks");
                was = on;
            }
        }
    }

    /** Walked distance wraps by Cell.STRIDE_WRAP: a whole number of every stride, so no foot jumps. */
    @Test
    void stridesDivideTheWrap() {
        for (float stride : new float[] {CellModels.SWARMER_STRIDE, CellModels.LANCER_STRIDE, CellModels.ECHO_STRIDE}) {
            float n = 120 / stride;
            assertEquals(Math.round(n), n, 1e-4, "stride " + stride);
        }
    }

    @Test
    void kneeKeepsItsBones() {
        float[] k = new float[3];
        CellIK.knee(k, 0, 0, 1.5f, 0, 0.8f, 0, 0.3f, 0.95f, 1.45f, 0, 1, 0);
        assertEquals(0.95f, (float) Math.sqrt(k[0] * k[0] + (k[1] - 1.5f) * (k[1] - 1.5f) + k[2] * k[2]), 1e-3);
        assertEquals(1.45f, (float) Math.sqrt((k[0] - 0.8f) * (k[0] - 0.8f) + k[1] * k[1] + (k[2] - 0.3f) * (k[2] - 0.3f)), 1e-3);
        assertTrue(k[1] > 0.75f, "the knee bends up, toward its pole");
    }

    @Test
    void fabrikReachesAndKeepsLengths() {
        float[] p = new float[18], len = {0.5f, 0.5f, 0.5f, 0.5f, 0.5f};
        for (int i = 0; i < 6; i++) p[i * 3] = i * 0.5f;
        CellIK.fabrik(p, 6, len, 1.2f, 0.4f, 1.1f, 10);
        assertEquals(1.2f, p[15], 0.02f);
        assertEquals(0.4f, p[16], 0.02f);
        assertEquals(1.1f, p[17], 0.02f);
        assertEquals(0, p[0], 1e-6);
        for (int i = 0; i < 5; i++) {
            float dx = p[i * 3 + 3] - p[i * 3], dy = p[i * 3 + 4] - p[i * 3 + 1], dz = p[i * 3 + 5] - p[i * 3 + 2];
            assertEquals(0.5f, (float) Math.sqrt(dx * dx + dy * dy + dz * dz), 1e-3);
        }
    }
}
