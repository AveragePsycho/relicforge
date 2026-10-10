package com.jams.relicforge.core.blight.works;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class RenderingTest {
    @Test
    void itRisesOpensThenFilesAwayInOrder() {
        assertEquals(0, Rendering.lift(0), 1e-9);
        assertEquals(1, Rendering.lift(Rendering.LIFTED), 1e-9);
        assertEquals(0, Rendering.open(Rendering.LIFTED), 1e-9);
        assertEquals(1, Rendering.open(Rendering.OPEN), 1e-9);
        int n = 7;
        for (int k = 0; k < n; k++) {
            assertEquals(0, Rendering.gone(Rendering.OPEN, k, n), 1e-9, "all in place when open");
            assertEquals(1, Rendering.gone(Rendering.FILE_TO, k, n), 1e-9, "all gone by the end");
            if (k > 0) assertTrue(Rendering.leaves(k, n) > Rendering.leaves(k - 1, n), "one after another");
        }
        assertTrue(Rendering.FILE_TO <= Rendering.TICKS);
        assertEquals(0, Rendering.left(Rendering.OPEN, n));
        assertEquals(n, Rendering.left(Rendering.FILE_TO, n));
        assertEquals(1, Rendering.left(Rendering.leaves(0, 1), 1));
        assertTrue(Rendering.spread(10) > Rendering.spread(0));
    }
}
