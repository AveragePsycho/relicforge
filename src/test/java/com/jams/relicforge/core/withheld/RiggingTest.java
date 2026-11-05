package com.jams.relicforge.core.withheld;

import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.axis.DefaultAxisPool;
import com.jams.relicforge.core.cast.CastBindings;
import com.jams.relicforge.core.rite.RiggingRite;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Withheld Index S1: the counterweight rule, the sandbag's drop, and the suite's entries behind its origin. */
class RiggingTest {
    @Test
    void heavierLoadsTakeYouUp() {
        double player = RiggingRules.weight(0.6, 1.8, 20), skeleton = RiggingRules.weight(0.6, 1.99, 20), golem = RiggingRules.weight(1.4, 2.7, 100);
        assertTrue(RiggingRules.loadRises(player, skeleton, 0));
        assertFalse(RiggingRules.loadRises(player, golem, 0));
        assertFalse(RiggingRules.loadRises(player, golem, 5), "five sandbags aren't an iron golem");
        assertTrue(RiggingRules.sink(player, skeleton, 2) < RiggingRules.sink(player, skeleton, 0), "sandbags hold you down");
    }

    @Test
    void higherDropsHitHarder() {
        assertEquals(1, RiggingRules.sandbagPower(0), 1e-9);
        assertEquals(2, RiggingRules.sandbagPower(RiggingRules.LOFT), 1e-9);
        assertEquals(2, RiggingRules.sandbagPower(100), 1e-9);
        assertTrue(RiggingRules.fallTicks(24) > RiggingRules.fallTicks(4));
    }

    @Test
    void entriesAreWithheld() {
        AxisPool pool = DefaultAxisPool.create();
        for (String id : List.of("rigging", "flyline", "sandbag"))
            assertEquals(Suite.RIGGING.origin(), pool.get(AxisType.DELIVERY, id).orElseThrow().origin(), id);
        for (String id : List.of("hoist", "tangle", "flown_out", "dead_weight"))
            assertEquals(Suite.RIGGING.origin(), pool.get(AxisType.PAYLOAD, id).orElseThrow().origin(), id);
        for (String id : List.of("counterweight", "from_the_grid"))
            assertEquals(Suite.RIGGING.origin(), pool.get(AxisType.MOTIF, id).orElseThrow().origin(), id);
        assertTrue(Suite.BUILT.contains(Suite.RIGGING));
    }

    @Test
    void sneakCastLetsGoOrLiftsTheSet() {
        assertEquals(RiggingRite.HOIST, RiggingRite.actions(true, false, false).get(0).id());
        assertEquals(RiggingRite.SANDBAG, RiggingRite.actions(false, false, false).get(0).id());
        assertEquals(RiggingRite.LET_GO, RiggingRite.actions(false, true, true).get(1).id());
        assertEquals(RiggingRite.FLOWN_SET, RiggingRite.actions(false, false, true).get(1).id());
        assertEquals(CastBindings.Input.SNEAK_CAST, RiggingRite.actions(false, true, false).get(1).wants().get(0));
    }
}
