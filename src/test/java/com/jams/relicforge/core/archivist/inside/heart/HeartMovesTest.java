package com.jams.relicforge.core.archivist.inside.heart;

import com.jams.relicforge.core.archivist.inside.Bands;
import com.jams.relicforge.core.archivist.inside.HeartPlan;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The Heart's moves and its tendrils' cycle: readable, fair, inside the hall. */
class HeartMovesTest {
    static final double CX = Bands.HEART_X + 0.5, CZ = Bands.HEART_Z + 0.5;

    @Test
    void shedsPlateAtItsThresholds() {
        assertEquals(0, HeartMoves.shed(1f));
        assertEquals(0, HeartMoves.shed(0.76f));
        assertEquals(1, HeartMoves.shed(0.7f));
        assertEquals(2, HeartMoves.shed(0.45f));
        assertEquals(3, HeartMoves.shed(0.29f));
        assertEquals(3, HeartMoves.shed(0f));
        float last = -1;
        for (int s = 0; s <= 3; s++) {
            assertTrue(HeartMoves.shedPose(s) > last, "the model sheds more with each");
            last = HeartMoves.shedPose(s);
        }
        assertTrue(last <= 1);
    }

    @Test
    void itsEyeIsTheWeakPoint() {
        float shut = HeartMoves.taken(10, false, true), open = HeartMoves.taken(10, true, true), side = HeartMoves.taken(10, true, false);
        assertEquals(2.5f, shut, 1e-6);
        assertTrue(open > 10 && open >= 4 * shut, "open and on the eye is much more");
        assertTrue(side > shut && side < open);
    }

    @Test
    void getsFasterAsItSheds() {
        for (int s = 0; s < 3; s++) {
            assertTrue(HeartMoves.windup(HeartMoves.CHARGE_UP_T, s + 1) < HeartMoves.windup(HeartMoves.CHARGE_UP_T, s));
            assertTrue(HeartMoves.chargeSpeed(s + 1) > HeartMoves.chargeSpeed(s));
            assertTrue(HeartMoves.walk(s + 1) > HeartMoves.walk(s));
        }
        // still telegraphed at its fastest: a wind-up a player can see (a second or so)
        assertTrue(HeartMoves.windup(HeartMoves.CHARGE_UP_T, 3) >= 15);
        assertTrue(HeartMoves.windup(HeartMoves.REACH_T, 3) >= 8);
        // a lance's stun is shorter than a wall's
        assertTrue(HeartMoves.STUN_T > com.jams.relicforge.core.archivist.inside.HeartProgress.LANCE_STUN);
    }

    @Test
    void picksByRange() {
        assertEquals(HeartMoves.REACH, HeartMoves.pick(3, 0.1, true));
        assertEquals(HeartMoves.SLAM_UP, HeartMoves.pick(3, 0.1, false), "no grab while it may not");
        assertEquals(HeartMoves.SLAM_UP, HeartMoves.pick(3, 0.9, true));
        assertEquals(HeartMoves.SLAM_UP, HeartMoves.pick(6, 0.1, true));
        assertEquals(-1, HeartMoves.pick(8, 0.1, true), "in between it walks closer");
        assertEquals(HeartMoves.CHARGE_UP, HeartMoves.pick(20, 0.1, true));
        assertEquals(-1, HeartMoves.pick(20, 0.9, true), "and sometimes walks instead of charging");
        assertTrue(HeartMoves.slamHurt(0) > HeartMoves.slamHurt(HeartMoves.SLAM_R));
        assertEquals(0, HeartMoves.slamHurt(HeartMoves.SLAM_R + 0.1));
    }

    @Test
    void chargesStopAtTheWall() {
        assertFalse(HeartMoves.atWall(CX, CZ, 1, 0, 1.6));
        assertFalse(HeartMoves.atWall(CX + 40, CZ, 1, 0, 1.6));
        assertTrue(HeartMoves.atWall(CX + 57, CZ, 1, 0, 1.6));
        assertFalse(HeartMoves.atWall(CX + 57, CZ, -1, 0, 1.6), "running away from it");
    }

    @Test
    void burstRingCrossesEveryone() {
        // each distance in the hall is passed by exactly one tick of the ring (or two at a boundary), none skipped
        int n = HeartMoves.burstT();
        assertTrue(HeartMoves.burstR(n) >= Bands.HEART_R);
        for (double d = 0; d < Bands.HEART_R; d += 0.37) {
            int passes = 0;
            for (int age = 1; age <= n; age++) if (HeartMoves.burstPasses(HeartMoves.burstR(age - 1), HeartMoves.burstR(age), d)) passes++;
            assertTrue(passes >= 1, "d " + d);
        }
    }

    @Test
    void tendrilsAreStaggered() {
        Set<Integer> starts = new HashSet<>();
        for (int i = 0; i < HeartPlan.RIBS; i++) starts.add(HeartMoves.stagger(i));
        assertEquals(HeartPlan.RIBS, starts.size());
        // neighbours far apart
        for (int i = 0; i < HeartPlan.RIBS; i++)
            assertTrue(Math.abs(HeartMoves.stagger(i) - HeartMoves.stagger((i + 1) % HeartPlan.RIBS)) >= 37);
    }

    @Test
    void sectorsAreTheirRibsHalf() {
        for (int i = 0; i < HeartPlan.RIBS; i++) {
            double a = HeartPlan.ribAngle(i);
            assertTrue(HeartMoves.inSector(i, CX + Math.cos(a) * 30, CZ + Math.sin(a) * 30));
            assertFalse(HeartMoves.inSector(i, CX - Math.cos(a) * 30, CZ - Math.sin(a) * 30), "the far side");
            double[] c = HeartPlan.cell(i);
            assertTrue(HeartMoves.inSector(i, c[0], c[1]), "its ledge");
            assertTrue(HeartMoves.onLedge(i, c[0], HeartPlan.LEDGE_STAND, c[1]));
            assertFalse(HeartMoves.onLedge(i, c[0], HeartMoves.FLOOR_TOP, c[1]), "the floor under it isn't the ledge");
        }
    }

    @Test
    void aimsStayInTheHallAndInReach() {
        for (int i = 0; i < HeartPlan.RIBS; i++) {
            double a = HeartPlan.ribAngle(i);
            double bx = CX + Math.cos(a) * HeartPlan.CAGE_R, by = HeartMoves.FLOOR_TOP - 1 + HeartPlan.CAGE_LO, bz = CZ + Math.sin(a) * HeartPlan.CAGE_R;
            for (double r = 0; r <= 80; r += 7) {
                for (double y : new double[] {HeartMoves.FLOOR_TOP, HeartPlan.LEDGE_STAND, HeartMoves.FLOOR_TOP + 3}) {
                    double[] p = HeartMoves.clampAim(bx, by, bz, CX + Math.cos(a + 0.4) * r, y, CZ + Math.sin(a + 0.4) * r);
                    assertTrue(HeartPlan.reach(p[0], p[2]) <= Bands.HEART_R - 1.4, "inside the wall");
                    double d = Math.sqrt((p[0] - bx) * (p[0] - bx) + (p[1] - by) * (p[1] - by) + (p[2] - bz) * (p[2] - bz));
                    assertTrue(d <= HeartMoves.T_REACH + 1e-6, "in reach " + d);
                    assertTrue(p[1] == HeartMoves.FLOOR_TOP || p[1] == HeartPlan.LEDGE_STAND, "on the floor or a ledge");
                }
            }
            // it reaches its own ledge
            double[] c = HeartPlan.cell(i);
            double[] p = HeartMoves.clampAim(bx, by, bz, c[0], HeartPlan.LEDGE_STAND, c[1]);
            assertTrue(HeartMoves.onLedge(i, p[0], p[1], p[2]));
            // rest hangs under the root, rear is over the aim
            double[] rest = HeartMoves.rest(i, bx, by, bz, 100);
            assertTrue(rest[1] < by && rest[1] > HeartMoves.FLOOR_TOP + 8);
            double[] rear = HeartMoves.rear(bx, by, bz, p[0], p[1], p[2]);
            assertTrue(rear[1] > p[1] + 4);
            // a sweep runs along the floor inside the wall
            for (double k = 0; k <= 1; k += 0.1) {
                double[] s = HeartMoves.sweep(i, HeartMoves.sweepR(70), 1, k);
                assertEquals(HeartMoves.FLOOR_TOP, s[1]);
                assertTrue(HeartPlan.reach(s[0], s[2]) < Bands.HEART_R - 3);
            }
        }
    }

    @Test
    void beatsTwiceABeat() {
        float max = 0;
        for (float t = 0; t < HeartMoves.BEAT; t += 0.1f) {
            float b = HeartMoves.beat(t);
            assertTrue(b >= 0 && b <= 1);
            max = Math.max(max, b);
        }
        assertTrue(max > 0.95f);
        assertEquals(HeartMoves.beat(3), HeartMoves.beat(3 + HeartMoves.BEAT), 1e-5);
    }

    @Test
    void theFallenPicksByWhatItSees() {
        HeartMoves.Sight crowd = new HeartMoves.Sight(4, false, 0, 3, true, true, true, true);
        assertEquals(HeartMoves.LASH_UP, HeartMoves.pick(crowd, 0.1));
        HeartMoves.Sight camper = new HeartMoves.Sight(30, true, HeartMoves.LEDGE_CAMP + 5, 0, false, false, true, false);
        assertEquals(HeartMoves.LEAP_UP, HeartMoves.pick(camper, 0.9), "goes up after a ledge camper whatever the roll");
        HeartMoves.Sight fresh = new HeartMoves.Sight(30, true, 5, 0, false, true, true, false);
        assertEquals(HeartMoves.THROW_UP, HeartMoves.pick(fresh, 0.9), "throws at someone just up on a ledge");
        HeartMoves.Sight far = new HeartMoves.Sight(HeartMoves.THROW_FROM + 5, false, 0, 0, false, true, false, false);
        assertEquals(HeartMoves.THROW_UP, HeartMoves.pick(far, 0.1));
        HeartMoves.Sight near = new HeartMoves.Sight(2, false, 0, 1, false, false, false, false);
        assertEquals(HeartMoves.pick(2, 0.5, false), HeartMoves.pick(near, 0.5), "else as before");
    }

    @Test
    void leapsArcOntoTheLedgeAndBack() {
        double[] a = HeartMoves.arc(0, 0, 0, 10, 4, 0, 6, 0), b = HeartMoves.arc(0, 0, 0, 10, 4, 0, 6, 1), m = HeartMoves.arc(0, 0, 0, 10, 4, 0, 6, 0.5);
        assertEquals(0, a[0], 1e-9);
        assertEquals(10, b[0], 1e-9);
        assertEquals(4, b[1], 1e-9);
        assertEquals(2 + 6, m[1], 1e-9);
        for (int i = 0; i < HeartPlan.RIBS; i++) {
            double[] l = HeartMoves.ledgeLanding(i);
            assertTrue(HeartMoves.onLedge(i, l[0], l[1], l[2]), "lands on ledge " + i);
            double[] d = HeartMoves.ledgeDrop(i);
            assertTrue(HeartPlan.reach(d[0], d[2]) < Bands.HEART_R - HeartPlan.LEDGE_DEEP - 2, "drops back to the floor");
        }
    }

    @Test
    void cutsHasteTheRestAndTheStareCreeps() {
        assertEquals(100, HeartMoves.hasted(100, 0));
        assertEquals(80, HeartMoves.hasted(100, 2));
        assertEquals(50, HeartMoves.hasted(100, 9));
        double[] s = HeartMoves.stareStart(0, 0, 20, 0);
        assertEquals(20 - HeartMoves.STARE_LEAD, s[0], 1e-9);
        double[] n = HeartMoves.stareStep(s[0], s[1], 20, 0);
        assertEquals(HeartMoves.STARE_SPEED, n[0] - s[0], 1e-9);
        double[] there = HeartMoves.stareStep(19.9, 0, 20, 0);
        assertEquals(20, there[0], 1e-9);
    }
}
