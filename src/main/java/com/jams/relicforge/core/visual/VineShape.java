package com.jams.relicforge.core.visual;

import com.jams.relicforge.core.random.SeededRandom;

import java.util.ArrayList;
import java.util.List;

/**
 * The verdant element's vines (rf94). When a verdant hit roots something, a few vines burst out of the
 * ground round its feet and twist up its legs; when the root ends they wither and drop. A verdant impact
 * on the ground throws up a ring of tendrils that arch out and sink back. Shapes here, drawn by
 * client.vfx.Vines; ticks throughout, distances in blocks, positions relative to the feet or the impact.
 */
public final class VineShape {
    private VineShape() {}

    /** Ticks a vine takes to climb to its full height. */
    public static final int GROW_TICKS = 6;
    /** Ticks a vine takes to wither and sink once the hold ends. */
    public static final int WITHER_TICKS = 10;
    /** Points along each vine. */
    public static final int SEGMENTS = 10;

    /** One vine: its points from the ground up, its thickness at the base, and where its leaves sit (indices). */
    public record Strand(List<double[]> points, double thickness, List<Integer> leaves) {}

    /**
     * Vines wrapping something {@code width} wide and {@code height} tall: 4 to 7 of them, each starting a
     * little outside its feet and climbing in a loose spiral to between a third and two thirds of its height.
     */
    public static List<Strand> wrap(long seed, double width, double height) {
        SeededRandom rng = new SeededRandom(seed);
        int n = (int) Math.max(4, Math.min(7, Math.round(4 + width * 3)));
        double r0 = width * 0.5 + 0.28;
        List<Strand> out = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            double a0 = i * Math.PI * 2 / n + rng.nextDouble(-0.4, 0.4);
            double turn = (rng.chance(0.5) ? 1 : -1) * rng.nextDouble(1.4, 2.6);
            double top = height * rng.nextDouble(0.35, 0.7);
            List<double[]> pts = new ArrayList<>();
            for (int k = 0; k <= SEGMENTS; k++) {
                double t = k / (double) SEGMENTS;
                // Tight to the body as it climbs; a little bulge where it first grips.
                double r = r0 * (1 - 0.45 * Math.sqrt(t)) + 0.05 * Math.sin(t * Math.PI);
                double a = a0 + turn * t;
                pts.add(new double[]{Math.cos(a) * r, top * t, Math.sin(a) * r});
            }
            out.add(new Strand(pts, rng.nextDouble(0.08, 0.12), leaves(rng)));
        }
        return out;
    }

    /**
     * Tendrils bursting out of the ground round an impact {@code radius} across: they arch out and over,
     * their tips coming back down to the ground further out.
     */
    public static List<Strand> sprout(long seed, double radius) {
        SeededRandom rng = new SeededRandom(seed);
        int n = (int) Math.max(4, Math.min(9, Math.round(3 + radius * 1.5)));
        List<Strand> out = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            double a = i * Math.PI * 2 / n + rng.nextDouble(-0.3, 0.3);
            double from = radius * rng.nextDouble(0.1, 0.45), reach = radius * rng.nextDouble(0.35, 0.65);
            double rise = rng.nextDouble(0.5, 1.0) * Math.min(1.6, 0.6 + radius * 0.25);
            List<double[]> pts = new ArrayList<>();
            for (int k = 0; k <= SEGMENTS; k++) {
                double t = k / (double) SEGMENTS;
                double r = from + reach * t;
                double y = rise * Math.sin(t * Math.PI) - 0.05;
                double wob = Math.sin(t * 5 + i) * 0.08;
                pts.add(new double[]{Math.cos(a + wob) * r, y, Math.sin(a + wob) * r});
            }
            out.add(new Strand(pts, rng.nextDouble(0.06, 0.1), leaves(rng)));
        }
        return out;
    }

    private static List<Integer> leaves(SeededRandom rng) {
        List<Integer> l = new ArrayList<>();
        for (int k = 2; k < SEGMENTS; k++) if (rng.nextDouble() < 0.55) l.add(k);
        return l;
    }

    /**
     * How much of a vine shows, 0 to 1, {@code age} ticks after it starts, held {@code hold} ticks: it
     * climbs, holds, then withers back into the ground.
     */
    public static double reach(double age, int hold) {
        if (age <= 0) return 0;
        if (age < GROW_TICKS) {
            double t = age / GROW_TICKS;
            return 1 - (1 - t) * (1 - t) * (1 - t);
        }
        double end = Math.max(GROW_TICKS, hold);
        if (age < end) return 1;
        return Math.max(0, 1 - (age - end) / WITHER_TICKS);
    }

    /** Thickness along a vine (0 at the base, 1 at the tip): it tapers to a point. */
    public static double taper(double t) {
        return Math.max(0.15, 1 - t * 0.85);
    }

    /** When the whole thing is gone. */
    public static int lifetime(int hold) {
        return Math.max(GROW_TICKS, hold) + WITHER_TICKS;
    }
}
