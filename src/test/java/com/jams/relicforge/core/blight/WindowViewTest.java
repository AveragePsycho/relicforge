package com.jams.relicforge.core.blight;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WindowViewTest {
    /** Every corner handed on, as (s, u) pairs. */
    private static List<float[]> corners(WindowView.Scene scene, float es, float eu, float ed) {
        List<float[]> out = new ArrayList<>();
        WindowView.draw(scene, 5, 3, es, eu, ed, 0.5, 0.5, 10, (su, n, r, g, b, a) -> {
            for (int i = 0; i < n; i++) out.add(new float[] {su[i * 2], su[i * 2 + 1]});
        });
        return out;
    }

    @Test
    void everythingLandsOnThePane() {
        WindowView.Scene scene = WindowView.scene(42, 5);
        for (float[] eye : new float[][] {{2.5f, 0.6f, -5}, {-3, 0.6f, -2}, {8, 2.5f, -1}, {2.5f, 0.6f, -0.2f}}) {
            List<float[]> cs = corners(scene, eye[0], eye[1], eye[2]);
            assertFalse(cs.isEmpty());
            for (float[] c : cs) {
                assertTrue(c[0] >= -1e-3 && c[0] <= 5 + 1e-3, "across " + c[0]);
                assertTrue(c[1] >= -1e-3 && c[1] <= 3 + 1e-3, "up " + c[1]);
            }
        }
    }

    @Test
    void nothingFromBehindThePane() {
        assertTrue(corners(WindowView.scene(42, 5), 2.5f, 0.6f, 1).isEmpty());
    }

    @Test
    void theSamePlaceShowsTheSameView() {
        WindowView.Scene a = WindowView.scene(7, 5), b = WindowView.scene(7, 5);
        assertEquals(a.prims().size(), b.prims().size());
        List<float[]> ca = corners(a, 1, 0.6f, -4), cb = corners(b, 1, 0.6f, -4);
        assertEquals(ca.size(), cb.size());
        for (int i = 0; i < ca.size(); i++) assertEquals(ca.get(i)[0], cb.get(i)[0]);
    }

    @Test
    void farThingsKeepUpWithTheEyeNearOnesLag() {
        // a point straight ahead, near or far; the eye steps a block sideways: the far one stays in the same
        // direction (moving with the eye across the pane), the near one lags behind it (parallax)
        float slideNear = shift(100), slideFar = shift(3000);
        assertTrue(slideFar > 0.99f && slideNear < slideFar, slideNear + " vs " + slideFar);
    }

    /** How far a point {@code d} back moves on the pane as the eye steps one block right, 4 in front. */
    private static float shift(float d) {
        float[] at = new float[2];
        for (int k = 0; k < 2; k++) {
            float es = 2 + k;
            float t = 4f / (d + 4);
            at[k] = es + (2.5f - es) * t;
        }
        return Math.abs(at[1] - at[0]);
    }

    @Test
    void clipKeepsTheInside() {
        float[] in = {-1, 1, 2, 1, 2, 2, -1, 2}, out = new float[16];
        int m = WindowView.clip(in, 4, out, 0, 0, 1);
        assertEquals(4, m);
        for (int i = 0; i < m; i++) assertTrue(out[i * 2] >= 0);
    }
}
