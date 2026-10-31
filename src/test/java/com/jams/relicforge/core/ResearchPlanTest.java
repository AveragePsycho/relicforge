package com.jams.relicforge.core;

import com.jams.relicforge.core.secret.ResearchPlan;
import com.jams.relicforge.core.secret.ResearchPlan.Kind;
import org.junit.jupiter.api.Test;

import java.util.ArrayDeque;
import java.util.Deque;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Secrets step 4: the Research Floor can be walked from the lift to every room, valve, cabinet and tag. */
class ResearchPlanTest {
    static final ResearchPlan P = ResearchPlan.PLAN;
    static final int Y = ResearchPlan.FLOOR + 1;

    static boolean[][] reach() {
        boolean[][] seen = new boolean[ResearchPlan.X][ResearchPlan.Z];
        Deque<int[]> q = new ArrayDeque<>();
        q.add(new int[] {P.arrival[0], P.arrival[2]});
        seen[P.arrival[0]][P.arrival[2]] = true;
        while (!q.isEmpty()) {
            int[] c = q.poll();
            for (int[] d : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                int x = c[0] + d[0], z = c[1] + d[1];
                if (x < 0 || z < 0 || x >= ResearchPlan.X || z >= ResearchPlan.Z || seen[x][z] || !P.standable(x, Y, z)) continue;
                seen[x][z] = true;
                q.add(new int[] {x, z});
            }
        }
        return seen;
    }

    static boolean besideReached(boolean[][] r, int x, int z) {
        for (int[] d : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
            int a = x + d[0], b = z + d[1];
            if (a >= 0 && b >= 0 && a < ResearchPlan.X && b < ResearchPlan.Z && r[a][b]) return true;
        }
        return false;
    }

    @Test
    void everythingCanBeWalkedTo() {
        assertTrue(P.standable(P.arrival[0], P.arrival[1], P.arrival[2]), "arrival");
        boolean[][] r = reach();
        assertTrue(besideReached(r, P.lift[0], P.lift[2]), "the lift back");
        assertTrue(besideReached(r, P.testing[0], 2), "the testing wing door");
        assertTrue(besideReached(r, P.chair[0], P.chair[2]), "the office chair");
        for (ResearchPlan.Cell c : P.cells) {
            if (c.valve() == null) continue;
            assertEquals(Kind.VALVE, P.at(c.valve()[0], c.valve()[1], c.valve()[2]));
            assertTrue(besideReached(r, c.valve()[0], c.valve()[2]), "valve of cell " + c.index());
            assertTrue(P.at(55, Y, (c.z0() + c.z1()) / 2) == Kind.CELL_GLASS, "cell " + c.index() + " behind glass");
        }
        for (int[] cab : P.cabinets) assertTrue(besideReached(r, cab[0], cab[2]), "cabinet at " + cab[0] + "," + cab[2]);
        for (ResearchPlan.Tag t : P.tags) {
            assertTrue(r[t.x()][t.z()] || besideReached(r, t.x(), t.z()), "tag");
            assertEquals(Kind.WALL, P.at(t.x() - 1, t.y(), t.z()), "a tag hangs on a wall");
        }
        // Nobody can walk into a cell.
        for (ResearchPlan.Cell c : P.cells) assertTrue(!r[(c.x0() + c.x1()) / 2][(c.z0() + c.z1()) / 2], "cell " + c.index() + " is shut");
    }
}
