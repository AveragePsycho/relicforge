package com.jams.relicforge.core;

import com.jams.relicforge.core.bake.BakedBody;
import com.jams.relicforge.core.bake.BodyBaker;
import com.jams.relicforge.core.bake.ClipSet;
import com.jams.relicforge.core.bake.HuntClips;
import com.jams.relicforge.core.bake.Pose;
import com.jams.relicforge.core.crowd.HuntLayer;
import com.jams.relicforge.core.facsimile.BodyAnimator;
import com.jams.relicforge.core.facsimile.BodyAssembly;
import com.jams.relicforge.core.facsimile.BodyGenome;
import com.jams.relicforge.core.facsimile.BodyPool;
import com.jams.relicforge.core.infected.BloomBodies;
import com.jams.relicforge.core.infected.BloomKind;
import com.jams.relicforge.core.infected.BloomStrain;
import com.jams.relicforge.core.crowd.ClipPick;
import com.jams.relicforge.core.crowd.CrowdBodies;
import com.jams.relicforge.core.horde.AgentEvents;
import com.jams.relicforge.core.horde.Horde;
import org.junit.jupiter.api.Test;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Animation A2 (Jams 2026-12-20: "more desperate zombie movement, scrambling towards the player"): hunting bodies take
 * the hunt and the scramble, rising ones clamber, legless ones claw, and none of it ever snaps.
 */
class CrowdHuntTest {
    private static CrowdBodies one(long seed) {
        CrowdBodies b = new CrowdBodies();
        b.add(1, 5);
        b.seed[0] = seed;
        return b;
    }

    private static boolean hunt(int c) {
        return c == ClipSet.HUNT || c == ClipSet.HUNT_DRAG || c == ClipSet.CLAW_CRAWL;
    }

    private static boolean scramble(int c) {
        return c == ClipSet.SCRAMBLE || c == ClipSet.SCRAMBLE_LOW;
    }

    /** Runs body 0 for {@code ticks} at {@code speed}, rising {@code rise} blocks a tick; returns the last pick. */
    private static ClipPick run(CrowdBodies b, ClipPick p, float from, float ticks, float speed, float rise) {
        for (float t = from; t < from + ticks; t += 0.25f) {
            b.pspeed[0] = speed;
            b.pmoving[0] = Math.min(1, speed * 12);
            b.pstride[0] += speed * 0.25;
            b.py[0] += rise * 0.25;
            p.pick(b, 0, t, 1);
        }
        return p;
    }

    @Test
    void huntingBodiesLurchAndScramble() {
        int lurch = 0, scramble = 0;
        for (long seed = 1; seed <= 24; seed++) {
            CrowdBodies b = one(seed * 7919);
            ClipPick p = new ClipPick();
            b.state[0] = Horde.WANDER;
            run(b, p, 100, 40, 0.08f, 0);
            assertFalse(hunt(p.a) || hunt(p.b), "wandering walks as before");
            b.state[0] = Horde.CHASE;
            run(b, p, 140, 30, 0.08f, 0);
            assertTrue(hunt(p.b) || hunt(p.a), "a chasing walk is the hunt: " + ClipSet.NAMES[p.a] + "/" + ClipSet.NAMES[p.b]);
            if (p.a == ClipSet.HUNT || p.b == ClipSet.HUNT) lurch++;
            run(b, p, 170, 30, 0.17f, 0);
            assertTrue(hunt(p.a), ClipSet.NAMES[p.a]);
            assertTrue(scramble(p.b) && p.blend == 1, "a chasing run is the scramble: " + ClipSet.NAMES[p.b] + " " + p.blend);
            if (p.b == ClipSet.SCRAMBLE) scramble++;
            // Back to wandering: the body's own walk again.
            b.state[0] = Horde.WANDER;
            run(b, p, 200, 40, 0.08f, 0);
            assertFalse(hunt(p.a) || hunt(p.b) || scramble(p.b));
        }
        // Both variants show up in a pack.
        assertTrue(lurch > 6 && lurch < 24, "lurch " + lurch);
        assertTrue(scramble > 6 && scramble < 24, "scramble " + scramble);
    }

    @Test
    void risingBodiesClamberAndLeglessOnesClaw() {
        CrowdBodies b = one(4242);
        ClipPick p = new ClipPick();
        b.state[0] = Horde.CHASE;
        run(b, p, 100, 30, 0.1f, 0);
        run(b, p, 130, 20, 0.1f, 0.2f);   // the sim's climbSpeed up a wall
        assertEquals(ClipSet.CLAMBER, p.b);
        assertEquals(1, p.blend, 1e-6);
        run(b, p, 150, 30, 0.1f, 0);
        assertNotEquals(ClipSet.CLAMBER, p.blend > 0 ? p.b : -1);
        b.lost[0] = AgentEvents.LOST_LEG_L;
        run(b, p, 180, 30, 0.05f, 0);
        assertTrue(p.a == ClipSet.CLAW_CRAWL || p.b == ClipSet.CLAW_CRAWL, ClipSet.NAMES[p.a] + "/" + ClipSet.NAMES[p.b]);
    }

    /** Walking up stairs, slabs or a slope is walking: only rising steeper than its own pace makes a body clamber. */
    @Test
    void stairsAndSlabsAreWalkedNotClambered() {
        // {rise, run}: stairs (a block up each block along), half-slab steps, and a smooth slope (run 0) at one block a block.
        float[][] ways = {{1, 1}, {0.5f, 0.5f}, {1, 0}};
        for (float speed : new float[]{0.06f, 0.1f, 0.15f}) {
            for (float[] w : ways) {
                CrowdBodies b = one(4242);
                ClipPick p = new ClipPick();
                b.state[0] = Horde.CHASE;
                run(b, p, 100, 30, speed, 0);
                double along = 0, climbed = 0;
                for (float t = 130; t < 230; t += 0.25f) {
                    b.pspeed[0] = speed;
                    b.pmoving[0] = Math.min(1, speed * 12);
                    b.pstride[0] += speed * 0.25;
                    along += speed * 0.25;
                    double up = w[1] == 0 ? along * w[0] : Math.floor(along / w[1]) * w[0];
                    b.py[0] += up - climbed;
                    climbed = up;
                    p.pick(b, 0, t, 1);
                    boolean clamber = (p.a == ClipSet.CLAMBER && p.blend < 1) || (p.b == ClipSet.CLAMBER && p.blend > 0);
                    assertFalse(clamber, "speed " + speed + " rise " + w[0] + " per " + w[1] + " at t " + t);
                }
                assertTrue(climbed >= 5, "climbed " + climbed);
            }
        }
    }

    @Test
    void noticingSnapsAndChasersStumble() {
        CrowdBodies b = one(99);
        ClipPick p = new ClipPick();
        b.state[0] = Horde.WANDER;
        run(b, p, 100, 10, 0.05f, 0);
        b.state[0] = Horde.ALERT;
        run(b, p, 110, 1, 0.05f, 0);
        assertEquals(ClipSet.ALERT_SNAP, p.c);
        // A long chase: stumbles now and then, never more than one a window.
        b.state[0] = Horde.CHASE;
        int stumbles = 0, last = -1;
        for (float t = 120; t < 120 + 20 * ClipPick.STUMBLE_WINDOW; t += 0.25f) {
            run(b, p, t, 0.25f, 0.17f, 0);
            if (p.c == ClipSet.STUMBLE && last != ClipSet.STUMBLE) stumbles++;
            last = p.c;
        }
        assertTrue(stumbles >= 6 && stumbles <= 20, "stumbles " + stumbles);
    }

    @Test
    void anEventCutsAStumbleWithoutASnap() {
        CrowdBodies b = one(5);
        ClipPick p = new ClipPick();
        b.state[0] = Horde.CHASE;
        run(b, p, 100, 20, 0.17f, 0);
        ClipPick.shot(b, 0, ClipSet.STUMBLE, 120);
        run(b, p, 120, 4, 0.17f, 0);
        float before = p.wc;
        assertEquals(ClipSet.STUMBLE, p.c);
        ClipPick.shot(b, 0, ClipSet.LUNGE, 124);
        float worst = 0, w = before;
        int c = p.c;
        for (float t = 124; t < 136; t += 0.25f) {
            run(b, p, t, 0.25f, 0.17f, 0);
            // The weight of what plays, as a signed walk from one clip to the next (a swap only at weight 0).
            if (p.c != c) { assertTrue(w < 0.13f, "swapped at weight " + w); w = 0; c = p.c; }
            worst = Math.max(worst, Math.abs(p.wc - w));
            w = p.wc;
        }
        assertTrue(worst < 0.14f, "largest step " + worst);
        assertTrue(c == ClipSet.LUNGE || c == -1);
    }

    /** The clip weights as one vector (a and b), and the additive's by its own index past them. */
    private static float[] weights(ClipPick p) {
        float[] w = new float[ClipSet.COUNT * 2];
        w[p.a] += 1 - p.blend;
        w[p.b] += p.blend;
        // (Twitches start and end on the standing pose, so their weight jumping in moves nothing.)
        if (p.c >= 0 && p.c != ClipSet.TWITCH_HEAD && p.c != ClipSet.TWITCH_ARM) w[ClipSet.COUNT + p.c] += p.wc;
        return w;
    }

    @Test
    void noWeightEverStepsWhileHuntingClimbingAndCut() {
        // The worst the wire gives, now with the hunt: speeds across the lines, stalls, states flipping between wander,
        // alert and chase, rises up walls and heaps, and events cutting in.
        for (long seed = 1; seed <= 6; seed++) {
            ClipPick p = new ClipPick();
            CrowdBodies b = one(seed * 104729);
            java.util.Random r = new java.util.Random(seed);
            float raw = 0.14f, rise = 0;
            double walked = 0;
            float[] before = null;
            float worstAb = 0, worstC = 0;
            for (int f = 0; f < 8000; f++) {
                float t = 100 + f * 0.25f;
                if (f % 16 == 0) raw = switch (r.nextInt(5)) { case 0 -> 0; case 1 -> 0.02f; case 2 -> 0.12f; case 3 -> 0.16f; default -> 0.3f; };
                if (f % 24 == 0) rise = r.nextInt(4) == 0 ? 0.2f : 0;
                if (f % 52 == 0) b.state[0] = switch (r.nextInt(4)) { case 0 -> Horde.WANDER; case 1 -> Horde.ALERT; default -> Horde.CHASE; };
                if (r.nextInt(90) == 0) ClipPick.shot(b, 0, r.nextBoolean() ? ClipSet.LUNGE : ClipSet.HIT, t);
                if (f == 5000) b.lost[0] = AgentEvents.LOST_LEG_R;
                b.pspeed[0] = raw;
                b.pyaw[0] = 0;
                b.smooth(0, t);
                walked += b.pspeed[0] * 0.25;
                b.pstride[0] = walked;
                b.pmoving[0] = Math.min(1, b.pspeed[0] * 12);
                b.py[0] += rise * 0.25;
                p.pick(b, 0, t, 1);
                float[] now = weights(p);
                // (Losing a leg drops the body onto its hands at once, as it always has: that frame is a blow, not a blend.)
                if (before != null && f != 5000) {
                    for (int c = 0; c < ClipSet.COUNT; c++) {
                        worstAb = Math.max(worstAb, Math.abs(now[c] - before[c]));
                    }
                    for (int c = ClipSet.COUNT; c < now.length; c++) {
                        worstC = Math.max(worstC, Math.abs(now[c] - before[c]));
                    }
                }
                before = now;
            }
            // A quarter tick of a 6-tick smoothstep moves at most 0.0625; a one-shot comes in over 2 ticks (0.125).
            assertTrue(worstAb < 0.08f, "seed " + seed + ": largest clip weight step " + worstAb);
            assertTrue(worstC < 0.135f, "seed " + seed + ": largest one-shot weight step " + worstC);
        }
    }

    /** A near Bloomed hunts with the crowd's own clip on its chest, head and arms; its legs and hips stay the animator's. */
    @Test
    void eliteBodiesHuntWithTheCrowdsMoves() throws IOException {
        BodyPool pool = BakeMeshTest.pool();
        double[] scratch = new double[3];
        for (BloomStrain st : BloomStrain.values()) {
            for (int stage = 1; stage <= 3; stage++) {
                long seed = new BloomKind(st, stage, 0).stamp(stage * 31L + 7);
                BodyGenome g = BloomBodies.genome(seed);
                BodyAssembly.Assembled body = BodyAssembly.assemble(pool, g);
                BodyAnimator.Input in = new BodyAnimator.Input(3.1f, 0.6f, 40, 10, -5, false, false, false, false, 0, seed, "shamble", false);
                for (double run : new double[]{0, 0.4, 1}) {
                    for (double t = 0; t < 1; t += 0.0625) {
                        double[][] base = BodyAnimator.pose(body, in);
                        double[][] anim = BodyAnimator.pose(body, in);
                        HuntLayer.apply(body, anim, seed, false, t, 0, run, scratch);
                        for (int i = 0; i < anim.length; i++) assertArrayEquals(base[i], anim[i], 1e-12, "weight 0 changes nothing");
                        HuntLayer.apply(body, anim, seed, false, t, 1, run, scratch);
                        int walk = ClipPick.huntClip(seed, false, false), scr = ClipPick.scrambleClip(seed);
                        for (int i = 0; i < anim.length; i++) {
                            byte role = BodyBaker.roleOf(body, i, body.bones().get(i));
                            double[] a = new double[3], b = new double[3];
                            HuntClips.part(walk, role, t, a, HuntClips.lean(body.pitch()));
                            HuntClips.part(scr, role, t, b, HuntClips.lean(body.pitch()));
                            String what = st + " " + stage + " bone " + i + " role " + role + " t " + t + " run " + run;
                            for (int x = 0; x < 3; x++) {
                                double clip = a[x] * (1 - run) + b[x] * run;
                                if (role == BakedBody.CHEST || role == BakedBody.ARM_UPPER_L || role == BakedBody.ARM_UPPER_R
                                        || role == BakedBody.ARM_LOWER_L || role == BakedBody.ARM_LOWER_R)
                                    assertEquals(clip, anim[i][x], 1e-9, what);
                                else if (role == BakedBody.HEAD) assertEquals(base[i][x] + clip, anim[i][x], 1e-9, what);
                                else assertEquals(base[i][x], anim[i][x], 1e-12, what + ": legs and hips are the animator's");
                            }
                            if (role == BakedBody.ARM_LOWER_L || role == BakedBody.ARM_LOWER_R)
                                assertTrue(anim[i][0] >= -1e-9, what + ": elbow past straight " + anim[i][0]);
                        }
                    }
                }
            }
        }
    }

    /**
     * Jams's playtest (2026-12-20): the steps' side to side looked like stutter. Drawn at 120 fps through wander, hunt
     * and scramble at every cadence, the trunk's roll never changes speed by much from one frame to the next, and the
     * stride phase never leaps.
     */
    @Test
    void theSwayNeverStutters() throws IOException {
        BodyPool pool = BakeMeshTest.pool();
        int fps = 120;
        float dtk = 20f / fps;
        for (String spec : new String[]{"DWELLER:2:0:7", "BLIND:3:1:3", "WARD:2:0:11", "STACK:1:1:5", "DWELLER:3:1:2"}) {
            String[] sp = spec.split(":");
            long seed = new BloomKind(BloomStrain.valueOf(sp[0]), Integer.parseInt(sp[1]), Integer.parseInt(sp[2])).stamp(Long.parseLong(sp[3]));
            BodyGenome g = BloomBodies.genome(seed);
            BodyAssembly.Assembled body = BodyAssembly.assemble(pool, g);
            com.jams.relicforge.core.bake.BakedBody baked = BodyBaker.bake(body, g, "skin_waxy", true);
            int torso = baked.part(BakedBody.TORSO);
            float[] w = new float[baked.parts * 12];
            for (byte st : new byte[]{Horde.WANDER, Horde.CHASE}) {
                for (float speed : new float[]{0.04f, 0.1f, 0.17f}) {
                    CrowdBodies b = one(seed);
                    b.body[0] = baked;
                    b.state[0] = st;
                    ClipPick p = new ClipPick();
                    double walked = 0, prevR = Double.NaN, prevV = Double.NaN, worstJump = 0, worstSpeed = 0;
                    float prevPhase = Float.NaN, worstStep = 0;
                    for (int f = 0; f < fps * 15; f++) {
                        float t = 100 + f * dtk;
                        walked += speed * dtk;
                        b.pspeed[0] = speed;
                        b.pmoving[0] = Math.min(1, speed * 12);
                        b.pstride[0] = (float) walked;
                        p.pick(b, 0, t, baked.scale);
                        Pose.compute(baked, baked.clips, p.a, p.pa, p.b, p.pb, p.blend, p.c, p.pc, p.wc, 0, 0, p.sway, p.legA(), p.legB(), w);
                        double roll = Math.toDegrees(Math.atan2(w[torso * 12 + 1], w[torso * 12 + 5]));
                        if (f > fps * 4) {
                            double v = (roll - prevR) * fps;
                            worstSpeed = Math.max(worstSpeed, Math.abs(v));
                            if (!Double.isNaN(prevV)) worstJump = Math.max(worstJump, Math.abs(v - prevV));
                            prevV = v;
                            if (p.blend > 0.99f && !Float.isNaN(prevPhase)) {
                                float d = p.pb - prevPhase;
                                d -= Math.round(d);
                                worstStep = Math.max(worstStep, Math.abs(d));
                            }
                        }
                        prevR = roll;
                        prevPhase = p.blend > 0.99f ? p.pb : Float.NaN;
                    }
                    String what = spec + " " + (st == Horde.CHASE ? "chase" : "wander") + " " + speed;
                    // Before the fix: rocking up to 1,040 deg/s, its speed changing by 880 deg/s in one frame.
                    assertTrue(worstJump < 40, what + ": roll speed changed by " + worstJump + " deg/s in a frame");
                    assertTrue(worstSpeed < 200, what + ": rolled at " + worstSpeed + " deg/s");
                    // An even phase at the quickest cadence (7 ticks a loop) moves 1/84 of a loop a frame; the warp may run it 2.2x.
                    assertTrue(worstStep < 0.04f, what + ": the stride phase leapt " + worstStep + " of a loop in a frame");
                }
            }
        }
    }
}
