package com.jams.relicforge.core.crowd;

import com.jams.relicforge.core.bake.BakedBody;

/**
 * Crowd wounds: a crowd corpse lying on uneven ground fits it (as CorpseRest tips a near mob's), by tilt only: the
 * ground is sampled under its hips, its head and either side of the hips, and its kept lying pose is pitched along its
 * length, rolled across it and dropped or raised to the ground under the hips. Asked once when it settles and done at
 * most {@link #PER_TICK} a client tick (a mass kill queues), on the kept pose, so it costs nothing per frame. No
 * drape (limbs bending over edges): that stays with near bodies.
 */
public final class CorpseFit {
    /** Where the ground is: the top of the first solid surface at or below {@code y + 1.5} down to {@code y - 2}, NaN if none. */
    public interface Ground {
        float top(double x, double y, double z);
    }

    public static final int PER_TICK = 4;
    static final float MAX_TILT = 0.6f, MAX_DROP = 1.0f, MAX_RISE = 0.6f;
    /** Side samples this far (body px) either side of the hips. */
    static final float SIDE = 5;

    private CorpseFit() {}

    /**
     * Fits a lying pose (world: parts x 12, body px) at feet (x, y, z) facing yaw: out = pitch, roll (radians), drop
     * (body px). Returns false when the hips have no ground under them (out zeros).
     */
    public static boolean fit(BakedBody body, float[] world, double x, double y, double z, float yaw, Ground g, float[] out) {
        out[0] = out[1] = out[2] = 0;
        int root = 0;
        for (int p = 0; p < body.parts; p++) if (body.parent[p] < 0) { root = p; break; }
        int far = root;
        float farD = 0;
        float hx = world[root * 12 + 3], hz = world[root * 12 + 11];
        for (int p = 0; p < body.parts; p++) {
            float dx = world[p * 12 + 3] - hx, dz = world[p * 12 + 11] - hz;
            float d = dx * dx + dz * dz;
            if (d > farD) { farD = d; far = p; }
        }
        if (body.headPart >= 0) {
            float dx = world[body.headPart * 12 + 3] - hx, dz = world[body.headPart * 12 + 11] - hz;
            if (dx * dx + dz * dz > 4) far = body.headPart;
        }
        float lx = world[far * 12 + 3] - hx, lz = world[far * 12 + 11] - hz;
        float len = (float) Math.sqrt(lx * lx + lz * lz);
        float s = body.scale / 16f;
        float hips = top(g, hx, hz, x, y, z, yaw, s);
        if (Float.isNaN(hips)) return false;
        float drop = Math.max(-MAX_DROP, Math.min(MAX_RISE, (float) (hips - y)));
        out[2] = drop / s;
        if (len < 2) return true;
        float ux = lx / len, uz = lz / len, px = -uz, pz = ux;
        float head = top(g, hx + lx, hz + lz, x, y, z, yaw, s);
        if (!Float.isNaN(head)) out[0] = clampTilt((float) Math.atan2(head - hips, len * s));
        float r = top(g, hx + px * SIDE, hz + pz * SIDE, x, y, z, yaw, s);
        float l = top(g, hx - px * SIDE, hz - pz * SIDE, x, y, z, yaw, s);
        if (!Float.isNaN(r) && !Float.isNaN(l)) out[1] = clampTilt((float) Math.atan2(r - l, 2 * SIDE * s));
        return true;
    }

    private static float clampTilt(float a) {
        return Math.max(-MAX_TILT, Math.min(MAX_TILT, a));
    }

    /** Ground under a body-space point (px), world blocks. */
    private static float top(Ground g, float bx, float bz, double x, double y, double z, float yaw, float s) {
        float th = (float) (Math.PI * 1.5 - yaw);
        float c = (float) Math.cos(th), sn = (float) Math.sin(th);
        double wx = x + (c * bx + sn * bz) * s, wz = z + (-sn * bx + c * bz) * s;
        return g.top(wx, y, wz);
    }

    /**
     * Applies a fit to a lying pose in place: about the hips, pitched about the horizontal across its length (a positive
     * pitch raises the head end), rolled about its length (a positive roll raises its right-hand side, +P), then
     * dropped by {@code drop} px.
     */
    public static void apply(BakedBody body, float[] world, float pitch, float roll, float drop) {
        if (pitch == 0 && roll == 0 && drop == 0) return;
        int root = 0;
        for (int p = 0; p < body.parts; p++) if (body.parent[p] < 0) { root = p; break; }
        float hx = world[root * 12 + 3], hy = world[root * 12 + 7], hz = world[root * 12 + 11];
        int far = body.headPart >= 0 ? body.headPart : root;
        float lx = world[far * 12 + 3] - hx, lz = world[far * 12 + 11] - hz;
        float len = (float) Math.sqrt(lx * lx + lz * lz);
        if (len < 1e-3f) {
            // (No length to tilt along: find the farthest part.)
            for (int p = 0; p < body.parts; p++) {
                float dx = world[p * 12 + 3] - hx, dz = world[p * 12 + 11] - hz;
                float d = (float) Math.sqrt(dx * dx + dz * dz);
                if (d > len) { len = d; lx = dx; lz = dz; }
            }
        }
        float r00 = 1, r01 = 0, r02 = 0, r10 = 0, r11 = 1, r12 = 0, r20 = 0, r21 = 0, r22 = 1;
        if (len >= 1e-3f) {
            float ux = lx / len, uz = lz / len, px = -uz, pz = ux;
            // R = Rot(L, -roll) * Rot(P, pitch).
            float[] a = axis(px, 0, pz, pitch, A), b = axis(ux, 0, uz, -roll, Bm);
            r00 = b[0] * a[0] + b[1] * a[3] + b[2] * a[6]; r01 = b[0] * a[1] + b[1] * a[4] + b[2] * a[7]; r02 = b[0] * a[2] + b[1] * a[5] + b[2] * a[8];
            r10 = b[3] * a[0] + b[4] * a[3] + b[5] * a[6]; r11 = b[3] * a[1] + b[4] * a[4] + b[5] * a[7]; r12 = b[3] * a[2] + b[4] * a[5] + b[5] * a[8];
            r20 = b[6] * a[0] + b[7] * a[3] + b[8] * a[6]; r21 = b[6] * a[1] + b[7] * a[4] + b[8] * a[7]; r22 = b[6] * a[2] + b[7] * a[5] + b[8] * a[8];
        }
        for (int p = 0; p < body.parts; p++) {
            int w = p * 12;
            for (int c = 0; c < 3; c++) {
                float m0 = world[w + c], m1 = world[w + 4 + c], m2 = world[w + 8 + c];
                world[w + c] = r00 * m0 + r01 * m1 + r02 * m2;
                world[w + 4 + c] = r10 * m0 + r11 * m1 + r12 * m2;
                world[w + 8 + c] = r20 * m0 + r21 * m1 + r22 * m2;
            }
            float dx = world[w + 3] - hx, dy = world[w + 7] - hy, dz = world[w + 11] - hz;
            world[w + 3] = r00 * dx + r01 * dy + r02 * dz + hx;
            world[w + 7] = r10 * dx + r11 * dy + r12 * dz + hy + drop;
            world[w + 11] = r20 * dx + r21 * dy + r22 * dz + hz;
        }
    }

    // (Two small scratch matrices: fits run on the render thread only.)
    private static final float[] A = new float[9], Bm = new float[9];

    /** Rotation about a unit axis (Rodrigues), into m. */
    private static float[] axis(float x, float y, float z, float ang, float[] m) {
        float c = (float) Math.cos(ang), s = (float) Math.sin(ang), t = 1 - c;
        m[0] = t * x * x + c; m[1] = t * x * y - s * z; m[2] = t * x * z + s * y;
        m[3] = t * x * y + s * z; m[4] = t * y * y + c; m[5] = t * y * z - s * x;
        m[6] = t * x * z - s * y; m[7] = t * y * z + s * x; m[8] = t * z * z + c;
        return m;
    }
}
