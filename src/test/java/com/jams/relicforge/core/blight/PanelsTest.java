package com.jams.relicforge.core.blight;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PanelsTest {
    /** The places along a run of n like blocks starting at a0. */
    private static int[] run(int a0, int n) {
        int[] out = new int[n];
        for (int i = 0; i < n; i++) out[i] = Panels.place(a0 + i, i + 1 < n, i > 0, 3);
        return out;
    }

    @Test
    void aLoneBlockIsAlone() {
        assertEquals(Panels.ALONE, Panels.place(5, false, false, 3));
    }

    @Test
    void runsBreakIntoPanelsOnTheGrid() {
        // 0..5: two whole panels.
        assertEquals("[1, 2, 3, 1, 2, 3]", java.util.Arrays.toString(run(0, 6)));
        // 1..4: the grid cuts it after 2 (panel 0..2), then 3..4.
        assertEquals("[1, 3, 1, 3]", java.util.Arrays.toString(run(1, 4)));
        // 2..3: one block either side of a grid line, each alone.
        assertEquals("[0, 0]", java.util.Arrays.toString(run(2, 2)));
    }

    @Test
    void negativeCoordinatesUseTheSameGrid() {
        assertEquals("[1, 2, 3]", java.util.Arrays.toString(run(-3, 3)));
        // -4 ends the panel -6..-4 and -3 starts the next: in a run of two, each is alone.
        assertEquals("[0, 0]", java.util.Arrays.toString(run(-4, 2)));
        assertEquals("[1, 3, 0]", java.util.Arrays.toString(run(-5, 3)));
    }

    @Test
    void everyPanelHasBothEnds() {
        for (int a0 = -7; a0 < 7; a0++) {
            for (int n = 1; n < 10; n++) {
                int[] p = run(a0, n);
                for (int i = 0; i < n; i++) {
                    boolean startsHere = p[i] == Panels.ALONE || p[i] == Panels.FIRST;
                    boolean endsHere = p[i] == Panels.ALONE || p[i] == Panels.LAST;
                    if (i == 0) assertEquals(true, startsHere);
                    if (i == n - 1) assertEquals(true, endsHere);
                    if (i > 0) assertEquals(p[i - 1] == Panels.LAST || p[i - 1] == Panels.ALONE, startsHere);
                }
            }
        }
    }
}
