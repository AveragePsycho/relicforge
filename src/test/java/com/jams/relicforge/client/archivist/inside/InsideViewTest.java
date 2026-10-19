package com.jams.relicforge.client.archivist.inside;

import com.jams.relicforge.client.archivist.WitnessMesh;
import com.jams.relicforge.core.archivist.inside.RingPlan;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class InsideViewTest {
    /** Jams 2026-10-19: ring two showed its floor from below where its outer face had been bent down and cut away. */
    @Test
    void onlyRingOneIsBentOrCut() {
        float R = WitnessMesh.floorR(InsideView.RING) * InsideView.K;
        for (int t = 0; t < 120000; t += 15000) {
            WitnessMesh.Look l = InsideView.look(t, 0, 0);
            InsideView.Frame fr = new InsideView.Frame(l, RingPlan.meshF(RingPlan.heart(1) - 70));
            float[] p = new float[3];
            int[] inner = {0};
            WitnessMesh.build(l, (x, y, z, r, g, b, a) -> {
                fr.toLocal(x, y, z, p);
                // ring two's band comes no nearer than 62 blocks in from ring one's floor (its walls stand 48)
                if (Math.hypot(p[0], R - p[1]) > R - 60) return;
                inner[0]++;
                assertEquals(0, InsideView.drop(p, InsideView.FOG1), "ring two and in keep their true shape");
                assertFalse(InsideView.own(p[0], p[1], p[2]), "ring two and in are never cut as ground");
            });
            if (inner[0] == 0) throw new AssertionError("nothing inside ring one at t=" + t);
        }
    }

    /** Walking round, the last build is turned about ring one's axis; that must land where a fresh build would. */
    @Test
    void turningMatchesAFreshBuild() {
        double x0 = RingPlan.heart(1) - 70, dx = 10, r = WitnessMesh.floorR(InsideView.RING) * InsideView.K, phi = dx / r;
        float[][] a = points(x0), b = points(x0 + dx);
        for (int i = 0; i < a.length; i += 97) {
            double px = a[i][0], py = a[i][1] - r;
            assertEquals(b[i][0], px * Math.cos(phi) + py * Math.sin(phi), 0.05);
            assertEquals(b[i][1], -px * Math.sin(phi) + py * Math.cos(phi) + r, 0.05);
        }
    }

    static float[][] points(double x) {
        WitnessMesh.Look l = InsideView.look(1200, 0, 0);
        InsideView.Frame fr = new InsideView.Frame(l, RingPlan.meshF(x));
        java.util.List<float[]> out = new java.util.ArrayList<>();
        WitnessMesh.build(l, (px, py, pz, r, g, b, al) -> out.add(fr.toLocal(px, py, pz)));
        return out.toArray(new float[0][]);
    }
}
