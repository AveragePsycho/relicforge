package com.jams.relicforge.core.withheld;

import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.axis.DefaultAxisPool;
import com.jams.relicforge.core.rite.ConfiscationRite;
import com.jams.relicforge.core.withheld.ConfiscationRules.Kind;
import com.jams.relicforge.core.withheld.ConfiscationRules.Lot;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Withheld Index S2: what a take holds, the shelf, and the suite's entries behind its origin. */
class ConfiscationTest {
    @Test
    void effectsFirstThenTraitsThenGrip() {
        assertEquals(Kind.EFFECT, ConfiscationRules.pick(true, "minecraft:blaze", true));
        assertEquals(Kind.FIRE, ConfiscationRules.pick(false, "minecraft:blaze", true));
        assertEquals(Kind.FUSE, ConfiscationRules.pick(false, "minecraft:creeper", false));
        assertEquals(Kind.HELD, ConfiscationRules.pick(false, "minecraft:zombie", true));
        assertNull(ConfiscationRules.pick(false, "minecraft:zombie", false));
    }

    @Test
    void aFullShelfDropsItsOldestAndAuctionsTakeTheRest() {
        Lot a = new Lot(Kind.FIRE, "", 0, "minecraft:blaze", 100), b = new Lot(Kind.CLIMB, "", 0, "minecraft:spider", 200),
                c = new Lot(Kind.EFFECT, "minecraft:speed", 1, "minecraft:zombie", 300);
        List<Lot> shelf = ConfiscationRules.shelve(ConfiscationRules.shelve(ConfiscationRules.shelve(List.of(), a, 2), b, 2), c, 2);
        assertEquals(List.of(b, c), shelf);
        assertEquals(List.of(c), ConfiscationRules.unclaimed(shelf, 250));
        assertEquals("minecraft:slowness", ConfiscationRules.harmful("minecraft:speed"));
    }

    @Test
    void entriesAreWithheld() {
        AxisPool pool = DefaultAxisPool.create();
        for (String id : List.of(ConfiscationRite.DELIVERY, "pat_down", "claim_ticket"))
            assertEquals(Suite.CONFISCATION.origin(), pool.get(AxisType.DELIVERY, id).orElseThrow().origin(), id);
        for (String id : List.of("impound", "void_warranty", "dispossess", "out_of_service"))
            assertEquals(Suite.CONFISCATION.origin(), pool.get(AxisType.PAYLOAD, id).orElseThrow().origin(), id);
        for (String id : List.of("finders_keepers", "unattended"))
            assertEquals(Suite.CONFISCATION.origin(), pool.get(AxisType.MOTIF, id).orElseThrow().origin(), id);
    }

    @Test
    void returnsAndAmnestyComeWithRank() {
        assertEquals(1, ConfiscationRite.actions(true, true, false, false).size());
        assertEquals(ConfiscationRite.RETURN, ConfiscationRite.actions(true, true, true, false).get(1).id());
        assertEquals(ConfiscationRite.AMNESTY, ConfiscationRite.actions(false, true, true, true).get(1).id());
        assertTrue(ConfiscationRite.actions(false, false, true, true).isEmpty());
    }
}
