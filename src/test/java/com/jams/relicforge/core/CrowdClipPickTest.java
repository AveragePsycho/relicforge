package com.jams.relicforge.core;

import com.jams.relicforge.core.bake.ClipSet;
import com.jams.relicforge.core.crowd.ClipPick;
import com.jams.relicforge.core.crowd.CrowdBodies;
import com.jams.relicforge.core.horde.AgentEvents;
import com.jams.relicforge.core.horde.Horde;
import com.jams.relicforge.core.horde.IdleLife;
import com.jams.relicforge.core.infected.BloomBodies;
import com.jams.relicforge.core.infected.BloomKind;
import com.jams.relicforge.core.infected.BloomStrain;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** Horde rework W2: crowd bodies pick their clips from what they do, and walk without sliding feet. */
class CrowdClipPickTest {
    private static CrowdBodies one() {
        CrowdBodies b = new CrowdBodies();
        b.add(1, 5);
        b.seed[0] = 12345L;
        return b;
    }

    /** Sets this frame's playback: walked so far, speed (blocks a tick). */
    private static void at(CrowdBodies b, double walked, float speed) {
        b.pstride[0] = walked;
        b.pspeed[0] = speed;
        b.pmoving[0] = Math.min(1, speed * 12);
    }

    @Test
    void speedPicksWalkSprintAndBlend() {
        ClipPick p = new ClipPick();
        CrowdBodies b = one();
        at(b, 0, 0.08f);
        p.pick(b, 0, 100, 1);
        assertEquals(ClipSet.WALK, p.a);
        assertEquals(0, p.blend);
        // The run comes in by speed, but never faster than a blend in 6 ticks.
        at(b, 1, 0.14f);
        p.pick(b, 0, 101, 1);
        assertEquals(ClipSet.WALK, p.a);
        assertEquals(ClipSet.SPRINT, p.b);
        assertEquals(1 / 6f, p.blend, 1e-4);
        p.pick(b, 0, 104, 1);
        assertEquals(0.5f, p.blend, 1e-4);
        at(b, 2, 0.3f);
        p.pick(b, 0, 105, 1);
        assertEquals(4 / 6f, p.blend, 1e-4);
        p.pick(b, 0, 110, 1);
        assertEquals(1f, p.blend, 1e-6);
        assertEquals(ClipSet.SPRINT, p.b);
        // Standing still: the run goes out, then the idle comes in against the walk. (The eased speed is still at a
        // walking pace as it stops, so the stride keeps its full amplitude here.)
        at(b, 2, 0);
        b.pspeed[0] = 0.08f;
        b.state[0] = Horde.WANDER;
        b.act[0] = IdleLife.LEAN;
        p.pick(b, 0, 113, 1);
        assertEquals(ClipSet.WALK, p.a);
        assertEquals(0.5f, p.blend, 1e-4);
        p.pick(b, 0, 116, 1);
        assertEquals(ClipSet.WALK, p.a);
        assertEquals(0, p.blend, 1e-4);
        p.pick(b, 0, 119, 1);
        assertEquals(ClipSet.IDLE_LEAN, p.a);
        assertEquals(ClipSet.WALK, p.b);
        assertEquals(0.5f, p.blend, 1e-4);
        p.pick(b, 0, 122.5f, 1);
        assertEquals(ClipSet.IDLE_LEAN, p.a);
        assertEquals(0, p.blend);
        b.state[0] = Horde.REST;
        p.pick(b, 0, 200, 1);
        // At rest a body plays its own baked rest idle (BakedBody.restIdle); one with no baked body yet stands.
        assertEquals(ClipSet.IDLE_STAND, p.a);
    }

    @Test
    void stridePhaseRunsWithDistanceNotTime() {
        ClipPick p = new ClipPick();
        CrowdBodies b = one();
        at(b, 0, 0.1f);
        p.pick(b, 0, 0, 1);
        float start = p.pa;
        // Ten ticks pass, no ground covered (a stall in the samples): phase holds.
        at(b, 0, 0.1f);
        p.pick(b, 0, 10, 1);
        assertEquals(start, p.pa, 1e-6);
        // One loop's distance walked in one frame: back to the same phase.
        float loop = ClipPick.loopBlocks(ClipSet.WALK, 1, 0.1f);
        at(b, loop * 0.25, 0.1f);
        p.pick(b, 0, 10.1f, 1);
        assertEquals(0.25f, p.pa - start, 1e-4);
        // With no baked body: what the baked feet measure at scale 1 (A1), not Minecraft's 2.36.
        assertEquals(1.1, loop, 1e-3);
        assertEquals(1.3, ClipPick.loopBlocks(ClipSet.SPRINT, 1, 0.2f), 1e-5);
    }

    @Test
    void oneShotsRampInAndOut() {
        ClipPick p = new ClipPick();
        CrowdBodies b = one();
        at(b, 0, 0.1f);
        ClipPick.shot(b, 0, ClipSet.LUNGE, 50);
        p.pick(b, 0, 50, 1);
        assertEquals(ClipSet.LUNGE, p.c);
        assertEquals(0, p.wc, 1e-6);
        p.pick(b, 0, 51, 1);
        assertEquals(0.5f, p.wc, 1e-6);
        p.pick(b, 0, 53, 1);
        assertEquals(1f, p.wc, 1e-6);
        assertEquals(0.3f, p.pc, 1e-6);
        p.pick(b, 0, 58.5f, 1);   // 1.5 ticks left of 10
        assertEquals(0.5f, p.wc, 1e-6);
        p.pick(b, 0, 60, 1);
        assertEquals(-1, p.c);
        assertEquals(-1, b.shot[0]);
    }

    @Test
    void crawlsOnALostLegAndFallsWhenDead() {
        ClipPick p = new ClipPick();
        CrowdBodies b = one();
        b.lost[0] = AgentEvents.LOST_LEG_R;
        at(b, 0, 0.2f);
        p.pick(b, 0, 5, 1);
        assertEquals(ClipSet.CRAWL, p.a);
        assertEquals(0, p.blend);   // no sprint for a crawler
        b.dieAt[0] = 10;
        p.pick(b, 0, 17, 1);
        assertEquals(ClipSet.FALL, p.a);
        assertEquals(0.5f, p.pa, 1e-6);
    }

    @Test
    void limpMatchesTheGenomeGait() {
        int limps = 0;
        for (BloomStrain s : BloomStrain.values()) {
            for (int stage = 1; stage <= 3; stage++) {
                for (long r = 0; r < 40; r++) {
                    long seed = new BloomKind(s, stage, (int) (r & 1)).stamp(r * 7919 + 13);
                    boolean want = BloomBodies.genome(seed).gait().equals("limp");
                    assertEquals(want, ClipPick.limps(seed), "seed " + seed);
                    if (want) limps++;
                }
            }
        }
        assertTrue(limps > 0);
    }

    /** The clip weights as one vector, so a snap shows as a jump between two frames. */
    private static float[] weights(ClipPick p) {
        float[] w = new float[ClipSet.COUNT];
        w[p.a] += 1 - p.blend;
        w[p.b] += p.blend;
        return w;
    }

    @Test
    void noClipWeightEverStepsWhateverTheSamplesDo() {
        // A body fed the worst the wire gives: speed that hops across the walk/run line and stalls every few samples.
        ClipPick p = new ClipPick();
        CrowdBodies b = one();
        java.util.Random r = new java.util.Random(7);
        float raw = 0.14f;
        double walked = 0;
        float[] before = null;
        float worst = 0;
        for (int f = 0; f < 4000; f++) {
            float t = 100 + f * 0.25f;   // 80 frames a second
            if (f % 16 == 0) raw = switch (r.nextInt(5)) { case 0 -> 0; case 1 -> 0.02f; case 2 -> 0.12f; case 3 -> 0.16f; default -> 0.3f; };
            b.pspeed[0] = raw;
            b.pyaw[0] = 0;
            b.smooth(0, t);
            walked += b.pspeed[0] * 0.25;
            b.pstride[0] = walked;
            if (f % 640 == 0) { b.state[0] = Horde.WANDER; b.act[0] = (byte) (f % 1280 == 0 ? IdleLife.LEAN : IdleLife.MILL); }
            p.pick(b, 0, t, 1);
            float[] now = weights(p);
            if (before != null) for (int c = 0; c < now.length; c++) worst = Math.max(worst, Math.abs(now[c] - before[c]));
            before = now;
        }
        // A quarter tick of a 6-tick smoothstep moves at most 1.5 x 0.25 / 6 = 0.0625.
        assertTrue(worst < 0.08f, "largest weight step " + worst);
    }

    @Test
    void facingAndSpeedEaseInsteadOfSnapping() {
        CrowdBodies b = one();
        b.pyaw[0] = 0; b.pspeed[0] = 0.05f;
        b.smooth(0, 10);
        assertEquals(0.05f, b.pspeed[0], 1e-6);   // first sight: raw
        float yaw = 0, speed = 0.05f;
        for (int f = 1; f <= 200; f++) {
            float t = 10 + f * 0.25f;
            b.pyaw[0] = 2.5f; b.pspeed[0] = 0.17f;   // a new segment: 143 degrees off and running
            b.smooth(0, t);
            assertTrue(Math.abs(b.pyaw[0] - yaw) <= 0.45f * 1.5f * 0.25f + 1e-5, "turn " + (b.pyaw[0] - yaw));
            assertTrue(b.pspeed[0] - speed < 0.012f, "speed step " + (b.pspeed[0] - speed));
            yaw = b.pyaw[0]; speed = b.pspeed[0];
        }
        assertEquals(2.5f, yaw, 0.01f);
        assertEquals(0.17f, speed, 1e-3);
        // The short way round the circle.
        b.pyaw[0] = (float) (2.5 - 2 * Math.PI + 0.2);
        b.smooth(0, 60.25f);
        assertTrue(b.pyaw[0] > 2.5f, "turned the long way");
        // Seen again after a gap: raw, no slow swing from a stale heading.
        b.pyaw[0] = -1; b.pspeed[0] = 0;
        b.smooth(0, 500);
        assertEquals(-1f, b.pyaw[0], 1e-6);
    }

    /** Jams's playtest (2026-12-20): bodies wheeled round together like a hive mind. Given the same new heading, they don't. */
    @Test
    void aCrowdDoesNotTurnAsOne() {
        for (float speed : new float[]{0, 0.04f, 0.12f}) {
            for (float turn : new float[]{0.5f, 1.6f}) {
                int n = 200;
                CrowdBodies b = new CrowdBodies();
                for (int i = 0; i < n; i++) { b.add(i + 1, 5); b.seed[i] = 0x51ED0000L + i * 7919L; b.state[i] = Horde.WANDER; }
                for (int i = 0; i < n; i++) { b.pyaw[i] = 0; b.pspeed[i] = speed; b.smooth(i, 10); }
                float[] start = new float[n], fastest = new float[n], prev = new float[n];
                java.util.Arrays.fill(start, Float.NaN);
                float worstStep = 0, worstSideways = 0;
                for (float t = 10.25f; t < 80; t += 0.25f) {
                    for (int i = 0; i < n; i++) {
                        b.pyaw[i] = turn; b.pspeed[i] = speed;
                        b.smooth(i, t);
                        float step = Math.abs(b.pyaw[i] - prev[i]);
                        worstStep = Math.max(worstStep, step);
                        fastest[i] = Math.max(fastest[i], step);
                        if (Float.isNaN(start[i]) && Math.abs(b.pyaw[i]) > 0.01f) start[i] = t;
                        if (speed > 0.1f && t > 22) worstSideways = Math.max(worstSideways, Math.abs(turn - b.pyaw[i]));
                        prev[i] = b.pyaw[i];
                    }
                }
                java.util.Map<Float, Integer> byTick = new java.util.HashMap<>();
                for (float s0 : start) { assertFalse(Float.isNaN(s0), "never turned"); byTick.merge(s0, 1, Integer::sum); }
                int most = byTick.values().stream().mapToInt(Integer::intValue).max().orElse(0);
                float lo = 1e9f, hi = 0;
                for (float f : fastest) { lo = Math.min(lo, f); hi = Math.max(hi, f); }
                String what = "speed " + speed + " turn " + turn;
                assertTrue(most <= n / 8, what + ": " + most + " of " + n + " started on one tick");
                assertTrue(hi / lo > 1.8f, what + ": turn rates " + lo + ".." + hi);
                assertTrue(worstStep <= 0.45f * 1.5f * 0.25f + 1e-5, what + ": snapped " + worstStep);
                assertTrue(worstSideways < Math.toRadians(35), what + ": facing off its path " + Math.toDegrees(worstSideways));
            }
        }
    }
}
