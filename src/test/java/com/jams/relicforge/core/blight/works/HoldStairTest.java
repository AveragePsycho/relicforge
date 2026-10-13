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
        Map<Integer, List<int[]>> facing = new HashMap<>();
        for (HoldStair.Cell c : HoldStair.cells(top, bottom)) {
            assertTrue(Math.hypot(c.dx(), c.dz()) <= HoldStair.RADIUS, "inside the shaft");
            if (c.kind() != HoldStair.Kind.STEP && c.kind() != HoldStair.Kind.LANDING) {
                assertEquals(0, c.dx());
                assertEquals(0, c.dz());
                continue;
            }
            steps.computeIfAbsent(c.y(), k -> new ArrayList<>()).add(new int[]{c.dx(), c.dz()});
            facing.computeIfAbsent(c.y(), k -> new ArrayList<>()).add(new int[]{c.fx(), c.fz()});
            assertEquals(1, Math.abs(c.fx()) + Math.abs(c.fz()), "a step faces one way");
        }
        assertEquals(top - bottom + 1, steps.size(), "a step every block");
        for (int y = bottom; y < top; y++) {
            // Some cell of this step sits edge-on to a cell of the one above, in the way that cell faces.
            boolean touches = false;
            List<int[]> cells = steps.get(y), faces = facing.get(y);
            for (int i = 0; i < cells.size(); i++) {
                int[] a = cells.get(i), f = faces.get(i);
                for (int[] b : steps.get(y + 1)) touches |= a[0] + f[0] == b[0] && a[1] + f[1] == b[1];
            }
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
    void noStepFacesTheWrongWay() {
        // rf330: a step's high side never points at a step below it or along its own, and its low side never at one above.
        int top = 17, bottom = 0;
        Map<Long, Integer> at = new HashMap<>();
        List<HoldStair.Cell> steps = new ArrayList<>();
        int landings = 0;
        for (HoldStair.Cell c : HoldStair.cells(top, bottom)) {
            if (c.kind() != HoldStair.Kind.STEP && c.kind() != HoldStair.Kind.LANDING) continue;
            steps.add(c);
            if (c.kind() == HoldStair.Kind.LANDING) landings++;
            at.put(key(c.dx(), c.dz(), c.y()), c.y());
        }
        // rf332 (Jams): the outer corners with nothing to rise to are slabs, one on each diagonal step.
        assertEquals((top - bottom + 1 + 1) / 2, landings, "a landing on each diagonal step");
        for (HoldStair.Cell c : steps) {
            if (c.kind() == HoldStair.Kind.LANDING) {
                assertEquals(3, Math.abs(c.dx()) + Math.abs(c.dz()), "a landing is an outer corner: " + c);
                continue;
            }
            Integer up = at.get(key(c.dx() + c.fx(), c.dz() + c.fz(), c.y() + 1));
            if (c.y() < top) assertNotNull(up, "a stair block rises to the step above: " + c);
            for (int dy = -1; dy <= 1; dy++) {
                Integer front = at.get(key(c.dx() + c.fx(), c.dz() + c.fz(), c.y() + dy));
                Integer back = at.get(key(c.dx() - c.fx(), c.dz() - c.fz(), c.y() + dy));
                assertTrue(front == null || front > c.y(), "step at " + c + " faces down or along its own step");
                assertTrue(back == null || back <= c.y(), "step at " + c + " has a higher step behind it");
            }
        }
    }

    private static long key(int x, int z, int y) {
        return Shape.key(x, y, z);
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
