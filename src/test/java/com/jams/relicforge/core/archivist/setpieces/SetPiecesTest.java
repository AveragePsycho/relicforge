package com.jams.relicforge.core.archivist.setpieces;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** rf423: Act 3's numbers, the Reach's arm and the Wheels' rings. */
class SetPiecesTest {
    @Test
    void theSetPiecesRunInOrderAndEndAtTheHeart() {
        assertEquals(SetPiece.RIM, SetPiece.REACH.next());
        assertEquals(SetPiece.HEART, SetPiece.WHEELS.next());
        assertNull(SetPiece.HEART.next());
        assertEquals(SetPiece.FALLING_SKY, SetPiece.byId("falling_sky"));
    }

    @Test
    void aWholeShareLastsAboutAMinuteAndAQuarterAscended() {
        int ticks = ReturnRules.ticksFor(1.0);
        assertTrue(ticks >= 60 * 20 && ticks <= 90 * 20, "60 to 90 seconds, the design says: " + ticks);
        assertEquals(0, ReturnRules.ticksFor(0));
        assertTrue(ReturnRules.ticksFor(ReturnRules.MIN_TO_ASCEND) >= 140, "the least share still lasts a few seconds");
    }

    @Test
    void theRecallReachesTenOnABusyServerAndAboutFiveOnALightOne() {
        assertEquals(1, ReturnRules.recallStrength(0));
        assertEquals(5, ReturnRules.recallStrength(31));
        assertEquals(10, ReturnRules.recallStrength(1023));
        assertEquals(10, ReturnRules.recallStrength(1_000_000));
        for (long f = 0; f < 5000; f += 7) assertTrue(ReturnRules.recallStrength(f + 7) >= ReturnRules.recallStrength(f), "never weaker for more");
        assertEquals(0f, ReturnRules.afterRecall(10));
        assertTrue(ReturnRules.afterRecall(5) > 0 && ReturnRules.afterRecall(5) < ReturnRules.RECALL_AT, "a last stand, from less than where it went off");
        assertTrue(ReturnRules.afterRecall(1) < ReturnRules.RECALL_AT);
    }

    @Test
    void theHeartIsFatterForEveryAnchorLeftAndForMorePlayers() {
        assertTrue(ReturnRules.heartHealth(1, 9) > ReturnRules.heartHealth(1, 0));
        assertTrue(ReturnRules.heartHealth(4, 0) > ReturnRules.heartHealth(1, 0));
    }

    @Test
    void theRimFillsWhileHeldSlipsWhileNotAndClimbersDragIt() {
        double m = 0;
        for (int s = 0; s < 400 && m < 1; s++) m = ReturnRules.rimStep(m, 1, 0, 0);
        assertEquals(1, m, 1e-9, "one Pillar held fills it");
        assertTrue(ReturnRules.rimStep(0.5, 0, 0, 0) < 0.5, "nobody holding, it slips");
        assertTrue(ReturnRules.rimStep(0.5, 2, 0, 0) > ReturnRules.rimStep(0.5, 1, 0, 0), "both Pillars fill faster");
        assertTrue(ReturnRules.rimStep(0.5, 1, 2, 0) > ReturnRules.rimStep(0.5, 1, 0, 0), "freed arms help");
        assertTrue(ReturnRules.rimStep(0.5, 1, 0, 4) < ReturnRules.rimStep(0.5, 1, 0, 0), "climbers drag it back");
        assertEquals(0, ReturnRules.rimStep(0, 0, 0, 10), 1e-9, "never below empty");
    }

    @Test
    void theArmIsAConnectedRidgeFromTheWristUpTowardTheTear() {
        int rise = 80;
        for (long beat = 0; beat < 12; beat++) {
            List<ArmPath.Voxel> v = ArmPath.blocks(100, 64, 100, 400, 100, rise, beat);
            Set<Long> at = new HashSet<>();
            int top = Integer.MIN_VALUE;
            for (ArmPath.Voxel b : v) {
                assertTrue(at.add(ArmPath.key(b.x(), b.y(), b.z())), "no block twice");
                top = Math.max(top, b.y());
            }
            assertEquals(64 + rise, top, "it rises the whole way");
            // every step of the spine has ground under it within reach of the step before
            double[] last = null;
            for (int step = 0; step <= rise; step++) {
                double[] c = ArmPath.spine(100, 64, 100, 400, 100, rise, step, beat);
                int x = (int) Math.floor(c[0]), y = (int) Math.floor(c[1]) - 1, z = (int) Math.floor(c[2]);
                assertTrue(at.contains(ArmPath.key(x, y, z)), "the spine stands on the ridge at step " + step);
                if (last != null) {
                    assertEquals(1, c[1] - last[1], 1e-9, "one block up a step");
                    assertTrue(Math.hypot(c[0] - last[0], c[2] - last[2]) < 2.6, "a jump, not a gap");
                }
                last = c;
            }
        }
        double[] foot = ArmPath.spine(100, 64, 100, 400, 100, rise, 0, 5);
        assertEquals(100.5, foot[0], 1e-9, "its foot stays planted whatever the sway");
        double[] seam = ArmPath.seam(100, 64, 100, 400, 100, rise, 1, 0);
        assertTrue(seam[0] > 100 && seam[1] > 64, "the seams are up the arm, toward the tear");
    }

    @Test
    void aRingIsAClosedBandAndItsEyesStayOnIt() {
        List<RingArena.Voxel> v = RingArena.blocks(ReturnRules.RING_IN, ReturnRules.RING_OUT);
        int floor = 0;
        for (RingArena.Voxel b : v) if (b.dy() == 0) floor++;
        double area = Math.PI * (ReturnRules.RING_OUT * ReturnRules.RING_OUT - ReturnRules.RING_IN * ReturnRules.RING_IN);
        assertTrue(floor > area * 0.9, "a whole band to stand on");
        for (int ring = 0; ring < ReturnRules.RINGS; ring++) {
            for (long beat = 0; beat < 200; beat += 13) {
                for (int i = 0; i < ReturnRules.EYES; i++) {
                    double[] e = RingArena.eye(ReturnRules.RING_IN, ReturnRules.RING_OUT, i, ReturnRules.EYES, beat, ring);
                    assertTrue(RingArena.onBand(e[0], e[1], ReturnRules.RING_IN, ReturnRules.RING_OUT), "eye on the band");
                }
            }
        }
        double[] a = RingArena.eye(30, 40, 0, 4, 0, 0), b = RingArena.eye(30, 40, 0, 4, 50, 0);
        assertNotEquals(a[0], b[0], 1e-6, "the ring turns");
    }
}
