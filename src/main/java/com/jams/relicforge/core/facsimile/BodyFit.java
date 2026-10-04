package com.jams.relicforge.core.facsimile;

import java.util.List;

/**
 * How the body should sit on its feet: how far to rise or sink and how far to tip forward,
 * back or to a side, so it follows the ground its feet are on and no planted foot is left out of
 * reach.
 *
 * Each walking limb votes for a height: the difference between where its ankle has to be and
 * where it is at rest. A plane through those votes (fitted across the hips, kept gentle) gives
 * the height and the tilt: hands on a step pitch a crawler's front up, a slope tips it along
 * the slope. Then the whole body sinks as far as it must for every planted foot to be within
 * reach. That is what keeps a mismatched body from hanging in the air: a body with one stilt and
 * one stump rests at the stump's height, leaning onto it, the long leg folded.
 */
public final class BodyFit {
    private BodyFit() {}

    public static final double MAX_ROLL = 18, MAX_PITCH = 28;
    /** Keeps the tilt gentle when the hips sit close together. */
    private static final double RIDGE = 24;
    /** How much of a limb's length it may use to reach (a little bend left in the knee). */
    public static final double REACH = 0.94;

    /**
     * @param dy    raise (+) or sink (-) the body, pixels
     * @param pitch nose up (+) or down, degrees, about the hips' centre
     * @param roll  degrees; positive lifts the body's right (+X) side
     */
    public record Fit(double dy, double pitch, double roll) {
        public static final Fit NONE = new Fit(0, 0, 0);
    }

    /** The centre of the hips at rest: the body tilts about it. */
    public static double[] pivot(List<BodyLimbs.Limb> limbs) {
        double[] p = new double[3];
        for (BodyLimbs.Limb l : limbs) for (int k = 0; k < 3; k++) p[k] += l.hip()[k] / limbs.size();
        return p;
    }

    /**
     * @param ankles where each limb's ankle has to be, body pixels (its foothold plus the sole's drop)
     */
    public static Fit fit(List<BodyLimbs.Limb> limbs, double[][] ankles, double[] pivot) {
        return fit(limbs, ankles, pivot, null);
    }

    /** As {@link #fit(List, double[][], double[])}, with the reach check leaving out the limbs in {@code skip} (a flexing body's back segments, which bend to their own feet). */
    public static Fit fit(List<BodyLimbs.Limb> limbs, double[][] ankles, double[] pivot, boolean[] skip) {
        int n = limbs.size();
        if (n == 0) return Fit.NONE;
        double[] x = new double[n], z = new double[n], d = new double[n];
        double mean = 0, mx = 0, mz = 0;
        for (int i = 0; i < n; i++) {
            BodyLimbs.Limb l = limbs.get(i);
            x[i] = l.hip()[0] - pivot[0];
            z[i] = l.hip()[2] - pivot[2];
            d[i] = ankles[i][1] - l.ankleY();
            mean += d[i] / n;
            mx += x[i] / n;
            mz += z[i] / n;
        }
        // Ridge least squares for the slopes; the height is the mean vote.
        double sxx = RIDGE, szz = RIDGE, sxz = 0, sxd = 0, szd = 0;
        for (int i = 0; i < n; i++) {
            double cx = x[i] - mx, cz = z[i] - mz, cd = d[i] - mean;
            sxx += cx * cx;
            szz += cz * cz;
            sxz += cx * cz;
            sxd += cx * cd;
            szd += cz * cd;
        }
        double det = sxx * szz - sxz * sxz;
        double b = det == 0 ? 0 : (sxd * szz - szd * sxz) / det;
        double c = det == 0 ? 0 : (szd * sxx - sxd * sxz) / det;
        double roll = clamp(Math.toDegrees(Math.atan(b)), MAX_ROLL);
        double pitch = clamp(-Math.toDegrees(Math.atan(c)), MAX_PITCH);
        double dy = mean;

        dy += correction(limbs, ankles, pivot, new Fit(dy, pitch, roll), skip);
        double longest = 0;
        for (BodyLimbs.Limb l : limbs) longest = Math.max(longest, l.length());
        dy = Math.max(-0.7 * longest, Math.min(0.4 * longest, dy));
        return new Fit(dy, pitch, roll);
    }

    /**
     * How much the body must move up (+) or down (-), sitting as {@code fit} says, for every foot
     * (but those in {@code skip}) to be within reach of its hip: not so far it can't stretch to
     * it (above or below), and not so close it can't fold that tight. Each foot allows a band of
     * heights; the body takes the smallest move into the band they all share. If they share none
     * (a long rigid body over a staircase), it splits the difference so no foot is far off.
     */
    public static double correction(List<BodyLimbs.Limb> limbs, double[][] ankles, double[] pivot, Fit fit, boolean[] skip) {
        Mat4 tilt = Mat4.identity().rotate(fit.pitch(), 0, fit.roll());
        double[][] hips = new double[limbs.size()][];
        for (int i = 0; i < limbs.size(); i++) {
            double[] hip = limbs.get(i).hip();
            double[] h = tilt.apply(hip[0] - pivot[0], hip[1] - pivot[1], hip[2] - pivot[2]);
            hips[i] = new double[]{h[0] + pivot[0], h[1] + pivot[1] + fit.dy(), h[2] + pivot[2]};
        }
        return within(band(limbs, hips, ankles, skip));
    }

    /** The smallest move into a band from {@link #band}: none if already inside, the middle if it is empty. */
    public static double within(double[] band) {
        if (band == null) return 0;
        if (band[0] <= band[1]) return Math.max(band[0], Math.min(band[1], 0));
        return (band[0] + band[1]) / 2;
    }

    /**
     * How far hips at {@code hips} (body pixels) may move up or down, all together, with every foot
     * (but those in {@code skip}) still in reach: {lo, hi}, lo above hi when they can't all be;
     * null when no foot constrains them.
     */
    public static double[] band(List<BodyLimbs.Limb> limbs, double[][] hips, double[][] ankles, boolean[] skip) {
        double lo = -Double.MAX_VALUE, hi = Double.MAX_VALUE;
        for (int i = 0; i < limbs.size(); i++) {
            if (skip != null && skip[i]) continue;
            BodyLimbs.Limb l = limbs.get(i);
            double r = l.length() * REACH;
            double flat = Math.hypot(hips[i][0] - ankles[i][0], hips[i][2] - ankles[i][2]);
            if (flat >= r) continue; // too far to reach at any height: that foot is about to step
            double above = hips[i][1] - ankles[i][1];
            double s = Math.sqrt(r * r - flat * flat);
            double low = -s - above, high = s - above;           // keep within stretching reach
            double fold = l.fold() + 0.12 * l.length();
            if (flat < fold) low = Math.max(low, Math.sqrt(fold * fold - flat * flat) - above); // and room to fold, hip above
            lo = Math.max(lo, low);
            hi = Math.min(hi, high);
        }
        return lo == -Double.MAX_VALUE ? null : new double[]{lo, hi};
    }

    /** The adjustment as a frame applied before the body's root: turn about the pivot, then lift. */
    public static Mat4 frame(Fit f, double[] pivot) {
        return Mat4.identity().translate(pivot[0], pivot[1] + f.dy(), pivot[2]).rotate(f.pitch(), 0, f.roll())
                .translate(-pivot[0], -pivot[1], -pivot[2]);
    }

    private static double clamp(double v, double max) {
        return Math.max(-max, Math.min(max, v));
    }
}
