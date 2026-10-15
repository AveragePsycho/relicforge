package com.jams.relicforge.core;

import com.jams.relicforge.core.drop.ChunkBudget;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ChunkBudgetTest {
    @Test
    void spendingEmptiesAndNeverGoesNegative() {
        double b = 8;
        for (int i = 0; i < 10; i++) b = ChunkBudget.spend(b, ChunkBudget.BEARER_KILL);
        assertEquals(0, b);
        assertEquals(0, ChunkBudget.share(b, 8));
    }

    @Test
    void regrowsSlowlyUpToSize() {
        double perTick = ChunkBudget.perTick(10); // a point every ten minutes
        assertEquals(1, ChunkBudget.regrown(0, 12000, 8, perTick), 1e-9);
        assertEquals(0.5, ChunkBudget.regrown(0, 6000, 8, perTick), 1e-9);
        assertEquals(8, ChunkBudget.regrown(3, 10_000_000, 8, perTick), 1e-9);
        assertEquals(3, ChunkBudget.regrown(3, 0, 8, perTick), 1e-9);
    }

    @Test
    void shareScalesOdds() {
        assertEquals(1, ChunkBudget.share(8, 8));
        assertEquals(0.5, ChunkBudget.share(4, 8));
        assertEquals(1, ChunkBudget.share(0, 0)); // a zero-size budget means no limit
    }

    @Test
    void zeroMinutesRegrowsAtOnce() {
        assertEquals(8, ChunkBudget.regrown(0, 1, 8, ChunkBudget.perTick(0)));
    }
}
