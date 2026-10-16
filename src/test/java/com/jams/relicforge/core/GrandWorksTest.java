package com.jams.relicforge.core;

import com.jams.relicforge.core.rune.works.Cell;
import com.jams.relicforge.core.rune.works.GateMouth;
import com.jams.relicforge.core.rune.works.GrandRules;
import com.jams.relicforge.core.rune.works.ModuleKind;
import com.jams.relicforge.core.rune.works.Shapes;
import com.jams.relicforge.core.rune.works.Side;
import com.jams.relicforge.core.rune.works.WorksPanel;
import com.jams.relicforge.core.rune.works.WorksRules;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** The grand works (rf401): the Gatehouse's shape and ring, walking through a pair, and the costs. */
class GrandWorksTest {
    /** A frame 5 wide and 6 tall in the plane z = 0 (an opening 3 by 4), tier {@code tier}. */
    static WorksTest.World gate(int tier) {
        WorksTest.World w = new WorksTest.World();
        w.box(-2, 0, 0, 2, 5, 0, tier).clear(-1, 1, 0, 1, 4, 0);
        return w;
    }

    @Test
    void aGatehouseIsAnUprightFrameKeyedOnItsLintel() {
        WorksTest.World w = gate(1);
        Shapes.Shape s = Shapes.find(ModuleKind.GATEHOUSE, w, new Cell(0, 5, 0), Side.SOUTH);
        assertTrue(s.ok(), s.problem());
        assertEquals(12, s.size(), "a 3 by 4 opening");
        assertEquals(1, s.tier());
        // Carved on its back works as well; on top, or on a post, it doesn't.
        assertTrue(Shapes.find(ModuleKind.GATEHOUSE, w, new Cell(-1, 5, 0), Side.NORTH).ok());
        assertEquals("gate_face", Shapes.find(ModuleKind.GATEHOUSE, w, new Cell(0, 5, 0), Side.UP).problem());
        assertEquals("gate_lintel", Shapes.find(ModuleKind.GATEHOUSE, w, new Cell(-2, 2, 0), Side.SOUTH).problem());
        // The corners may be anything.
        w.kinds.remove(new Cell(-2, 0, 0));
        w.kinds.remove(new Cell(2, 5, 0));
        assertTrue(Shapes.find(ModuleKind.GATEHOUSE, w, new Cell(0, 5, 0), Side.SOUTH).ok());
        // A gap in a post lets the opening out.
        w.kinds.remove(new Cell(2, 2, 0));
        assertEquals("gate_big", Shapes.find(ModuleKind.GATEHOUSE, w, new Cell(0, 5, 0), Side.SOUTH).problem());
    }

    @Test
    void aGatehouseOpeningIsBigEnoughAndRectangular() {
        WorksTest.World low = new WorksTest.World();
        low.box(-2, 0, 0, 2, 4, 0, 1).clear(-1, 1, 0, 1, 3, 0);
        assertEquals("gate_small", Shapes.find(ModuleKind.GATEHOUSE, low, new Cell(0, 4, 0), Side.SOUTH).problem());
        WorksTest.World notched = gate(1);
        notched.frame(1, 1, 0, 1);
        assertEquals("gate_square", Shapes.find(ModuleKind.GATEHOUSE, notched, new Cell(0, 5, 0), Side.SOUTH).problem());
        WorksTest.World wide = new WorksTest.World();
        wide.box(-6, 0, 0, 6, 5, 0, 2).clear(-5, 1, 0, 5, 4, 0);
        assertEquals("gate_big", Shapes.find(ModuleKind.GATEHOUSE, wide, new Cell(0, 5, 0), Side.SOUTH).problem());
        // Facing east or west, it stands in a plane of x.
        WorksTest.World east = new WorksTest.World();
        east.box(0, 0, -2, 0, 5, 2, 2).clear(0, 1, -1, 0, 4, 1);
        Shapes.Shape e = Shapes.find(ModuleKind.GATEHOUSE, east, new Cell(0, 5, 1), Side.EAST);
        assertTrue(e.ok(), e.problem());
        assertEquals(2, e.tier());
    }

    @Test
    void theRingIsTheLintelsTopAndThePostsOutsides() {
        Shapes.Shape s = Shapes.find(ModuleKind.GATEHOUSE, gate(1), new Cell(0, 5, 0), Side.SOUTH);
        var ring = Shapes.gateRing(s, Side.SOUTH);
        assertEquals(3 + 2 * 4, ring.size(), "the width across the top, the height down each side");
        assertTrue(ring.contains(new Cell(0, 5, 0).face(Side.UP)));
        assertTrue(ring.contains(new Cell(2, 2, 0).face(Side.EAST)));
        assertTrue(ring.contains(new Cell(-2, 2, 0).face(Side.WEST)));
        assertFalse(ring.contains(new Cell(0, 0, 0).face(Side.DOWN)), "the sill sits on the ground");
    }

    @Test
    void walkingThroughComesOutOfTheTwinTurned() {
        GateMouth a = GateMouth.of(Shapes.find(ModuleKind.GATEHOUSE, gate(1), new Cell(0, 5, 0), Side.SOUTH), Side.SOUTH);
        assertEquals(0.5, a.cx(), 1e-9);
        assertEquals(0.5, a.cz(), 1e-9);
        assertEquals(1, a.y0(), 1e-9);
        assertEquals(3, a.w());
        assertEquals(4, a.h());
        assertTrue(a.inside(0.5, 1, 0.5));
        assertTrue(a.inside(1.9, 3, 0.8));
        assertFalse(a.inside(2.2, 1, 0.5), "past the post");
        assertFalse(a.inside(0.5, 1, 1.2), "in front of the plane");

        // The same gate 100 blocks east, facing east: walking south through a comes out going east from b.
        GateMouth b = new GateMouth(100.5, 1, 0.5, Side.EAST, 3, 4);
        assertEquals(-90, a.turn(b), 1e-9);
        double[] out = a.exit(b, 0.5, 1, 0.5, true, 0.3, 1.8);
        assertTrue(out[0] > 100.5 + 0.5, "out in front of b");
        assertEquals(0.5, out[2], 1e-9);
        // Off to one side of a comes out off to the matching side of b (east of a's middle turns to north of b's).
        double[] side = a.exit(b, 1.5, 1, 0.5, true, 0.3, 1.8);
        assertEquals(-0.5, side[2], 1e-9);
        // Walking in backwards comes out of b's back.
        assertTrue(a.exit(b, 0.5, 1, 0.5, false, 0.3, 1.8)[0] < 100.5 - 0.5);
        // A smaller twin squeezes the walker in.
        GateMouth narrow = new GateMouth(0.5, 1, 50.5, Side.SOUTH, 1, 2);
        double[] squeezed = a.exit(narrow, 1.9, 3.5, 0.5, true, 0.3, 1.8);
        assertTrue(Math.abs(squeezed[0] - 0.5) <= 0.2 + 1e-9);
        assertEquals(1.2, squeezed[1], 1e-9, "as high as it fits");
    }

    @Test
    void holdingAGateCostsByDistanceAndMoreAcross() {
        assertEquals(2, GrandRules.gateHold(0, false), 1e-9);
        assertEquals(5, GrandRules.gateHold(3000, false), 1e-9);
        assertEquals(15, GrandRules.gateHold(3000, true), 1e-9);
        // The Nether counts eight blocks for one.
        assertEquals(800, GrandRules.apart(100, 64, 0, 8, 0, 64, 0, 1), 1e-9);
        assertTrue(GrandRules.wake(ModuleKind.GATEHOUSE) <= WorksRules.keystoneCap(ModuleKind.GATEHOUSE, 0, 100),
                "a keystone holds its own wake");
        assertEquals(1, GrandRules.GATE_LINKS[1]);
        assertEquals(3, GrandRules.GATE_LINKS[2]);
    }

    @Test
    void grandWorksAreApartFromOrdinaryModules() {
        assertTrue(ModuleKind.GATEHOUSE.grand());
        assertEquals(3, ModuleKind.GATEHOUSE.grandRank, "a Fabled awl");
        assertFalse(ModuleKind.ordinary().contains(ModuleKind.GATEHOUSE));
        assertEquals(17, ModuleKind.ordinary().size());
        // Jams: the guide's grand pages wait until half the ordinary kinds have been built.
        assertFalse(GrandRules.guideOpens(8, 17));
        assertTrue(GrandRules.guideOpens(9, 17));
        assertFalse(GrandRules.guideOpens(0, 0));
    }

    @Test
    void theGatePickerKeepsToItsPairings() {
        assertEquals(0, WorksPanel.gatePick(null, 3));
        assertEquals(2, WorksPanel.gatePick("2", 3));
        assertEquals(0, WorksPanel.gatePick("3", 3));
        assertEquals(0, WorksPanel.gatePick("x", 3));
        assertEquals("2", WorksPanel.setting(WorksPanel.GATE, "2"));
    }

    /** A Lodestar Gate: a Resonant 7 by 8 frame (a 5 by 6 opening) in z = 0, its Lodestar's core and rings in Crude blocks. */
    static WorksTest.World lodestar() {
        WorksTest.World w = new WorksTest.World();
        w.box(-3, 0, 0, 3, 7, 0, 2).clear(-2, 1, 0, 2, 6, 0);
        Cell key = new Cell(0, 7, 0);
        Cell core = Shapes.lodestarCore(key);
        w.frame(core.x(), core.y(), core.z(), 0);
        for (Cell c : Shapes.lodestarRings(key, Side.SOUTH)) w.frame(c.x(), c.y(), c.z(), 0);
        return w;
    }

    @Test
    void aLodestarIsAGateFrameUnderThreeRings() {
        assertEquals(16, Shapes.ring(3).size());
        assertEquals(32, Shapes.ring(4).size());
        assertEquals(28, Shapes.ring(5).size());
        assertEquals(16 + 32 + 28, Shapes.lodestarRings(new Cell(0, 7, 0), Side.SOUTH).size(), "the rings never share a block");
        WorksTest.World w = lodestar();
        Shapes.Shape s = Shapes.find(ModuleKind.LODESTAR, w, new Cell(0, 7, 0), Side.SOUTH);
        assertTrue(s.ok(), s.problem());
        assertEquals(30, s.size(), "a 5 by 6 opening");
        assertEquals(2, s.tier(), "its tier is its frame's: the rings may be any frame block");
        // A ring block gone, or the core, and it isn't whole.
        Cell gone = Shapes.lodestarRings(new Cell(0, 7, 0), Side.SOUTH).iterator().next();
        w.kinds.remove(gone);
        assertEquals("lode_ring", Shapes.find(ModuleKind.LODESTAR, w, new Cell(0, 7, 0), Side.SOUTH).problem());
        WorksTest.World bare = lodestar();
        bare.kinds.remove(Shapes.lodestarCore(new Cell(0, 7, 0)));
        assertEquals("lode_core", Shapes.find(ModuleKind.LODESTAR, bare, new Cell(0, 7, 0), Side.SOUTH).problem());
        // A Gatehouse-sized opening is too small for one.
        WorksTest.World small = gate(2);
        assertEquals("lode_small", Shapes.find(ModuleKind.LODESTAR, small, new Cell(0, 5, 0), Side.SOUTH).problem());
        // Turned east, the rings turn with it.
        assertTrue(Shapes.lodestarRings(new Cell(0, 7, 0), Side.EAST).contains(new Cell(0, 13, 3)), "the small ring stands across x now");
    }

    @Test
    void aTearCostsByDistanceAndMoreAcross() {
        assertEquals(3250, GrandRules.lodeOpen(10000, false), 1e-9, "the design's 10,000 blocks off");
        assertEquals(8000, GrandRules.lodeOpen(0, true), 1e-9);
        assertEquals(20, GrandRules.lodeHold(false), 1e-9);
        assertEquals(40, GrandRules.lodeHold(true), 1e-9);
        assertEquals(6, GrandRules.lodeSipCycles(), "25 mB every 6 s is 250 a minute");
        assertTrue(GrandRules.wake(ModuleKind.LODESTAR) <= WorksRules.keystoneCap(ModuleKind.LODESTAR, 0, 100));
        assertEquals(4, ModuleKind.LODESTAR.grandRank, "a Mythic awl");
        assertEquals(2, GrandRules.minTier(ModuleKind.LODESTAR));
    }

    @Test
    void aTearSetsYouDownInFrontOfIt() {
        GateMouth a = GateMouth.of(Shapes.find(ModuleKind.LODESTAR, lodestar(), new Cell(0, 7, 0), Side.SOUTH), Side.SOUTH);
        assertEquals(5, a.w());
        assertEquals(6, a.h());
        GateMouth tear = new GateMouth(100.5, 64, 0.5, Side.EAST, GrandRules.TEAR_W, GrandRules.TEAR_H);
        double[] out = a.exit(tear, 2.4, 1, 0.5, true, 0.3, 1.8);
        assertTrue(Math.abs(out[2] - 0.5) <= 0.15 + 1e-9, "squeezed into its one block");
        assertEquals(100.5 + GateMouth.CLEAR + 0.3, out[0], 1e-9);
    }

    @Test
    void anOrreryIsAPlinthInAWholeFloorRing() {
        WorksTest.World w = new WorksTest.World();
        w.frame(0, 0, 0, 1);
        for (int[] uv : Shapes.ring(5)) w.frame(uv[0], 0, uv[1], 1);
        Shapes.Shape s = Shapes.find(ModuleKind.ORRERY, w, new Cell(0, 0, 0), Side.UP);
        assertTrue(s.ok(), s.problem());
        assertEquals(5, s.size(), "its ring's radius: 11 across");
        assertEquals(3000, GrandRules.scryReach(s.size()), 1e-9);
        assertEquals("orrery_face", Shapes.find(ModuleKind.ORRERY, w, new Cell(0, 0, 0), Side.NORTH).problem());
        // A gap in the ring, and no smaller ring stands whole inside it.
        w.kinds.remove(new Cell(5, 0, 0));
        assertEquals("orrery_ring", Shapes.find(ModuleKind.ORRERY, w, new Cell(0, 0, 0), Side.UP).problem());
        // The dome sits on the ring and leaves room to stand up on the plinth.
        var dome = Shapes.orreryDome(new Cell(0, 0, 0), 4);
        assertFalse(dome.contains(new Cell(0, 1, 0)));
        assertFalse(dome.contains(new Cell(0, 2, 0)));
        assertTrue(dome.contains(new Cell(0, 4, 0)), "its crown");
        assertEquals(2000, GrandRules.scryReach(4), 1e-9);
        assertEquals(5000, GrandRules.scryReach(7), 1e-9);
        assertEquals(12, GrandRules.scryCost(1000), 1e-9);
    }
}
