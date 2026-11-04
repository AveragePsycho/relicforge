package com.jams.relicforge.core;

import com.jams.relicforge.core.secret.FloorLayout;
import com.jams.relicforge.core.secret.ResearchPlan;
import com.jams.relicforge.core.secret.ResearchPlan.Kind;
import org.junit.jupiter.api.Test;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** The alien lab, step 4: the production halls (core.secret.ProductionHalls). */
class ProductionHallsTest {
    @Test
    void theLinesAreLaidAndCanBeReached() {
        int wings = 0, lines = 0, defender = 0, rune = 0, specimen = 0;
        for (long seed = 1; seed <= 24; seed++) {
            FloorLayout l = FloorLayout.roll(seed * 7919, 0);
            ResearchPlan p = ResearchPlan.of(l);
            for (FloorLayout.Socket s : l.sockets)
                if (s.department() == FloorLayout.Department.ROBOTICS || s.department() == FloorLayout.Department.RUNICS
                        || s.department() == FloorLayout.Department.BIOLOGY) wings++;
            boolean[] r = FloorLayoutTest.reach(p);
            for (ResearchPlan.Line line : p.lines) {
                lines++;
                switch (line.kind()) {
                    case "defender" -> defender++;
                    case "rune" -> rune++;
                    default -> specimen++;
                }
                int[] v = line.valve();
                assertEquals(Kind.LINE_VALVE, p.at(v[0], v[1], v[2]));
                assertTrue(FloorLayoutTest.beside(p, r, v), "the valve of " + line.kind() + ", seed " + seed);
                int[] e = line.end();
                if (line.kind().equals("defender")) {
                    assertTrue(p.standable(e[0], e[1], e[2]), "the defender pad, seed " + seed);
                    assertTrue(r[FloorLayoutTest.idx(e[0], e[1], e[2])], "the defender pad reached, seed " + seed);
                }
                assertTrue(line.length() > 10, "a line's length " + line.length());
                // "A working lab" step 3: its hopper is reached, and its machine writ lies in walkable catwalk floor.
                int li = p.lines.indexOf(line);
                int[] o = p.outputs.get(li);
                assertEquals(Kind.OUTPUT, p.at(o[0], o[1], o[2]));
                assertTrue(FloorLayoutTest.beside(p, r, o), "the hopper of " + line.kind() + ", seed " + seed);
                int writ = 0;
                for (ResearchPlan.MachineWrit w : p.machineWrits) if (w.line() == li) {
                    writ++;
                    assertEquals(line.kind(), w.kind());
                    assertTrue(Math.max(w.x1() - w.x0(), w.z1() - w.z0()) >= 10, "a writ the line's length");
                    for (int x = w.x0(); x <= w.x1(); x++) for (int z = w.z0(); z <= w.z1(); z++)
                        assertTrue(p.standable(x, ResearchPlan.FLOOR + 1, z), "writ floor walkable at " + x + "," + z + ", seed " + seed);
                }
                assertEquals(1, writ);
                // Belt lines ride on belts all the way; the specimen track runs through open air.
                for (double d = 0; d <= line.length(); d += 0.5) {
                    double[] at = line.along(d);
                    int x = (int) Math.floor(at[0]), y = (int) Math.floor(at[1]), z = (int) Math.floor(at[2]);
                    if (line.kind().equals("specimen")) assertEquals(Kind.AIR, p.at(x, y, z), "track at " + d);
                    else assertEquals(Kind.BELT, p.at(x, y, z), line.kind() + " belt at " + d + ", seed " + seed);
                }
            }
        }
        assertTrue(lines >= wings * 3 / 4, lines + " lines in " + wings + " wings");
        assertTrue(defender > 0 && rune > 0 && specimen > 0, defender + " " + rune + " " + specimen);
    }

    @Test
    void partsRideAlongThePath() {
        ResearchPlan.Line l = new ResearchPlan.Line("rune", List.of(new double[] {0, 0, 0}, new double[] {10, 0, 0}, new double[] {10, 0, 5}),
                4, new int[3], new int[3], 0, new int[6]);
        assertEquals(15, l.length(), 1e-9);
        assertArrayEquals(new double[] {4, 0, 0}, l.along(4), 1e-9);
        assertArrayEquals(new double[] {10, 0, 2}, l.along(12), 1e-9);
        assertArrayEquals(new double[] {10, 0, 5}, l.along(99), 1e-9);
        assertArrayEquals(new double[] {0, 0, 0}, l.along(-3), 1e-9);
    }
}
