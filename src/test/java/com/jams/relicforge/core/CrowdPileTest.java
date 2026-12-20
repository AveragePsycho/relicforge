package com.jams.relicforge.core;

import com.jams.relicforge.core.bake.BakedBody;
import com.jams.relicforge.core.bake.ClipSet;
import com.jams.relicforge.core.bake.Pose;
import com.jams.relicforge.core.crowd.ClipPick;
import com.jams.relicforge.core.crowd.CrowdBodies;
import com.jams.relicforge.core.horde.Horde;
import org.junit.jupiter.api.Test;

import java.lang.management.ManagementFactory;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Round 7 B1 pile-ups (Jams 2026-12-20: "animations for them piling up to get over walls"): a body taken through the
 * roles (run in, brace, climb, crest, drop, run on) never snaps, its drawn pose carries its own move out of the wall,
 * and none of it allocates.
 */
class CrowdPileTest {
    /** Role by tick: run in, climb, brace a while, climb again, crest, drop, run on. */
    private static int role(float t) {
        if (t < 20) return -1;
        if (t < 40) return 1;
        if (t < 80) return 0;
        if (t < 100) return 1;
        if (t < 100 + ClipPick.CREST_TICKS) return 2;
        if (t < 100 + ClipPick.CREST_TICKS + ClipPick.DROP_TICKS) return 3;
        return -1;
    }

    @Test
    void aBodyGoesThroughThePileWithoutASnap() throws Exception {
        List<BakedBody> bodies = PileRoomTest.bodies();
        float[] w = new float[64 * 12], prev = new float[64 * 12];
        float worst = 0;
        String where = "";
        for (int k = 0; k < bodies.size(); k += 7) {
            BakedBody body = bodies.get(k);
            CrowdBodies b = new CrowdBodies();
            b.add(1, 5);
            b.seed[0] = body.seed;
            b.body[0] = body;
            b.state[0] = Horde.CHASE;
            ClipPick p = new ClipPick();
            boolean first = true;
            for (float t = 0; t < 160; t += 0.25f) {
                int role = role(t);
                b.pile[0] = (byte) role;
                float speed = role < 0 ? 0.15f : role == 1 ? 0.06f : 0.02f;
                b.pspeed[0] = speed;
                b.pmoving[0] = Math.min(1, speed * 12);
                b.pstride[0] += speed * 0.25;
                p.pick(b, 0, 100 + t, body.scale);
                Pose.compute(body, body.clips, p.a, p.pa, p.b, p.pb, p.blend, p.c, p.pc, p.wc, 0, 0, p.sway, p.legA(), p.legB(), w);
                p.shiftPile(body, w);
                if (!first) {
                    for (int q = 0; q < body.parts; q++) {
                        float d = 0;
                        for (int r : new int[]{3, 7, 11}) d = Math.max(d, Math.abs(w[q * 12 + r] - prev[q * 12 + r]));
                        if (d > worst) { worst = d; where = "seed " + body.seed + " t " + t + " role " + role + " part " + q; }
                    }
                }
                System.arraycopy(w, 0, prev, 0, body.parts * 12);
                first = false;
            }
        }
        System.out.printf("pile: largest part move a quarter tick %.2f px (%s)%n", worst, where);
        // The crest's swing over the top is the fastest move: a 2-block body tipping 90 degrees in ~6 ticks.
        assertTrue(worst < 3, "a pile pose snapped " + worst + " px at " + where);
    }

    @Test
    void piledBodiesAreMovedOnlyInAPile() throws Exception {
        BakedBody body = PileRoomTest.bodies().get(0);
        CrowdBodies b = new CrowdBodies();
        b.add(1, 5);
        b.seed[0] = body.seed;
        b.body[0] = body;
        b.state[0] = Horde.CHASE;
        ClipPick p = new ClipPick();
        float[] w = new float[64 * 12], v = new float[64 * 12];
        p.pick(b, 0, 10, body.scale);
        Pose.compute(body, body.clips, p.a, p.pa, p.b, p.pb, p.blend, p.c, p.pc, p.wc, 0, 0, p.sway, p.legA(), p.legB(), w);
        System.arraycopy(w, 0, v, 0, w.length);
        p.shiftPile(body, w);
        assertArrayEquals(v, w, "a body out of a pile was moved");
        // Bracing, long past the fade: drawn back by exactly its own fit.
        b.pile[0] = 0;
        for (float t = 10; t < 30; t += 0.25f) p.pick(b, 0, t, body.scale);
        assertEquals(ClipSet.PILE_BRACE, p.b);
        Pose.compute(body, body.clips, p.a, p.pa, p.b, p.pb, p.blend, p.c, p.pc, p.wc, 0, 0, p.sway, p.legA(), p.legB(), w);
        System.arraycopy(w, 0, v, 0, w.length);
        p.shiftPile(body, w);
        assertEquals(body.pileFit[0] * 16 / body.scale, w[11] - v[11], 1e-3);
    }

    @Test
    void pilesAllocateNothing() throws Exception {
        List<BakedBody> bodies = PileRoomTest.bodies();
        CrowdBodies b = new CrowdBodies();
        for (int i = 0; i < 64; i++) {
            b.add(i + 1, 5);
            b.seed[i] = 77L + i;
            b.body[i] = bodies.get(i % bodies.size());
            b.state[i] = Horde.CHASE;
        }
        ClipPick p = new ClipPick();
        float[] w = new float[64 * 12];
        var mx = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        long tid = Thread.currentThread().getId(), bytes = 0;
        for (int round = 0; round < 3; round++) {
            long a0 = mx.getThreadAllocatedBytes(tid);
            for (float t = 0; t < 80; t += 0.25f) {
                for (int i = 0; i < 64; i++) {
                    b.pile[i] = (byte) (((int) (t / 10) + i) % 5 - 1);
                    BakedBody body = b.body[i];
                    p.pick(b, i, 100 + round * 80 + t, body.scale);
                    Pose.compute(body, body.clips, p.a, p.pa, p.b, p.pb, p.blend, p.c, p.pc, p.wc, 0, 0, p.sway, p.legA(), p.legB(), w);
                    p.shiftPile(body, w);
                }
            }
            bytes = mx.getThreadAllocatedBytes(tid) - a0;
        }
        assertEquals(0, bytes, "piled bodies allocated");
    }

    @Test
    void aRoleStartsWhenPlaybackReachesItsSample() {
        CrowdBodies b = new CrowdBodies();
        b.add(1, 5);
        b.clock(100, 0);
        b.sample(0, 96, 0, 0, 0, 0);
        b.sample(0, 100, 0, 0, 0.5f, 0);
        b.pileSample(0, 100, 2);
        b.play(0, 4);   // playback at tick 99
        assertEquals(-1, b.pile[0], "the crest started before its path did");
        b.play(0, 5.5f);   // playback at 100.5
        assertEquals(2, b.pile[0]);
        b.pileSample(0, 104, -1);
        b.play(0, 6);
        assertEquals(2, b.pile[0]);
        b.play(0, 9.5f);
        assertEquals(-1, b.pile[0]);
    }
}
