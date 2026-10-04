package com.jams.relicforge.core.facsimile;

/**
 * Bends a limb so its end reaches a target. Two-segment limbs (thigh and shin, upper arm and
 * forearm) are solved exactly, the knee or elbow placed on the side of its pole; three-segment
 * ones (the extra-jointed arm) too, in a zigzag; anything longer uses FABRIK, started from the
 * animated pose so it keeps its bends.
 * Then the solved joints are turned back into bone frames: each bone is swung (shortest arc)
 * from where the animation had it onto its new direction, so twist and odd rest angles survive.
 */
public final class LimbIK {
    private LimbIK() {}

    private static final int FABRIK_PASSES = 12;

    /**
     * New joint positions for {@code joints} (root first, end last) with the end on
     * {@code target} or as near as the limb reaches. The root never moves; bone lengths are kept.
     */
    public static double[][] solve(double[][] joints, double[] target, double[] pole) {
        int n = joints.length;
        double[] len = new double[n - 1];
        double total = 0;
        for (int i = 0; i + 1 < n; i++) {
            len[i] = len(sub(joints[i + 1], joints[i]));
            total += len[i];
        }
        double[][] out = new double[n][];
        for (int i = 0; i < n; i++) out[i] = joints[i].clone();
        double[] root = joints[0];
        double[] toTarget = sub(target, root);
        double d = len(toTarget);
        if (d < 1e-6 || total < 1e-6) return out;
        if (n == 3) return twoBone(root, target, len[0], len[1], pole);

        double[] u = scale(toTarget, 1 / d);
        if (d >= total) {
            double run = 0;
            for (int i = 1; i < n; i++) {
                run += len[i - 1];
                out[i] = add(root, scale(u, run));
            }
            return out;
        }
        if (n == 4) return threeBone(root, target, len[0], len[1], len[2], pole);
        // Lean the middle joints towards the pole first, so the chain folds the way it should.
        for (int i = 1; i < n - 1; i++) out[i] = add(out[i], scale(pole, 0.5 * len[i - 1]));
        for (int pass = 0; pass < FABRIK_PASSES; pass++) {
            out[n - 1] = target.clone();
            for (int i = n - 2; i >= 0; i--) out[i] = add(out[i + 1], scale(norm(sub(out[i], out[i + 1])), len[i]));
            out[0] = root.clone();
            for (int i = 1; i < n; i++) out[i] = add(out[i - 1], scale(norm(sub(out[i], out[i - 1])), len[i - 1]));
            if (len(sub(out[n - 1], target)) < 0.01) break;
        }
        return out;
    }

    /**
     * Three segments (the extra-jointed arm), solved without iterating so it can't flicker between
     * frames: the first joint swings out towards the pole just far enough that the rest of the
     * chain is left the same share of its reach as the whole limb has, then the last two solve
     * exactly, bending back the other way: a zigzag, like an insect's leg.
     */
    static double[][] threeBone(double[] root, double[] target, double a, double b, double c, double[] pole) {
        double[] toTarget = sub(target, root);
        double d = len(toTarget);
        double[] u = scale(toTarget, 1 / d);
        double[] v = sub(pole, scale(u, dot(pole, u)));
        if (len(v) < 1e-6) v = perpendicular(u);
        v = norm(v);
        double share = d / (a + b + c);
        double m = Math.max(Math.abs(b - c) + 1e-3, Math.min(b + c - 1e-3, share * (b + c)));
        double cos = Math.max(-1, Math.min(1, (d * d + a * a - m * m) / (2 * a * d)));
        double sin = Math.sqrt(1 - cos * cos);
        double[] first = add(root, scale(add(scale(u, cos), scale(v, sin)), a));
        double[][] rest = twoBone(first, target, b, c, scale(v, -1));
        return new double[][]{root.clone(), first, rest[1], rest[2]};
    }

    /** The exact two-segment solve: the triangle hip-knee-ankle with the knee towards the pole. */
    static double[][] twoBone(double[] root, double[] target, double a, double b, double[] pole) {
        double[] toTarget = sub(target, root);
        double raw = len(toTarget);
        double[] u = raw < 1e-9 ? new double[]{0, -1, 0} : scale(toTarget, 1 / raw);
        double d = Math.max(Math.abs(a - b) + 1e-4, Math.min(a + b - 1e-4, raw));
        double[] v = sub(pole, scale(u, dot(pole, u)));
        if (len(v) < 1e-6) v = perpendicular(u);
        v = norm(v);
        double x = (a * a - b * b + d * d) / (2 * d);
        double h = Math.sqrt(Math.max(0, a * a - x * x));
        double[] knee = add(root, add(scale(u, x), scale(v, h)));
        double[] end = add(root, scale(u, d));
        return new double[][]{root.clone(), knee, end};
    }

    /**
     * Rewrites the frames of a solved chain, then of everything hung on it (toes, fingers).
     * The foot keeps its rest orientation (flat on the ground) once the solve has more than half
     * the say; before that it keeps the animation's.
     */
    public static void apply(Mat4[] world, Mat4[] local, int[] parents, int[] chain, double[][] joints, double[] endRest, double weight) {
        boolean[] changed = new boolean[world.length];
        for (int k = 0; k + 1 < chain.length; k++) {
            int bone = chain[k];
            double[] was = sub(world[chain[k + 1]].origin(), world[bone].origin());
            double[] now = sub(joints[k + 1], joints[k]);
            double[] q = between(norm(was), norm(now));
            world[bone] = Mat4.of(mul3(q, world[bone].rotation()), joints[k]);
            changed[bone] = true;
        }
        int end = chain[chain.length - 1];
        double[] endRot = weight >= 0.5 ? endRest : world[end].rotation();
        world[end] = Mat4.of(endRot, joints[joints.length - 1]);
        changed[end] = true;
        for (int i = 0; i < world.length; i++) {
            if (changed[i] || parents[i] < 0 || !changed[parents[i]]) continue;
            world[i] = world[parents[i]].mul(local[i]);
            changed[i] = true;
        }
    }

    /** The shortest-arc rotation (3x3, row major) taking unit vector a onto unit vector b. */
    static double[] between(double[] a, double[] b) {
        double c = dot(a, b);
        double[] axis = cross(a, b);
        double s = len(axis);
        if (s < 1e-9) {
            if (c > 0) return new double[]{1, 0, 0, 0, 1, 0, 0, 0, 1};
            axis = perpendicular(a); // opposite: half a turn about any perpendicular
            s = 0;
            c = -1;
        } else {
            axis = scale(axis, 1 / s);
        }
        double x = axis[0], y = axis[1], z = axis[2], t = 1 - c;
        return new double[]{
                t * x * x + c, t * x * y - s * z, t * x * z + s * y,
                t * x * y + s * z, t * y * y + c, t * y * z - s * x,
                t * x * z - s * y, t * y * z + s * x, t * z * z + c};
    }

    /** Part of the shortest-arc turn from unit vector a onto unit vector b: {@code t} of the way (3x3, row major). */
    static double[] turn(double[] a, double[] b, double t) {
        double[] axis = cross(a, b);
        double s = len(axis), angle = Math.atan2(s, dot(a, b)) * t;
        if (s < 1e-9) {
            if (dot(a, b) > 0) return new double[]{1, 0, 0, 0, 1, 0, 0, 0, 1};
            axis = perpendicular(a);
        } else {
            axis = scale(axis, 1 / s);
        }
        double x = axis[0], y = axis[1], z = axis[2], c = Math.cos(angle), sn = Math.sin(angle), k = 1 - c;
        return new double[]{
                k * x * x + c, k * x * y - sn * z, k * x * z + sn * y,
                k * x * y + sn * z, k * y * y + c, k * y * z - sn * x,
                k * x * z - sn * y, k * y * z + sn * x, k * z * z + c};
    }

    static double[] mul3(double[] a, double[] b) {
        double[] r = new double[9];
        for (int i = 0; i < 3; i++) {
            for (int j = 0; j < 3; j++) r[i * 3 + j] = a[i * 3] * b[j] + a[i * 3 + 1] * b[3 + j] + a[i * 3 + 2] * b[6 + j];
        }
        return r;
    }

    static double[] perpendicular(double[] u) {
        double[] p = Math.abs(u[1]) < 0.9 ? cross(u, new double[]{0, 1, 0}) : cross(u, new double[]{1, 0, 0});
        return norm(p);
    }

    public static double[] lerp(double[] a, double[] b, double t) {
        return new double[]{a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t, a[2] + (b[2] - a[2]) * t};
    }

    static double[] add(double[] a, double[] b) {
        return new double[]{a[0] + b[0], a[1] + b[1], a[2] + b[2]};
    }

    static double[] sub(double[] a, double[] b) {
        return new double[]{a[0] - b[0], a[1] - b[1], a[2] - b[2]};
    }

    static double[] scale(double[] a, double k) {
        return new double[]{a[0] * k, a[1] * k, a[2] * k};
    }

    static double dot(double[] a, double[] b) {
        return a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
    }

    static double[] cross(double[] a, double[] b) {
        return new double[]{a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};
    }

    static double len(double[] a) {
        return Math.sqrt(dot(a, a));
    }

    static double[] norm(double[] a) {
        double l = len(a);
        return l < 1e-12 ? new double[]{0, -1, 0} : scale(a, 1 / l);
    }
}
