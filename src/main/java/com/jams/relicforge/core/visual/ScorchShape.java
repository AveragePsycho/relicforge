package com.jams.relicforge.core.visual;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Lasting burn marks (rf133): the soot blotch a fire hit leaves, the embers smouldering in it, and the
 * branching Lichtenberg figure a lightning strike burns into the ground. Pure maths; the client draws
 * them ({@code client/vfx/Scorch}). Distances in blocks, time in ticks, offsets from the mark's centre.
 */
public final class ScorchShape {
    private ScorchShape() {}

    /** How long a mark stays before it is gone; it fades over the last {@link #FADE_TICKS}. */
    public static final int LIFE_TICKS = 400;
    public static final int FADE_TICKS = 120;
    /** A lightning burn glows white hot, then cools through the relic's colour to soot over this long. */
    public static final int COOL_TICKS = 30;
    /** Embers glow for about this long before they go out. */
    public static final int EMBER_TICKS = 180;
    /** Most segments one Lichtenberg figure may have. */
    public static final int MAX_BURNS = 360;

    /** One straight piece of a lightning burn, from (x0, z0) to (x1, z1), {@code width} wide; {@code depth} 0 is the trunk. */
    public record Burn(double x0, double z0, double x1, double z1, double width, int depth) {}

    /** A glowing ember lying in a fire scorch: where, how big, its flicker phase and how long it lasts (0..1 of {@link #EMBER_TICKS}). */
    public record Ember(double x, double z, double size, double phase, double life) {}

    /**
     * The Lichtenberg figure of a strike {@code radius} blocks across: a few main arms wandering outward
     * from the centre, forking as they go, each fork thinner, until they reach the edge or burn out.
     */
    public static List<Burn> lichtenberg(Random r, double radius) {
        List<Burn> out = new ArrayList<>();
        int arms = 4 + r.nextInt(3) + (radius > 2 ? 1 : 0);
        double start = r.nextDouble() * Math.PI * 2;
        for (int i = 0; i < arms && out.size() < MAX_BURNS; i++) {
            double ang = start + i * Math.PI * 2 / arms + (r.nextDouble() - 0.5) * 0.7;
            grow(r, out, 0, 0, ang, 0.075 + r.nextDouble() * 0.03, radius * (0.75 + r.nextDouble() * 0.3), 0);
        }
        return out;
    }

    private static void grow(Random r, List<Burn> out, double x, double z, double ang, double width, double reach, int depth) {
        double heading = ang;
        while (out.size() < MAX_BURNS && width > 0.012) {
            double step = 0.1 + r.nextDouble() * 0.12;
            // Wander about the arm's own heading, never curling back on itself.
            heading += (r.nextDouble() - 0.5) * 0.9;
            heading = ang + clamp(heading - ang, -0.7, 0.7);
            double nx = x + Math.cos(heading) * step, nz = z + Math.sin(heading) * step;
            if (Math.hypot(nx, nz) > reach) break;
            out.add(new Burn(x, z, nx, nz, width, depth));
            x = nx;
            z = nz;
            width *= 0.965;
            if (r.nextDouble() < 0.2 && depth < 4) {
                double side = r.nextBoolean() ? 1 : -1;
                double forkReach = Math.min(reach, Math.hypot(x, z) + reach * (0.25 + r.nextDouble() * 0.35));
                grow(r, out, x, z, heading + side * (0.45 + r.nextDouble() * 0.6), width * 0.6, forkReach, depth + 1);
            }
        }
    }

    /**
     * How dark the soot is at offset (x, z) of a blotch {@code radius} across, 0..1: solid in the middle,
     * thinning to a ragged, noisy edge (never a clean circle). {@code seed} picks the raggedness.
     */
    public static double blotch(double x, double z, double radius, long seed) {
        if (radius <= 0) return 0;
        double d = Math.hypot(x, z) / radius;
        double ang = Math.atan2(z, x);
        // A wobbly rim from a few low harmonics, then fine grain over the whole patch.
        double rim = 0.82 + 0.1 * Math.sin(ang * 3 + (seed & 0xFF) * 0.1) + 0.07 * Math.sin(ang * 7 + (seed >> 8 & 0xFF) * 0.1);
        double grain = noise(x * 3.1, z * 3.1, seed) * 0.5 + noise(x * 7.3, z * 7.3, seed ^ 0x5DEECE66DL) * 0.25;
        double v = 1 - smooth((d - rim * 0.5) / (rim * 0.55));
        return clamp(v * (0.9 + grain * 0.45) - (d > rim ? (d - rim) * 2 : 0), 0, 1);
    }

    /** Embers scattered over a fire scorch {@code radius} across, thicker toward the middle. */
    public static List<Ember> embers(Random r, double radius) {
        List<Ember> out = new ArrayList<>();
        int n = Math.min(28, 4 + (int) Math.round(radius * radius * 5));
        for (int i = 0; i < n; i++) {
            double ang = r.nextDouble() * Math.PI * 2, d = Math.pow(r.nextDouble(), 0.8) * radius * 0.65;
            out.add(new Ember(Math.cos(ang) * d, Math.sin(ang) * d, 0.04 + r.nextDouble() * 0.06,
                    r.nextDouble() * Math.PI * 2, 0.35 + r.nextDouble() * 0.65));
        }
        return out;
    }

    /** How much of a mark is left {@code age} ticks in, 0..1: it darkens in over 3 ticks and fades at the end. */
    public static double presence(double age) {
        if (age < 0 || age >= LIFE_TICKS) return 0;
        double in = Math.min(1, age / 3);
        double out = Math.min(1, (LIFE_TICKS - age) / FADE_TICKS);
        return in * out;
    }

    /** A lightning burn's glow {@code age} ticks after the strike, 1 white hot down to 0 cold. */
    public static double heat(double age) {
        if (age < 0 || age >= COOL_TICKS) return 0;
        double t = age / COOL_TICKS;
        return (1 - t) * (1 - t);
    }

    /** One ember's glow {@code age} ticks in, 0..1: a flicker that dies down over its life. */
    public static double emberGlow(Ember e, double age) {
        double end = EMBER_TICKS * e.life();
        if (age < 0 || age >= end) return 0;
        double fade = 1 - age / end;
        double flicker = 0.65 + 0.35 * Math.sin(age * 0.35 + e.phase()) * Math.sin(age * 0.13 + e.phase() * 2);
        return clamp(fade * flicker, 0, 1);
    }

    /** Smooth value noise in -1..1. */
    static double noise(double x, double z, long seed) {
        int x0 = (int) Math.floor(x), z0 = (int) Math.floor(z);
        double fx = x - x0, fz = z - z0;
        double sx = fx * fx * (3 - 2 * fx), sz = fz * fz * (3 - 2 * fz);
        double a = hash(x0, z0, seed), b = hash(x0 + 1, z0, seed), c = hash(x0, z0 + 1, seed), d = hash(x0 + 1, z0 + 1, seed);
        return (a + (b - a) * sx) + ((c + (d - c) * sx) - (a + (b - a) * sx)) * sz;
    }

    private static double hash(int x, int z, long seed) {
        long h = seed ^ (x * 0x9E3779B97F4A7C15L) ^ (z * 0xC2B2AE3D27D4EB4FL);
        h ^= h >>> 31;
        h *= 0xBF58476D1CE4E5B9L;
        h ^= h >>> 29;
        return ((h >>> 11) * 0x1.0p-53) * 2 - 1;
    }

    private static double smooth(double t) {
        t = clamp(t, 0, 1);
        return t * t * (3 - 2 * t);
    }

    static double clamp(double v, double lo, double hi) {
        return v < lo ? lo : Math.min(v, hi);
    }
}
