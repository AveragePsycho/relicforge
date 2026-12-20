package com.jams.relicforge.core;

import com.jams.relicforge.core.bake.BakedBody;
import com.jams.relicforge.core.bake.BodyBaker;
import com.jams.relicforge.core.bake.ClipSet;
import com.jams.relicforge.core.bake.Pose;
import com.jams.relicforge.core.crowd.ClipPick;
import com.jams.relicforge.core.crowd.CrowdBodies;
import com.jams.relicforge.core.facsimile.BodyAssembly;
import com.jams.relicforge.core.facsimile.BodyGenome;
import com.jams.relicforge.core.facsimile.BodyPart;
import com.jams.relicforge.core.facsimile.BodyPool;
import com.jams.relicforge.core.horde.Horde;
import com.jams.relicforge.core.infected.BloomBodies;
import com.jams.relicforge.core.infected.BloomKind;
import com.jams.relicforge.core.infected.BloomStrain;
import org.junit.jupiter.api.Test;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Horde rework A1 (Jams's playtest 2026-12-20: walks in slow motion, cycles not matching the ground): the standing
 * foot stays put while a crowd body walks, at every pace from a wander to a run, and the steps keep a living cadence.
 */
class CrowdStrideTest {
    private static final float DT = 0.25f;

    @Test
    void feetStayPutAndStepsKeepACadence() throws IOException {
        BodyPool pool = BakeMeshTest.pool();
        float[] speeds = {0.02f, 0.04f, 0.06f, 0.09f, 0.12f, 0.15f, 0.17f};
        for (BloomStrain st : BloomStrain.values()) {
            for (int stage = 1; stage <= 3; stage++) {
                long seed = new BloomKind(st, stage, 0).stamp(stage * 31L + 7);
                BodyGenome g = BloomBodies.genome(seed);
                BodyAssembly.Assembled body = BodyAssembly.assemble(pool, g);
                String skin = pool.get(BodyPart.Slot.SKIN, g.skin()).map(p -> p.skin().material()).orElse("skin_waxy");
                BakedBody b = BodyBaker.bake(body, g, skin, true);
                for (int clip : new int[]{ClipSet.WALK, ClipSet.LIMP, ClipSet.SPRINT, ClipSet.HUNT, ClipSet.HUNT_DRAG, ClipSet.SCRAMBLE,
                        ClipSet.SCRAMBLE_LOW})
                    assertTrue(b.loopBlocks[clip] > 0.3f && b.loopBlocks[clip] < 3.5f, st + " " + stage + " " + ClipSet.NAMES[clip] + " " + b.loopBlocks[clip]);
                for (float v : speeds) walk(b, seed, v, false, st + " " + stage);
                for (float v : new float[]{0.02f, 0.04f, 0.06f}) walk(b, seed, v, true, st + " " + stage + " limping");
                // Hunting (animation A2): the lurch and the scramble, both variants (seeds differ in which they take).
                for (long k = 0; k < 2; k++)
                    for (float v : new float[]{0.06f, 0.1f, 0.15f, 0.17f}) walk(b, seed + k * 977, v, false, true, st + " " + stage + " hunting " + k);
            }
        }
    }

    private static void walk(BakedBody b, long seed, float speed, boolean limp, String what) {
        walk(b, seed, speed, limp, false, what);
    }

    private static void walk(BakedBody b, long seed, float speed, boolean limp, boolean hunting, String what) {
        CrowdBodies s = new CrowdBodies();
        s.add(1, 0);
        s.seed[0] = seed;
        s.body[0] = b;
        s.state[0] = hunting ? Horde.CHASE : Horde.WANDER;
        s.gait[0] = limp ? ClipPick.LIMPS : 0;
        ClipPick p = new ClipPick();
        float[] w = new float[b.parts * 12];
        int l = b.part(BakedBody.LEG_LOWER_L), r = b.part(BakedBody.LEG_LOWER_R);
        float[] el = end(b, l), er = end(b, r);
        double walked = 0, slip = 0, ground = 0, lastPhase = 0, turned = 0;
        float px = 0;
        int frames = 0;
        float lastZl = 0, lastZr = 0;
        double lastWalked = 0;
        for (int f = 0; f < 1200; f++) {
            float t = 10 + f * DT;
            s.pspeed[0] = speed;
            s.pyaw[0] = 0;
            s.smooth(0, t);
            walked += s.pspeed[0] * DT;
            s.pstride[0] = walked;
            p.pick(s, 0, t, b.scale);
            Pose.compute(b, b.clips, p.a, p.pa, p.b, p.pb, p.blend, p.c, p.pc, p.wc, 0, 0, p.sway, p.legA(), p.legB(), w);
            // The standing foot: the one sweeping back in the body (pendulum legs barely lift). Forward is -Z: the
            // ground under the body moves back by what it walked, so a standing foot's world z holds.
            float zl = at(w, l, el, 2) * b.scale / 16f, zr = at(w, r, er, 2) * b.scale / 16f;
            int foot = zl - lastZl > zr - lastZr ? l : r;
            float z = (foot == l ? zl : zr) - (float) walked;
            float lastFootZ = (foot == l ? lastZl : lastZr) - (float) lastWalked;
            lastZl = zl;
            lastZr = zr;
            lastWalked = walked;
            if (f >= 400) {
                // (A stumble buckles a knee on purpose: its frames don't count.)
                if (p.c != ClipSet.STUMBLE) slip += Math.abs(z - lastFootZ);
                ground += s.pspeed[0] * DT;
                float ph = moving(p.a) ? p.pa : p.pb;
                double d = ph - lastPhase;
                if (d < 0) d += 1;
                turned += d;
                lastPhase = ph;
                frames++;
            } else if (f == 399) {
                lastPhase = moving(p.a) ? p.pa : p.pb;
            }
        }
        String at = what + " at " + speed;
        // Under 10% of the ground walked, plus the standing pose's own breathing under a shuffle's short steps
        // (about 0.0015 blocks a tick, a fortieth of a pixel).
        double allowed = 0.10 * ground + 0.0015 * frames * DT;
        assertTrue(slip < allowed, at + ": the standing foot slid " + slip + " over " + ground + " walked");
        double ticksALoop = frames * DT / turned;
        assertTrue(ticksALoop <= 30.5, at + ": a loop takes " + ticksALoop + " ticks");
        assertTrue(ticksALoop >= ClipPick.LOOP_TICKS_MIN - 0.5, at + ": a loop takes " + ticksALoop + " ticks");
    }

    private static boolean moving(int clip) {
        return clip == ClipSet.WALK || clip == ClipSet.LIMP || clip == ClipSet.SPRINT || clip == ClipSet.HUNT
                || clip == ClipSet.HUNT_DRAG || clip == ClipSet.SCRAMBLE || clip == ClipSet.SCRAMBLE_LOW;
    }

    private static float[] end(BakedBody b, int p) {
        float[] bx = b.full[p].box;
        return new float[]{(bx[0] + bx[3]) / 2, bx[1], (bx[2] + bx[5]) / 2};
    }

    private static float at(float[] w, int p, float[] e, int row) {
        int o = p * 12 + row * 4;
        return w[o] * e[0] + w[o + 1] * e[1] + w[o + 2] * e[2] + w[o + 3];
    }

    @Test
    void slowWalkersTakeShortStepsNotSlowOnes() {
        // A wander at 0.03 blocks a tick with a 1.1-block loop: short steps, a loop in about 26 ticks (it was 79).
        float amp = ClipPick.amplitude(ClipSet.WALK, 1.1f, 0.03f);
        assertTrue(amp < 0.8f && amp >= ClipPick.AMP_MIN, "amplitude " + amp);
        assertEquals(1, ClipPick.amplitude(ClipSet.WALK, 1.1f, 0.09f));
    }
}
