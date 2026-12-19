package com.jams.relicforge.core.crowd;

import com.jams.relicforge.core.bake.BakedBody;
import com.jams.relicforge.core.bake.Pose;
import com.jams.relicforge.core.horde.AgentEvents;

/**
 * Crowd wounds: a Broken arm on a crowd body hangs (as GoreDangle hangs a near mob's): after Pose, the upper arm points
 * down in body space whatever its clip did, swinging like a pendulum driven by the distance the body walked and how
 * fast (no state: the same inputs give the same swing), and the lower arm hangs straight from it with a lag; whatever
 * hangs from them is carried along. Rigid part frames only (Pose's are). No allocation: one scratch array, kept.
 */
public final class HangingArms {
    /** Swing (radians) at a walk, at rest (a slow sway), and the outward splay. */
    static final float SWING_WALK = 0.55f, SWING_REST = 0.08f, SPLAY = 0.12f, LAG = 0.35f;

    private static final float DEG = (float) (180 / Math.PI);
    private float[] old = new float[16 * 12];

    /**
     * Hangs the Broken arms of a posed body. {@code broken}: AgentEvents.LOST_* bits of its Broken limbs (lost ones
     * already taken out); {@code stride} blocks walked, {@code speed} blocks a tick, {@code t} ticks.
     */
    public void apply(BakedBody body, float[] world, int broken, double stride, float speed, float t, long seed) {
        if ((broken & (AgentEvents.LOST_ARM_L | AgentEvents.LOST_ARM_R)) == 0) return;
        int n = body.parts * 12;
        if (old.length < n) old = new float[n * 2];
        // (Angles in degrees through Pose's sine table: no Math.sin.)
        float phase = (seed & 1023) * 0.352f;
        float walk = Math.min(1, speed * 6);
        float strideDeg = (float) ((stride * 126.0) % 360.0);
        for (int side = 0; side < 2; side++) {
            int bit = side == 0 ? AgentEvents.LOST_ARM_L : AgentEvents.LOST_ARM_R;
            if ((broken & bit) == 0) continue;
            byte upperRole = side == 0 ? BakedBody.ARM_UPPER_L : BakedBody.ARM_UPPER_R;
            byte lowerRole = side == 0 ? BakedBody.ARM_LOWER_L : BakedBody.ARM_LOWER_R;
            int up = body.part(upperRole);
            if (up < 0) continue;
            float sgn = side == 0 ? -1 : 1;   // left arm out to -X
            float tDeg = (t * 4.01f) % 360f;
            float sw = SWING_WALK * walk * Pose.sin(strideDeg + phase) + SWING_REST * Pose.sin(tDeg + phase * 3);
            float sp = sgn * SPLAY * (0.6f + 0.4f * Pose.sin(tDeg * 0.71f + phase));
            float lag = -LAG * SWING_WALK * walk * Pose.cos(strideDeg + phase);
            // Keep the old frames of what hangs from the arm (carried below).
            for (int p = up + 1; p < body.parts; p++) {
                if (below(body, p, up)) System.arraycopy(world, p * 12, old, p * 12, 12);
            }
            // Upper arm: its joint where the pose put it, its turn Rz(splay) Rx(swing) in body space.
            int w = up * 12;
            rot(world, w, sw, sp);
            for (int p = up + 1; p < body.parts; p++) {
                if (!below(body, p, up)) continue;
                int pp = body.parent[p];
                if (body.role[p] == lowerRole && pp >= 0) {
                    // Lower arm: from its parent's new frame through the joint offset, lagging the swing.
                    hang(world, body.base, p, pp, lag);
                } else {
                    carry(world, old, p, pp);
                }
            }
        }
    }

    /** Whether p hangs (at any depth) from part a. */
    private static boolean below(BakedBody body, int p, int a) {
        for (int q = body.parent[p]; q >= 0; q = body.parent[q]) if (q == a) return true;
        return false;
    }

    /** world[w..] rotation := Rz(z) * Rx(x), translation kept. */
    private static void rot(float[] m, int w, float x, float z) {
        float xd = x * DEG, zd = z * DEG;
        float cx = Pose.cos(xd), sx = Pose.sin(xd), cz = Pose.cos(zd), sz = Pose.sin(zd);
        // Rz = [cz -sz 0; sz cz 0; 0 0 1], Rx = [1 0 0; 0 cx -sx; 0 sx cx].
        m[w] = cz; m[w + 1] = -sz * cx; m[w + 2] = sz * sx;
        m[w + 4] = sz; m[w + 5] = cz * cx; m[w + 6] = -cz * sx;
        m[w + 8] = 0; m[w + 9] = sx; m[w + 10] = cx;
    }

    /** world[p] = world[pp] * base[p] * Rx(lag). */
    private static void hang(float[] m, float[] base, int p, int pp, float lag) {
        int a = pp * 12, b = p * 12;
        float c = Pose.cos(lag * DEG), s = Pose.sin(lag * DEG);
        for (int r = 0; r < 3; r++) {
            float a0 = m[a + r * 4], a1 = m[a + r * 4 + 1], a2 = m[a + r * 4 + 2];
            // T = A3 * base3, then * Rx(lag) on the columns 1 and 2.
            float t0 = a0 * base[b] + a1 * base[b + 4] + a2 * base[b + 8];
            float t1 = a0 * base[b + 1] + a1 * base[b + 5] + a2 * base[b + 9];
            float t2 = a0 * base[b + 2] + a1 * base[b + 6] + a2 * base[b + 10];
            m[b + r * 4 + 3] = a0 * base[b + 3] + a1 * base[b + 7] + a2 * base[b + 11] + m[a + r * 4 + 3];
            m[b + r * 4] = t0;
            m[b + r * 4 + 1] = t1 * c + t2 * s;
            m[b + r * 4 + 2] = -t1 * s + t2 * c;
        }
    }

    /** world[p] = world[pp] * inverse(old[pp]) * old[p]: carried rigidly with its parent. */
    private void carry(float[] m, float[] old, int p, int pp) {
        if (pp < 0) return;
        int a = pp * 12, b = p * 12;
        // rel = R_old_pp^T * (old_p - t_old_pp), rotation R_old_pp^T * R_old_p.
        for (int r = 0; r < 3; r++) {
            for (int c = 0; c < 3; c++) {
                rel[r * 4 + c] = old[a + r] * old[b + c] + old[a + 4 + r] * old[b + 4 + c] + old[a + 8 + r] * old[b + 8 + c];
            }
            float dx = old[b + 3] - old[a + 3], dy = old[b + 7] - old[a + 7], dz = old[b + 11] - old[a + 11];
            rel[r * 4 + 3] = old[a + r] * dx + old[a + 4 + r] * dy + old[a + 8 + r] * dz;
        }
        for (int r = 0; r < 3; r++) {
            float a0 = m[a + r * 4], a1 = m[a + r * 4 + 1], a2 = m[a + r * 4 + 2];
            for (int c = 0; c < 4; c++) {
                m[b + r * 4 + c] = a0 * rel[c] + a1 * rel[4 + c] + a2 * rel[8 + c] + (c == 3 ? m[a + r * 4 + 3] : 0);
            }
        }
    }

    private final float[] rel = new float[12];
}
