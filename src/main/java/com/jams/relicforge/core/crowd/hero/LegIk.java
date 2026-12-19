package com.jams.relicforge.core.crowd.hero;

/**
 * Two-bone leg IK on posed parts (horde rework W6, round 2 R2): moves a foot's sole by {@code dy} body pixels (up
 * positive) by turning the upper leg about the hip and the lower about the knee.
 *
 * <p>The knee always bends the way a knee bends: the bend plane comes from a pole, the knee's hinge (the pelvis's own
 * right, +X, so it follows yaw and lean) crossed with the hip-target line: forward for a hanging leg, up for a leg raised
 * in front, down for one trailing behind. At most {@link #SIDE_BLEND} of the clip's own sideways knee offset is
 * blended in (a splayed limp keeps its splay), and the pole never has less than {@link #MIN_FORWARD} along the
 * hinge's own bend direction.
 * (Round 1 took the plane from wherever the clip's knee lay: on a straight leg that is a hair behind the line as often
 * as in front, and the knee folded backwards.) Flexion is held in [{@link #MIN_FLEX}, {@link #MAX_FLEX}] degrees: a
 * target too far is reached as far as a 2-degree bend allows, never by locking or hyperextending the knee. No
 * allocation.
 */
public final class LegIk {
    private LegIk() {}

    /** Knee flexion limits, degrees (0 = straight leg). */
    public static final float MIN_FLEX = 2, MAX_FLEX = 150;
    /** Share of the clip's sideways knee offset kept in the pole. */
    public static final float SIDE_BLEND = 0.2f;
    /** The pole's least component along the hinge's bend direction. */
    public static final float MIN_FORWARD = 0.2f;

    private static final float COS_MIN_FLEX = (float) Math.cos(Math.toRadians(180 - MIN_FLEX));
    private static final float COS_MAX_FLEX = (float) Math.cos(Math.toRadians(180 - MAX_FLEX));

    /** The farthest a leg of thigh a and shin b reaches with its knee bent the least allowed. */
    public static float maxReach(float a, float b) {
        return (float) Math.sqrt(Math.max(0, a * a + b * b - 2 * a * b * COS_MIN_FLEX));
    }

    /** The nearest the foot comes to the hip with the knee bent the most allowed. */
    public static float minReach(float a, float b) {
        return (float) Math.sqrt(Math.max(0, a * a + b * b - 2 * a * b * COS_MAX_FLEX));
    }

    /**
     * How far (body pixels) the sole's target {@code dy} away lies past the leg's {@link #maxReach} (0 when in reach):
     * what the hips would have to come down for the foot to land.
     */
    public static float shortBy(float[] world, int upper, int lower, float sx, float sy, float sz, float dy, float[] s) {
        if (upper < 0 || lower < 0) return 0;
        int wu = upper * 12, wl = lower * 12;
        float hx = world[wu + 3], hy = world[wu + 7], hz = world[wu + 11];
        float kx = world[wl + 3], ky = world[wl + 7], kz = world[wl + 11];
        Rigid.point(world, lower, sx, sy, sz, s, 0);
        float a = len(kx - hx, ky - hy, kz - hz), b = len(s[0] - kx, s[1] - ky, s[2] - kz);
        float d = len(s[0] - hx, s[1] + dy - hy, s[2] - hz);
        return Math.max(0, d - maxReach(a, b));
    }

    /**
     * @param anc     ancestor masks ({@link Rigid#ancestors})
     * @param upper   upper leg part (hip at its origin)
     * @param lower   lower leg part (knee at its origin)
     * @param sx..sz  the sole, in the lower part's own frame
     * @param dy      how far to move the sole, body pixels (up +)
     * @param fx..fz  the knee hinge, body space (unit; the pelvis part's +X, the body's right)
     * @param s       scratch, at least 3 floats
     * @param r       scratch for a turn, 9 floats
     * @return false when nothing was done (no move asked, or a leg of no length)
     */
    public static boolean solve(float[] world, int parts, int[] anc, int upper, int lower, float sx, float sy, float sz,
                                float dy, float fx, float fy, float fz, float[] s, float[] r) {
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
        float dMax = maxReach(a, b), dMin = minReach(a, b);
        if (d > dMax) d = dMax;
        if (d < dMin) d = dMin;
        // The pole: hinge x line (forward for a hanging leg, up for a raised one, down for a trailing one).
        float qx = fy * uz - fz * uy, qy = fz * ux - fx * uz, qz = fx * uy - fy * ux;
        float ql = len(qx, qy, qz);
        // The clip's own knee offset square to the line, for its sideways part.
        float dot = ax * ux + ay * uy + az * uz;
        float cx = ax - ux * dot, cy = ay - uy * dot, cz = az - uz * dot;
        float cl = len(cx, cy, cz);
        float vx, vy, vz;
        if (ql < 0.1f) {
            // The leg lies along the hinge (splayed straight out sideways): the clip's own bend, if it bends at all.
            if (cl < 1e-3f * a) return false;
            vx = cx / cl; vy = cy / cl; vz = cz / cl;
        } else {
            qx /= ql; qy /= ql; qz /= ql;
            vx = qx; vy = qy; vz = qz;
            if (cl > 1e-3f * a) {
                float k = (cx * qx + cy * qy + cz * qz) / cl;   // the clip offset's share along the pole
                float sxx = cx / cl - qx * k, syy = cy / cl - qy * k, szz = cz / cl - qz * k;
                vx += sxx * SIDE_BLEND; vy += syy * SIDE_BLEND; vz += szz * SIDE_BLEND;
            }
            float vl = len(vx, vy, vz);
            vx /= vl; vy /= vl; vz /= vl;
            float along = vx * qx + vy * qy + vz * qz;
            if (along < MIN_FORWARD) {
                float t = MIN_FORWARD - along;
                vx += qx * t; vy += qy * t; vz += qz * t;
                vl = len(vx, vy, vz);
                vx /= vl; vy /= vl; vz /= vl;
            }
        }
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
        float gx0 = s[0] - nkx, gy0 = s[1] - nky, gz0 = s[2] - nkz;
        float g0 = len(gx0, gy0, gz0);
        float gx = hx + ux * d - nkx, gy = hy + uy * d - nky, gz = hz + uz * d - nkz;
        float gl = len(gx, gy, gz);
        if (g0 < 1e-6f || gl < 1e-6f) return true;
        Rigid.between(gx0 / g0, gy0 / g0, gz0 / g0, gx / gl, gy / gl, gz / gl, r);
        Rigid.turn(world, parts, anc, 1 << lower, r, nkx, nky, nkz);
        return true;
    }

    /**
     * The knee's flexion in degrees, signed: positive when the knee sits on the hinge's bend side of the hip-sole line
     * (hinge fx..fz = the pelvis's right: forward of a hanging leg), negative when it is bent backwards. For tests.
     */
    public static float flexion(float[] world, int upper, int lower, float sx, float sy, float sz, float fx, float fy, float fz, float[] s) {
        int wu = upper * 12, wl = lower * 12;
        float hx = world[wu + 3], hy = world[wu + 7], hz = world[wu + 11];
        float kx = world[wl + 3], ky = world[wl + 7], kz = world[wl + 11];
        Rigid.point(world, lower, sx, sy, sz, s, 0);
        float ax = kx - hx, ay = ky - hy, az = kz - hz, bx = s[0] - kx, by = s[1] - ky, bz = s[2] - kz;
        float al = len(ax, ay, az), bl = len(bx, by, bz);
        float c = (ax * bx + ay * by + az * bz) / Math.max(1e-6f, al * bl);
        float ang = (float) Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, c))));
        float ux = s[0] - hx, uy = s[1] - hy, uz = s[2] - hz, ul = Math.max(1e-6f, len(ux, uy, uz));
        ux /= ul; uy /= ul; uz /= ul;
        float dd = ax * ux + ay * uy + az * uz;
        float px = fy * uz - fz * uy, py = fz * ux - fx * uz, pz = fx * uy - fy * ux;
        float sign = (ax - ux * dd) * px + (ay - uy * dd) * py + (az - uz * dd) * pz;
        return sign >= 0 ? ang : -ang;
    }

    static float len(float x, float y, float z) {
        return (float) Math.sqrt(x * x + y * y + z * z);
    }
}
