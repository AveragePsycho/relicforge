package com.jams.relicforge.core.withheld;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The 2026-12-10 Vault entrance rework: V1's counterweight and V4's knot keep their shapes' promises. */
class EntranceShapesTest {
    @Test
    void counterweightStandsTallAndLeans() {
        assertEquals(Counterweight.Part.WEIGHT, Counterweight.part(0, 0, 4));
        assertEquals(Counterweight.Part.STILE, Counterweight.part(Counterweight.U - 1, 0, 5));
        assertNull(Counterweight.part(Counterweight.U + 1, 0, 5), "nothing past the frame");
        assertNotNull(Counterweight.part(0, 0, Counterweight.TALL + 4), "the yoke");
        double[] eye = Counterweight.eye();
        assertTrue(eye[1] - Counterweight.SUNK > 40, "it stands well over the land");
        assertTrue(eye[2] > 8, "its top leans toward +z");
        int[] b = Counterweight.bounds();
        assertTrue(eye[1] <= b[4] && eye[2] <= b[5], "the box holds its eye");
        // local and world turn back into each other
        double[] w = Counterweight.world(3, -2, 20), l = Counterweight.local(w[0], w[1], w[2]);
        assertEquals(3, l[0], 1e-9);
        assertEquals(-2, l[1], 1e-9);
        assertEquals(20, l[2], 1e-9);
    }

    @Test
    void groundHeavesInARimAndSinksInside() {
        assertTrue(Counterweight.heave(Counterweight.RIM, 3) > 5, "the rim stands up");
        assertTrue(Counterweight.heave(0, 3) < 0, "a pit round its foot");
        assertTrue(Double.isNaN(Counterweight.heave(Counterweight.REACH + 2, 3)), "the land past the rim is left alone");
        assertTrue(Math.abs(Counterweight.heave(Counterweight.REACH - 1, 3)) < 1, "the rim dies away into the land");
        assertEquals(0, Counterweight.churn(60, 60));
    }

    @Test
    void hatchStandsClearInFrontOfTheFoot() {
        // the door's column at ground height is outside the arbor
        double[] q = Counterweight.local(0, Counterweight.SUNK + 0.5, -Counterweight.HATCH);
        assertNull(Counterweight.part(q[0], q[1], q[2]));
    }

    @Test
    void knotHangsUnderItsCollarAndItsEndRunsOut() {
        List<double[]> tied = KnotPath.tied(), loose = KnotPath.loose();
        double[] start = tied.get(0);
        assertEquals(0, start[0], 1e-9);
        assertEquals(KnotPath.COLLAR_Z, start[2], 0.5, "the standing part comes down through the collar");
        for (double[] p : tied) assertTrue(Math.abs(p[1]) <= KnotPath.RISE + 1e-9 && Math.hypot(p[0], p[2]) <= 3 * KnotPath.SCALE + 1e-9);
        double[] last = tied.get(tied.size() - 1), first = loose.get(0);
        assertTrue(Math.hypot(first[0] - last[0], first[2] - last[2]) < 1.5, "the loose end carries on from the knot");
        double[] end = loose.get(loose.size() - 1);
        assertTrue(Math.hypot(end[0], end[2]) > 3 * KnotPath.SCALE, "and runs out past it");
        int[] d = KnotPath.door();
        assertTrue(d[1] > KnotPath.RISE * 0 + 1 && d[1] + 2 <= KnotPath.HANG, "the door is over the knot and under the island");
    }
}
