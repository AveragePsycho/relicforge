package com.jams.relicforge.core.gore;

/**
 * Finds which limb a blow landed on (design: server, "found once per hit"). Everything is in body pixels at rest
 * ({@link BodyPlan}); callers turn the world hit into body space with core.facsimile.BodyFrame first. A ray tests
 * each limb's box (padded by half a pixel so seams between limbs never miss) and takes the nearest; a ray that misses
 * every box (the hitbox is bigger than the body) takes the limb nearest the ray. Nothing here allocates per call but
 * the small result arrays it is given.
 */
public final class LimbLookup {
    private LimbLookup() {}

    static final double PAD = 0.5;

    /** The limb a ray from {@code o} along {@code d} (body pixels; d need not be unit) meets first, or -1 if the plan is empty. */
    public static int ray(BodyPlan plan, double[] o, double[] d) {
        int best = -1;
        double bestT = Double.MAX_VALUE;
        for (int i = 0; i < plan.size(); i++) {
            BodyPlan.Limb l = plan.limb(i);
            double t = slab(l.min(), l.max(), o, d);
            if (t >= 0 && t < bestT) {
                bestT = t;
                best = i;
            }
        }
        if (best >= 0) return best;
        // Missed every box: the limb whose centre lies nearest the ray (ahead of the origin).
        double dd = d[0] * d[0] + d[1] * d[1] + d[2] * d[2];
        if (dd < 1e-12) return point(plan, o);
        double bestD = Double.MAX_VALUE;
        for (int i = 0; i < plan.size(); i++) {
            double[] c = plan.limb(i).centre();
            double t = Math.max(0, ((c[0] - o[0]) * d[0] + (c[1] - o[1]) * d[1] + (c[2] - o[2]) * d[2]) / dd);
            double px = o[0] + d[0] * t - c[0], py = o[1] + d[1] * t - c[1], pz = o[2] + d[2] * t - c[2];
            double dist = px * px + py * py + pz * pz;
            if (dist < bestD) {
                bestD = dist;
                best = i;
            }
        }
        return best;
    }

    /** The limb whose box lies nearest a point (inside counts as 0; ties go to the smaller box). */
    public static int point(BodyPlan plan, double[] p) {
        int best = -1;
        double bestD = Double.MAX_VALUE, bestVol = Double.MAX_VALUE;
        for (int i = 0; i < plan.size(); i++) {
            BodyPlan.Limb l = plan.limb(i);
            double dist = boxDistSq(l.min(), l.max(), p);
            double vol = (l.max()[0] - l.min()[0]) * (l.max()[1] - l.min()[1]) * (l.max()[2] - l.min()[2]);
            if (dist < bestD - 1e-9 || (Math.abs(dist - bestD) <= 1e-9 && vol < bestVol)) {
                bestD = dist;
                bestVol = vol;
                best = i;
            }
        }
        return best;
    }

    /**
     * How much of a blast at {@code p} (body pixels) each limb takes, 0.35..1: limbs facing the blast take it all,
     * limbs on the far side a third. Written into {@code out} (length >= plan size).
     */
    public static void facing(BodyPlan plan, double[] p, float[] out) {
        double[] body = {0, plan.height() / 2, 0};
        for (int i = 0; i < plan.size(); i++) {
            double[] c = plan.limb(i).centre();
            double ax = c[0] - body[0], ay = c[1] - body[1], az = c[2] - body[2];
            double bx = p[0] - body[0], by = p[1] - body[1], bz = p[2] - body[2];
            double la = Math.sqrt(ax * ax + ay * ay + az * az), lb = Math.sqrt(bx * bx + by * by + bz * bz);
            double dot = la < 1e-6 || lb < 1e-6 ? 1 : (ax * bx + ay * by + az * bz) / (la * lb);
            out[i] = (float) (0.35 + 0.65 * Math.max(0, dot));
        }
    }

    /**
     * Which side a blow came from, given the direction from the creature toward the source in body space (front is
     * -Z, the creature's right +X): {@link LimbState#FRONT}, BACK, LEFT or RIGHT.
     */
    public static int side(double dx, double dz) {
        if (Math.abs(dz) >= Math.abs(dx)) return dz <= 0 ? LimbState.FRONT : LimbState.BACK;
        return dx > 0 ? LimbState.RIGHT : LimbState.LEFT;
    }

    /** Entry distance along the ray into the padded box, 0 if it starts inside, -1 on a miss. */
    static double slab(double[] min, double[] max, double[] o, double[] d) {
        double tMin = 0, tMax = Double.MAX_VALUE;
        for (int a = 0; a < 3; a++) {
            double lo = min[a] - PAD, hi = max[a] + PAD;
            if (Math.abs(d[a]) < 1e-12) {
                if (o[a] < lo || o[a] > hi) return -1;
            } else {
                double t1 = (lo - o[a]) / d[a], t2 = (hi - o[a]) / d[a];
                if (t1 > t2) {
                    double s = t1;
                    t1 = t2;
                    t2 = s;
                }
                tMin = Math.max(tMin, t1);
                tMax = Math.min(tMax, t2);
                if (tMin > tMax) return -1;
            }
        }
        return tMin;
    }

    private static double boxDistSq(double[] min, double[] max, double[] p) {
        double s = 0;
        for (int a = 0; a < 3; a++) {
            double v = p[a] < min[a] ? min[a] - p[a] : p[a] > max[a] ? p[a] - max[a] : 0;
            s += v * v;
        }
        return s;
    }
}
