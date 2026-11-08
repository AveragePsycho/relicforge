package com.jams.relicforge.core;

import com.jams.relicforge.core.workshop.PourRun;
import com.jams.relicforge.core.workshop.PourRun.Cell;
import com.jams.relicforge.core.workshop.PourRun.P;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** rf770: metal leaves the kiln only by a faucet, runs level or down the channels, and drops through spouts. */
class PourRunTest {
    private final Map<P, Cell> world = new HashMap<>();

    private PourRun.Result run(P... faucets) {
        for (P f : faucets) world.put(f, Cell.FAUCET);
        return PourRun.from(List.of(faucets), p -> world.getOrDefault(p, Cell.OTHER));
    }

    @Test
    void aFaucetFillsTheTableUnderIt() {
        world.put(new P(0, 0, 0), Cell.TABLE);
        assertEquals(List.of(new P(0, 0, 0)), run(new P(0, 1, 0)).tables());
    }

    @Test
    void noFaucetNoPour() {
        world.put(new P(0, 0, 0), Cell.TABLE);
        world.put(new P(1, 0, 0), Cell.CHANNEL);
        assertTrue(run().tables().isEmpty());
    }

    @Test
    void channelsRunLevelOrDownAndSpoutsDrop() {
        // faucet at y 3 over a channel at y 2, running east, a step down to y 1, then a spout under the last one.
        world.put(new P(0, 2, 0), Cell.CHANNEL);
        world.put(new P(1, 2, 0), Cell.CHANNEL);
        world.put(new P(2, 1, 0), Cell.CHANNEL);
        world.put(new P(3, 1, 0), Cell.CHANNEL);
        world.put(new P(3, 0, 0), Cell.SPOUT);
        world.put(new P(3, -1, 0), Cell.TABLE);
        world.put(new P(1, 1, 1), Cell.TABLE); // beside the run, a block lower: the metal runs off the open end into it
        world.put(new P(0, 2, 1), Cell.TABLE); // level with the run: the metal would have to climb its rim
        world.put(new P(5, 3, 0), Cell.TABLE); // nowhere near: metal doesn't climb
        world.put(new P(4, 2, 0), Cell.CHANNEL);
        world.put(new P(5, 2, 0), Cell.CHANNEL);
        PourRun.Result r = run(new P(0, 3, 0));
        assertEquals(List.of(new P(1, 1, 1), new P(3, -1, 0)), r.tables());
        assertTrue(r.cells().contains(new P(3, 0, 0)));
        assertTrue(!r.cells().contains(new P(4, 2, 0)), "a channel a step up isn't reached");
    }
}
