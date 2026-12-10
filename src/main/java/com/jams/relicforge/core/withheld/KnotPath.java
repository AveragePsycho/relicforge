package com.jams.relicforge.core.withheld;

import java.util.ArrayList;
import java.util.List;

/**
 * V4's entrance (2026-12-10 rework): a trefoil tied in a Strand as thick as the web's own, hanging under an island on
 * its standing part, three quarters tied; the last lobe has come loose and its end runs out over the void, sagging, to
 * a loom frame and nothing. The riveted door is in a binding collar round the standing part, over the knot. All offsets
 * from the knot's middle; pure.
 */
public final class KnotPath {
    private KnotPath() {}

    /** The knot's scale (its lobes reach three of these out), its height, and how much of it is still tied. */
    public static final double SCALE = 11, RISE = 7.5, TIED = 0.75;
    /** The Strand's width; the loose end's run and sag. */
    public static final int WIDTH = 3, RUN = 70, SAG = 6;
    /** The collar round the standing part: its half-size, and its middle over the knot's middle (dy) and toward -z (dz). */
    public static final int COLLAR = 3, COLLAR_UP = 6, COLLAR_Z = -11;
    /** How far under the island's underside the knot's middle hangs. */
    public static final int HANG = 13;
    /** Points along the line, every this many blocks of curve or so. */
    static final int STEPS = 900;

    /** The tied part, from the standing part round the lobes: {dx, dy, dz} points, close enough to run blocks along. */
    public static List<double[]> tied() {
        List<double[]> out = new ArrayList<>();
        for (int i = 0; i < STEPS; i++) {
            double t = i / (double) STEPS * Math.PI * 2 * TIED;
            out.add(new double[] {(Math.sin(t) + 2 * Math.sin(2 * t)) * SCALE, -Math.sin(3 * t) * RISE, (Math.cos(t) - 2 * Math.cos(2 * t)) * SCALE});
        }
        return out;
    }

    /** The loose end, from where the tied part stops, straight out the way it was going and sagging: {dx, dy, dz} points. */
    public static List<double[]> loose() {
        List<double[]> t = tied();
        double[] a = t.get(t.size() - 8), b = t.get(t.size() - 1);
        double dx = b[0] - a[0], dz = b[2] - a[2], m = Math.hypot(dx, dz);
        dx /= m;
        dz /= m;
        List<double[]> out = new ArrayList<>();
        for (int k = 1; k <= RUN; k++) out.add(new double[] {b[0] + dx * k, b[1] - SAG * Math.sin(Math.PI * k / RUN), b[2] + dz * k});
        return out;
    }

    /** Which way the loose end runs at its last point (a unit x, z). */
    public static double[] outward() {
        List<double[]> l = loose();
        double[] a = l.get(l.size() - 2), b = l.get(l.size() - 1);
        double m = Math.hypot(b[0] - a[0], b[2] - a[2]);
        return new double[] {(b[0] - a[0]) / m, (b[2] - a[2]) / m};
    }

    /** The door's lower block from the knot's middle: in the collar's east face, on its floor. */
    public static int[] door() {
        return new int[] {COLLAR, COLLAR_UP - COLLAR + 1, COLLAR_Z};
    }
}
