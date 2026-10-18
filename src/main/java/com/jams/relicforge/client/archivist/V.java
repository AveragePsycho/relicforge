package com.jams.relicforge.client.archivist;

/** Small maths for the Archivist's sky meshes: three-float vectors, colours and the sky's hash. Plain Java. */
final class V {
    private V() {}

    static float[] v(float x, float y, float z) {
        return new float[] {x, y, z};
    }

    static float[] add(float[] a, float[] b) {
        return new float[] {a[0] + b[0], a[1] + b[1], a[2] + b[2]};
    }

    static float[] sub(float[] a, float[] b) {
        return new float[] {a[0] - b[0], a[1] - b[1], a[2] - b[2]};
    }

    static float[] mul(float[] a, float k) {
        return new float[] {a[0] * k, a[1] * k, a[2] * k};
    }

    /** a + b * k */
    static float[] mad(float[] a, float[] b, float k) {
        return new float[] {a[0] + b[0] * k, a[1] + b[1] * k, a[2] + b[2] * k};
    }

    static float dot(float[] a, float[] b) {
        return a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
    }

    static float[] cross(float[] a, float[] b) {
        return new float[] {a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};
    }

    static float len(float[] a) {
        return (float) Math.sqrt(dot(a, a));
    }

    static float[] norm(float[] a) {
        float l = len(a);
        return l < 1e-9f ? new float[] {0, 1, 0} : mul(a, 1 / l);
    }

    static float[] lerp(float[] a, float[] b, float t) {
        return new float[] {a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t, a[2] + (b[2] - a[2]) * t};
    }

    /** Any unit vector square to {@code d}. */
    static float[] square(float[] d) {
        float[] up = Math.abs(d[1]) < 0.9f ? new float[] {0, 1, 0} : new float[] {1, 0, 0};
        return norm(cross(d, up));
    }

    /** {@code p} turned by {@code ang} about the unit axis {@code k} (Rodrigues). */
    static float[] rot(float[] p, float[] k, float ang) {
        float c = (float) Math.cos(ang), s = (float) Math.sin(ang);
        float[] kxp = cross(k, p);
        float kd = dot(k, p) * (1 - c);
        return new float[] {p[0] * c + kxp[0] * s + k[0] * kd, p[1] * c + kxp[1] * s + k[1] * kd, p[2] * c + kxp[2] * s + k[2] * kd};
    }

    static float[] rgb(int c) {
        return new float[] {((c >> 16) & 255) / 255f, ((c >> 8) & 255) / 255f, (c & 255) / 255f};
    }

    static float[] mix(float[] a, float[] b, float t) {
        return lerp(a, b, t);
    }

    /**
     * rf438: a smooth curve through {@code p} (Catmull-Rom, ends held), {@code u} 0..1 by the length of the legs
     * between them; {@code leg}, if given, gets the leg it is on (0 = between p[0] and p[1]).
     */
    static float[] spline(float[][] p, float u, int[] leg) {
        int n = p.length;
        if (n == 1) return p[0].clone();
        float[] at = new float[n];
        for (int i = 1; i < n; i++) at[i] = at[i - 1] + Math.max(1e-3f, len(sub(p[i], p[i - 1])));
        float want = Math.max(0, Math.min(1, u)) * at[n - 1];
        int i = 0;
        while (i < n - 2 && want > at[i + 1]) i++;
        if (leg != null) leg[0] = i;
        float t = (want - at[i]) / (at[i + 1] - at[i]);
        float[] a = p[Math.max(0, i - 1)], b = p[i], c = p[i + 1], d = p[Math.min(n - 1, i + 2)];
        float t2 = t * t, t3 = t2 * t;
        float[] out = new float[3];
        for (int k = 0; k < 3; k++) {
            out[k] = 0.5f * (2 * b[k] + (-a[k] + c[k]) * t + (2 * a[k] - 5 * b[k] + 4 * c[k] - d[k]) * t2 + (-a[k] + 3 * b[k] - 3 * c[k] + d[k]) * t3);
        }
        return out;
    }

    static float clamp(float v) {
        return Math.max(0, Math.min(1, v));
    }

    static float smooth(float x) {
        x = clamp(x);
        return x * x * (3 - 2 * x);
    }

    /** The sky's hash ({@code IndoorSky.hash}): 0..1 from two ints and a seed. */
    static float hash(int x, int z, int seed) {
        long h = (x * 374761393L + z * 668265263L + seed * 2147483647L) & 0xFFFFFFFFL;
        h = ((h ^ (h >> 13)) * 1274126177L) & 0xFFFFFFFFL;
        return ((h ^ (h >> 16)) & 0xFFFF) / 65535f;
    }

    /** Smooth value noise round a loop of {@code cells} cells, {@code f} in 0..1 round it. */
    static float loop(float f, int cells, int seed) {
        float x = f * cells;
        int i = (int) Math.floor(x);
        float t = smooth(x - i);
        float a = hash(Math.floorMod(i, cells), 0, seed), b = hash(Math.floorMod(i + 1, cells), 0, seed);
        return a + (b - a) * t;
    }
}
