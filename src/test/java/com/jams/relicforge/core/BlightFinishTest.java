package com.jams.relicforge.core;

import com.jams.relicforge.core.blight.CruciblePlan;
import com.jams.relicforge.core.blight.Finish;
import com.jams.relicforge.core.blight.SpirePlan;
import com.jams.relicforge.core.blight.ThronePlan;
import org.junit.jupiter.api.Test;

import java.util.EnumMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** rf205: the Throne, Crucible and Spire built in the Works' block set (what each solid block is made of). */
class BlightFinishTest {
    @Test
    void aThronesFloorIsPlatedAndItsWallsCarryAGlyphBand() {
        ThronePlan.Plan p = ThronePlan.plan(20);
        // Straight out from the middle to the east wall.
        int x = p.cx() + p.radius() + 1, z = p.cz();
        assertEquals(ThronePlan.Block.SHELL, p.block(x, 2, z));
        assertEquals(Finish.GLYPH, p.finish(x, 2, z));
        assertEquals(Finish.PLATE, p.finish(x, 5, z));
        assertEquals(Finish.CHITIN, p.finish(x + 1, 5, z), "the wall's back, unseen");
        int fx = p.cx() + 3, fz = p.cz() + 1;
        if (p.block(fx, -1, fz) == ThronePlan.Block.SHELL) assertEquals(Finish.PLATE, p.finish(fx, -1, fz));
        assertEquals(Finish.CHITIN, p.finish(fx, -2, fz));
        assertEquals(Finish.CHITIN, p.finish(p.cx(), p.height(), p.cz()), "the ceiling stays quiet");
    }

    @Test
    void everyVisibleKindAppearsInAThroneAndACrucible() {
        ThronePlan.Plan t = ThronePlan.plan(20);
        Map<Finish, Integer> seen = new EnumMap<>(Finish.class);
        int r = t.radius() + ThronePlan.WALL;
        for (int x = t.cx() - r; x <= t.cx() + r; x += 1)
            for (int z = t.cz() - r; z <= t.cz() + r; z += 1)
                for (int y = -ThronePlan.WALL; y < t.height() + ThronePlan.WALL; y += 1)
                    if (t.block(x, y, z) == ThronePlan.Block.SHELL) seen.merge(t.finish(x, y, z), 1, Integer::sum);
        for (Finish f : new Finish[]{Finish.CHITIN, Finish.PLATE, Finish.PILLAR, Finish.GLYPH, Finish.TRUSS})
            assertTrue(seen.getOrDefault(f, 0) > 0, "the Throne has " + f);

        CruciblePlan.Plan c = CruciblePlan.plan(20, 7L);
        seen.clear();
        r = c.radius() + CruciblePlan.WALL;
        for (int x = c.cx() - r; x <= c.cx() + r; x++)
            for (int z = c.cz() - r; z <= c.cz() + r; z++)
                for (int y = -CruciblePlan.WALL; y < c.height() + CruciblePlan.WALL; y++)
                    if (c.block(x, y, z) == CruciblePlan.Block.SHELL) seen.merge(c.finish(x, y, z), 1, Integer::sum);
        for (Finish f : new Finish[]{Finish.CHITIN, Finish.PLATE, Finish.PILLAR, Finish.GLYPH})
            assertTrue(seen.getOrDefault(f, 0) > 0, "the Crucible has " + f);
    }

    @Test
    void aSpiresCoreIsAPillarAndItsBaseHallIsPlated() {
        SpirePlan.Plan p = SpirePlan.plan(7L, 20);
        assertEquals(Finish.PILLAR, p.finish(0, SpirePlan.BASE + 2, 0));
        assertEquals(Finish.PLATE, p.finish(1, -1, 1), "the ground ring");
        assertEquals(Finish.PLATE, p.finish(0, SpirePlan.BASE - 1, 0), "the base hall's ceiling");
        assertEquals(Finish.CHITIN, p.finish(0, -3, 0));
        // The base hall's west wall, opposite its arch.
        int wx = -p.radius() + 1;
        assertEquals(SpirePlan.Block.SHELL, p.block(wx, 1, 0));
        Finish w = p.finish(wx, 2, 0);
        assertTrue(w == Finish.GLYPH || w == Finish.PILLAR, "a glyph band, or a corner pillar: " + w);
    }
}
