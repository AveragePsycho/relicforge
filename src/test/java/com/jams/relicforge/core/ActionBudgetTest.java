package com.jams.relicforge.core;

import com.jams.relicforge.core.ui.panel.ActionBudget;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** Panel actions are rate-limited per player (rf389): a burst fits, a flood is dropped, the budget refills. */
class ActionBudgetTest {
    @Test
    void aBurstFitsAndAFloodIsDropped() {
        ActionBudget b = new ActionBudget();
        for (int i = 0; i < ActionBudget.BURST; i++) assertTrue(b.spend(100), "action " + i);
        assertFalse(b.spend(100));
        assertFalse(b.spend(100));
    }

    @Test
    void theBudgetRefillsOverTime() {
        ActionBudget b = new ActionBudget();
        for (int i = 0; i < ActionBudget.BURST; i++) b.spend(0);
        assertFalse(b.spend(0));
        assertTrue(b.spend(2)); // two ticks at 10 a second is one action
        assertFalse(b.spend(2));
        assertTrue(b.spend(1000));
        int spent = 1;
        while (b.spend(1000)) spent++;
        assertEquals(ActionBudget.BURST, spent, "refills to a full burst, no more");
    }

    @Test
    void aSteadyDragKeepsUp() {
        ActionBudget b = new ActionBudget();
        for (long t = 0; t < 2000; t += 2) assertTrue(b.spend(t), "tick " + t); // one action every other tick, forever
    }
}
