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
        return ray(plan, o, d, 0);
    }

    /** As {@link #ray}, passing over the limbs set in {@code skip} (bit a limb: the ones that are gone). */
    public static int ray(BodyPlan plan, double[] o, double[] d, int skip) {
        int best = -1;
        double bestT = Double.MAX_VALUE;
        for (int i = 0; i < plan.size(); i++) {
            if ((skip & (1 << i)) != 0) continue;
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
            if ((skip & (1 << i)) != 0) continue;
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

    /**
     * Where a ray enters limb {@code limb}'s box (body pixels): {face, fx, fy, fz} with face 0 -X, 1 +X, 2 -Y, 3 +Y,
     * 4 -Z, 5 +Z and the point as fractions of the box (0..1 each). A ray that misses the box (it was found as the
     * nearest) enters at the point of the box nearest the ray, on the face toward the ray's origin.
     */
    public static double[] entry(BodyPlan plan, int limb, double[] o, double[] d) {
        BodyPlan.Limb l = plan.limb(limb);
        double[] min = l.min(), max = l.max();
        double tMin = 0, tMax = Double.MAX_VALUE;
        int face = -1;
        boolean hit = true;
        for (int a = 0; a < 3 && hit; a++) {
            if (Math.abs(d[a]) < 1e-12) {
                if (o[a] < min[a] || o[a] > max[a]) hit = false;
                continue;
            }
            double t1 = (min[a] - o[a]) / d[a], t2 = (max[a] - o[a]) / d[a];
            int f1 = a * 2, f2 = a * 2 + 1;
            if (t1 > t2) {
                double s = t1;
                t1 = t2;
                t2 = s;
                int fs = f1;
                f1 = f2;
                f2 = fs;
            }
            if (t1 > tMin) {
                tMin = t1;
                face = f1;
            }
            tMax = Math.min(tMax, t2);
            if (tMin > tMax) hit = false;
        }
        double[] p = new double[3];
        if (hit && face >= 0) {
            for (int a = 0; a < 3; a++) p[a] = o[a] + d[a] * tMin;
        } else {
            // Nearest point of the ray to the box's centre, pulled onto the box; the face is the one toward the origin.
            double[] c = l.centre();
            double dd = d[0] * d[0] + d[1] * d[1] + d[2] * d[2];
            double t = dd < 1e-12 ? 0 : Math.max(0, ((c[0] - o[0]) * d[0] + (c[1] - o[1]) * d[1] + (c[2] - o[2]) * d[2]) / dd);
            for (int a = 0; a < 3; a++) p[a] = Math.max(min[a], Math.min(max[a], o[a] + d[a] * t));
            face = facing(min, max, o);
            int a = face / 2;
            p[a] = (face & 1) == 1 ? max[a] : min[a];
        }
        double[] out = new double[4];
        out[0] = face;
        for (int a = 0; a < 3; a++) out[a + 1] = Math.max(0, Math.min(1, (p[a] - min[a]) / Math.max(1e-6, max[a] - min[a])));
        return out;
    }

    /**
     * Every limb a line passes through, nearest first: {limb, t in, t out, face in, fx, fy, fz in, face out, fx, fy, fz
     * out} (faces and fractions as {@link #entry}). For a blow that goes on through one limb into the next.
     */
    public static java.util.List<double[]> through(BodyPlan plan, double[] o, double[] d) {
        return through(plan, o, d, 0);
    }

    /** As {@link #through}, passing over the limbs set in {@code skip}. */
    public static java.util.List<double[]> through(BodyPlan plan, double[] o, double[] d, int skip) {
        java.util.List<double[]> out = new java.util.ArrayList<>();
        for (int i = 0; i < plan.size(); i++) {
            if ((skip & (1 << i)) != 0) continue;
            BodyPlan.Limb l = plan.limb(i);
            double[] min = l.min(), max = l.max();
            double tIn = -Double.MAX_VALUE, tOut = Double.MAX_VALUE;
            int fIn = -1, fOut = -1;
            boolean hit = true;
            for (int a = 0; a < 3 && hit; a++) {
                if (Math.abs(d[a]) < 1e-12) {
                    if (o[a] < min[a] || o[a] > max[a]) hit = false;
                    continue;
                }
                double t1 = (min[a] - o[a]) / d[a], t2 = (max[a] - o[a]) / d[a];
                int f1 = a * 2, f2 = a * 2 + 1;
                if (t1 > t2) {
                    double s = t1;
                    t1 = t2;
                    t2 = s;
                    int fs = f1;
                    f1 = f2;
                    f2 = fs;
                }
                if (t1 > tIn) {
                    tIn = t1;
                    fIn = f1;
                }
                if (t2 < tOut) {
                    tOut = t2;
                    fOut = f2;
                }
                if (tIn > tOut) hit = false;
            }
            if (!hit || fIn < 0 || fOut < 0 || tOut < 0) continue;
            double[] r = new double[11];
            r[0] = i;
            r[1] = tIn;
            r[2] = tOut;
            r[3] = fIn;
            r[7] = fOut;
            for (int a = 0; a < 3; a++) {
                double span = Math.max(1e-6, max[a] - min[a]);
                r[4 + a] = Math.max(0, Math.min(1, (o[a] + d[a] * tIn - min[a]) / span));
                r[8 + a] = Math.max(0, Math.min(1, (o[a] + d[a] * tOut - min[a]) / span));
            }
            out.add(r);
        }
        out.sort(java.util.Comparator.comparingDouble(r -> r[1]));
        return out;
    }

    /** The face of a box that looks most toward a point outside it. */
    public static int facing(double[] min, double[] max, double[] p) {
        int best = 4;
        double bestD = -Double.MAX_VALUE;
        for (int a = 0; a < 3; a++) {
            double half = Math.max(1e-6, (max[a] - min[a]) / 2), c = (min[a] + max[a]) / 2;
            double dd = (p[a] - c) / half;
            if (Math.abs(dd) > bestD) {
                bestD = Math.abs(dd);
                best = a * 2 + (dd > 0 ? 1 : 0);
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

    /**
     * The limb a ray meets first and how far along it ({limb, t}, t in lengths of {@code d}), skipping the limbs in
     * {@code skip}; null if it meets none. No nearest-limb fallback: for aiming, a miss is a miss.
     */
    public static double[] first(BodyPlan plan, double[] o, double[] d, int skip) {
        double[] best = null;
        for (int i = 0; i < plan.size(); i++) {
            if ((skip & (1 << i)) != 0) continue;
            double t = slab(plan.limb(i).min(), plan.limb(i).max(), o, d);
            if (t >= 0 && (best == null || t < best[1])) best = new double[]{i, t};
        }
        return best;
    }

    /** Whether a ray passes within {@code pad} body pixels of limb {@code limb}'s box (a claimed hit, checked). */
    public static boolean near(BodyPlan plan, int limb, double[] o, double[] d, double pad) {
        return slab(plan.limb(limb).min(), plan.limb(limb).max(), o, d, pad) >= 0;
    }

    /** Entry distance along the ray into the padded box, 0 if it starts inside, -1 on a miss. */
    static double slab(double[] min, double[] max, double[] o, double[] d) {
        return slab(min, max, o, d, PAD);
    }

    static double slab(double[] min, double[] max, double[] o, double[] d, double pad) {
        double tMin = 0, tMax = Double.MAX_VALUE;
        for (int a = 0; a < 3; a++) {
            double lo = min[a] - pad, hi = max[a] + pad;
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
