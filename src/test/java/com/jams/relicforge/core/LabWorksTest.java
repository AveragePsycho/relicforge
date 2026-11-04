package com.jams.relicforge.core;

import com.jams.relicforge.core.secret.FloorLayout;
import com.jams.relicforge.core.secret.HouseMains;
import com.jams.relicforge.core.secret.ResearchPlan;
import com.jams.relicforge.core.secret.ResearchPlan.Kind;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** "A working lab" step 4: the room machines (core.secret.LabWorks) are whole, reachable, and in nearly every wing. */
class LabWorksTest {
    @Test
    void roomMachinesStandWholeAndAreInNearlyEveryWing() {
        Map<String, int[]> seen = new HashMap<>();   // kind -> {wings that should have it, wings that do}
        for (long seed = 0; seed < 24; seed++)
            for (int shift = 0; shift <= 1; shift++) {
                FloorLayout l = FloorLayout.roll(seed, 0);
                if (shift > 0) l = FloorLayout.refile(l, seed, shift, new boolean[8]);
                ResearchPlan p = ResearchPlan.of(l);
                String at = " (seed " + seed + " shift " + shift + ")";
                for (FloorLayout.Socket s : l.sockets) {
                    if (s.department() == null) continue;
                    for (String k : switch (s.department()) {
                        case PHYSICS -> new String[] {"beam", "capacitor"};
                        case LINGUISTICS -> new String[] {"press", "typesetter"};
                        case BIOLOGY -> new String[] {"incubator"};
                        case RUNICS -> new String[] {"attuner"};
                        case ROBOTICS -> new String[] {"test_rig"};
                        default -> new String[0];
                    }) seen.computeIfAbsent(k, x -> new int[2])[0]++;
                }
                for (int i = 0; i < p.works.size(); i++) {
                    ResearchPlan.Works w = p.works.get(i);
                    seen.computeIfAbsent(w.kind(), x -> new int[2])[1]++;
                    int[] b = w.box();
                    int sock = socketAt(l, (b[0] + b[3]) / 2, (b[2] + b[5]) / 2);
                    assertTrue(sock >= 0 && l.sockets.get(sock).department() != null, w.kind() + " stands in a department wing" + at);
                    assertFalse(w.parts().isEmpty(), w.kind() + " has parts" + at);
                    if (w.output() != null) {
                        int[] o = w.output();
                        assertEquals(Kind.OUTPUT, p.at(o[0], o[1], o[2]), w.kind() + "'s hopper" + at);
                        boolean reach = false;
                        for (int[] d : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) reach |= p.standable(o[0] + d[0], ResearchPlan.FLOOR + 1, o[2] + d[1]);
                        assertTrue(reach, w.kind() + "'s hopper can be reached" + at);
                    }
                    if (w.kind().equals("beam")) {
                        int[] f = w.focus();
                        for (int y = f[1]; y < b[4] - 1; y++) assertEquals(Kind.AIR, p.at(f[0], y, f[2]), "the beam's column is open at y " + y + at);
                        for (int[] lens : w.parts()) assertEquals(Kind.LENS, p.at(lens[0], lens[1], lens[2]), "a lens" + at);
                        assertEquals(16, w.parts().size(), "two rings of eight lenses" + at);
                    }
                    if (w.kind().equals("press")) assertEquals(Kind.GRINDER, p.at(w.focus()[0], w.focus()[1], w.focus()[2]), "the press's die" + at);
                    // Its writ: carved in a walkway floor that's open above.
                    int writs = 0;
                    for (ResearchPlan.MachineWrit mw : p.machineWrits) {
                        if (mw.works() != i) continue;
                        writs++;
                        assertEquals(w.kind(), mw.kind());
                        for (int x = mw.x0(); x <= mw.x1(); x++) for (int z = mw.z0(); z <= mw.z1(); z++) {
                            assertNotEquals(Kind.AIR, p.at(x, ResearchPlan.FLOOR, z), "writ floor at " + x + "," + z + at);
                            assertEquals(Kind.AIR, p.at(x, ResearchPlan.FLOOR + 1, z), "writ floor clear above at " + x + "," + z + at);
                        }
                    }
                    assertEquals(1, writs, w.kind() + " has one writ" + at);
                    assertTrue(HouseMains.worksLoad(w.kind()) > 0);
                }
            }
        for (var e : seen.entrySet()) {
            int[] n = e.getValue();
            assertTrue(n[1] >= n[0] * 0.75, e.getKey() + " built in " + n[1] + " of " + n[0] + " wings");
        }
    }

    private static int socketAt(FloorLayout l, int x, int z) {
        int span = FloorLayout.TILE + FloorLayout.STREET;
        int col = Math.floorDiv(x, span), row = Math.floorDiv(z, span);
        for (FloorLayout.Socket s : l.sockets) if (s.col() == col && s.row() == row) return s.index();
        return -1;
    }
}
