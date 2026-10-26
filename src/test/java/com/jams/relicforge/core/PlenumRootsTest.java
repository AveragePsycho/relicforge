package com.jams.relicforge.core;

import com.jams.relicforge.core.blight.HiveGrowth;
import com.jams.relicforge.core.blight.spine.SpineRules;
import com.jams.relicforge.core.blight.spine.Step;
import com.jams.relicforge.core.plenum.Roots;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** Nether expansion step 3: the Blight's roots (core.plenum.Roots). */
class PlenumRootsTest {
    @Test
    void aRootIsANetherHiveUnderTheHiveByTheEightToOne() {
        // A Hive at (800, -1600) is over Nether (100, -200).
        assertEquals(100, Roots.under(800));
        assertEquals(-200, Roots.under(-1600));
        assertEquals(-1, Roots.under(-1), "rounds down, as the game maps it");
        assertTrue(Roots.linked(800, -1600, 100, -200));
        assertTrue(Roots.linked(800, -1600, 115, -200), "15 out there is 120 up here");
        assertFalse(Roots.linked(800, -1600, 117, -200), "17 out is 136, past the reach");
        assertFalse(Roots.linked(800, -1600, 112, -212), "diagonally 12 by 12 is 136 up here");
    }

    @Test
    void rootsKeepOffTheSpawnRing() {
        assertEquals(64, Roots.SPAWN_RING);
        assertFalse(Roots.clearOfSpawn(10, 10, 0, 0));
        assertFalse(Roots.clearOfSpawn(63, 0, 0, 0));
        assertTrue(Roots.clearOfSpawn(64, 0, 0, 0));
        assertFalse(Roots.clearOfSpawn(100, 0, 800, 0), "spawn at 800 is the Nether's 100");
    }

    @Test
    void aCalmHiveSendsARootDownOnlyOnceWounded() {
        long day = HiveGrowth.DAY;
        assertFalse(Roots.rolls(day - 1, false, false, false), "too young");
        assertTrue(Roots.rolls(day, false, false, false), "standing pace: a day old is enough");
        assertFalse(Roots.rolls(day, true, false, true), "once only");
        assertFalse(Roots.rolls(day * 5, false, true, false), "calm: left alone, it never reaches down");
        assertTrue(Roots.rolls(day, false, true, true), "calm: wounded and left standing, it may");
    }

    @Test
    void cuttingARootDropsTheHiveABand() {
        for (int strain = 0; strain <= 200; strain++) {
            int to = Roots.cutTo(strain);
            int band = SpineRules.band(strain);
            assertTrue(to <= strain, "never stronger");
            if (band > 0) assertEquals(band - 1, SpineRules.band(to), "one band down from " + strain);
            else assertEquals(strain / 2, to);
        }
        // Taken from its start first, then its age (two strain a day).
        long[] c = Roots.cutFrom(10, 4, 10 * HiveGrowth.DAY);
        assertEquals(4, c[0]);
        assertEquals(3 * HiveGrowth.DAY, c[1]);
        long[] young = Roots.cutFrom(10, 0, HiveGrowth.DAY);
        assertEquals(HiveGrowth.DAY, young[1], "never more age than it has");
    }

    @Test
    void aPlatedMainHoldsAQuarterAndARootedHiveAgesFaster() {
        assertEquals(25, Roots.plated(90, true));
        assertEquals(10, Roots.plated(10, true));
        assertEquals(90, Roots.plated(90, false));
        assertEquals(20, Roots.rootedExtra(40));
    }

    @Test
    void thePlenumStepsAreSideDoors() {
        assertTrue(Step.PLENUM.side() && Step.ROOT.side() && Step.SEAM.side());
        assertFalse(Step.HOLD.side());
        // A Crew that has everything but the side doors is through.
        Set<Step> all = java.util.EnumSet.allOf(Step.class);
        all.removeAll(List.of(Step.SEAM, Step.PLENUM, Step.ROOT));
        assertNull(SpineRules.crewStep(List.of(all)));
        assertEquals(Step.byId("root"), Step.ROOT);
    }
}
