package com.jams.relicforge.core;

import com.jams.relicforge.core.bake.BakedBody;
import com.jams.relicforge.core.bake.ClipSet;
import com.jams.relicforge.core.bake.Pose;
import com.jams.relicforge.core.crowd.hero.LegIk;
import com.jams.relicforge.core.crowd.hero.Rigid;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.lang.management.ManagementFactory;

import static org.junit.jupiter.api.Assertions.*;

/** Horde rework W6: two-bone leg IK on posed parts. */
class CrowdHeroLegIkTest {

    /** Trunk (0), upper leg (1, hip at (2, 12, 0)), lower leg (2, knee at (2, 6, kneeZ)); sole 6 px below the knee. */
    static float[] leg(float kneeZ) {
        float[] w = new float[3 * 12];
        ident(w, 0, 0, 12, 0);
        ident(w, 1, 2, 12, 0);
        ident(w, 2, 2, 6, kneeZ);
        return w;
    }

    static void ident(float[] w, int p, float x, float y, float z) {
        int o = p * 12;
        w[o] = 1; w[o + 5] = 1; w[o + 10] = 1;
        w[o + 3] = x; w[o + 7] = y; w[o + 11] = z;
    }

    static final int[] PARENT = {-1, 0, 1};

    static int[] anc() {
        int[] a = new int[3];
        Rigid.ancestors(PARENT, 3, a);
        return a;
    }

    static float[] sole(float[] w) {
        float[] o = new float[3];
        Rigid.point(w, 2, 0, -6, 0, o, 0);
        return o;
    }

    @Test
    void reachesTargetsInsideRange() {
        int[] anc = anc();
        float[] s = new float[3], r = new float[9];
        for (float dy : new float[]{0.5f, 2, 4, 6, -0.4f}) {
            float[] w = leg(-1.5f);
            float a0 = dist(w, 1, 2);
            float[] before = sole(w);
            assertTrue(LegIk.solve(w, 3, anc, 1, 2, 0, -6, 0, dy, 1, 0, 0, s, r));
            float[] after = sole(w);
            assertEquals(before[1] + dy, after[1], 0.5f, "dy " + dy);
            assertEquals(before[0], after[0], 0.5f);
            assertEquals(before[2], after[2], 0.5f);
            // The knee still bends forward (-Z) of the hip-sole line, as the clip bent it.
            assertTrue(bendForward(w, after) > 0, "knee bends the same way, dy " + dy);
            // Bone lengths kept.
            assertEquals(a0, dist(w, 1, 2), 1e-3f);
            assertEquals(6, len(after[0] - w[24 + 3], after[1] - w[24 + 7], after[2] - w[24 + 11]), 1e-3f);
            // The trunk never moves.
            assertEquals(12, w[7], 0f);
        }
    }

    @Test
    void neverOverExtendsAndNoNaNAtFullExtension() {
        int[] anc = anc();
        float[] s = new float[3], r = new float[9];
        // Straight leg, pulled down past its length.
        float[] w = leg(0);
        assertTrue(LegIk.solve(w, 3, anc, 1, 2, 0, -6, 0, -5, 1, 0, 0, s, r));
        for (float v : w) assertFalse(Float.isNaN(v));
        float[] after = sole(w);
        assertTrue(len(after[0] - 2, after[1] - 12, after[2]) <= 12.0001f, "leg never pulls apart");
        // Bent leg asked far too low: straightens toward it, no more.
        w = leg(-2);
        float reach = dist(w, 1, 2) + 6;
        LegIk.solve(w, 3, anc, 1, 2, 0, -6, 0, -20, 1, 0, 0, s, r);
        for (float v : w) assertFalse(Float.isNaN(v));
        after = sole(w);
        assertTrue(len(after[0] - 2, after[1] - 12, after[2]) <= reach + 1e-4f);
        assertTrue(bendForward(w, after) > -1e-3f, "still bent forward, not flipped");
    }

    @Test
    void zeroOffsetLeavesThePose() {
        float[] w = leg(-1);
        float[] copy = w.clone();
        assertFalse(LegIk.solve(w, 3, anc(), 1, 2, 0, -6, 0, 0, 1, 0, 0, new float[3], new float[9]));
        assertArrayEquals(copy, w, 0f);
    }

    @Test
    void plantsARealBodysFoot() throws IOException {
        BakeMeshTest.Ref ref = BakeMeshTest.ref(BakeMeshTest.KINDS[1], 7);
        BakedBody b = ref.baked();
        int u = b.part(BakedBody.LEG_UPPER_L), l = b.part(BakedBody.LEG_LOWER_L);
        assertTrue(u >= 0 && l >= 0);
        int[] anc = new int[b.parts];
        Rigid.ancestors(b.parent, b.parts, anc);
        float[] w = new float[b.parts * 12], s = new float[3], r = new float[9];
        float[] box = b.full[l].box;
        float sx = (box[0] + box[3]) / 2, sy = box[1], sz = (box[2] + box[5]) / 2;
        for (float phase : new float[]{0, 0.25f, 0.5f}) {
            for (float dy : new float[]{-3, 3, 8}) {
                Pose.compute(b, b.clips, ClipSet.WALK, phase, w);
                float[] before = new float[3], after = new float[3];
                Rigid.point(w, l, sx, sy, sz, before, 0);
                float hx = w[u * 12 + 3], hy = w[u * 12 + 7], hz = w[u * 12 + 11];
                float reach = LegIk_len(w[l * 12 + 3] - hx, w[l * 12 + 7] - hy, w[l * 12 + 11] - hz)
                        + LegIk_len(before[0] - w[l * 12 + 3], before[1] - w[l * 12 + 7], before[2] - w[l * 12 + 11]);
                if (LegIk_len(before[0] - hx, before[1] + dy - hy, before[2] - hz) > reach * 0.99f) continue;   // out of reach
                LegIk.solve(w, b.parts, anc, u, l, sx, sy, sz, dy, 1, 0, 0, s, r);
                Rigid.point(w, l, sx, sy, sz, after, 0);
                assertEquals(before[1] + dy, after[1], 0.5f, "phase " + phase + " dy " + dy);
                for (float v : w) assertFalse(Float.isNaN(v));
            }
        }
    }

    @Test
    void aKneeBentAHairBackwardsComesOutForward() {
        // Round 2 R2: the clip's knee a hair behind the hip-sole line (a near-straight leg at the back of a stride).
        int[] anc = anc();
        float[] s = new float[3], r = new float[9];
        for (float dy : new float[]{0.5f, 2, 5, -0.3f}) {
            float[] w = leg(0.05f);
            LegIk.solve(w, 3, anc, 1, 2, 0, -6, 0, dy, 1, 0, 0, s, r);
            float flex = LegIk.flexion(w, 1, 2, 0, -6, 0, 1, 0, 0, s);
            assertTrue(flex >= LegIk.MIN_FLEX - 0.01f, "dy " + dy + " flexion " + flex);
            assertTrue(flex <= LegIk.MAX_FLEX + 0.01f);
        }
        // Facing +X (the pelvis turned: its right is +Z): the knee goes forward, +X.
        float[] w = leg(0.05f);
        LegIk.solve(w, 3, anc, 1, 2, 0, -6, 0, 3, 0, 0, 1, s, r);
        assertTrue(w[2 * 12 + 3] > 2, "knee toward +X, the forward given");
    }

    @Test
    void sweepEveryClipNeverBendsBackwards() throws IOException {
        float[] s = new float[3], r = new float[9], t = new float[3];
        int solved = 0;
        float worstMiss = 0, worstFlex = 999;
        for (BakeMeshTest.Ref ref : BakeMeshTest.refs()) {
            BakedBody b = ref.baked();
            int[] anc = new int[b.parts];
            Rigid.ancestors(b.parent, b.parts, anc);
            float[] w = new float[b.parts * 12];
            int root = 0;
            while (b.parent[root] >= 0) root++;
            for (int leg = 0; leg < 2; leg++) {
                int u = b.part(leg == 0 ? BakedBody.LEG_UPPER_L : BakedBody.LEG_UPPER_R);
                int l = b.part(leg == 0 ? BakedBody.LEG_LOWER_L : BakedBody.LEG_LOWER_R);
                if (u < 0 || l < 0) continue;
                float[] box = b.full[l].box;
                float sx = (box[0] + box[3]) / 2, sy = box[1], sz = (box[2] + box[5]) / 2;
                for (int clip = 0; clip < ClipSet.COUNT; clip++) {
                    for (int f = 0; f < 16; f++) {
                        Pose.compute(b, b.clips, clip, f / 16f, w);
                        float fx = w[root * 12], fy = w[root * 12 + 4], fz = w[root * 12 + 8];   // the hinge: pelvis +X
                        // The baked clip itself never bends a knee backwards (else the fix belongs to the bake).
                        float clipFlex = LegIk.flexion(w, u, l, sx, sy, sz, fx, fy, fz, s);
                        assertTrue(clipFlex > -0.5f, // (a straight leg reads +-0.03 from float noise)
                                 ref.kind().key() + " " + ClipSet.NAMES[clip] + " f" + f + " clip flexion " + clipFlex);
                        float[] base = w.clone();
                        for (int dy = -6; dy <= 6; dy++) {
                            if (dy == 0) continue;
                            System.arraycopy(base, 0, w, 0, w.length);
                            Rigid.point(w, l, sx, sy, sz, t, 0);
                            float hx = w[u * 12 + 3], hy = w[u * 12 + 7], hz = w[u * 12 + 11];
                            float a = len(w[l * 12 + 3] - hx, w[l * 12 + 7] - hy, w[l * 12 + 11] - hz);
                            float bb = len(t[0] - w[l * 12 + 3], t[1] - w[l * 12 + 7], t[2] - w[l * 12 + 11]);
                            float d = len(t[0] - hx, t[1] + dy - hy, t[2] - hz);
                            boolean inReach = d <= LegIk.maxReach(a, bb) - 1e-3f && d >= LegIk.minReach(a, bb) + 1e-3f;
                            float ty = t[1] + dy, tx = t[0], tz = t[2];
                            LegIk.solve(w, b.parts, anc, u, l, sx, sy, sz, dy, fx, fy, fz, s, r);
                            float flex = LegIk.flexion(w, u, l, sx, sy, sz, fx, fy, fz, s);
                            String at = ref.kind().key() + " " + ClipSet.NAMES[clip] + " f" + f + " leg " + leg + " dy " + dy;
                            for (float v : w) assertFalse(Float.isNaN(v), at);
                            worstFlex = Math.min(worstFlex, flex);
                            assertTrue(flex >= LegIk.MIN_FLEX - 0.05f && flex <= LegIk.MAX_FLEX + 0.05f, at + " flexion " + flex);
                            if (inReach) {
                                Rigid.point(w, l, sx, sy, sz, t, 0);
                                float miss = len(t[0] - tx, t[1] - ty, t[2] - tz);
                                worstMiss = Math.max(worstMiss, miss);
                                assertTrue(miss <= 0.1f, at + " missed by " + miss);
                                solved++;
                            }
                        }
                    }
                }
            }
        }
        System.out.printf("leg sweep: %d in-reach solves, worst miss %.4f px, least flexion %.2f deg%n", solved, worstMiss, worstFlex);
        assertTrue(solved > 1000);
    }

    @Test
    void allocatesNothing() {
        int[] anc = anc();
        float[] s = new float[3], r = new float[9];
        float[] w = leg(-1);
        float[] base = w.clone();
        for (int i = 0; i < 2000; i++) { System.arraycopy(base, 0, w, 0, w.length); LegIk.solve(w, 3, anc, 1, 2, 0, -6, 0, (i % 9) - 4, 1, 0, 0, s, r); }
        com.sun.management.ThreadMXBean mx = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        long t = Thread.currentThread().getId();
        long a0 = mx.getThreadAllocatedBytes(t);
        for (int i = 0; i < 10_000; i++) { System.arraycopy(base, 0, w, 0, w.length); LegIk.solve(w, 3, anc, 1, 2, 0, -6, 0, (i % 9) - 4, 1, 0, 0, s, r); }
        assertEquals(0, mx.getThreadAllocatedBytes(t) - a0);
    }

    static float dist(float[] w, int a, int b) {
        return len(w[a * 12 + 3] - w[b * 12 + 3], w[a * 12 + 7] - w[b * 12 + 7], w[a * 12 + 11] - w[b * 12 + 11]);
    }

    /** How far forward (-Z) the knee sits off the hip-sole line. */
    static float bendForward(float[] w, float[] sole) {
        float hx = w[15], hy = w[19], hz = w[23], kx = w[27] - hx, ky = w[31] - hy, kz = w[35] - hz;
        float ux = sole[0] - hx, uy = sole[1] - hy, uz = sole[2] - hz, ul = len(ux, uy, uz);
        ux /= ul; uy /= ul; uz /= ul;
        float d = kx * ux + ky * uy + kz * uz;
        return -(kz - uz * d);
    }

    static float LegIk_len(float x, float y, float z) {
        return len(x, y, z);
    }

    static float len(float x, float y, float z) {
        return (float) Math.sqrt(x * x + y * y + z * z);
    }
}
