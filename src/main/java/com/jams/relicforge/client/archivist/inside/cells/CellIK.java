package com.jams.relicforge.client.archivist.inside.cells;

/**
 * The cells' limbs, solved each frame with no allocation: an exact two-bone solve (hip, knee toward a pole, foot) and
 * FABRIK for longer chains, as core/facsimile/LimbIK solves the Facsimile's (that one allocates per call, too much for
 * dozens of Swarmers a frame), and the planted-foot gait phased by the distance walked, as ConstructGait and the
 * Tender's walkers step (rf327/rf328): a foot on the ground moves back exactly as fast as the body goes forward, so it
 * never slides. Plain Java, shared by the game and the offline roster.
 */
public final class CellIK {
    private CellIK() {}

    /**
     * The knee of a two-bone limb from hip (hx, hy, hz) to foot (fx, fy, fz), bones {@code a} and {@code b} long, bent
     * toward the pole direction (px, py, pz): into {@code out} at {@code o}. Out of reach, the foot is left where it is
     * and the leg points at it, straight as it goes.
     */
    public static void knee(float[] out, int o, float hx, float hy, float hz, float fx, float fy, float fz, float a, float b,
                            float px, float py, float pz) {
        float ux = fx - hx, uy = fy - hy, uz = fz - hz;
        float raw = (float) Math.sqrt(ux * ux + uy * uy + uz * uz);
        if (raw < 1e-6f) {
            ux = 0;
            uy = -1;
            uz = 0;
            raw = 1e-6f;
        } else {
            ux /= raw;
            uy /= raw;
            uz /= raw;
        }
        float d = Math.max(Math.abs(a - b) + 1e-4f, Math.min(a + b - 1e-4f, raw));
        // the pole, square to the hip-foot line
        float dp = px * ux + py * uy + pz * uz;
        float vx = px - ux * dp, vy = py - uy * dp, vz = pz - uz * dp;
        float vl = (float) Math.sqrt(vx * vx + vy * vy + vz * vz);
        if (vl < 1e-6f) {
            // any square direction
            vx = -uz;
            vy = 0;
            vz = ux;
            vl = (float) Math.sqrt(vx * vx + vz * vz);
            if (vl < 1e-6f) {
                vx = 1;
                vl = 1;
            }
        }
        vx /= vl;
        vy /= vl;
        vz /= vl;
        float x = (a * a - b * b + d * d) / (2 * d);
        float h = (float) Math.sqrt(Math.max(0, a * a - x * x));
        out[o] = hx + ux * x + vx * h;
        out[o + 1] = hy + uy * x + vy * h;
        out[o + 2] = hz + uz * x + vz * h;
    }

    /**
     * Bends the chain of {@code n} joints in {@code p} (xyz each, root first; segment lengths in {@code len}) so its end
     * reaches (tx, ty, tz), or as near as it reaches: FABRIK, {@code passes} times over. The root stays; the chain starts
     * from the pose it's given (so a chain laid out in its rest curl each frame solves the same way every frame).
     */
    public static void fabrik(float[] p, int n, float[] len, float tx, float ty, float tz, int passes) {
        float rx = p[0], ry = p[1], rz = p[2];
        float total = 0;
        for (int i = 0; i + 1 < n; i++) total += len[i];
        float dx = tx - rx, dy = ty - ry, dz = tz - rz, d = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (d >= total) {
            // out of reach: straight at it
            float run = 0;
            for (int i = 1; i < n; i++) {
                run += len[i - 1];
                p[i * 3] = rx + dx / d * run;
                p[i * 3 + 1] = ry + dy / d * run;
                p[i * 3 + 2] = rz + dz / d * run;
            }
            return;
        }
        for (int pass = 0; pass < passes; pass++) {
            int e = (n - 1) * 3;
            p[e] = tx;
            p[e + 1] = ty;
            p[e + 2] = tz;
            for (int i = n - 2; i >= 0; i--) pull(p, i, i + 1, len[i]);
            p[0] = rx;
            p[1] = ry;
            p[2] = rz;
            for (int i = 1; i < n; i++) pull(p, i, i - 1, len[i - 1]);
            float ex = p[e] - tx, ey = p[e + 1] - ty, ez = p[e + 2] - tz;
            if (ex * ex + ey * ey + ez * ez < 1e-4f) break;
        }
    }

    /** Moves joint {@code i} to {@code l} from joint {@code j}, along the line between them. */
    private static void pull(float[] p, int i, int j, float l) {
        float x = p[i * 3] - p[j * 3], y = p[i * 3 + 1] - p[j * 3 + 1], z = p[i * 3 + 2] - p[j * 3 + 2];
        float d = (float) Math.sqrt(x * x + y * y + z * z);
        if (d < 1e-6f) {
            y = -1;
            d = 1;
            x = z = 0;
        }
        p[i * 3] = p[j * 3] + x / d * l;
        p[i * 3 + 1] = p[j * 3 + 1] + y / d * l;
        p[i * 3 + 2] = p[j * 3 + 2] + z / d * l;
    }

    /**
     * Where a foot stands in the body's frame (feet on y 0, +z forward) after {@code strode} walked: its home (hx, hz),
     * its stride, the share of each stride it's planted ({@code duty}), its place in the cycle ({@code phase}) and how
     * high it lifts stepping. Planted, it slides back exactly as far as the body has gone forward (so it stays put on
     * the ground); stepping, it swings forward to land half a planted run ahead of home. Into {@code out} at {@code o}.
     */
    public static void foot(float[] out, int o, float hx, float hz, float strode, float stride, float duty, float phase, float lift) {
        float f = strode / stride + phase;
        f -= (float) Math.floor(f);
        float run = duty * stride;
        if (f < duty) {
            out[o] = hx;
            out[o + 1] = 0;
            out[o + 2] = hz + run * (0.5f - f / duty);
        } else {
            float s = (f - duty) / (1 - duty), e = s * s * (3 - 2 * s);
            out[o] = hx;
            out[o + 1] = lift * CellMesh.sin(CellMesh.PI * s);
            out[o + 2] = hz - run * 0.5f + run * e;
        }
    }

    /** Whether the foot is planted at {@code strode} (as {@link #foot} reckons it). */
    public static boolean planted(float strode, float stride, float duty, float phase) {
        float f = strode / stride + phase;
        f -= (float) Math.floor(f);
        return f < duty;
    }
}
