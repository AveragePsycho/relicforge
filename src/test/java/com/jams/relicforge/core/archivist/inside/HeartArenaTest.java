package com.jams.relicforge.core.archivist.inside;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jams.relicforge.core.archivist.inside.InsidePlan.Fill;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** The Heart's chamber at work (Region 7, P1A P2A): its plates, its pupil and its rams, and how the chamber draws them. */
class HeartArenaTest {
    static final double CX = Bands.HEART_X + 0.5, CZ = Bands.HEART_Z + 0.5;

    @Test
    void platesCoverTheIrisBetweenSeams() {
        Set<Integer> seen = new HashSet<>();
        int seams = 0;
        for (int x = Bands.HEART_X - 50; x <= Bands.HEART_X + 50; x++) for (int z = Bands.HEART_Z - 50; z <= Bands.HEART_Z + 50; z++) {
            int p = HeartArena.plateAt(x + 0.5, z + 0.5);
            double r = HeartPlan.reach(x + 0.5, z + 0.5);
            if (p >= 0) {
                seen.add(p);
                int[] b = HeartArena.box(p);
                assertTrue(x >= b[0] && x <= b[2] && z >= b[1] && z <= b[3], "plate " + p + "'s box holds its column " + x + "," + z);
                assertTrue(r >= HeartArena.RING_IN[HeartArena.ringOf(p)] && r < HeartArena.RING_OUT[HeartArena.ringOf(p)] + 1);
            } else if (HeartArena.ring(r) >= 0) {
                seams++;
            }
            assertTrue(p < 0 || r > HeartPlan.PUPIL, "no plate in the pupil");
        }
        assertEquals(HeartArena.PLATES, seen.size());
        assertTrue(seams > 0, "seams between the sectors");
        for (int p = 0; p < HeartArena.PLATES; p++) {
            double[] m = HeartArena.middle(p);
            assertEquals(p, HeartArena.plateAt(m[0], m[1]), "plate " + p + "'s middle");
            double a = HeartArena.sectorMid(HeartArena.sectorOf(p));
            assertEquals(p, HeartArena.nearestInRing(HeartArena.ringOf(p), a));
        }
    }

    @Test
    void platesNeverReachTheLedges() {
        for (int i = 0; i < HeartPlan.RIBS; i++) {
            double[] c = HeartPlan.cell(i);
            assertTrue(HeartPlan.reach(c[0], c[1]) - HeartPlan.CELL_R > HeartArena.RING_OUT[HeartArena.RINGS - 1] + 1);
        }
        assertTrue(Bands.HEART_R - HeartPlan.LEDGE_DEEP > HeartArena.RING_OUT[HeartArena.RINGS - 1] + 1);
    }

    @Test
    void aPlateRisesAfterItsTellStaysAndSettles() {
        HeartArena a = new HeartArena();
        assertTrue(a.move(5, HeartArena.RISE, HeartArena.TELL, HeartArena.GRIND, 20));
        assertFalse(a.move(5, HeartArena.SINK, 0, 1, 1), "busy plates don't take a second move");
        int t = 0;
        while (a.height[5] == 0) {
            a.tick();
            t++;
            assertTrue(t < 1000);
        }
        assertEquals(HeartArena.TELL + HeartArena.GRIND, t, "the tell, then a block a grind");
        while (a.height[5] < HeartArena.RISE) {
            a.tick();
            t++;
        }
        assertEquals(HeartArena.TELL + HeartArena.GRIND * HeartArena.RISE, t);
        for (int i = 0; i < 20; i++) a.tick();
        assertEquals(0, a.target[5], "settles once its stay is up");
        for (int i = 0; i < 200; i++) a.tick();
        assertEquals(0, a.height[5]);
        assertFalse(a.unsettled());
    }

    @Test
    void aHeaveIsFastAndFlattenIsAtOnce() {
        HeartArena a = new HeartArena();
        a.move(0, HeartArena.RISE, 0, HeartArena.HEAVE, -1);
        for (int i = 0; i < HeartArena.RISE; i++) a.tick();
        assertEquals(HeartArena.RISE, a.height[0]);
        a.flatten(0);
        for (int i = 0; i < HeartArena.RISE; i++) a.tick();
        assertEquals(0, a.height[0]);
    }

    @Test
    void thePupilOpensIntoAStepedPitAndShuts() {
        HeartArena a = new HeartArena();
        assertTrue(a.openPupil(10));
        assertFalse(a.openPupil(10));
        for (int i = 0; i < HeartArena.PUPIL_TELL; i++) a.tick();
        assertEquals(0, a.pupil);
        for (int i = 0; i < 200 && a.pupil < HeartArena.PUPIL_OPEN; i++) a.tick();
        assertEquals(HeartArena.PUPIL_OPEN, a.pupil);
        assertEquals(HeartArena.PIT_DEEP, HeartArena.pitDepth(a.pupil, 0));
        assertEquals(1, HeartArena.pitDepth(a.pupil, a.pupil - 0.5));
        assertEquals(0, HeartArena.pitDepth(a.pupil, a.pupil + 0.5));
        for (int i = 0; i < 400; i++) a.tick();
        assertEquals(0, a.pupil, "it shuts after its stay");
    }

    @Test
    void ramsThrustHoldAndComeBack() {
        HeartArena a = new HeartArena();
        assertTrue(a.thrust(2));
        int struck = 0, t = 0;
        while (t < 400) {
            HeartArena.Moved m = a.tick();
            if ((m.struck >> 2 & 1) != 0) struck++;
            t++;
            if (!a.ramBusy(2)) break;
        }
        assertEquals(1, struck);
        assertEquals(0, a.ram[2]);
        // the last stand creeps a ram in, at most to its furthest
        int steps = 0;
        while (a.creep(1)) steps++;
        assertEquals((HeartArena.RAM_MAX - HeartArena.THRUST) / HeartArena.RAM_STEP, steps);
        for (int i = 0; i < 100; i++) a.tick();
        assertEquals(a.ramRest[1], a.ram[1]);
        assertTrue(a.thrustTo(1) <= HeartArena.RAM_MAX);
    }

    @Test
    void ramsNeverCoverTheLedgesOrReachThePupil() {
        assertTrue(Bands.HEART_R - HeartArena.RAM_MAX > HeartArena.PUPIL_OPEN + 4);
        for (int x = Bands.HEART_X - Bands.HEART_R; x <= Bands.HEART_X + Bands.HEART_R; x++) {
            for (int z = Bands.HEART_Z - Bands.HEART_R; z <= Bands.HEART_Z + Bands.HEART_R; z++) {
                double xc = x + 0.5, zc = z + 0.5;
                if (HeartArena.ramOver(xc, zc, HeartArena.RAM_MAX) < 0) continue;
                // its root sits in the wall itself
                if (HeartPlan.reach(xc, zc) >= Bands.HEART_R - 1) continue;
                // no ledge, stair or battery under a ram's path
                Fill f = InsidePlan.at(x, RingPlan.FLOOR + 1, z, InsidePlan.FRESH);
                assertNull(f, "a ram's path at " + x + "," + z + " is open floor, not " + f);
            }
        }
    }

    @Test
    void theChamberDrawsTheRoomAsItStands() {
        int[] heights = new int[HeartArena.PLATES];
        heights[3] = HeartArena.RISE;
        heights[20] = HeartArena.SINK;
        int[] rams = new int[HeartArena.RAMS];
        rams[0] = HeartArena.THRUST;
        HeartPlan.View v = new HeartPlan.View() {
            public int plate(int p) { return heights[p]; }
            public int ram(int i) { return rams[i]; }
        };
        InsidePlan.View iv = view(v);
        double[] up = HeartArena.middle(3), down = HeartArena.middle(20);
        int ux = (int) Math.floor(up[0]), uz = (int) Math.floor(up[1]);
        assertNotNull(InsidePlan.at(ux, RingPlan.FLOOR + HeartArena.RISE, uz, iv), "a risen plate's top");
        assertNull(InsidePlan.at(ux, RingPlan.FLOOR + HeartArena.RISE + 1, uz, iv));
        int dx = (int) Math.floor(down[0]), dz = (int) Math.floor(down[1]);
        assertNull(InsidePlan.at(dx, RingPlan.FLOOR, dz, iv), "a sunk plate is a trench");
        assertNotNull(InsidePlan.at(dx, RingPlan.FLOOR + HeartArena.SINK, dz, iv));
        double[] f = HeartArena.ramFace(0, HeartArena.THRUST);
        double ang = HeartArena.ramAngle(0);
        int fx = (int) Math.floor(f[0] + Math.cos(ang) * 1.5), fz = (int) Math.floor(f[1] + Math.sin(ang) * 1.5);
        assertNotNull(InsidePlan.at(fx, RingPlan.FLOOR + 2, fz, iv), "the ram stands out of the wall");
        assertNull(InsidePlan.at(fx, RingPlan.FLOOR + 2, fz, InsidePlan.FRESH));
        // the open pupil: a pit, its bottom the eye's dark
        HeartPlan.View pit = new HeartPlan.View() {
            public int pupil() { return HeartArena.PUPIL_OPEN; }
        };
        InsidePlan.View pv = view(pit);
        assertNull(InsidePlan.at(Bands.HEART_X, RingPlan.FLOOR, Bands.HEART_Z, pv));
        assertEquals(Fill.PUPIL, InsidePlan.at(Bands.HEART_X, RingPlan.FLOOR - HeartArena.PIT_DEEP, Bands.HEART_Z, pv));
    }

    @Test
    void barsSnapEachOnce() {
        Set<Integer> seen = new HashSet<>();
        for (int standing = HeartPlan.BARS; standing >= 1; standing--) seen.add(HeartPlan.barSnapping(standing));
        assertEquals(HeartPlan.BARS, seen.size());
    }

    @Test
    void savedAndLoaded() {
        HeartArena a = new HeartArena();
        a.height[4] = 3;
        a.height[30] = -2;
        a.pupil = 12;
        a.ram[1] = 9;
        a.ramRest[1] = 6;
        HeartArena b = new HeartArena();
        b.load(a.save());
        assertEquals(3, b.height[4]);
        assertEquals(3, b.target[4]);
        assertEquals(-2, b.height[30]);
        assertEquals(12, b.pupil);
        assertEquals(9, b.ram[1]);
        assertEquals(6, b.ramRest[1]);
        HeartArena c = new HeartArena();
        b.copyInto(c);
        assertEquals(12, c.pupil);
        b.load(null);
        assertFalse(b.unsettled());
    }

    @Test
    void everyTendrilHangsFromItsKnot() {
        for (int bars : new int[] {HeartPlan.BARS, 3, 0}) {
            HeartPlan.View v = new HeartPlan.View() {
                public int bars() { return bars; }
            };
            InsidePlan.View iv = view(v);
            for (int i = 0; i < HeartPlan.RIBS; i++) {
                double[] t = HeartPlan.tendrilRoot(i);
                int x = (int) Math.floor(t[0]), y = (int) Math.round(t[1]), z = (int) Math.floor(t[2]);
                // its root on the knot's underside: a block just over it, air just under it, and the foot ring over the knot
                assertNotNull(InsidePlan.at(x, y, z, iv), "rib " + i + "'s knot, " + bars + " bars standing");
                assertNull(InsidePlan.at(x, y - 1, z, iv));
                assertNotNull(InsidePlan.at(x, y + 1, z, iv), "rib " + i + "'s knot hangs from the foot ring");
            }
            // the Heart falls through the ring's hole
            for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++)
                assertNull(InsidePlan.at(Bands.HEART_X + dx, RingPlan.FLOOR + HeartPlan.CAGE_LO - 2, Bands.HEART_Z + dz, iv));
        }
    }

    private static InsidePlan.View view(HeartPlan.View hv) {
        return new InsidePlan.View() {
            public boolean clean(int d) { return false; }
            public boolean doorOpen(int d) { return false; }
            public int battery(int d, int i) { return 0; }
            public boolean spawnerClean(int d, int i) { return false; }
            public boolean eyeOpen(int d) { return false; }
            public int well(int d, int i) { return 2; }
            public boolean padLit(int d) { return false; }
            public HeartPlan.View heart() { return hv; }
        };
    }
}
