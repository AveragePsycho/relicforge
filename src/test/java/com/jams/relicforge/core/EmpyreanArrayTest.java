package com.jams.relicforge.core;

import com.jams.relicforge.core.rank.EmpyreanArray;
import com.jams.relicforge.core.rank.EmpyreanArray.House;
import com.jams.relicforge.core.rank.EmpyreanArray.Witness;
import com.jams.relicforge.core.rank.Transcendence;
import com.jams.relicforge.core.rune.works.Cell;
import com.jams.relicforge.core.rune.works.ModuleKind;
import com.jams.relicforge.core.rune.works.Shapes;
import com.jams.relicforge.core.rune.works.Side;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** The Empyrean Array (Transcendent): Witness Spires, which of them stand for an Engine, and the Climb. */
class EmpyreanArrayTest {
    /** A 3 by 3 Resonant column round (0, 0) from y 0 up {@code h} rows; its keystone at (0, 0, 1), facing south. */
    private static WorksTest.World column(int h) {
        WorksTest.World w = new WorksTest.World();
        w.box(-1, 0, -1, 1, h - 1, 1, 2);
        return w;
    }

    @Test
    void aWitnessIsATallSolidColumn() {
        Shapes.Shape s = Shapes.find(ModuleKind.WITNESS, column(40), new Cell(0, 0, 1), Side.SOUTH);
        assertTrue(s.ok(), s.problem());
        assertEquals(40, s.size());
        assertEquals(9 * 40, s.blocks().size());
        assertEquals(2, s.tier());
        assertEquals("witness_short", Shapes.find(ModuleKind.WITNESS, column(39), new Cell(0, 0, 1), Side.SOUTH).problem());
        assertEquals("witness_side", Shapes.find(ModuleKind.WITNESS, column(40), new Cell(0, 0, 1), Side.UP).problem());
        // Carved on a corner: the block in from it isn't the column's middle row, so it's a 3 by 3 off to one side.
        assertFalse(Shapes.find(ModuleKind.WITNESS, column(40), new Cell(1, 0, 1), Side.SOUTH).ok());
        // A hollow core low down breaks it.
        WorksTest.World hollow = column(40);
        hollow.kinds.remove(new Cell(0, 2, 0));
        assertFalse(Shapes.find(ModuleKind.WITNESS, hollow, new Cell(0, 0, 1), Side.SOUTH).ok());
        // Rows past 128 don't count.
        assertEquals(EmpyreanArray.WITNESS_MAX, Shapes.find(ModuleKind.WITNESS, column(140), new Cell(0, 0, 1), Side.SOUTH).size());
    }

    @Test
    void quartersGoRoundTheCompass() {
        assertEquals(0, EmpyreanArray.quarter(0, -100)); // north
        assertEquals(1, EmpyreanArray.quarter(100, 0)); // east
        assertEquals(2, EmpyreanArray.quarter(0, 100)); // south
        assertEquals(3, EmpyreanArray.quarter(-100, 0)); // west
        assertEquals(0, EmpyreanArray.quarter(40, -100));
        assertFalse(EmpyreanArray.placed(100, 0));
        assertTrue(EmpyreanArray.placed(1000, 0));
        assertFalse(EmpyreanArray.placed(5000, 0));
    }

    private static Witness w(int q, double d, House h, double banked, boolean tithed, boolean dark) {
        return new Witness(q, d, h, banked, tithed, dark);
    }

    @Test
    void oneWitnessAQuarterEachForAHouse() {
        double full = Transcendence.SPIRE_MANA;
        List<Witness> all = List.of(
                w(0, 1000, House.STACKS, full, true, false),
                w(0, 900, House.DEEP, 10, false, false), // a weaker second in the north: left out
                w(1, 1000, House.STACKS, full, true, false), // the Stacks already stand in the north
                w(1, 1200, House.HIVE, full, true, false),
                w(2, 500, House.DEEP, full, true, false), // too near
                w(2, 2000, House.DEEP, full, false, false),
                w(3, 3000, House.ANNEX, full, true, false));
        Map<Integer, Witness> standing = EmpyreanArray.standing(all);
        assertEquals(4, standing.size());
        assertEquals(House.STACKS, standing.get(0).house());
        assertEquals(House.HIVE, standing.get(1).house());
        assertEquals(House.DEEP, standing.get(2).house());
        assertEquals("witness_tithe", EmpyreanArray.kindles(standing));
        assertTrue(EmpyreanArray.allLit(standing));

        Map<Integer, Witness> three = EmpyreanArray.standing(all.subList(0, 4));
        assertEquals("witnesses", EmpyreanArray.kindles(three));
        assertFalse(EmpyreanArray.allLit(three));

        Map<Integer, Witness> ready = EmpyreanArray.standing(List.of(w(0, 1000, House.STACKS, full, true, false),
                w(1, 1000, House.HIVE, full, true, false), w(2, 1000, House.DEEP, full, true, true),
                w(3, 1000, House.ANNEX, full - 5, true, false)));
        assertEquals("witness_mana", EmpyreanArray.kindles(ready));
        assertFalse(EmpyreanArray.allLit(ready), "one is dark");
    }

    @Test
    void theClimbNeedsBothManaAndTime() {
        assertEquals(0.5, EmpyreanArray.climbed(Transcendence.RITE_MANA / 2.0, Transcendence.CLIMB_SECONDS), 1e-9);
        assertEquals(0.25, EmpyreanArray.climbed(Transcendence.RITE_MANA, Transcendence.CLIMB_SECONDS / 4.0), 1e-9);
        assertEquals(1, EmpyreanArray.climbed(Transcendence.RITE_MANA * 2.0, Transcendence.CLIMB_SECONDS * 2.0), 1e-9);
        assertEquals(Transcendence.RITE_MANA, EmpyreanArray.climbRate() * Transcendence.CLIMB_SECONDS, 1e-6);
        assertEquals(16, EmpyreanArray.course(0, 0, 2).size());
        assertEquals(48, EmpyreanArray.course(0, 0, 6).size());
    }

    @Test
    void theRiftTearsOpenAndShowsItsVoid() {
        long seed = 12345;
        double last = 0;
        for (int age = 1; age <= 80; age++) {
            double o = com.jams.relicforge.core.visual.RiftShape.opening(age);
            assertTrue(o >= last && o <= 1, "opens steadily");
            last = o;
        }
        assertEquals(1, last, 1e-9);
        assertTrue(com.jams.relicforge.core.visual.RiftShape.inside(com.jams.relicforge.core.visual.RiftShape.spine(0, seed), 0, 1, seed));
        assertFalse(com.jams.relicforge.core.visual.RiftShape.inside(5, 0, 1, seed));
        assertFalse(com.jams.relicforge.core.visual.RiftShape.inside(0, 5, 1, seed), "nothing past its ends");
        // Narrower as a slit than torn open, and both edges ragged differently.
        assertTrue(com.jams.relicforge.core.visual.RiftShape.edge(0.2, 1, 0.1, seed) < com.jams.relicforge.core.visual.RiftShape.edge(0.2, 1, 1, seed));
        assertNotEquals(com.jams.relicforge.core.visual.RiftShape.edge(0.3, 1, 1, seed), com.jams.relicforge.core.visual.RiftShape.edge(0.3, -1, 1, seed), 1e-6);
        // Flaps peel out past the edge and off the plane.
        for (int i = 0; i < com.jams.relicforge.core.visual.RiftShape.FLAPS; i++) {
            double[] f = com.jams.relicforge.core.visual.RiftShape.flap(i, 1, 1, seed);
            assertTrue(f[6] > 0.3, "flap " + i + " stands out on its own side");
            assertTrue(f[8] > 0, "flap " + i + " curls off the plane");
        }
    }
}
