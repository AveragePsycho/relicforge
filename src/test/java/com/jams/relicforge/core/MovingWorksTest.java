package com.jams.relicforge.core;

import com.jams.relicforge.core.rune.works.ModuleKind;
import com.jams.relicforge.core.rune.works.MovingRules;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** Create integration step C: which machines work while a contraption carries them, and how they pay. */
class MovingWorksTest {
    @Test
    void onlyTheBoreAndReaperWorkWhileMoving() {
        for (ModuleKind k : ModuleKind.values()) {
            assertEquals(k == ModuleKind.BORE || k == ModuleKind.REAPER, MovingRules.works(k), k.id);
        }
    }

    @Test
    void cisternsPayInTurnAndNeverPartly() {
        double[] c = {1, 3};
        assertTrue(MovingRules.pay(c, 2));
        assertArrayEquals(new double[] {0, 2}, c, 1e-9);
        assertFalse(MovingRules.pay(c, 5), "more than they hold");
        assertArrayEquals(new double[] {0, 2}, c, 1e-9, "a refused bill takes nothing");
        assertTrue(MovingRules.pay(c, 2));
        assertEquals(0, MovingRules.held(c), 1e-9);
        assertTrue(MovingRules.pay(new double[0], 0), "nothing to pay is always paid");
        assertFalse(MovingRules.pay(new double[0], 0.1), "no Cistern, no work");
    }
}
