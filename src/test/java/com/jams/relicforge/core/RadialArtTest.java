package com.jams.relicforge.core;

import com.jams.relicforge.core.ui.RadialArt;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** The radial menu's ring: pointing at a wedge picks that wedge, and the ring and plaque fit the window. */
class RadialArtTest {
    @Test
    void pointingAtAWedgePicksIt() {
        RadialArt.Layout l = RadialArt.layout(427, 240);
        for (int i = 0; i < 10; i++) {
            int[] p = RadialArt.at(l, i, 10, l.iconRadius());
            assertEquals(i, RadialArt.slotAt(l, 10, p[0], p[1]), "slot " + i);
            int[] far = RadialArt.at(l, i, 10, l.rOut() * 3);
            assertEquals(i, RadialArt.slotAt(l, 10, far[0], far[1]), "a flick past slot " + i);
        }
        assertEquals(-1, RadialArt.slotAt(l, 10, l.cx(), l.cy()));
    }

    @Test
    void slotOneIsAtTheTopAndTheRingRunsClockwise() {
        RadialArt.Layout l = RadialArt.layout(640, 360);
        int[] top = RadialArt.at(l, 0, 10, 50), right = RadialArt.at(l, 2, 10, 50);
        assertEquals(l.cx(), top[0]);
        assertTrue(top[1] < l.cy());
        assertTrue(right[0] > l.cx());
    }

    @Test
    void ringAndPlaqueFitAboveTheHotbar() {
        for (int[] size : new int[][] {{320, 240}, {427, 240}, {480, 270}, {640, 360}, {960, 540}}) {
            RadialArt.Layout l = RadialArt.layout(size[0], size[1]);
            assertTrue(l.cy() - l.rOut() - RadialArt.PUSH - RadialArt.NUMBERS >= 0, "top at " + size[0] + "x" + size[1]);
            assertTrue(l.plaqueY() + RadialArt.PLAQUE_H <= size[1] - RadialArt.HOTBAR + 2, "plaque at " + size[0] + "x" + size[1]);
            assertTrue(l.cx() + l.rOut() + RadialArt.PUSH + RadialArt.NUMBERS <= size[0]);
        }
    }

    @Test
    void wedgesDontOverlap() {
        RadialArt.Layout l = RadialArt.layout(427, 240);
        List<int[]> filled = new ArrayList<>();
        RadialArt.Slot[] slots = new RadialArt.Slot[10];
        java.util.Arrays.fill(slots, RadialArt.Slot.EMPTY);
        boolean[][] seen = new boolean[427][240];
        // Only the wedge bodies (alpha 0xC0 for empty slots) are checked for double cover.
        RadialArt.draw((x0, y0, x1, y1, argb) -> {
            if (argb != 0xC0161009) return;
            for (int x = x0; x < x1; x++) {
                assertFalse(seen[x][y0], "pixel " + x + "," + y0 + " covered twice");
                seen[x][y0] = true;
            }
            filled.add(new int[] {x0, y0});
        }, l, slots, -1, new float[10]);
        assertFalse(filled.isEmpty());
    }
}
