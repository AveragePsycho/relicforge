package com.jams.relicforge.core.crowd.hero;

/**
 * Two-bone leg IK on posed parts (horde rework W6): moves a foot's sole by {@code dy} body pixels (up positive) by
 * turning the upper leg about the hip and the lower about the knee, in the plane the clip already bends the leg in,
 * so the knee keeps bending the way it bent. Out-of-reach targets are brought to 99.9% of the leg's length: the leg
 * straightens toward them and never pulls apart. No allocation.
 */
public final class LegIk {
    private LegIk() {}

    /** Reach held short of a straight leg (a fully straight knee has no bend plane). */
    static final float REACH = 0.999f;

    /**
     * @param anc     ancestor masks ({@link Rigid#ancestors})
     * @param upper   upper leg part (hip at its origin)
     * @param lower   lower leg part (knee at its origin)
     * @param sx..sz  the sole, in the lower part's own frame
     * @param dy      how far to move the sole, body pixels (up +)
     * @param s       scratch, at least 3 floats
     * @param r       scratch for a turn, 9 floats
     * @return false when nothing was done (no move asked, or a leg of no length)
     */
    public static boolean solve(float[] world, int parts, int[] anc, int upper, int lower, float sx, float sy, float sz,
                                float dy, float[] s, float[] r) {
        if (Math.abs(dy) < 1e-3f || upper < 0 || lower < 0) return false;
        int wu = upper * 12, wl = lower * 12;
        float hx = world[wu + 3], hy = world[wu + 7], hz = world[wu + 11];
        float kx = world[wl + 3], ky = world[wl + 7], kz = world[wl + 11];
        Rigid.point(world, lower, sx, sy, sz, s, 0);
        float px = s[0], py = s[1], pz = s[2];
        float tx = px, ty = py + dy, tz = pz;
        float ax = kx - hx, ay = ky - hy, az = kz - hz;
        float bx = px - kx, by = py - ky, bz = pz - kz;
        float a = len(ax, ay, az), b = len(bx, by, bz);
        if (a < 1e-3f || b < 1e-3f) return false;
        float ux = tx - hx, uy = ty - hy, uz = tz - hz;
        float d = len(ux, uy, uz);
        if (d < 1e-3f) return false;
        ux /= d; uy /= d; uz /= d;
        float dMax = (a + b) * REACH, dMin = Math.abs(a - b) + 1e-3f;
        if (d > dMax) d = dMax;
        if (d < dMin) d = dMin;
        // The bend plane: the knee's offset square to the hip-target line (else forward, -Z).
        float dot = ax * ux + ay * uy + az * uz;
        float vx = ax - ux * dot, vy = ay - uy * dot, vz = az - uz * dot;
        float vl = len(vx, vy, vz);
        if (vl < 1e-3f * a) {
            float f = -uz;   // (0, 0, -1) . u
            vx = -ux * f; vy = -uy * f; vz = -1 - uz * f;
            vl = len(vx, vy, vz);
            if (vl < 1e-6f) { vx = 0; vy = 1; vz = 0; vl = 1; }
        }
        vx /= vl; vy /= vl; vz /= vl;
        float cosA = (a * a + d * d - b * b) / (2 * a * d);
        if (cosA > 1) cosA = 1;
        if (cosA < -1) cosA = -1;
        float sinA = (float) Math.sqrt(Math.max(0, 1 - cosA * cosA));
        float nkx = hx + (ux * cosA + vx * sinA) * a, nky = hy + (uy * cosA + vy * sinA) * a, nkz = hz + (uz * cosA + vz * sinA) * a;
        // Hip turn: old knee direction onto the new one.
        Rigid.between(ax / a, ay / a, az / a, (nkx - hx) / a, (nky - hy) / a, (nkz - hz) / a, r);
        Rigid.turn(world, parts, anc, 1 << upper, r, hx, hy, hz);
        // Knee turn: the sole (now moved with the hip turn) onto the target, about the new knee.
        Rigid.point(world, lower, sx, sy, sz, s, 0);
        float qx = s[0] - nkx, qy = s[1] - nky, qz = s[2] - nkz;
        float ql = len(qx, qy, qz);
        float gx = hx + ux * d - nkx, gy = hy + uy * d - nky, gz = hz + uz * d - nkz;
        float gl = len(gx, gy, gz);
        if (ql < 1e-6f || gl < 1e-6f) return true;
        Rigid.between(qx / ql, qy / ql, qz / ql, gx / gl, gy / gl, gz / gl, r);
        Rigid.turn(world, parts, anc, 1 << lower, r, nkx, nky, nkz);
        return true;
    }

    static float len(float x, float y, float z) {
        return (float) Math.sqrt(x * x + y * y + z * z);
    }
}
