package com.jams.relicforge.client.archivist.inside.cells;

import org.junit.jupiter.api.Test;

import static com.jams.relicforge.client.archivist.inside.cells.CellModelsTest.bounds;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The Heart's forms (HeartModels): whole quads, no NaNs, within their quad budgets and bounds, and their poses doing what they say. */
class HeartModelsTest {
    interface Build {
        void build(CellMesh m, float t, float pose);
    }

    /** Builds the form over a spread of times and poses; checks each frame, as CellModelsTest checks the cells. */
    static void check(Build b, int maxQuads, float minY, float maxY, float maxReach) {
        CellMesh m = new CellMesh();
        for (float t = 0; t < 400; t += 37.3f) {
            for (float pose = 0; pose <= 1; pose += 0.25f) {
                m.clear();
                b.build(m, t, pose);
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

    static int quads(CellMesh m) {
        return (m.vertices(0) + m.vertices(1) + m.vertices(2)) / 4;
    }

    @Test
    void heart() {
        // beating; it hangs over y 0 from its vessels, about 2.5 across
        check((m, t, p) -> HeartModels.heart(m, t, p, 7), 500, 0f, 7.0f, 2.1f);
    }

    @Test
    void tendril() {
        // from the vault's cage to the floor, and a short one; slammed and blooming as the pose goes
        float[] base = {0, 90, 0}, tip = {50, 0, 10};
        check((m, t, p) -> HeartModels.tendril(m, t, base, tip, p, p, 7), 800, -0.3f, 92.5f, 54f);
        float[] b2 = {-1.5f, 8.5f, 1.2f}, t2 = {2.8f, 0, -1.5f};
        check((m, t, p) -> HeartModels.tendril(m, t, b2, t2, p, p, 7), 800, -0.1f, 9.2f, 3.9f);
        check((m, t, p) -> HeartModels.tendril(m, t, b2, b2, 0, 0, 7), 800, 0f, 12f, 8f);
    }

    @Test
    void tendrilReachesItsTipAndBlooms() {
        CellMesh m = new CellMesh();
        float[] base = {0, 90, 0}, tip = {50, 0, 10};
        HeartModels.tendril(m, 100, base, tip, 1, 0, 7);
        int glowShut = m.vertices(CellMesh.GLOW);
        float[] j = m.joints;
        int e = (HeartModels.TENDRIL_JOINTS - 1) * 3;
        assertEquals(50, j[e], 0.5f, "its blade where it was sent");
        assertEquals(10, j[e + 2], 0.5f);
        assertTrue(j[e + 1] >= 0 && j[e + 1] < 1.5f, "lying on the ground, not in it: " + j[e + 1]);
        m.clear();
        HeartModels.tendril(m, 100, base, tip, 1, 1, 7);
        assertTrue(m.vertices(CellMesh.GLOW) > glowShut, "its bloom opens lit");
    }

    @Test
    void fallen() {
        // walking and charging, shedding as the pose goes; then grabbing with its eye open
        check((m, t, p) -> HeartModels.fallen(m, t, t * 0.1f, p, 0, p, p, 7), 1000, -0.05f, 6.1f, 4.4f);
        check((m, t, p) -> HeartModels.fallen(m, t, 0, 0, p, 1, p, 7), 1000, -0.05f, 6.1f, 4.5f);
    }

    @Test
    void fallenStandsAboutThreePlayersTall() {
        CellMesh m = new CellMesh();
        HeartModels.fallen(m, 10, 0, 0, 0, 0, 0, 7);
        float[] box = bounds(m);
        assertTrue(box[4] - box[1] > 5.2f && box[4] - box[1] < 6.2f, "about 5.5 tall: " + (box[4] - box[1]));
    }

    @Test
    void fallenShedsItsPlate() {
        CellMesh m = new CellMesh();
        HeartModels.fallen(m, 10, 0, 0, 0, 0, 0, 7);
        int whole = quads(m);
        m.clear();
        HeartModels.fallen(m, 10, 0, 0, 0, 0, 1, 7);
        assertTrue(quads(m) < whole - 60, "plate gone: " + quads(m) + " of " + whole);
    }

    @Test
    void fallenGrabsAtItsGrip() {
        // grabbing, something of its hand closes within reach of where it holds someone
        CellMesh m = new CellMesh();
        HeartModels.fallen(m, 10, 0, 0, 1, 1, 0, 7);
        float best = Float.MAX_VALUE;
        float[] d = m.data(CellMesh.TISSUE);
        for (int v = 0; v < m.vertices(CellMesh.TISSUE); v++) {
            int o = v * CellMesh.STRIDE;
            float dx = d[o] - HeartModels.GRIP_X, dy = d[o + 1] - HeartModels.GRIP_Y, dz = d[o + 2] - HeartModels.GRIP_Z;
            best = Math.min(best, (float) Math.sqrt(dx * dx + dy * dy + dz * dz));
        }
        assertTrue(best < 0.8f, "its hand at the grip: " + best);
    }

    @Test
    void lastStand() {
        check((m, t, p) -> HeartModels.lastStand(m, t, p, 7), 1500, -0.05f, 10.2f, 9.6f);
        // burst out, the root climbs well over the Fallen
        CellMesh m = new CellMesh();
        HeartModels.lastStand(m, 10, 1, 7);
        assertTrue(bounds(m)[4] > 8, "the root up out of its back");
    }

    @Test
    void reusesItsArrays() {
        CellMesh m = new CellMesh();
        HeartModels.lastStand(m, 0, 1, 3);
        float[] a = m.data(CellMesh.TISSUE);
        for (int i = 0; i < 30; i++) {
            m.clear();
            HeartModels.lastStand(m, i * 3, 1, 3);
        }
        assertTrue(a == m.data(CellMesh.TISSUE));
    }

    @Test
    void fallenStrideDividesTheWrap() {
        float n = 120 / HeartModels.FALLEN_STRIDE;
        assertEquals(Math.round(n), n, 1e-4);
    }
}
