package com.jams.relicforge.core;

import com.jams.relicforge.core.rune.Program;
import com.jams.relicforge.core.rune.RuneBook;
import com.jams.relicforge.core.rune.works.Cell;
import com.jams.relicforge.core.rune.works.ModuleKind;
import com.jams.relicforge.core.rune.works.Rubbing;
import com.jams.relicforge.core.rune.works.Shapes;
import com.jams.relicforge.core.rune.works.Side;
import com.jams.relicforge.core.rune.works.Terrain;
import com.jams.relicforge.core.rune.works.Works;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Runeworks step 5 (rf354): the Bore's and Reaper's shapes, the Gather port, and rubbings turning to fit. */
class WorksFieldTest {
    @Test
    void aBoreIsAFlatRingRoundAHole() {
        WorksTest.World w = new WorksTest.World();
        w.box(-2, 0, -2, 2, 0, 2, 1).clear(-1, 0, -1, 1, 0, 1);
        Shapes.Shape s = Shapes.find(ModuleKind.BORE, w, new Cell(0, 0, 2), Side.UP);
        assertTrue(s.ok(), s.problem());
        assertEquals(3, s.size(), "a 3-wide hole");
        assertEquals(9, s.space().size());
        assertEquals(1, s.tier());
        // A corner of the ring works as the keystone too.
        assertTrue(Shapes.find(ModuleKind.BORE, w, new Cell(-2, 0, -2), Side.UP).ok());
        assertEquals("bore_top", Shapes.find(ModuleKind.BORE, w, new Cell(0, 0, 2), Side.SOUTH).problem());
        w.kinds.remove(new Cell(2, 0, 0));
        assertEquals("bore_ring", Shapes.find(ModuleKind.BORE, w, new Cell(0, 0, 2), Side.UP).problem());

        WorksTest.World small = new WorksTest.World();
        small.box(-1, 0, -1, 1, 0, 1, 0).clear(0, 0, 0, 0, 0, 0);
        Shapes.Shape one = Shapes.find(ModuleKind.BORE, small, new Cell(1, 0, 0), Side.UP);
        assertTrue(one.ok(), one.problem());
        assertEquals(1, one.size());
        small.put(0, 0, 0, Terrain.Kind.SOLID);
        assertEquals("bore_hole", Shapes.find(ModuleKind.BORE, small, new Cell(1, 0, 0), Side.UP).problem());
    }

    @Test
    void aReaperRingsAFieldAndCarvesOutside() {
        WorksTest.World w = new WorksTest.World();
        w.box(-2, 0, -2, 2, 0, 2, 0).clear(-1, 0, -1, 1, 0, 1);
        for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) w.put(x, 0, z, Terrain.Kind.SOLID);
        Shapes.Shape s = Shapes.find(ModuleKind.REAPER, w, new Cell(0, 0, 2), Side.SOUTH);
        assertTrue(s.ok(), s.problem());
        assertEquals(9, s.size());
        assertTrue(s.space().contains(new Cell(0, 0, 0)));
        assertEquals("reaper_side", Shapes.find(ModuleKind.REAPER, w, new Cell(0, 0, 2), Side.UP).problem());
        assertEquals("reaper_field", Shapes.find(ModuleKind.REAPER, w, new Cell(0, 0, 2), Side.EAST).problem(),
                "carved facing along the ring, its back is more ring");
        // A gap in the ring lets the field run on past the cap.
        w.kinds.remove(new Cell(2, 0, 0));
        assertEquals("reaper_ring", Shapes.find(ModuleKind.REAPER, w, new Cell(0, 0, 2), Side.SOUTH).problem());
    }

    @Test
    void aMuffleRuneBesideAModulesOwnKeepsItAModuleAndSilencesIt() throws Exception {
        RuneBook book = RuneTest.shipped();
        var r = WorksTest.compile(book, "crush", "muffle");
        Program p = r.program();
        assertNotNull(p, String.valueOf(r.problems()));
        assertEquals(ModuleKind.CRUSH, Works.module(p));
        assertTrue(p.mods().muffled());
        assertFalse(WorksTest.compile(book, "crush").program().mods().muffled());
    }

    @Test
    void gatherIsAPortOfItsOwn() throws Exception {
        RuneBook book = RuneTest.shipped();
        Program g = WorksTest.compile(book, "filter", "gather").program();
        assertNotNull(g);
        assertEquals(Works.Role.GATHER, Works.role(g));
        assertTrue(Works.Role.GATHER.port() && Works.Role.GATHER.sorts());
        assertTrue(Works.filtered(g));
        assertEquals(ModuleKind.BORE, Works.module(WorksTest.compile(book, "bore").program()));
        assertEquals(ModuleKind.REAPER, Works.module(WorksTest.compile(book, "reaper").program()));
    }

    @Test
    void aWholeModuleRubbingTurnsWithItsKeystone() {
        Rubbing.Entry key = new Rubbing.Entry(0, 0, 0, Side.EAST, List.of("a"));
        Rubbing.Entry port = new Rubbing.Entry(0, 1, -1, Side.NORTH, List.of("b", "c"));
        Rubbing.Copy side = new Rubbing.Copy(true, Side.EAST, Side.SOUTH, List.of(key, port));
        assertEquals(3, side.strokes());
        // Laid on a south face: a quarter turn clockwise, so north becomes east and -z becomes +x.
        List<Rubbing.Entry> south = Rubbing.place(side, Side.SOUTH, Side.WEST);
        assertEquals(Side.SOUTH, south.get(0).face());
        assertEquals(new Rubbing.Entry(1, 1, 0, Side.EAST, List.of("b", "c")), south.get(1));
        assertNull(Rubbing.place(side, Side.UP, Side.NORTH), "a side keystone goes on a side");
        assertEquals(side.entries(), Rubbing.place(side, Side.EAST, Side.NORTH), "laid as taken, unturned");

        // A keystone on top turns with the way the player faces.
        Rubbing.Copy top = new Rubbing.Copy(true, Side.UP, Side.NORTH, List.of(new Rubbing.Entry(0, 0, 0, Side.UP, List.of("a")), port));
        assertNull(Rubbing.place(top, Side.EAST, Side.NORTH));
        assertEquals(new Rubbing.Entry(0, 1, 1, Side.SOUTH, List.of("b", "c")), Rubbing.place(top, Side.UP, Side.SOUTH).get(1));

        // One face goes on any face.
        Rubbing.Copy one = new Rubbing.Copy(false, Side.UP, Side.NORTH, List.of(new Rubbing.Entry(0, 0, 0, Side.UP, List.of("x"))));
        assertEquals(Side.WEST, Rubbing.place(one, Side.WEST, Side.EAST).get(0).face());
        for (Side s : Side.FLAT) assertEquals(s, Rubbing.turn(s, 4));
        assertEquals(3, Rubbing.quarters(Side.NORTH, Side.WEST));
    }
}
