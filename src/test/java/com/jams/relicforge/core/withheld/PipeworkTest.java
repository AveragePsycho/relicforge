package com.jams.relicforge.core.withheld;

import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.axis.DefaultAxisPool;
import com.jams.relicforge.core.rite.PipeworkRite;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Withheld Index S3: a run's joints and outlets, its pressure, and the suite's entries behind its origin. */
class PipeworkTest {
    @Test
    void runsGrowWithRankAndTeesComeAtFabled() {
        assertEquals(6, PipeworkRules.joints(0, false));
        assertEquals(22, PipeworkRules.joints(2, true));
        assertEquals(1, PipeworkRules.outlets(0, 6));
        assertTrue(PipeworkRules.outlet(5, 6, false));
        assertFalse(PipeworkRules.outlet(4, 6, false));
        assertTrue(PipeworkRules.outlet(4, 6, true));
        assertFalse(PipeworkRules.outlet(0, 1, true));
    }

    @Test
    void cappedRunsBuildPressureFasterOnATappedMain() {
        assertEquals(1, PipeworkRules.pressure(0, 2, false), 1e-9);
        assertEquals(2, PipeworkRules.pressure(200, 2, false), 1e-9);
        assertEquals(2, PipeworkRules.pressure(10_000, 2, false), 1e-9);
        assertEquals(3, PipeworkRules.pressure(50, PipeworkRules.maxPressure(true), true), 1e-9);
        assertTrue(PipeworkRules.pressure(50, 2, false) < PipeworkRules.pressure(50, 3, true));
    }

    @Test
    void entriesAreWithheld() {
        AxisPool pool = DefaultAxisPool.create();
        for (String id : List.of(PipeworkRite.DELIVERY, "pneumatic", "laid_line"))
            assertEquals(Suite.PIPEWORK.origin(), pool.get(AxisType.DELIVERY, id).orElseThrow().origin(), id);
        for (String id : List.of("live_steam", "backflow", "pressure_drop", "lockout_tagout"))
            assertEquals(Suite.PIPEWORK.origin(), pool.get(AxisType.PAYLOAD, id).orElseThrow().origin(), id);
        for (String id : List.of("water_hammer", "bleed_valve"))
            assertEquals(Suite.PIPEWORK.origin(), pool.get(AxisType.MOTIF, id).orElseThrow().origin(), id);
    }

    @Test
    void feedingNeedsALaidRunAndTheInlet() {
        assertEquals(PipeworkRite.LAY, PipeworkRite.actions(false, true, false).get(0).id());
        assertEquals(PipeworkRite.FEED, PipeworkRite.actions(true, true, true).get(0).id());
        assertEquals(PipeworkRite.VALVE, PipeworkRite.actions(false, false, true).get(0).id());
        assertTrue(PipeworkRite.actions(false, false, false).isEmpty());
    }
}
