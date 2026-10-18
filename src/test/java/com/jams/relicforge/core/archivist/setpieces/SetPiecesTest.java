package com.jams.relicforge.core.archivist.setpieces;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** rf424: Act 3's numbers and the Wheels' rings; the rework's Fingers (the finger's blocks, the beat, the Blight bar). */
class SetPiecesTest {
    @Test
    void theSetPiecesRunInOrderAndEndAtTheHeart() {
        assertEquals(SetPiece.WHEELS, SetPiece.FINGERS.next(), "the Rim and the Falling Sky are out of the order (R7A)");
        assertEquals(SetPiece.WHEELS, SetPiece.RIM.next());
        assertEquals(SetPiece.HEART, SetPiece.WHEELS.next());
        assertEquals(SetPiece.FINGERS, SetPiece.byId("reach"), "a Return saved before the rework picks up at the Fingers");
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
    void theFingersBackClimbsAHopAtATimeFromTheClawToTheSeams() {
        for (double yaw : new double[] {0, 0.4, Math.PI / 4, 2.2, -1.3}) {
            for (double buck : new double[] {0, 3, -3}) {
                FingerShape.Pose p = FingerShape.Pose.resting(0.5, 70, 0.5, yaw, ReturnRules.SINK).with(buck, 0);
                List<FingerShape.Voxel> v = FingerShape.blocks(p, 0, FingerShape.LENGTH, 319);
                java.util.Map<Long, Integer> top = new java.util.HashMap<>();
                Set<Long> seen = new HashSet<>();
                for (FingerShape.Voxel b : v) {
                    assertTrue(seen.add(key(b.x(), b.y(), b.z())), "no block twice");
                    assertTrue(b.y() <= 319, "nothing over the build limit: that's the sky's");
                    top.merge(key(b.x(), 0, b.z()), b.y(), Math::max);
                }
                // from the claw at the ground, hopping at most a block up (or any way down) column to column
                double[] tip = FingerShape.tip(p);
                long start = key((int) Math.floor(tip[0]), 0, (int) Math.floor(tip[2]));
                assertTrue(top.containsKey(start), "the claw is down at the ground");
                assertTrue(top.get(start) <= 70 + 2, "the claw is down at the ground: " + top.get(start));
                // stepping on from the ground (70) wherever the claw is within a hop of it
                java.util.ArrayDeque<Long> q = new java.util.ArrayDeque<>();
                for (java.util.Map.Entry<Long, Integer> e : top.entrySet()) if (e.getValue() <= 71) q.add(e.getKey());
                Set<Long> reached = new HashSet<>(q);
                while (!q.isEmpty()) {
                    long c = q.poll();
                    int cx = (int) (c >> 32), cz = (int) c;
                    for (int[] s : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                        long n = key(cx + s[0], 0, cz + s[1]);
                        if (!top.containsKey(n) || reached.contains(n) || top.get(n) - top.get(c) > 1) continue;
                        reached.add(n);
                        q.add(n);
                    }
                }
                for (int i = 0; i < FingerShape.SEAMS; i++) {
                    double[] seam = FingerShape.seam(p, i);
                    boolean there = false;
                    for (long c : reached) {
                        int cx = (int) (c >> 32), cz = (int) c;
                        if (Math.hypot(cx + 0.5 - seam[0], cz + 0.5 - seam[2]) < 3 && top.get(c) >= seam[1] - 3) there = true;
                    }
                    assertTrue(there, "seam " + i + " can be climbed to (yaw " + yaw + ", buck " + buck + ")");
                }
            }
        }
    }

    @Test
    void theFingerMeetsTheSkyAtTheBuildLimitAndItsSeamsSitOnItsBack() {
        FingerShape.Pose p = FingerShape.Pose.resting(0, 63, 0, 1, ReturnRules.SINK);
        assertTrue(p.ky() >= 320, "its base knuckle is over the build limit on ordinary ground, so the hand stays sky: " + p.ky());
        assertEquals(63 - ReturnRules.SINK, FingerShape.tip(p)[1], 1e-9, "the claw sinks into the ground");
        double[] cut = FingerShape.spine(p, FingerShape.PROX);
        for (int i = 0; i < FingerShape.SEAMS; i++) {
            double[] s = FingerShape.seam(p, i);
            assertTrue(s[1] > cut[1], "seam on the back, over the spine");
            assertTrue(Math.hypot(s[0] - cut[0], s[2] - cut[2]) < FingerShape.width(FingerShape.PROX), "seam across the joint");
        }
        assertEquals(FingerShape.LENGTH - FingerShape.SEVER, FingerShape.PROX, 1e-9, "severed, the proximal stays on the hand");
        assertTrue(FingerShape.width(FingerShape.LENGTH) < 3 && FingerShape.width(0) > 25, "it tapers from the knuckle to the claw's point");
    }

    @Test
    void aPressCountsWithinAFewTicksOfTheBeatEitherSide() {
        int b = ReturnRules.BEAT;
        assertTrue(ReturnRules.onBeat(b * 10));
        assertTrue(ReturnRules.onBeat(b * 10 + ReturnRules.ON_BEAT));
        assertTrue(ReturnRules.onBeat(b * 10 - ReturnRules.ON_BEAT));
        assertFalse(ReturnRules.onBeat(b * 10 + ReturnRules.ON_BEAT + 1));
        assertFalse(ReturnRules.onBeat(b * 10 + b / 2));
        assertEquals(10, ReturnRules.beatOf(b * 10 - 3), "a press just before the beat counts for it");
        assertEquals(10, ReturnRules.beatOf(b * 10 + 3));
        assertTrue(ReturnRules.PARRY_WINDOW >= ReturnRules.ON_BEAT, "a press on the beat parries a swat that strikes on it");
        assertEquals(0, ReturnRules.SWAT_WARN % b, "the swat strikes on a beat");
    }

    @Test
    void fingersAndTheBlightBarScaleAndFallInOrder() {
        assertEquals(4, ReturnRules.fingers(1));
        assertEquals(8, ReturnRules.fingers(40), "never more than eight");
        assertEquals(1f, ReturnRules.blight(SetPiece.FINGERS, 0), 1e-6);
        assertEquals(ReturnRules.blight(SetPiece.FINGERS, 1), ReturnRules.blight(SetPiece.WHEELS, 0), 1e-6, "one bar across the pieces");
        assertEquals(ReturnRules.blight(SetPiece.WHEELS, 1), ReturnRules.blight(SetPiece.HEART, 0), 1e-6);
        assertEquals(0f, ReturnRules.blight(SetPiece.HEART, 1), 1e-6);
        assertTrue(ReturnRules.MOTE * ReturnRules.MOTES_SEVER * 20 > 1, "a few severs' motes keep a giant up a good while");
    }

    private static long key(int x, int y, int z) {
        return ((long) x << 32) ^ (((long) y & 0xFFFF) << 48) ^ (z & 0xFFFFFFFFL);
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
