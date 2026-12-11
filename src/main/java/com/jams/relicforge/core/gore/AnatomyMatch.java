package com.jams.relicforge.core.gore;

import com.jams.relicforge.core.blight.Anatomy;

/**
 * Which part of a model each limb of a body plan is (design: "Applying it to any mob": no per-mob work). The plan
 * is laid over the model's own parts (core.blight.Anatomy, read from any vanilla model) by fitting the two bounding
 * boxes; then the head is the model's head, the trunk its body, and each other limb takes the nearest unclaimed limb
 * part. A limb left without a match simply isn't drawn wounded (its mechanics still count).
 */
public final class AnatomyMatch {
    private AnatomyMatch() {}

    /** Model part index for each plan limb, -1 for none. */
    public static int[] match(BodyPlan plan, Anatomy a) {
        int[] out = new int[plan.size()];
        java.util.Arrays.fill(out, -1);
        double[] mb = modelBounds(a), pb = planBounds(plan);
        if (mb == null || pb == null) return out;
        boolean[] taken = new boolean[a.parts.size()];
        double reach = Math.max(4, Math.max(mb[4] - mb[1], Math.max(mb[3] - mb[0], mb[5] - mb[2])) * 0.45);
        for (int i = 0; i < plan.size(); i++) {
            BodyPlan.Role role = plan.limb(i).role();
            if (role == BodyPlan.Role.HEAD && a.head >= 0 && !taken[a.head]) out[i] = a.head;
            else if (role == BodyPlan.Role.TRUNK && a.body >= 0 && !taken[a.body]) out[i] = a.body;
            if (out[i] >= 0) taken[out[i]] = true;
        }
        for (int i = 0; i < plan.size(); i++) {
            BodyPlan.Role role = plan.limb(i).role();
            if (role == BodyPlan.Role.HEAD || role == BodyPlan.Role.TRUNK) continue;
            double[] c = toModel(plan.limb(i).centre(), pb, mb);
            int best = -1;
            double bestD = reach * reach;
            for (int p : a.limbs) {
                if (taken[p] || !fits(role, a.parts.get(p).name())) continue;
                double[] q = a.centre(p);
                double d = (q[0] - c[0]) * (q[0] - c[0]) + (q[1] - c[1]) * (q[1] - c[1]) + (q[2] - c[2]) * (q[2] - c[2]);
                if (d < bestD) {
                    bestD = d;
                    best = p;
                }
            }
            if (best >= 0) {
                out[i] = best;
                taken[best] = true;
            }
        }
        return out;
    }

    /**
     * Whether a part may stand for a limb of this role by its name (Jams playtest 2026-12-10: a villager's second arm
     * took a leg, which then swung about as a broken arm): a part named as a leg is only ever a leg, an arm only an arm.
     */
    static boolean fits(BodyPlan.Role role, String name) {
        if (name == null) return true;
        String n = name.toLowerCase(java.util.Locale.ROOT);
        if (n.contains("leg")) return role == BodyPlan.Role.LEG;
        if (n.contains("arm")) return role == BodyPlan.Role.ARM;
        return true;
    }

    /** A plan point in a model's space, the plan laid over the model's bounds (a vanilla humanoid's own space if unreadable). */
    public static double[] planToModel(BodyPlan plan, Anatomy a, double[] p) {
        double[] mb = a == null ? null : modelBounds(a), pb = planBounds(plan);
        if (mb == null || pb == null) return new double[]{-p[0], 24 - p[1], p[2]};
        return toModel(p, pb, mb);
    }

    /** A plan point (Y up from the soles, the creature's right +X) in the model's space (Y down, its right -X). */
    static double[] toModel(double[] p, double[] pb, double[] mb) {
        double fx = (pb[3] - p[0]) / Math.max(1e-6, pb[3] - pb[0]);
        double fy = (pb[4] - p[1]) / Math.max(1e-6, pb[4] - pb[1]);
        double fz = (p[2] - pb[2]) / Math.max(1e-6, pb[5] - pb[2]);
        return new double[]{mb[0] + fx * (mb[3] - mb[0]), mb[1] + fy * (mb[4] - mb[1]), mb[2] + fz * (mb[5] - mb[2])};
    }

    static double[] modelBounds(Anatomy a) {
        double[] b = null;
        for (double[] x : a.bounds) {
            if (x == null) continue;
            if (b == null) b = x.clone();
            else for (int k = 0; k < 3; k++) {
                b[k] = Math.min(b[k], x[k]);
                b[k + 3] = Math.max(b[k + 3], x[k + 3]);
            }
        }
        return b;
    }

    static double[] planBounds(BodyPlan plan) {
        if (plan.size() == 0) return null;
        double[] b = {Double.MAX_VALUE, Double.MAX_VALUE, Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE};
        for (BodyPlan.Limb l : plan.limbs()) {
            for (int k = 0; k < 3; k++) {
                b[k] = Math.min(b[k], l.min()[k]);
                b[k + 3] = Math.max(b[k + 3], l.max()[k]);
            }
        }
        return b;
    }
}
