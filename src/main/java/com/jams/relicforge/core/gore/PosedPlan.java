package com.jams.relicforge.core.gore;

/**
 * Where a wounded body's limbs really are (Jams 2026-12-11: hitboxes not where the limbs are; blows on a prone
 * creature found the wrong limb). The plan's boxes are the body standing; a creature crawling, fallen, leaning on a
 * tripod or on its side is drawn turned about its feet (client GoreGait). This maps a point of the body as drawn back
 * to the standing plan, so a blow is looked up against the boxes where the limbs are drawn. Body pixels throughout
 * (Y up from the soles, the creature's right +X, its front -Z), the pose fully blended in. Pure, so it can be tested.
 */
public final class PosedPlan {
    private PosedPlan() {}

    /** How a body is turned: pitch (dips its front) and roll (dips its right), radians, then shifted by {@code t}. */
    public record Pose(double pitch, double roll, double[] t) {
        public static final Pose NONE = new Pose(0, 0, new double[3]);

        public boolean none() {
            return pitch == 0 && roll == 0 && t[0] == 0 && t[1] == 0 && t[2] == 0;
        }
    }

    /** The pose GoreGait draws this body in for its state. {@code humanoid}: a vanilla humanoid model's own crawl. */
    public static Pose of(BodyPlan plan, long state, boolean humanoid) {
        if (plan == null || state == 0) return Pose.NONE;
        GaitPick gait = GaitPick.of(plan, state);
        if ((gait == GaitPick.CRAWL || gait == GaitPick.FALLEN) && plan.kind() == BodyPlan.Kind.BIPED) {
            // Face down, lifted a little off the ground, slid back to lie over where it stood.
            return humanoid ? new Pose(Math.PI / 2, 0, new double[]{0, 2, 12})
                    : new Pose(Math.PI / 2, 0, new double[]{0, 2.4, plan.height() * 0.5});
        }
        GaitLean lean = GaitLean.of(plan, state, gait);
        if (lean == GaitLean.NONE) return Pose.NONE;
        double legLen = 0;
        for (int i : plan.of(BodyPlan.Role.LEG)) legLen = Math.max(legLen, plan.limb(i).max()[1]);
        return new Pose(lean.pitch(), lean.roll(), new double[]{0, -lean.drop() * legLen, 0});
    }

    /** A point of the body as drawn in {@code pose}, where it is on the standing plan. */
    public static double[] unpose(Pose pose, double[] p) {
        if (pose.none()) return p.clone();
        double x = p[0] - pose.t[0], y = p[1] - pose.t[1], z = p[2] - pose.t[2];
        // Undo the pitch (drawn: y' = y cos + z sin, z' = -y sin + z cos), then the roll (x' = x cos + y sin, y' = -x sin + y cos).
        double c = Math.cos(pose.pitch), s = Math.sin(pose.pitch);
        double y1 = y * c - z * s, z1 = y * s + z * c;
        double cr = Math.cos(pose.roll), sr = Math.sin(pose.roll);
        double x2 = x * cr - y1 * sr, y2 = x * sr + y1 * cr;
        return new double[]{x2, y2, z1};
    }

    /** The other way: a point of the standing plan, where it's drawn in {@code pose}. */
    public static double[] pose(Pose pose, double[] p) {
        if (pose.none()) return p.clone();
        double cr = Math.cos(pose.roll), sr = Math.sin(pose.roll);
        double x1 = p[0] * cr + p[1] * sr, y1 = -p[0] * sr + p[1] * cr, z1 = p[2];
        double c = Math.cos(pose.pitch), s = Math.sin(pose.pitch);
        double y2 = y1 * c + z1 * s, z2 = -y1 * s + z1 * c;
        return new double[]{x1 + pose.t[0], y2 + pose.t[1], z2 + pose.t[2]};
    }

    /** A ray (origin, direction) against the body as drawn, turned back onto the standing plan. */
    public static double[][] unposeRay(Pose pose, double[] o, double[] d) {
        double[] a = unpose(pose, o), tip = unpose(pose, new double[]{o[0] + d[0], o[1] + d[1], o[2] + d[2]});
        return new double[][]{a, {tip[0] - a[0], tip[1] - a[1], tip[2] - a[2]}};
    }

    /** Bit {@code i} set for each limb that's gone: no blow finds it. */
    public static int goneMask(BodyPlan plan, long state) {
        int m = 0;
        for (int i = 0; i < plan.size(); i++) if (LimbState.stage(state, i) == LimbState.GONE) m |= 1 << i;
        return m;
    }
}
