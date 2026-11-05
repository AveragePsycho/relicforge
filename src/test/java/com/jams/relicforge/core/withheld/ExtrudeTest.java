package com.jams.relicforge.core.withheld;

import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.axis.DefaultAxisPool;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Withheld Index S8: walls that punch, the drawer's floor from its lead, and the suite's entries behind its origin. */
class ExtrudeTest {
    @Test
    void moreWallsHitHarderAndTheOpenNotAtAll() {
        assertEquals(0, ExtrudeRules.punch(0), 1e-9);
        assertTrue(ExtrudeRules.punch(4) > ExtrudeRules.punch(1));
        assertEquals(ExtrudeRules.punch(6), ExtrudeRules.punch(12), 1e-9);
        assertEquals(0, ExtrudeRules.closeQuarters(0.5, 0), 1e-9);
        assertEquals(0.5, ExtrudeRules.closeQuarters(0.5, 300), 1e-9);
        assertEquals(0.6, ExtrudeRules.paper(0.6, 20), 1e-9);
    }

    @Test
    void theDrawerIsOnTheRedactedFloorTheLeadNamesNeverABossFloor() {
        assertEquals(31, ExtrudeRules.depth(0));
        assertEquals(33, ExtrudeRules.depth(3));
        assertEquals(36, ExtrudeRules.depth(5));
        for (int d = 0; d < 8; d++) {
            assertTrue(ExtrudeRules.depth(d) >= ExtrudeRules.REDACTED);
            assertTrue(ExtrudeRules.depth(d) % ExtrudeRules.BOSS_EVERY != 0);
        }
    }

    @Test
    void entriesAreWithheld() {
        AxisPool pool = DefaultAxisPool.create();
        for (String id : List.of("extrude", "drawer"))
            assertEquals(Suite.EXTRUDE.origin(), pool.get(AxisType.DELIVERY, id).orElseThrow().origin(), id);
        for (String id : List.of("wall_flat", "cornered", "paper_cuts"))
            assertEquals(Suite.EXTRUDE.origin(), pool.get(AxisType.PAYLOAD, id).orElseThrow().origin(), id);
        for (String id : List.of("close_quarters", "unfiled"))
            assertEquals(Suite.EXTRUDE.origin(), pool.get(AxisType.MOTIF, id).orElseThrow().origin(), id);
        assertEquals(java.util.EnumSet.allOf(Suite.class), Suite.BUILT);
    }
}
