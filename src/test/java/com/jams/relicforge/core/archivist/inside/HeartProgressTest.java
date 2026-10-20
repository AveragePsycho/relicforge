package com.jams.relicforge.core.archivist.inside;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** The Heart's fight as rules: ledges fill and spill, the Root breaks two ways, the last stand drains, progress climbs. */
class HeartProgressTest {
    @Test
    void ledgesFillByPouringAndOnlyWhileFighting() {
        HeartProgress h = new HeartProgress();
        assertEquals(0, h.pour(0, 1), "nothing to pour into before the fight begins");
        h.enter(HeartProgress.ROOT, 0);
        int pours = 0;
        while (!h.full(0) && pours < 100) {
            h.pour(0, InsideRules.POUR);
            pours++;
        }
        assertEquals(4, pours, "four pours fill a ledge");
        assertEquals(3, h.ledgeLevel(0));
        assertEquals(0, h.pour(0, InsideRules.POUR), "a full ledge takes no more");
        h.spill(0);
        assertEquals(2, h.ledgeLevel(0));
        h.fire(0);
        assertEquals(0, h.ledgeLevel(0));
    }

    @Test
    void theRootBreaksByCrackingOrCutting() {
        HeartProgress h = new HeartProgress();
        h.enter(HeartProgress.ROOT, 0);
        assertFalse(h.rootBroken(1));
        h.cracks = HeartProgress.cageNeeds(1);
        assertTrue(h.rootBroken(1));
        assertFalse(h.rootBroken(5), "more people, more lances");
        h.cracks = 0;
        h.cutMask = (1 << HeartProgress.RIBS) - 1;
        assertTrue(h.rootBroken(5));
    }

    @Test
    void lastStandLedgesDrainOthersHold() {
        HeartProgress h = new HeartProgress();
        h.enter(HeartProgress.FALLEN, 0);
        java.util.Arrays.fill(h.ledge, 1);
        for (int t = 0; t < 100; t++) h.tick();
        assertTrue(h.allFull(), "ledges hold outside the last stand");
        h.enter(HeartProgress.LAST, 0);
        h.tick();
        assertFalse(h.allFull());
        for (int t = 0; t < HeartProgress.LAST_DRAIN; t++) h.tick();
        assertEquals(0, h.fullCount());
        assertEquals(0, h.ledgeLevel(3));
    }

    @Test
    void progressClimbsThroughTheForms() {
        HeartProgress h = new HeartProgress();
        float last = h.progress(1, 1);
        assertEquals(0, last);
        h.enter(HeartProgress.ROOT, 0);
        h.cracks = 2;
        float root = h.progress(1, 1);
        assertTrue(root > last && root <= 0.33f);
        h.enter(HeartProgress.FALLEN, 0);
        float fallen = h.progress(1, 0.5f);
        assertTrue(fallen > 0.33f && fallen < 0.9f);
        assertEquals(0.9f, h.progress(1, HeartProgress.RECALL_AT), 1e-4);
        h.enter(HeartProgress.LAST, 0);
        assertTrue(h.progress(1, 0.1f) >= 0.9f);
        h.enter(HeartProgress.WON, 0);
        assertEquals(1, h.progress(1, 0));
    }

    @Test
    void theChamberShowsTheFight() {
        HeartProgress h = new HeartProgress();
        assertTrue(h.view().caged());
        h.enter(HeartProgress.FALLEN, 0);
        assertFalse(h.view().caged());
        h.ledge[2] = 1;
        assertEquals(3, h.view().ledge(2));
        HeartProgress c = h.copy();
        h.ledge[2] = 0;
        assertEquals(3, c.view().ledge(2), "a copy keeps its own ledges");
    }

    @Test
    void healthScalesWithPeopleAndAnchors() {
        assertTrue(HeartProgress.fallenHealth(3, 0) > HeartProgress.fallenHealth(1, 0));
        assertTrue(HeartProgress.fallenHealth(1, 4) > HeartProgress.fallenHealth(1, 0));
        assertTrue(HeartProgress.bloom(2) > HeartProgress.bloom(1));
    }
}
