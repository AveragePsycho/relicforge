package com.jams.relicforge.core.workshop;

import com.jams.relicforge.core.random.SeededRandom;

import java.util.ArrayList;
import java.util.List;

/**
 * One rune on the Inscription Table: a stroke of four to six points in a unit square, the same
 * every time for the same work and slot. {@link #precision} scores a trace of it: how close the
 * trace stays to the stroke, times the square of how much of the stroke it covers. A clean trace earns a choice.
 */
public final class Rune {
    public final List<double[]> points;
    public final double tolerance;

    public Rune(List<double[]> points, double tolerance) {
        this.points = List.copyOf(points);
        this.tolerance = tolerance;
    }

    /** The rune for slot {@code slot} of a work. */
    public static Rune of(long seed, int slot, double window) {
        SeededRandom r = new SeededRandom(seed).fork("rune:" + slot);
        int n = 4 + r.nextInt(3);
        List<double[]> pts = new ArrayList<>();
        double[] p = {r.nextDouble(0.15, 0.85), r.nextDouble(0.15, 0.85)};
        pts.add(p);
        while (pts.size() < n) {
            double[] q = null;
            for (int tries = 0; tries < 80; tries++) {
                double[] c = {r.nextDouble(0.12, 0.88), r.nextDouble(0.12, 0.88)};
                double len = Math.hypot(c[0] - p[0], c[1] - p[1]);
                // Long enough to trace, and clear of the stroke so far (a rune never doubles back on itself).
                double[] mid = {(c[0] + p[0]) / 2, (c[1] + p[1]) / 2};
                Rune sofar = new Rune(pts, 0);
                boolean clear = pts.size() < 2 || sofar.distance(c[0], c[1]) >= 0.2 && sofar.distance(mid[0], mid[1]) >= 0.12;
                if (len >= 0.25 && len <= 0.65 && clear) {
                    q = c;
                    break;
                }
            }
            if (q == null) q = new double[]{1 - p[0], 1 - p[1]};
            pts.add(q);
            p = q;
        }
        return new Rune(pts, Math.min(0.12, 0.045 * window));
    }

    public double length() {
        double l = 0;
        for (int i = 1; i < points.size(); i++) l += dist(points.get(i - 1), points.get(i));
        return l;
    }

    /** Distance from a point to the nearest part of the stroke. */
    public double distance(double x, double y) {
        double best = Double.MAX_VALUE;
        for (int i = 1; i < points.size(); i++) best = Math.min(best, segment(x, y, points.get(i - 1), points.get(i)));
        return best;
    }

    /**
     * 0..1. Accuracy: samples within the tolerance count fully, fading out by three times it.
     * Coverage: checkpoints every 0.02 along the stroke that some sample came within twice the
     * tolerance of. Fewer than five samples score nothing.
     */
    public double precision(List<double[]> samples) {
        if (samples.size() < 5) return 0;
        double acc = 0;
        for (double[] s : samples) {
            double d = distance(s[0], s[1]);
            acc += d <= tolerance ? 1 : Math.max(0, 1 - (d - tolerance) / (2 * tolerance));
        }
        acc /= samples.size();
        int checks = 0, covered = 0;
        for (int i = 1; i < points.size(); i++) {
            double[] a = points.get(i - 1), b = points.get(i);
            int steps = Math.max(1, (int) Math.ceil(dist(a, b) / 0.02));
            for (int k = 0; k <= steps; k++) {
                double t = k / (double) steps;
                double x = a[0] + (b[0] - a[0]) * t, y = a[1] + (b[1] - a[1]) * t;
                checks++;
                for (double[] s : samples) {
                    if (Math.hypot(s[0] - x, s[1] - y) <= 2 * tolerance) {
                        covered++;
                        break;
                    }
                }
            }
        }
        double cover = checks == 0 ? 0 : covered / (double) checks;
        return Math.max(0, Math.min(1, acc * cover * cover));
    }

    /** How many candidates a trace this clean earns: three, two, or just the roll as it came. */
    public static int choices(double precision) {
        return precision >= 0.8 ? 3 : precision >= 0.55 ? 2 : 1;
    }

    private static double dist(double[] a, double[] b) {
        return Math.hypot(a[0] - b[0], a[1] - b[1]);
    }

    private static double segment(double x, double y, double[] a, double[] b) {
        double dx = b[0] - a[0], dy = b[1] - a[1];
        double l2 = dx * dx + dy * dy;
        double t = l2 == 0 ? 0 : Math.max(0, Math.min(1, ((x - a[0]) * dx + (y - a[1]) * dy) / l2));
        return Math.hypot(x - (a[0] + t * dx), y - (a[1] + t * dy));
    }
}
