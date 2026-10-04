package com.jams.relicforge.core;

import com.jams.relicforge.core.ui.TooltipWindow;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** Scrolling tooltips: every body line is reachable, nothing is shown twice, and the height never changes. */
class TooltipWindowTest {
    private static int rows(TooltipWindow w) {
        return 1 + w.shown() + (w.above() > 0 ? 1 : 0) + (w.below() > 0 ? 1 : 0);
    }

    @Test
    void shortTooltipsDontScroll() {
        TooltipWindow w = TooltipWindow.of(9, 10, 5);
        assertFalse(w.scrolls());
        assertEquals(0, w.first());
        assertEquals(9, w.shown());
    }

    @Test
    void everyOffsetFillsTheSameRowsAndAccountsForEveryLine() {
        for (int rows = 1; rows <= 30; rows++) {
            for (int body = Math.max(rows, TooltipWindow.MIN_ROWS); body <= 80; body++) {
                int max = TooltipWindow.maxOffset(body, rows);
                boolean[] seen = new boolean[body];
                for (int off = -3; off <= max + 3; off++) {
                    TooltipWindow w = TooltipWindow.of(body, rows, off);
                    assertTrue(w.scrolls());
                    assertTrue(w.shown() >= 1, "at least one body line");
                    assertEquals(Math.max(rows, TooltipWindow.MIN_ROWS), rows(w), "height stays put: " + body + "/" + rows + "@" + off);
                    assertEquals(body, w.above() + w.shown() + w.below(), "lines add up");
                    assertEquals(w.first(), w.above());
                    for (int i = w.first(); i < w.first() + w.shown(); i++) seen[i] = true;
                }
                for (int i = 0; i < body; i++) assertTrue(seen[i], "line " + i + " reachable");
                TooltipWindow end = TooltipWindow.of(body, rows, max);
                assertEquals(0, end.below(), "the last offset shows the last line");
                assertEquals(0, TooltipWindow.of(body, rows, 0).above());
            }
        }
    }
}
