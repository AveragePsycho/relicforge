package com.jams.relicforge.core;

import com.jams.relicforge.core.rune.works.Cell;
import com.jams.relicforge.core.rune.works.Estates;
import com.jams.relicforge.core.rune.works.GateMouth;
import com.jams.relicforge.core.axis.SynergyTable;
import com.jams.relicforge.core.rune.works.GrandRules;
import com.jams.relicforge.core.rune.works.Ley;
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

    @Test
    void aWellspringIsAWalledShaftKeyedAtTheTop() {
        WorksTest.World w = new WorksTest.World();
        w.box(-2, 0, -2, 2, 17, 2, 2).clear(-1, 1, -1, 1, 17, 1);
        Shapes.Shape s = Shapes.find(ModuleKind.WELLSPRING, w, new Cell(0, 17, -2), Side.SOUTH);
        assertTrue(s.ok(), s.problem());
        assertEquals(17, s.size(), "its depth");
        assertEquals(new Cell(0, 17, 0), Shapes.wellTap(s));
        assertEquals("well_side", Shapes.find(ModuleKind.WELLSPRING, w, new Cell(0, 0, 0), Side.UP).problem());
        // Carved lower down, the shaft below it is too short.
        assertEquals("well_shallow", Shapes.find(ModuleKind.WELLSPRING, w, new Cell(0, 10, -2), Side.SOUTH).problem());
        // A hole in a wall partway down.
        w.kinds.remove(new Cell(2, 6, 0));
        assertEquals("well_walls", Shapes.find(ModuleKind.WELLSPRING, w, new Cell(0, 17, -2), Side.SOUTH).problem());
        w.frame(2, 6, 0, 2);
        // A block standing in the shaft.
        w.frame(0, 8, 0, 2);
        assertEquals("well_floor", Shapes.find(ModuleKind.WELLSPRING, w, new Cell(0, 17, -2), Side.SOUTH).problem());
        // Too narrow.
        WorksTest.World n = new WorksTest.World();
        n.box(-2, 0, -1, 2, 17, 2, 2).clear(-1, 1, 0, 1, 17, 1);
        assertEquals("well_narrow", Shapes.find(ModuleKind.WELLSPRING, n, new Cell(0, 17, -1), Side.SOUTH).problem());
    }

    @Test
    void leyLinesLieAFewHundredBlocksApartWithStrengthAndConvergence() {
        long seed = 12345L;
        int on = 0;
        double nearest = Double.MAX_VALUE;
        for (int x = 0; x < 3000; x++) {
            Ley.Spot s = Ley.at(seed, 7, x, 0);
            assertTrue(s.strength() >= Ley.WEAKEST - 1e-9 && s.strength() <= Ley.STRONGEST + 1e-9);
            assertTrue(s.convergence() >= 1 && s.convergence() <= 2);
            assertEquals(1, Math.hypot(s.dirX(), s.dirZ()), 1e-6, "a unit way to it");
            if (s.on()) on++;
            nearest = Math.min(nearest, s.distance());
        }
        assertTrue(on > 0, "some lines cross 3,000 blocks");
        assertTrue(on < 600, "but they're narrow: " + on);
        assertEquals(Ley.at(seed, 7, 100, 200), Ley.at(seed, 7, 100, 200), "the same world gives the same lines");
        // Following the way it points comes nearer.
        Ley.Spot far = null;
        for (int x = 0; x < 3000 && far == null; x++) {
            Ley.Spot s = Ley.at(seed, 7, x, 0);
            if (s.distance() > 20 && s.distance() < 60) far = s;
        }
        assertNotNull(far);
    }

    @Test
    void aWellspringsFlowGrowsWithTheRootOfItsLoop() {
        assertEquals(7.168, Ley.flow(0.8, 1, 64 * 64, 1.4, 1), 1e-9, "the design's good site");
        assertEquals(2 * Ley.flow(0.8, 1, 32 * 32, 1, 1), Ley.flow(0.8, 1, 64 * 64, 1, 1), 1e-9);
        assertEquals(Ley.CAP, Ley.flow(1, 2, 128 * 128, 1.8, 2.25), 1e-9, "capped (G5A)");
        assertEquals(2.25, Ley.rhythm(0, 0), 1e-9, "dawn under a full moon");
        assertEquals(0.25, Ley.rhythm(6000, 4), 1e-9, "noon under a new moon");
        double sum = 0;
        for (int t = 0; t < 24000; t += 10) sum += Ley.rhythm(t, 2);
        assertEquals(1, sum / 2400, 1e-6, "over a day it averages out");
    }

    @Test
    void aLoopCountsTheGroundItClosesRound() {
        java.util.Set<Long> loop = new java.util.HashSet<>();
        for (int i = -5; i <= 5; i++) {
            loop.add(Ley.pack(i, -5));
            loop.add(Ley.pack(i, 5));
            loop.add(Ley.pack(-5, i));
            loop.add(Ley.pack(5, i));
        }
        assertEquals(81, Ley.enclosed(loop, 0, 0));
        assertEquals(0, Ley.enclosed(loop, 20, 0), "not round the tap");
        // A spur inside takes its own ground away.
        loop.add(Ley.pack(0, 4));
        assertEquals(80, Ley.enclosed(loop, 0, 0));
        assertEquals(0, Ley.enclosed(loop, 0, 4), "the tap's own column carved");
        // A wall across splits it: only the tap's side counts.
        java.util.Set<Long> split = new java.util.HashSet<>(loop);
        for (int i = -4; i <= 4; i++) split.add(Ley.pack(i, 2));
        assertEquals(9 * 6, Ley.enclosed(split, 0, -1), "z -4 to 1; the spur is on the far side");
        loop.remove(Ley.pack(5, 0));
        assertEquals(0, Ley.enclosed(loop, 0, 0), "a gap breaks it");
        // A diagonal step still closes (no corner leaks through four-way flooding).
        java.util.Set<Long> diamond = new java.util.HashSet<>();
        for (int i = 0; i <= 6; i++) {
            diamond.add(Ley.pack(i, 6 - i));
            diamond.add(Ley.pack(-i, 6 - i));
            diamond.add(Ley.pack(i, i - 6));
            diamond.add(Ley.pack(-i, i - 6));
        }
        assertTrue(Ley.enclosed(diamond, 0, 0) > 0);
        java.util.Set<Long> huge = new java.util.HashSet<>();
        for (int i = -100; i <= 100; i++) {
            huge.add(Ley.pack(i, -100));
            huge.add(Ley.pack(i, 100));
            huge.add(Ley.pack(-100, i));
            huge.add(Ley.pack(100, i));
        }
        assertEquals(0, Ley.enclosed(huge, 0, 0), "bigger than 128 across");
    }

    @Test
    void pillarsTuneByTheirNeighboursRoundTheLoop() {
        SynergyTable t = new SynergyTable().set("fire", "air", 1).set("fire", "water", -1);
        assertEquals(1.4, Ley.tuning(java.util.List.of("fire", "air", "fire", "air"), t), 1e-9);
        assertFalse(Ley.steams(java.util.List.of("fire", "air", "fire", "air"), t));
        assertEquals(1.7, Ley.tuning(java.util.List.of("fire", "water", "fire", "air"), t), 1e-9, "steam pays more");
        assertTrue(Ley.steams(java.util.List.of("fire", "water", "fire", "air"), t));
        assertEquals(1, Ley.tuning(java.util.List.of("fire", "air", "fire"), t), 1e-9, "too few pillars");
        java.util.List<String> withBlank = new java.util.ArrayList<>(java.util.List.of("fire", "air", "fire", "air"));
        withBlank.set(1, null);
        assertEquals(1.2, Ley.tuning(withBlank, t), 1e-9, "a pillar with no element breaks its pairs");
    }

    @Test
    void aReactorIsACubeShellRoundAPedestal() {
        WorksTest.World w = new WorksTest.World();
        w.box(0, 0, 0, 4, 4, 4, 2).clear(1, 1, 1, 3, 3, 3).frame(2, 1, 2, 2);
        Shapes.Shape s = Shapes.find(ModuleKind.REACTOR, w, new Cell(2, 2, 4), Side.SOUTH);
        assertTrue(s.ok(), s.problem());
        assertEquals(3, s.size());
        assertEquals(new Cell(2, 1, 2), Shapes.reactorPedestal(s));
        var faces = Shapes.reactorFaces(s);
        assertEquals(5, faces.size(), "four sides and the top");
        assertTrue(faces.contains(new Cell(2, 2, 4).face(Side.SOUTH)), "the keystone's own");
        assertTrue(faces.contains(new Cell(2, 4, 2).face(Side.UP)));
        assertEquals("reactor_middle", Shapes.find(ModuleKind.REACTOR, w, new Cell(1, 2, 4), Side.SOUTH).problem());
        assertEquals("reactor_middle", Shapes.find(ModuleKind.REACTOR, w, new Cell(2, 0, 2), Side.DOWN).problem(), "not underneath");
        // No pedestal, or something else inside.
        w.kinds.remove(new Cell(2, 1, 2));
        assertEquals("reactor_pedestal", Shapes.find(ModuleKind.REACTOR, w, new Cell(2, 2, 4), Side.SOUTH).problem());
        w.frame(2, 1, 2, 2).frame(1, 3, 1, 2);
        assertEquals("reactor_pedestal", Shapes.find(ModuleKind.REACTOR, w, new Cell(2, 2, 4), Side.SOUTH).problem());
        w.kinds.remove(new Cell(1, 3, 1));
        // A hole in the shell.
        w.kinds.remove(new Cell(4, 2, 2));
        assertEquals("reactor_leak", Shapes.find(ModuleKind.REACTOR, w, new Cell(2, 2, 4), Side.SOUTH).problem());
    }

    @Test
    void aReactorEatsTheIceThatFitsItsPressure() {
        assertEquals(-1, GrandRules.reactorPick(3, new int[] {5, 5, 5}), "cool enough");
        assertEquals(0, GrandRules.reactorPick(20, new int[] {5, 5, 5}));
        assertEquals(1, GrandRules.reactorPick(60, new int[] {5, 5, 5}));
        assertEquals(2, GrandRules.reactorPick(20, new int[] {0, 0, 1}), "only blue: it takes that");
        assertEquals(-1, GrandRules.reactorPick(90, new int[] {0, 0, 0}));
        assertEquals(25, GrandRules.reactorOutput(10), 1e-9);
        assertEquals(40, GrandRules.reactorOutput(70), 1e-9);
        assertEquals(4, ModuleKind.REACTOR.grandRank, "Mythic awl");
    }

    @Test
    void aSpireIsATallColumnKeyedAtItsFoot() {
        WorksTest.World w = new WorksTest.World();
        w.box(0, 0, 0, 0, 29, 0, 1);
        Shapes.Shape s = Shapes.find(ModuleKind.SPIRE, w, new Cell(0, 0, 0), Side.EAST);
        assertTrue(s.ok(), s.problem());
        assertEquals(30, s.size());
        assertEquals("spire_side", Shapes.find(ModuleKind.SPIRE, w, new Cell(0, 0, 0), Side.UP).problem());
        assertEquals("spire_foot", Shapes.find(ModuleKind.SPIRE, w, new Cell(0, 1, 0), Side.EAST).problem());
        w.kinds.remove(new Cell(0, 20, 0));
        assertEquals("spire_short", Shapes.find(ModuleKind.SPIRE, w, new Cell(0, 0, 0), Side.EAST).problem());
        assertEquals(-1, GrandRules.stakeQuarter(10, 10), "too near");
        assertNotEquals(GrandRules.stakeQuarter(16, 0), GrandRules.stakeQuarter(-16, 0));
        assertNotEquals(GrandRules.stakeQuarter(-16, 0), GrandRules.stakeQuarter(-16, -1));
        assertTrue(GrandRules.stormElement(java.util.List.of("fire", "lightning")));
        assertFalse(GrandRules.stormElement(java.util.List.of("fire")));
    }

    @Test
    void aWardsDomeCostsByItsEffectsAndRadius() {
        WorksTest.World w = new WorksTest.World();
        w.box(0, 0, 0, 0, 8, 0, 1);
        Shapes.Shape s = Shapes.find(ModuleKind.WARD, w, new Cell(0, 0, 0), Side.NORTH);
        assertTrue(s.ok(), s.problem());
        w.kinds.remove(new Cell(0, 8, 0));
        assertEquals("ward_short", Shapes.find(ModuleKind.WARD, w, new Cell(0, 0, 0), Side.NORTH).problem());
        assertEquals(16, GrandRules.wardRadius(3));
        assertEquals(48, GrandRules.wardRadius(50));
        assertEquals(64, GrandRules.wardRadius(500));
        assertEquals(6, GrandRules.wardPylons(48), "the design's r48 needs 6");
        assertEquals(12, GrandRules.wardUpkeep(GrandRules.HUSH | GrandRules.SEAL, 48), 1e-9, "r48, Hush + Seal");
        assertEquals("aegis", ModuleKind.WARD.id, "apart from the ward trigger rune");
    }

    @Test
    void aQuickeningEngineIsAShaftInAClockTower() {
        WorksTest.World w = new WorksTest.World();
        w.box(-1, 0, -1, 1, 13, 1, 1).clear(0, 1, 0, 0, 12, 0);
        Shapes.Shape s = Shapes.find(ModuleKind.QUICKENING, w, new Cell(0, 1, -1), Side.SOUTH);
        assertTrue(s.ok(), s.problem());
        assertEquals(12, s.size());
        w.kinds.remove(new Cell(0, 13, 0));
        assertEquals("clock_walls", Shapes.find(ModuleKind.QUICKENING, w, new Cell(0, 1, -1), Side.SOUTH).problem(), "open to the sky");
        w.frame(0, 13, 0, 1);
        w.kinds.remove(new Cell(1, 6, 0));
        assertEquals("clock_walls", Shapes.find(ModuleKind.QUICKENING, w, new Cell(0, 1, -1), Side.SOUTH).problem());
        assertEquals(32, GrandRules.quickUpkeep(4, 16), 1e-9, "the design's x4 at r16");
        assertEquals(2, GrandRules.quickRateCap(8));
        assertEquals(24, GrandRules.quickRadius(99));
        assertEquals(8, GrandRules.quickRate(12));
        assertEquals(0, GrandRules.quickTicks(1000, 1, 3));
        assertEquals(GrandRules.QUICK_MAX_TICKS, GrandRules.quickTicks(49L * 49 * 25, 8, 3), "capped");
    }

    @Test
    void aLodeGardenIsAStoneFilledVault() {
        WorksTest.World w = new WorksTest.World();
        w.box(-2, 0, -2, 2, 4, 2, 2).clear(-1, 1, -1, 1, 3, 1);
        for (int x = -1; x <= 1; x++) for (int y = 1; y <= 3; y++) for (int z = -1; z <= 1; z++) w.put(x, y, z, com.jams.relicforge.core.rune.works.Terrain.Kind.SOLID);
        Shapes.Shape s = Shapes.find(ModuleKind.GARDEN, w, new Cell(0, 2, 2), Side.SOUTH);
        assertTrue(s.ok(), s.problem());
        assertEquals(3, s.size());
        assertEquals(27, s.space().size());
        assertEquals("garden_inside", Shapes.find(ModuleKind.GARDEN, w, new Cell(0, 2, 2), Side.UP).problem(), "carved with wall behind it");
        w.kinds.remove(new Cell(2, 2, 0));
        assertEquals("garden_leak", Shapes.find(ModuleKind.GARDEN, w, new Cell(0, 2, 2), Side.SOUTH).problem());
        WorksTest.World long_ = new WorksTest.World();
        long_.box(-2, 0, -2, 3, 4, 2, 2).clear(-1, 1, -1, 2, 3, 1);
        assertEquals("garden_cube", Shapes.find(ModuleKind.GARDEN, long_, new Cell(0, 2, 2), Side.SOUTH).problem());
        assertEquals(600, GrandRules.gardenCost("diamond"));
        assertEquals(GrandRules.GARDEN_MODDED, GrandRules.gardenCost("silver"));
        assertEquals(27 * GrandRules.GARDEN_GROWTH / 2, GrandRules.gardenRate(27, false), 1e-12, "half unfed");
    }

    @Test
    void aDeedHallIsAGatehouseDoorway() {
        WorksTest.World w = gate(2);
        Shapes.Shape s = Shapes.find(ModuleKind.DEMESNE, w, new Cell(0, 5, 0), Side.SOUTH);
        assertTrue(s.ok(), s.problem());
        assertEquals(ModuleKind.DEMESNE, s.kind());
        assertEquals(2, GrandRules.minTier(ModuleKind.DEMESNE), "Resonant");
        assertEquals(9000, GrandRules.demesneChunk(9), 1e-9);
        assertEquals(6000, GrandRules.demesneDayTime("noon"));
        assertEquals(-1, GrandRules.demesneDayTime("follow"));
        assertEquals("follow", GrandRules.demesneSky("hail", GrandRules.DEMESNE_WEATHERS));
        assertEquals("81", WorksPanel.setting(WorksPanel.DEMESNE_SIZE, "500"));
        assertEquals("storm", WorksPanel.setting(WorksPanel.DEMESNE_WEATHER, "storm"));
    }

    @Test
    void estatesGrowInASpiralOnTheirOwnSquares() {
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (int i = 0; i < Estates.MOST; i++) {
            int[] o = Estates.spiral(i);
            assertEquals(i, Estates.spiralIndex(o[0], o[1]), "spiral " + i);
            assertTrue(Math.abs(o[0]) <= 4 && Math.abs(o[1]) <= 4, "9 by 9 at most");
            assertTrue(seen.add(o[0] + "," + o[1]), "each chunk once");
            if (i > 0) {
                int[] p = Estates.spiral(i - 1);
                assertTrue(Math.abs(p[0] - o[0]) <= 1 && Math.abs(p[1] - o[1]) <= 1, "each next to the last");
            }
        }
        assertTrue(Estates.grown(9, 1, 1) && !Estates.grown(9, 2, 0), "nine chunks is the 3 by 3");
        for (int index : new int[] {0, 1, 63, 64, 200}) {
            int[] c = Estates.centre(index);
            assertEquals(index, Estates.indexAt(c[0], c[1]));
            assertEquals(index, Estates.indexAt(c[0] + 4, c[1] - 4), "the whole 9 by 9 is its square");
        }
        assertEquals(-1, Estates.indexAt(-20, 0));
    }

    @Test
    void anEstatesLandComesFromItsFocusAndIsTheSameEveryTime() {
        assertEquals(Estates.Land.FOREST, Estates.Land.of(java.util.List.of("verdant")));
        assertEquals(Estates.Land.HILLS, Estates.Land.of(java.util.List.of("psychic", "earth")));
        assertEquals(Estates.Land.MEADOW, Estates.Land.of(java.util.List.of()));
        for (Estates.Land land : Estates.Land.values()) {
            int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE;
            for (int x = -40; x < 40; x += 3) {
                for (int z = -40; z < 40; z += 3) {
                    int h = Estates.height(land, 42L, x, z, 0, 0);
                    assertEquals(h, Estates.height(land, 42L, x, z, 0, 0));
                    lo = Math.min(lo, h);
                    hi = Math.max(hi, h);
                }
            }
            assertTrue(lo >= land.base - land.roll - 1 && hi <= land.base + land.roll + 14, land + " " + lo + ".." + hi);
            assertTrue(hi > lo, land + " rolls");
        }
        for (long seed = 0; seed < 200; seed++) {
            assertTrue(Estates.height(Estates.Land.SHALLOWS, seed * 7919, 0, 0, 0, 0) > Estates.SEA, "an island to land on");
        }
    }

    @Test
    void aChoirIsANaveWithStallsAlongItsSides() {
        WorksTest.World w = new WorksTest.World();
        w.box(0, 0, 0, 4, 0, 10, 1);
        for (int z : new int[] {3, 7}) {
            w.box(0, 1, z, 0, 3, z, 1);
            w.box(4, 1, z, 4, 3, z, 1);
        }
        Shapes.Shape s = Shapes.find(ModuleKind.CHOIR, w, new Cell(2, 0, 10), Side.UP);
        assertTrue(s.ok(), s.problem());
        assertEquals(4, s.size(), "four stalls");
        assertEquals("choir_altar", Shapes.find(ModuleKind.CHOIR, w, new Cell(2, 0, 5), Side.UP).problem());
        assertEquals("choir_face", Shapes.find(ModuleKind.CHOIR, w, new Cell(2, 0, 10), Side.SOUTH).problem());
        w.kinds.remove(new Cell(4, 3, 7));
        w.kinds.remove(new Cell(0, 3, 7));
        w.kinds.remove(new Cell(4, 3, 3));
        assertEquals("choir_stalls", Shapes.find(ModuleKind.CHOIR, w, new Cell(2, 0, 10), Side.UP).problem(), "pillars 2 tall aren't stalls");
        w.kinds.remove(new Cell(1, 0, 5));
        assertEquals("choir_floor", Shapes.find(ModuleKind.CHOIR, w, new Cell(2, 0, 10), Side.UP).problem());
        assertEquals(64, 8 * GrandRules.choirUpkeep(4), 1e-9, "a full Mythic choir");
        assertEquals(0.5, GrandRules.choirUpkeep(0), 1e-9);
        assertEquals(64, GrandRules.choirRadius(8), 1e-9);
    }

    @Test
    void aBreachEngineIsARingRoundAShaft() {
        WorksTest.World w = new WorksTest.World();
        w.box(-2, 0, -2, 2, 0, 2, 2).clear(-1, 0, -1, 1, 0, 1);
        Shapes.Shape s = Shapes.find(ModuleKind.BREACH, w, new Cell(0, 0, 2), Side.UP);
        assertTrue(s.ok(), s.problem());
        assertEquals(3, s.size());
        assertEquals(9, s.space().size());
        assertEquals("breach_face", Shapes.find(ModuleKind.BREACH, w, new Cell(0, 0, 2), Side.SOUTH).problem());
        assertTrue(Shapes.find(ModuleKind.BREACH, w, new Cell(-2, 0, 2), Side.UP).ok(), "a corner keystone too");
        w.kinds.remove(new Cell(2, 0, 2));
        assertEquals("breach_ring", Shapes.find(ModuleKind.BREACH, w, new Cell(0, 0, 2), Side.UP).problem(), "corners too");
        assertEquals("annex", GrandRules.breachPlace("", true));
        assertNull(GrandRules.breachPlace("", false));
        assertEquals(0.15, GrandRules.breachIncursion(true), 1e-9);
        java.util.Random r = new java.util.Random(7);
        for (int i = 0; i < 50; i++) {
            java.util.List<String> d = GrandRules.breachDraw("lobby", "relicforge:ceiling_tile_scrap", r);
            assertTrue(d.size() >= 3 && d.size() <= 7, d.toString());
            assertTrue(GrandRules.breachDraw("annex", null, r).contains("blight_ichor"));
        }
    }
}
