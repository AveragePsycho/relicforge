package com.jams.relicforge.core.withheld;

import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.axis.DefaultAxisPool;
import com.jams.relicforge.core.rite.RefileRite;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Withheld Index S7: folders, the wrong-way fold into Cell Zero, and the suite's entries behind its origin. */
class RefilingTest {
    @Test
    void foldersGrowByTierAndMayNotOverlap() {
        assertEquals(1, RefilingRules.half(0));
        assertEquals(2, RefilingRules.half(2));
        assertTrue(RefilingRules.overlap(new int[]{0, 0, 0}, new int[]{2, 0, 0}, 1));
        assertFalse(RefilingRules.overlap(new int[]{0, 0, 0}, new int[]{3, 0, 0}, 1));
    }

    @Test
    void theWayInIsWalkedBackwardsAsOftenAsTheWaySays() {
        assertTrue(RefilingRules.wrongWay(0.9));
        assertFalse(RefilingRules.wrongWay(-0.9));
        assertEquals(1, RefilingRules.folds(0));
        assertEquals(3, RefilingRules.folds(3));
        assertEquals(4, RefilingRules.folds(7));
    }

    @Test
    void entriesAreWithheld() {
        AxisPool pool = DefaultAxisPool.create();
        for (String id : List.of(RefileRite.DELIVERY, "misfiled", "cut_and_paste"))
            assertEquals(Suite.REFILING.origin(), pool.get(AxisType.DELIVERY, id).orElseThrow().origin(), id);
        for (String id : List.of("transposed", "wrong_room", "cross_referenced", "filed_away"))
            assertEquals(Suite.REFILING.origin(), pool.get(AxisType.PAYLOAD, id).orElseThrow().origin(), id);
        for (String id : List.of("in_triplicate", "filed_under"))
            assertEquals(Suite.REFILING.origin(), pool.get(AxisType.MOTIF, id).orElseThrow().origin(), id);
    }

    @Test
    void actionsFollowTheFolders() {
        assertEquals(RefileRite.MARK, RefileRite.actions(false, false, false).get(0).id());
        assertEquals(1, RefileRite.actions(false, false, false).size());
        assertEquals(RefileRite.MISFILE, RefileRite.actions(false, false, true).get(1).id());
        assertEquals(RefileRite.SWAP, RefileRite.actions(true, true, true).get(0).id());
        assertEquals(RefileRite.CLEAR, RefileRite.actions(true, false, true).get(1).id());
        assertTrue(Suite.BUILT.contains(Suite.REFILING));
    }

    @Test
    void containmentCountsOneCellMoreThanThereIs() {
        var plan = com.jams.relicforge.core.secret.ResearchPlan.PLAN;
        String want = Integer.toString(plan.cells.size() + 1);
        assertTrue(plan.signs.stream().anyMatch(s -> s.kind().equals("NUMBER") && s.text().equals(want)),
                "the count by Containment's door");
    }
}
