package com.jams.relicforge.core.visual;

import com.jams.relicforge.core.random.SeededRandom;

import java.util.ArrayList;
import java.util.List;

/**
 * How a kinesis mass looks and moves (rf99, {@code core.kinesis.KinesisRules}). A solid mass is a clump
 * of the very blocks it tore up, packed round its middle and slowly grinding over each other; material
 * being pulled in flies to it on an arc; a liquid whip is a chain of the liquid whose tip trails the
 * sweep. Shapes here, drawn by client.vfx.KinesisFx; ticks and blocks.
 */
public final class KinesisShape {
    private KinesisShape() {}

    /** Ticks a block (or a gout of liquid) takes to fly from where it was to the mass. */
    public static final int PULL_TICKS = 10;
    /** Most chunks drawn in one solid mass. */
    public static final int MAX_CHUNKS = 16;

    /**
     * One chunk of a solid mass.
     *
     * @param offset where it sits in the mass, as a share of the mass's radius
     * @param scale  its edge as a share of the mass's radius
     * @param axis   the axis it slowly turns about (unit)
     * @param spin   radians a tick
     */
    public record Chunk(double[] offset, double scale, double[] axis, double spin) {}

    /**
     * {@code count} chunks packed into a ball: spread evenly over shells (a golden-angle spiral), the first
     * in the middle, each a little jittered so the mass reads as a rough clump, not a sphere.
     */
    public static List<Chunk> chunks(long seed, int count) {
        SeededRandom rng = new SeededRandom(seed);
        int n = Math.max(1, Math.min(MAX_CHUNKS, count));
        List<Chunk> out = new ArrayList<>();
        double golden = Math.PI * (3 - Math.sqrt(5));
        for (int i = 0; i < n; i++) {
            double[] off;
            if (i == 0) {
                off = new double[]{0, 0, 0};
            } else {
                double y = 1 - 2 * (i - 0.5) / Math.max(1, n - 1);
                double r = Math.sqrt(Math.max(0, 1 - y * y));
                double a = golden * i;
                double d = 0.55 + rng.nextDouble(-0.08, 0.12);
                off = new double[]{Math.cos(a) * r * d, y * d, Math.sin(a) * r * d};
            }
            double ax = rng.nextDouble(-1, 1), ay = rng.nextDouble(-1, 1), az = rng.nextDouble(-1, 1);
            double l = Math.sqrt(ax * ax + ay * ay + az * az) + 1e-9;
            double scale = (i == 0 ? 0.8 : 0.5) + rng.nextDouble(0, 0.2);
            out.add(new Chunk(off, scale, new double[]{ax / l, ay / l, az / l},
                    (rng.chance(0.5) ? 1 : -1) * rng.nextDouble(0.02, 0.06)));
        }
        return out;
    }

    /**
     * Where something pulled toward the mass is, {@code t} (0 to 1) of the way from {@code from} to
     * {@code to}: it tears up fast, arcs over by {@code lift}, and is drawn in quicker as it nears.
     */
    public static double[] pull(double[] from, double[] to, double t, double lift) {
        double k = Math.max(0, Math.min(1, t));
        double s = k * k * (3 - 2 * k);
        double up = lift * 4 * k * (1 - k);
        return new double[]{from[0] + (to[0] - from[0]) * s, from[1] + (to[1] - from[1]) * s + up, from[2] + (to[2] - from[2]) * s};
    }

    /** Points along a liquid whip. */
    public static final int LASH_POINTS = 24;

    /**
     * The whip {@code t} (0 to 1) of the way through its lash, as points from the hand out to the tip, in
     * the caster's frame: x ahead, z to the right, y up. It sweeps from one side to the other across
     * {@code halfAngle} either side of ahead; each point trails the one before it, so the tip cracks
     * through last, and the line sags toward the tip.
     */
    public static List<double[]> lash(double t, double reach, double halfAngle) {
        List<double[]> pts = new ArrayList<>();
        // It unrolls out to full reach over the first third, then sweeps.
        double out = Math.min(1, t * 3);
        for (int k = 0; k < LASH_POINTS; k++) {
            double s = k / (double) (LASH_POINTS - 1);
            double lag = Math.max(0, Math.min(1, t * 1.25 - 0.25 * s));
            double eased = lag * lag * (3 - 2 * lag);
            double a = -halfAngle + 2 * halfAngle * eased;
            double d = reach * s * out;
            double sag = -0.35 * s * s * reach / 6 + 0.12 * Math.sin(s * Math.PI * 2 + t * 9) * s;
            pts.add(new double[]{Math.cos(a) * d, sag, Math.sin(a) * d});
        }
        return pts;
    }

    /** A lash's tip speed is highest at the end; drops fly off when it's past this far through. */
    public static boolean cracks(double t) {
        return t >= 0.7;
    }
}
