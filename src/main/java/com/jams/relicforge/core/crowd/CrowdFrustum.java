package com.jams.relicforge.core.crowd;

/**
 * View frustum planes from a clip matrix (projection x view), for box tests with no allocation (horde rework W2:
 * Minecraft's Frustum only takes an AABB object, and its box test is private). Coordinates are camera-relative.
 */
public final class CrowdFrustum {
    /** 6 planes a, b, c, d: inside when a x + b y + c z + d >= 0. */
    private final float[] p = new float[24];
    private boolean all = true;
    /** The clip matrix (column-major), for {@link #offCentre}. */
    private final float[] m = new float[16];

    /** Planes from a column-major 4x4 (JOML's {@code get(float[])} order). */
    public void set(float[] m) {
        all = false;
        System.arraycopy(m, 0, this.m, 0, 16);
        for (int i = 0; i < 3; i++) {
            for (int sgn = 0; sgn < 2; sgn++) {
                int o = (i * 2 + sgn) * 4;
                float s = sgn == 0 ? 1 : -1;
                // row3 +- row i: (m[3 + 4c] +- m[i + 4c]) for column c.
                float a = m[3] + s * m[i], b = m[7] + s * m[4 + i], c = m[11] + s * m[8 + i], d = m[15] + s * m[12 + i];
                p[o] = a; p[o + 1] = b; p[o + 2] = c; p[o + 3] = d;
            }
        }
    }

    /** Every box passes (no matrix: the shadow pass). */
    public void all() {
        all = true;
    }

    /**
     * How far a camera-relative point is from the view's centre: 0 at the centre, 1 at the screen's edge (or behind
     * the camera), by the larger of its normalized x and y. 0 with no matrix.
     */
    public float offCentre(float x, float y, float z) {
        if (all) return 0;
        float cx = m[0] * x + m[4] * y + m[8] * z + m[12];
        float cy = m[1] * x + m[5] * y + m[9] * z + m[13];
        float w = m[3] * x + m[7] * y + m[11] * z + m[15];
        if (w <= 1e-4f) return 1;
        return Math.min(1, Math.max(Math.abs(cx), Math.abs(cy)) / w);
    }

    /** Whether any of the box may be in view. */
    public boolean box(float x0, float y0, float z0, float x1, float y1, float z1) {
        if (all) return true;
        for (int o = 0; o < 24; o += 4) {
            float a = p[o], b = p[o + 1], c = p[o + 2];
            // The corner farthest along the plane's normal.
            float x = a >= 0 ? x1 : x0, y = b >= 0 ? y1 : y0, z = c >= 0 ? z1 : z0;
            if (a * x + b * y + c * z + p[o + 3] < 0) return false;
        }
        return true;
    }
}
