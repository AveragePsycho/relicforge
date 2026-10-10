package com.jams.relicforge.core.blight.works;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** rf222: vents run through walls at floor height, open on both sides, and every Hive has some. */
class VentTest {
    private static boolean open(Part p) {
        return p == null || p == Part.AIR || p == Part.CUT;
    }

    @Test
    void ventsRunThroughWallsOnFloors() {
        for (long id = 1; id <= 24; id++) {
            HivePlan.Plan p = HivePlan.plan(id);
            int total = 0;
            for (HivePlan.Kind k : HivePlan.Kind.values()) {
                Shape s = HiveLayout.shape(p, k, 200);
                for (Shape.Cell c : s.cells()) {
                    if (c.part() != Part.VENT) continue;
                    total++;
                    Part below = s.at(c.x(), c.y() - 1, c.z());
                    assertTrue(below != null && (below.built || below == Part.FILL), "a vent stands on a floor: " + c);
                    // Along one axis it reaches open space at both ends within two blocks.
                    boolean through = false;
                    for (int axis = 0; axis < 2 && !through; axis++) {
                        int dx = axis == 0 ? 1 : 0, dz = 1 - dx;
                        int a = 1, b = 1;
                        while (a <= 2 && s.at(c.x() - dx * a, c.y(), c.z() - dz * a) == Part.VENT) a++;
                        while (b <= 2 && s.at(c.x() + dx * b, c.y(), c.z() + dz * b) == Part.VENT) b++;
                        through = open(s.at(c.x() - dx * a, c.y(), c.z() - dz * a)) && open(s.at(c.x() + dx * b, c.y(), c.z() + dz * b));
                    }
                    assertTrue(through, "a vent goes through: " + c);
                }
            }
            assertTrue(total > 0, "Hive " + id + " has vents");
        }
    }
}
