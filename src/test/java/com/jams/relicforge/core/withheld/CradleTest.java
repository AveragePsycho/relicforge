package com.jams.relicforge.core.withheld;

import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.axis.DefaultAxisPool;
import com.jams.relicforge.core.rite.CradleRite;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Withheld Index S4: strands by rank, figures found among them, and the suite's entries behind its origin. */
class CradleTest {
    @Test
    void strandsGrowWithRankAndStayAtMythic() {
        assertEquals(2, CradleRules.strands(0, false));
        assertEquals(7, CradleRules.strands(1, true));
        assertEquals(600, CradleRules.life(1));
        assertEquals(-1, CradleRules.life(2));
    }

    @Test
    void aLoopOfThreeIsAFigureAndALineIsNot() {
        assertTrue(CradleRules.figures(List.of(new int[]{0, 1}, new int[]{1, 2})).isEmpty());
        List<List<Integer>> tri = CradleRules.figures(List.of(new int[]{0, 1}, new int[]{1, 2}, new int[]{2, 0}));
        assertEquals(1, tri.size());
        assertEquals(3, tri.get(0).size());
        assertEquals(2, CradleRules.figures(List.of(new int[]{0, 1}, new int[]{1, 2}, new int[]{2, 0},
                new int[]{3, 4}, new int[]{4, 5}, new int[]{5, 6}, new int[]{6, 3})).size());
    }

    @Test
    void insideASquareFromAbove() {
        double[] xs = {0, 10, 10, 0}, zs = {0, 0, 10, 10};
        assertTrue(CradleRules.inside(5, 5, xs, zs));
        assertFalse(CradleRules.inside(12, 5, xs, zs));
        assertEquals(0.5, CradleRules.along(new double[]{0, 0, 0}, new double[]{10, 0, 0}, new double[]{5, 3, 0}), 1e-9);
        assertEquals(0.2, CradleRules.drawn(0.4, 12), 1e-9);
    }

    @Test
    void entriesAreWithheld() {
        AxisPool pool = DefaultAxisPool.create();
        for (String id : List.of(CradleRite.DELIVERY, "guy_line", "strand_shot"))
            assertEquals(Suite.CRADLE.origin(), pool.get(AxisType.DELIVERY, id).orElseThrow().origin(), id);
        for (String id : List.of("thrum", "tension", "unravel", "tied_off"))
            assertEquals(Suite.CRADLE.origin(), pool.get(AxisType.PAYLOAD, id).orElseThrow().origin(), id);
        for (String id : List.of("drawn_string", "resonant_span"))
            assertEquals(Suite.CRADLE.origin(), pool.get(AxisType.MOTIF, id).orElseThrow().origin(), id);
    }

    @Test
    void plucksAndCutsNeedAStrand() {
        assertEquals(CradleRite.TIE, CradleRite.actions(false, true).get(0).id());
        assertEquals(List.of(CradleRite.PLUCK, CradleRite.CUT), CradleRite.actions(true, true).stream().map(a -> a.id()).toList());
        assertTrue(CradleRite.actions(false, false).isEmpty());
    }
}
