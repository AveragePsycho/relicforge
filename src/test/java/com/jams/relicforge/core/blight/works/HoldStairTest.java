package com.jams.relicforge.core.blight.works;

import com.jams.relicforge.core.blight.HoldPlan;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** rf233: the stair down a Hold's first shaft walks, and its rooms carry their machinery. */
class HoldStairTest {
    @Test
    void eachStepIsEdgeOnToTheNextAndFacesTheWayUp() {
        int top = 17, bottom = 0;
        Map<Integer, List<int[]>> steps = new HashMap<>();
        Map<Integer, int[]> facing = new HashMap<>();
        for (HoldStair.Cell c : HoldStair.cells(top, bottom)) {
            assertTrue(Math.hypot(c.dx(), c.dz()) <= HoldStair.RADIUS, "inside the shaft");
            if (c.kind() != HoldStair.Kind.STEP) {
                assertEquals(0, c.dx());
                assertEquals(0, c.dz());
                continue;
            }
            steps.computeIfAbsent(c.y(), k -> new ArrayList<>()).add(new int[]{c.dx(), c.dz()});
            facing.put(c.y(), new int[]{c.fx(), c.fz()});
            assertEquals(1, Math.abs(c.fx()) + Math.abs(c.fz()), "a step faces one way");
        }
        assertEquals(top - bottom + 1, steps.size(), "a step every block");
        for (int y = bottom; y < top; y++) {
            // Some cell of this step sits edge-on to a cell of the one above, in the way the step faces.
            boolean touches = false;
            int[] f = facing.get(y);
            for (int[] a : steps.get(y)) for (int[] b : steps.get(y + 1)) touches |= a[0] + f[0] == b[0] && a[1] + f[1] == b[1];
            assertTrue(touches, "step " + y + " leads up to " + (y + 1));
            assertTrue(steps.get(y).size() >= 2, "each step at least two wide");
        }
        // Headroom: nothing of the stair over a step for the next five blocks.
        for (int y = bottom; y <= top; y++)
            for (int[] a : steps.get(y))
                for (int dy = 1; dy <= 5 && y + dy <= top; dy++)
                    for (int[] b : steps.get(y + dy)) assertFalse(a[0] == b[0] && a[1] == b[1], "headroom over step " + y);
    }

    @Test
    void deeperRoomsArmTheirMachinery() {
        int[] shallow = count(0), deep = count(2);
        assertTrue(shallow[0] > 0, "thorn cells on the first floor");
        assertTrue(deep[1] > shallow[1], "more turrets deeper: " + shallow[1] + " vs " + deep[1]);
        assertTrue(deep[2] >= shallow[2], "mortars deeper");
    }

    private static int[] count(int index) {
        int[] n = new int[3];
        for (long seed = 1; seed <= 6; seed++) {
            HoldPlan.Floor f = HoldPlan.floor(seed, index, 60, new HoldPlan.Spokes(6, 0.4, List.of(
                    new HoldPlan.Mirror(0.4, HoldPlan.Room.LARDER), new HoldPlan.Mirror(0.4 + Math.PI, HoldPlan.Room.NEST))));
            for (Shape.Cell c : HoldWorks.floor(f).shape().cells()) {
                if (c.part() == Part.THORN) n[0]++;
                if (c.part() == Part.TURRET) n[1]++;
                if (c.part() == Part.MORTAR) n[2]++;
            }
        }
        return n;
    }
}
