package com.jams.relicforge.core;

import com.jams.relicforge.core.rune.works.Cell;
import com.jams.relicforge.core.rune.works.ConservatorRules;
import com.jams.relicforge.core.rune.works.ConservatorRules.Order;
import com.jams.relicforge.core.rune.works.ModuleKind;
import com.jams.relicforge.core.rune.works.Shapes;
import com.jams.relicforge.core.rune.works.Side;
import com.jams.relicforge.core.withheld.Reserves;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** Vault dungeons step 2: the Conservator's shape, box, orders and upkeep. */
class ConservatorTest {
    /** A plinth {@code w} across at y 1 from (0, 0), an upright on each corner. */
    private static WorksTest.World plinth(int w, int tier) {
        WorksTest.World t = new WorksTest.World();
        t.box(0, 1, 0, w - 1, 1, w - 1, tier);
        for (int[] c : new int[][] {{0, 0}, {0, w - 1}, {w - 1, 0}, {w - 1, w - 1}}) t.frame(c[0], 2, c[1], tier);
        return t;
    }

    @Test
    void aPlinthWithFourUprightsFormsOne() {
        Shapes.Shape s = Shapes.find(ModuleKind.CONSERVATOR, plinth(3, 1), new Cell(1, 1, 2), Side.SOUTH);
        assertTrue(s.ok(), s.problem());
        assertEquals(3, s.size());
        assertEquals(1, s.tier());
        assertEquals(new Cell(1, 2, 1), s.space().iterator().next(), "its middle, over the plinth");
        Shapes.Shape wide = Shapes.find(ModuleKind.CONSERVATOR, plinth(5, 2), new Cell(2, 1, 2), Side.UP);
        assertTrue(wide.ok(), wide.problem());
        assertEquals(5, wide.size());
    }

    @Test
    void aBrokenPlinthSaysWhy() {
        WorksTest.World noCorner = plinth(3, 1).clear(2, 2, 2, 2, 2, 2);
        assertEquals("conservator_uprights", Shapes.find(ModuleKind.CONSERVATOR, noCorner, new Cell(1, 1, 2), Side.SOUTH).problem());
        WorksTest.World notSquare = plinth(3, 1).frame(3, 1, 0, 1);
        assertEquals("conservator_plinth", Shapes.find(ModuleKind.CONSERVATOR, notSquare, new Cell(1, 1, 2), Side.SOUTH).problem());
        WorksTest.World holed = plinth(3, 1).clear(1, 1, 1, 1, 1, 1);
        assertEquals("conservator_plinth", Shapes.find(ModuleKind.CONSERVATOR, holed, new Cell(1, 1, 2), Side.SOUTH).problem());
        WorksTest.World floor = plinth(3, 1).box(-4, 1, -4, 8, 1, 8, 1);
        assertEquals("conservator_plinth", Shapes.find(ModuleKind.CONSERVATOR, floor, new Cell(1, 1, 2), Side.SOUTH).problem(), "it must stand alone");
        assertEquals("conservator_face", Shapes.find(ModuleKind.CONSERVATOR, plinth(3, 1), new Cell(1, 1, 2), Side.DOWN).problem());
    }

    @Test
    void theBoxGrowsWithTheFrame() {
        assertEquals(9, 2 * ConservatorRules.half(1, 3) + 1, "about 9 across at Tempered");
        assertEquals(17, 2 * ConservatorRules.half(2, 3) + 1, "17 at Resonant");
        assertTrue(ConservatorRules.half(2, 5) > ConservatorRules.half(2, 3), "a wide plinth reaches further");
        assertTrue(ConservatorRules.half(0, 3) < ConservatorRules.half(1, 3));
        Reserves.Box b = ConservatorRules.box(10, 64, -3, 4);
        assertTrue(b.contains(14, 60, 1));
        assertFalse(b.contains(15, 64, -3));
        assertEquals(9 * 9 * 9, b.volume());
    }

    @Test
    void ordersParseAndCost() {
        assertEquals(Order.HOLD.bit() | Order.BOLT.bit(), ConservatorRules.parse("hold, bolt"));
        assertEquals(ConservatorRules.ALL, ConservatorRules.parse("all"));
        assertEquals(0, ConservatorRules.parse("none"));
        assertEquals(-1, ConservatorRules.parse("hold,moat"));
        assertEquals(java.util.List.of("hold", "unsnared"), ConservatorRules.ids(Order.HOLD.bit() | Order.UNSNARED.bit()));
        assertFalse(ConservatorRules.has(ConservatorRules.HOUSE_DEFAULT, Order.PLUMB));
        assertEquals(7, Order.values().length);
        double one = ConservatorRules.upkeep(Order.HOLD.bit(), 729), all = ConservatorRules.upkeep(ConservatorRules.ALL, 729);
        assertEquals(7 * one, all, 1e-9, "each order pays its own way");
        assertTrue(ConservatorRules.upkeep(Order.HOLD.bit(), 4913) > one, "a bigger box costs more");
        assertEquals(0, ConservatorRules.upkeep(0, 4913));
    }

    @Test
    void theShellIsTheOuterSkin() {
        Reserves.Box b = ConservatorRules.box(0, 0, 0, 2);
        assertEquals(5 * 5 * 5 - 3 * 3 * 3, ConservatorRules.shellSize(b));
        assertTrue(ConservatorRules.shell(b, 2, 0, 0));
        assertFalse(ConservatorRules.shell(b, 1, 1, 1));
        assertTrue(ConservatorRules.meet(b, ConservatorRules.box(4, 0, 0, 2)));
        assertFalse(ConservatorRules.meet(b, ConservatorRules.box(5, 0, 0, 2)));
    }

    @Test
    void aRegrowingBlockPushesYouOutTheNearSide() {
        assertArrayEquals(new int[] {0, 1, 0}, ConservatorRules.pushOut(0, 0, 0));
        assertArrayEquals(new int[] {1, 0, 0}, ConservatorRules.pushOut(0.4, 0.1, 0.2));
        assertArrayEquals(new int[] {0, 0, -1}, ConservatorRules.pushOut(0.1, 0, -0.45));
        assertArrayEquals(new int[] {0, -1, 0}, ConservatorRules.pushOut(0, -0.4, 0.1));
    }

    @Test
    void itIsAnOrdinaryModuleThatDoesntCountTowardTheGrandWorks() {
        assertFalse(ModuleKind.CONSERVATOR.grand());
        assertFalse(ModuleKind.ordinary().contains(ModuleKind.CONSERVATOR));
        assertEquals(ModuleKind.CONSERVATOR, ModuleKind.byId("conservator"));
    }
}
