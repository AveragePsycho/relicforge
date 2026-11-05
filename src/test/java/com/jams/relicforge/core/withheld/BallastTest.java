package com.jams.relicforge.core.withheld;

import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.axis.DefaultAxisPool;
import com.jams.relicforge.core.rite.BallastRite;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Withheld Index S5: the trim gauge, what Heavy and Light do, and the suite's entries behind its origin. */
class BallastTest {
    @Test
    void theGaugeStaysInRange() {
        assertEquals(2, BallastRules.step(2, 1, 2));
        assertEquals(-3, BallastRules.step(-3, -1, 3));
        assertEquals(0, BallastRules.step(1, -1, 2));
    }

    @Test
    void heavyHoldsAndStompsLightFlies() {
        assertEquals(0, BallastRules.knockback(3), 1e-9);
        assertEquals(2, BallastRules.knockback(-2), 1e-9);
        assertEquals(0, BallastRules.stomp(2, 3), 1e-9);
        assertTrue(BallastRules.stomp(10, 3) > BallastRules.stomp(10, 1));
        assertEquals(0, BallastRules.stomp(10, -1), 1e-9);
        assertEquals(0.6, BallastRules.overburden(0.6, 14), 1e-9);
        assertEquals(0.3, BallastRules.bends(0.3, 20), 1e-9);
    }

    @Test
    void entriesAreWithheld() {
        AxisPool pool = DefaultAxisPool.create();
        for (String id : List.of(BallastRite.DELIVERY, "air_bubble", "depth_charge"))
            assertEquals(Suite.BALLAST.origin(), pool.get(AxisType.DELIVERY, id).orElseThrow().origin(), id);
        for (String id : List.of("sink", "buoy", "the_bends", "overburden"))
            assertEquals(Suite.BALLAST.origin(), pool.get(AxisType.PAYLOAD, id).orElseThrow().origin(), id);
        for (String id : List.of("sea_legs", "fathoms"))
            assertEquals(Suite.BALLAST.origin(), pool.get(AxisType.MOTIF, id).orElseThrow().origin(), id);
    }

    @Test
    void foesAreTrimmedWhenAimedAtAndCrushWaitsForFullHeavy() {
        assertEquals(List.of(BallastRite.SINK, BallastRite.BUOY), BallastRite.actions(true, true).stream().map(a -> a.id()).toList());
        assertEquals(BallastRite.FLOOD, BallastRite.actions(false, false).get(0).id());
        assertEquals(BallastRite.CRUSH, BallastRite.actions(false, true).get(0).id());
    }
}
