package com.jams.relicforge.core;

import com.jams.relicforge.core.dressing.FilmPattern;
import com.jams.relicforge.core.dressing.Placement;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Thread G v3: the particulate film's per-face layout (corner blending, 4 px steps, world cells, raised specks). */
class FilmPatternTest {
    @Test
    void evenFaceIsOneQuad() {
        for (int t = 0; t <= 3; t++) {
            float th = FilmPattern.threshold(t);
            List<FilmPattern.Rect> r = FilmPattern.rects(th, th, th, th);
            assertEquals(1, r.size());
            assertEquals(new FilmPattern.Rect(0, 0, 4, 4, FilmPattern.level(th)), r.get(0));
        }
        assertTrue(FilmPattern.rects(FilmPattern.NONE, FilmPattern.NONE, FilmPattern.NONE, FilmPattern.NONE).isEmpty());
    }

    @Test
    void blendedFaceCoversEachStepOnceAndThinsToTheEdge() {
        float thick = FilmPattern.threshold(3), none = FilmPattern.NONE;
        List<FilmPattern.Rect> r = FilmPattern.rects(thick, (thick + none) / 2, thick, (thick + none) / 2);
        int[][] seen = new int[4][4];
        for (FilmPattern.Rect q : r) for (int v = q.v0(); v < q.v1(); v++) for (int u = q.u0(); u < q.u1(); u++) seen[v][u]++;
        for (int[] row : seen) for (int n : row) assertTrue(n <= 1, "overlap");
        // thickest where the corners are thick, thinner across
        int left = -1, right = -1;
        for (FilmPattern.Rect q : r) {
            if (q.u0() == 0 && q.v0() == 0) left = q.level();
            if (q.u1() == 4 && q.v0() == 0) right = q.level();
        }
        assertTrue(left > right && right >= 0, left + " " + right);
        assertTrue(r.size() <= 8, "merged runs: " + r.size());
    }

    @Test
    void cornersAreTheMeanOfTheFourFacesRoundThem() {
        float a = 0.7f, n = FilmPattern.NONE;
        float[][] around = {{n, n, n}, {n, a, a}, {n, a, a}};
        float[] c = FilmPattern.corners(around);
        assertEquals((n + n + n + a) / 4, c[0], 1e-6);
        assertEquals(a, c[3], 1e-6);
    }

    @Test
    void cellsRunOnAcrossBlocksAndWrapEvery16() {
        assertArrayEquals(new int[]{5, 7}, FilmPattern.cell(Placement.DOWN, 5, 99, 7));
        assertArrayEquals(new int[]{6, 7}, FilmPattern.cell(Placement.DOWN, 6, 99, 7));
        assertArrayEquals(new int[]{15, 15}, FilmPattern.cell(Placement.UP, -1, 0, -17));
        // walls sit half a period over from the floor
        assertArrayEquals(new int[]{8, 8}, FilmPattern.cell(Placement.NORTH, 0, 0, 3));
        assertArrayEquals(new int[]{11, 9}, FilmPattern.cell(Placement.EAST, 100, 1, 3));
    }

    @Test
    void specksRiseOnlyDeepInAPatch() {
        int deep = 0;
        for (int u = 0; u < 256; u++) for (int v = 0; v < 64; v++) {
            assertEquals(0, FilmPattern.tuft(0.3f, 0.29f, u, v));
            if (FilmPattern.tuft(0.76f, 0.2f, u, v) > 0) deep++;
        }
        double share = deep / (256.0 * 64);
        assertTrue(share > 0.03 && share < 0.09, "share " + share);
    }
}
