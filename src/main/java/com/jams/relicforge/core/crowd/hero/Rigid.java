package com.jams.relicforge.core.crowd.hero;

/**
 * Rigid turns on posed part matrices (horde rework W6): Pose leaves 12 floats a part (3x4 row-major, body pixels), and
 * the hero layer turns a part and everything hanging from it about a joint. Floats only, no allocation: a 3x3 turn is
 * passed in a caller's {@code float[9]}.
 */
public final class Rigid {
    private Rigid() {}

    /** A point given in part {@code p}'s frame, in body space: out[o..o+2]. */
    public static void point(float[] world, int p, float x, float y, float z, float[] out, int o) {
        int w = p * 12;
        out[o] = world[w] * x + world[w + 1] * y + world[w + 2] * z + world[w + 3];
        out[o + 1] = world[w + 4] * x + world[w + 5] * y + world[w + 6] * z + world[w + 7];
        out[o + 2] = world[w + 8] * x + world[w + 9] * y + world[w + 10] * z + world[w + 11];
    }

    /**
     * The turn taking unit vector a onto unit vector b by the shortest way, into r (row-major 3x3). Opposite vectors
     * turn half round an axis square to a; equal ones give the identity.
     */
    public static void between(float ax, float ay, float az, float bx, float by, float bz, float[] r) {
        float kx = ay * bz - az * by, ky = az * bx - ax * bz, kz = ax * by - ay * bx;
        float c = ax * bx + ay * by + az * bz;
        float s2 = kx * kx + ky * ky + kz * kz;
        if (s2 < 1e-12f) {
            if (c > 0) { identity(r); return; }
            // Half a turn about any axis square to a.
            float px = Math.abs(ax) < 0.9f ? 1 : 0, py = px == 1 ? 0 : 1;
            float ux = ay * 0 - az * py, uy = az * px - ax * 0, uz = ax * py - ay * px;
            float l = (float) Math.sqrt(ux * ux + uy * uy + uz * uz);
            axisAngle(ux / l, uy / l, uz / l, -1, 0, r);
            return;
        }
        float s = (float) Math.sqrt(s2);
        axisAngle(kx / s, ky / s, kz / s, c, s, r);
    }

    /** A turn of angle with cosine c and sine s about unit axis (x, y, z) (Rodrigues), into r. */
    public static void axisAngle(float x, float y, float z, float c, float s, float[] r) {
        float t = 1 - c;
        r[0] = c + x * x * t;     r[1] = x * y * t - z * s; r[2] = x * z * t + y * s;
        r[3] = y * x * t + z * s; r[4] = c + y * y * t;     r[5] = y * z * t - x * s;
        r[6] = z * x * t - y * s; r[7] = z * y * t + x * s; r[8] = c + z * z * t;
    }

    /**
     * The turn from unit a toward unit b by {@code frac} of the angle between them, and at most {@code maxDeg} degrees
     * (use 360 for no limit), into r.
     */
    public static void toward(float ax, float ay, float az, float bx, float by, float bz, float frac, float maxDeg, float[] r) {
        float kx = ay * bz - az * by, ky = az * bx - ax * bz, kz = ax * by - ay * bx;
        float s2 = kx * kx + ky * ky + kz * kz;
        float c = ax * bx + ay * by + az * bz;
        if (s2 < 1e-12f || frac <= 0) { identity(r); return; }
        float s = (float) Math.sqrt(s2);
        float ang = (float) Math.atan2(s, c) * frac;
        float lim = (float) Math.toRadians(maxDeg);
        if (ang > lim) ang = lim;
        axisAngle(kx / s, ky / s, kz / s, (float) Math.cos(ang), (float) Math.sin(ang), r);
    }

    public static void identity(float[] r) {
        r[0] = 1; r[1] = 0; r[2] = 0;
        r[3] = 0; r[4] = 1; r[5] = 0;
        r[6] = 0; r[7] = 0; r[8] = 1;
    }

    /**
     * Turns every part whose ancestor mask holds {@code bit} by r about body point (cx, cy, cz): its rotation becomes
     * r * rotation and its origin c + r (origin - c).
     */
    public static void turn(float[] world, int parts, int[] anc, int bit, float[] r, float cx, float cy, float cz) {
        for (int p = 0; p < parts; p++) {
            if ((anc[p] & bit) == 0) continue;
            int w = p * 12;
            for (int col = 0; col < 3; col++) {
                float a = world[w + col], b = world[w + 4 + col], c = world[w + 8 + col];
                world[w + col] = r[0] * a + r[1] * b + r[2] * c;
                world[w + 4 + col] = r[3] * a + r[4] * b + r[5] * c;
                world[w + 8 + col] = r[6] * a + r[7] * b + r[8] * c;
            }
            float tx = world[w + 3] - cx, ty = world[w + 7] - cy, tz = world[w + 11] - cz;
            world[w + 3] = cx + r[0] * tx + r[1] * ty + r[2] * tz;
            world[w + 7] = cy + r[3] * tx + r[4] * ty + r[5] * tz;
            world[w + 11] = cz + r[6] * tx + r[7] * ty + r[8] * tz;
        }
    }

    /** Moves every part down by dy (body pixels). */
    public static void lower(float[] world, int parts, float dy) {
        for (int p = 0; p < parts; p++) world[p * 12 + 7] -= dy;
    }

    /**
     * Per part, a mask of itself and every part above it (bit p for part p), from the parent table (parents first).
     * Bodies have at most 16 parts (BodyBaker.MAX_PARTS), so an int holds it.
     */
    public static void ancestors(int[] parent, int parts, int[] out) {
        for (int p = 0; p < parts; p++) out[p] = 1 << p | (parent[p] >= 0 ? out[parent[p]] : 0);
    }
}
