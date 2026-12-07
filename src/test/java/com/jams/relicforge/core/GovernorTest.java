package com.jams.relicforge.core;

import com.jams.relicforge.core.guide.GuidePage;
import com.jams.relicforge.core.rune.works.Cell;
import com.jams.relicforge.core.rune.works.GovernorRules;
import com.jams.relicforge.core.rune.works.ModuleKind;
import com.jams.relicforge.core.rune.works.Shapes;
import com.jams.relicforge.core.rune.works.Side;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** Create integration layer 2: the Mana Governor's shape, its cost and slowdown, and the guide's mod-gated pages. */
class GovernorTest {
    @Test
    void aGovernorIsADiscOnAnAxle() {
        WorksTest.World w = new WorksTest.World();
        // A 3-wide disc standing in the x-y plane, carved on its south face, with an axle behind (north of) the hub.
        w.box(-1, 0, 0, 1, 2, 0, 1);
        Cell key = new Cell(0, 1, 0);
        assertEquals("governor_axle", Shapes.find(ModuleKind.GOVERNOR, w, key, Side.SOUTH).problem());
        w.frame(0, 1, -1, 1);
        Shapes.Shape s = Shapes.find(ModuleKind.GOVERNOR, w, key, Side.SOUTH);
        assertTrue(s.ok(), s.problem());
        assertEquals(10, s.blocks().size(), "nine in the disc and the axle");
        assertEquals(1, s.tier());
        // Carved on the other face the axle would be on the south side, where there's none.
        assertEquals("governor_axle", Shapes.find(ModuleKind.GOVERNOR, w, key, Side.NORTH).problem());
        // A gap in the disc breaks it.
        w.kinds.remove(new Cell(1, 2, 0));
        assertEquals("governor_disc", Shapes.find(ModuleKind.GOVERNOR, w, key, Side.SOUTH).problem());
        assertFalse(ModuleKind.ordinary().contains(ModuleKind.GOVERNOR), "it doesn't count toward the Grand Works");
    }

    @Test
    void itPaysForTheLoadItCarriesAndNothingIdle() {
        assertEquals(1, GovernorRules.mana(256, 1), 1e-9);
        assertEquals(0, GovernorRules.mana(0, 1), 1e-9);
        assertEquals(0, GovernorRules.mana(-5, 1), 1e-9);
        // Faster frame turns faster; a bigger disc carries more.
        assertEquals(16, GovernorRules.rpm(0));
        assertEquals(64, GovernorRules.rpm(2));
        assertTrue(GovernorRules.capacity(0, 22) > GovernorRules.capacity(0, 10));
        // Create multiplies capacity per rpm by the speed: at full speed that's the whole capacity.
        assertEquals(GovernorRules.capacity(1, 10), GovernorRules.perRpm(1, 10) * GovernorRules.rpm(1), 1e-3);
        // A generator sharing a network carries its part of the load.
        assertEquals(500, GovernorRules.carried(1000, 2000, 1000), 1e-9);
        assertEquals(1000, GovernorRules.carried(1000, 500, 1000), 1e-9, "never more than all of it");
        assertEquals(0, GovernorRules.carried(1000, 2000, 0), 1e-9);
    }

    @Test
    void itSlowsAsManaRunsShortThenStops() {
        assertEquals(1, GovernorRules.share(100, 8), 1e-9);
        assertEquals(0.5, GovernorRules.share(5, 8), 1e-9);
        assertEquals(0.25, GovernorRules.share(2, 8), 1e-9);
        assertEquals(0, GovernorRules.share(1, 8), 1e-9);
        assertEquals(1, GovernorRules.share(0, 0), 1e-9, "no load costs nothing");
        // Reading the load at full speed back from a slowed shaft.
        assertEquals(800, GovernorRules.fullLoad(200, 0.25, 0), 1e-9);
        assertEquals(640, GovernorRules.fullLoad(0, 0, 640), 1e-9, "a stopped Governor keeps what it knew");
    }

    @Test
    void aModPageWaitsOnTheModThenTheRest() {
        String u = GuidePage.mod("create", "relicforge:main/runeworks");
        assertEquals("create", GuidePage.modOf(u));
        assertEquals("relicforge:main/runeworks", GuidePage.afterMod(u));
        assertNull(GuidePage.modOf("relicforge:main/runeworks"));
        assertEquals("alloy:brass", GuidePage.afterMod("alloy:brass"));
        assertNull(GuidePage.afterMod("mod:create|"));
        assertNull(GuidePage.afterMod("mod:create"));
    }
}
