package com.jams.relicforge.core.withheld;

import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.axis.DefaultAxisPool;
import com.jams.relicforge.core.rite.AblativeRite;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Withheld Index S6: plates by tier, what a plate takes, stock from kills, and the suite's entries behind its origin. */
class AblativeTest {
    @Test
    void platesByTierAndStock() {
        assertEquals(2, AblativeRules.plates(0, false));
        assertEquals(3, AblativeRules.plates(0, true));
        assertEquals(6, AblativeRules.plates(2, false));
        assertEquals(4, AblativeRules.stockCap(2));
    }

    @Test
    void aPlateTakesMostOfTheHit() {
        assertEquals(3, AblativeRules.through(10), 1e-9);
        assertEquals(0, AblativeRules.stripped(0, false));
        assertEquals(1, AblativeRules.stripped(4, false));
        assertEquals(2, AblativeRules.stripped(12, false));
        assertEquals(2, AblativeRules.stripped(0, true));
    }

    @Test
    void entriesAreWithheld() {
        AxisPool pool = DefaultAxisPool.create();
        for (String id : List.of(AblativeRite.DELIVERY, "spall", "rivet_gun"))
            assertEquals(Suite.ABLATIVE.origin(), pool.get(AxisType.DELIVERY, id).orElseThrow().origin(), id);
        for (String id : List.of("riveted", "stripped", "scrap"))
            assertEquals(Suite.ABLATIVE.origin(), pool.get(AxisType.PAYLOAD, id).orElseThrow().origin(), id);
        for (String id : List.of("strip_for_parts", "last_plate"))
            assertEquals(Suite.ABLATIVE.origin(), pool.get(AxisType.MOTIF, id).orElseThrow().origin(), id);
    }

    @Test
    void actionsFollowThePlates() {
        assertEquals(AblativeRite.BOLT, AblativeRite.actions(true, false, false).get(0).id());
        assertTrue(AblativeRite.actions(false, true, false).stream().anyMatch(a -> a.id().equals(AblativeRite.SHED)));
        assertEquals(AblativeRite.FULL, AblativeRite.actions(false, true, true).get(0).id());
    }

    @Test
    void theLineIsCloseToTheLanding() {
        assertTrue(Suite.BUILT.contains(Suite.ABLATIVE));
        assertTrue(Suite.ABLATIVE.farthest <= 2, "the way line stays inside a Breach region");
    }
}
