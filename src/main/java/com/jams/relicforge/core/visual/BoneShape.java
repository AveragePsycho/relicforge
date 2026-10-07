package com.jams.relicforge.core.visual;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Necrotic bone spurs (rf133): curved, tapering horns of bone that punch out of the ground where a
 * necrotic power lands, stand a moment, then crack and sink back as bone chunks. An area's edge grows
 * a ribcage instead: ribs around the rim curling in over the middle. Pure maths; the client draws them
 * ({@code client/vfx/BoneSpurs}). Distances in blocks, time in ticks.
 *
 * A spur stands on {@code (ox, oz)} from the centre, rises {@code height} and bends toward {@code (dirX, dirZ)}
 * (a unit heading on the ground) by {@code curl} blocks at its tip, the bend growing toward the tip like a horn.
 */
public final class BoneShape {
    private BoneShape() {}

    public static final int SIDES = 6;
    /** Rings along a spur, so the bend reads smooth. */
    public static final int SEGMENTS = 7;
    public static final int GROW_TICKS = 3;
    /** After it stands, a spur sinks back into the ground over this long, shedding chunks. */
    public static final int SINK_TICKS = 14;

    public record Spur(double ox, double oz, double dirX, double dirZ, double radius, double height, double curl, double twist) {}

    /** A burst of horns about {@code size} tall, splaying outward from the impact like claws. */
    public static List<Spur> cluster(Random r, double size) {
        List<Spur> out = new ArrayList<>();
        int n = 3 + r.nextInt(3) + (size > 1.4 ? 1 : 0);
        double start = r.nextDouble() * Math.PI * 2;
        for (int i = 0; i < n; i++) {
            double ang = start + i * Math.PI * 2 / n + (r.nextDouble() - 0.5) * 0.8;
            boolean main = i == 0;
            double off = main ? 0.05 : 0.12 + r.nextDouble() * 0.2 * size;
            double h = size * (main ? 1.0 : 0.5 + r.nextDouble() * 0.4);
            out.add(new Spur(Math.cos(ang) * off, Math.sin(ang) * off, Math.cos(ang), Math.sin(ang),
                    Math.max(0.05, h * (0.11 + r.nextDouble() * 0.04)), h, h * (0.3 + r.nextDouble() * 0.35), r.nextDouble() * Math.PI));
        }
        return out;
    }

    /** A ribcage around an edge {@code radius} out: ribs about {@code size} tall, curling in over the middle. */
    public static List<Spur> ribcage(Random r, double radius, double size) {
        List<Spur> out = new ArrayList<>();
        int n = Math.max(6, Math.min(16, (int) Math.round(radius * 2.4)));
        for (int i = 0; i < n; i++) {
            double ang = (i + r.nextDouble() * 0.35) / n * Math.PI * 2;
            double h = size * (0.85 + r.nextDouble() * 0.35);
            double rr = radius * (0.92 + r.nextDouble() * 0.08);
            out.add(new Spur(Math.cos(ang) * rr, Math.sin(ang) * rr, -Math.cos(ang), -Math.sin(ang),
                    Math.max(0.06, h * 0.08), h, Math.min(radius * 0.7, h * (0.45 + r.nextDouble() * 0.2)), r.nextDouble() * Math.PI));
        }
        return out;
    }

    /** The spur's spine at {@code t} (0 foot, 1 tip), relative to its foot: {x, y, z}. */
    public static double[] spine(Spur s, double t) {
        double bend = s.curl() * t * t;
        return new double[]{s.dirX() * bend, s.height() * t * (1 - 0.15 * t * t), s.dirZ() * bend};
    }

    /** The spur's thickness at {@code t}: a knuckle near the foot, then tapering to a point. */
    public static double thickness(Spur s, double t) {
        double knuckle = 1 + 0.35 * Math.exp(-Math.pow((t - 0.12) / 0.07, 2));
        return s.radius() * knuckle * Math.pow(1 - t, 0.75);
    }

    /**
     * How far out of the ground a spur is {@code age} ticks after it starts, standing {@code hold} ticks:
     * punches past full height, stands, then sinks back (0 below ground, 1 fully out).
     */
    public static double risen(double age, int hold) {
        if (age <= 0) return 0;
        if (age < GROW_TICKS) {
            double t = age / GROW_TICKS - 1;
            return 1 + 2.70158 * t * t * t + 1.70158 * t * t;
        }
        double sink = age - GROW_TICKS - hold;
        if (sink <= 0) return 1;
        if (sink >= SINK_TICKS) return 0;
        double t = sink / SINK_TICKS;
        return 1 - t * t;
    }

    /** Ticks from start until a spur standing {@code hold} ticks is gone. */
    public static int lifetime(int hold) {
        return GROW_TICKS + hold + SINK_TICKS;
    }
}
