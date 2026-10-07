package com.jams.relicforge.core.visual;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Ice crystals (rf76): the layout of a cluster of faceted spikes, how they grow, and how one facet is
 * shaded. Pure maths; the client draws them ({@code client/vfx/Crystals}). Distances in blocks, time in ticks.
 *
 * A spike is a six-sided prism with a pointed tip, standing on {@code (ox, oz)} from the cluster's
 * centre and leaning by {@code (leanX, leanZ)} (the horizontal part of its axis; the vertical part is 1).
 */
public final class CrystalShape {
    private CrystalShape() {}

    public static final int SIDES = 6;
    /** The prism body ends this far up the spike; the rest is the pointed tip. */
    public static final double SHOULDER = 0.68;
    public static final int GROW_TICKS = 4;
    /** Most a free-standing spike leans from upright, as the horizontal part of its axis. */
    public static final double MAX_LEAN = 0.6;

    public record Spike(double ox, double oz, double leanX, double leanZ, double radius, double height, double twist) {}

    /**
     * A cluster about {@code size} blocks tall: one main spike and a few smaller ones around it, leaning
     * outward like a geode broken open.
     */
    public static List<Spike> cluster(Random r, double size) {
        List<Spike> out = new ArrayList<>();
        int n = 4 + r.nextInt(3) + (size > 1.5 ? 2 : 0);
        for (int i = 0; i < n; i++) {
            boolean main = i == 0;
            double ang = r.nextDouble() * Math.PI * 2;
            double off = main ? 0 : 0.08 + r.nextDouble() * 0.18 * size;
            double ox = Math.cos(ang) * off, oz = Math.sin(ang) * off;
            double lean = main ? r.nextDouble() * 0.15 : 0.15 + r.nextDouble() * (MAX_LEAN - 0.15);
            double h = size * (main ? 1 : 0.4 + r.nextDouble() * 0.45);
            double rad = Math.max(0.05, h * (0.13 + r.nextDouble() * 0.05));
            out.add(new Spike(ox, oz, Math.cos(ang) * lean, Math.sin(ang) * lean, rad, h, r.nextDouble() * Math.PI));
        }
        return out;
    }

    /**
     * Spikes around a frozen creature of {@code width} and {@code height}: a ring of tall shards leaning
     * in over it, so the creature reads as caught inside the ice.
     */
    public static List<Spike> encasing(Random r, double width, double height) {
        List<Spike> out = new ArrayList<>();
        double ring = width * 0.5 + 0.15;
        int n = Math.max(8, (int) Math.round(ring * 16));
        for (int i = 0; i < n; i++) {
            double ang = (i + r.nextDouble() * 0.5) / n * Math.PI * 2;
            double h = height * (0.6 + r.nextDouble() * 0.6);
            double lean = -(0.08 + r.nextDouble() * 0.12); // inward
            out.add(new Spike(Math.cos(ang) * ring, Math.sin(ang) * ring, Math.cos(ang) * lean, Math.sin(ang) * lean,
                    Math.max(0.06, 0.07 + r.nextDouble() * 0.06 + width * 0.04), h, r.nextDouble() * Math.PI));
        }
        return out;
    }

    /** Scale of a growing spike {@code age} ticks after it starts: punches past full size, then settles. */
    public static double grow(double age) {
        if (age <= 0) return 0;
        if (age >= GROW_TICKS) return 1;
        double t = age / GROW_TICKS - 1;
        return 1 + 2.70158 * t * t * t + 1.70158 * t * t;
    }

    /**
     * Shades one flat facet: {@code n} the facet's unit normal, {@code v} the unit direction from the facet
     * to the eye, {@code base} the ice colour (0xRRGGBB). Diffuse from Minecraft's two entity lights, a
     * specular glint from a high key light, and a bright rim where the facet turns edge-on. Returns
     * {r, g, b, a} in 0..1; glinting and edge-on facets are also more opaque.
     */
    public static float[] shade(double nx, double ny, double nz, double vx, double vy, double vz, int base, float alpha) {
        if (nx * vx + ny * vy + nz * vz < 0) { nx = -nx; ny = -ny; nz = -nz; }
        double diffuse = Math.min(1, 0.4 + 0.6 * (Math.max(0, dot(nx, ny, nz, L0)) + Math.max(0, dot(nx, ny, nz, L1))));
        double hx = KEY[0] + vx, hy = KEY[1] + vy, hz = KEY[2] + vz;
        double hl = Math.sqrt(hx * hx + hy * hy + hz * hz);
        double spec = Math.pow(Math.max(0, (nx * hx + ny * hy + nz * hz) / hl), 28);
        double facing = Math.abs(nx * vx + ny * vy + nz * vz);
        double rim = Math.pow(1 - facing, 3) * 0.6;
        float[] c = new float[4];
        for (int i = 0; i < 3; i++) {
            double ch = ((base >> (16 - 8 * i)) & 0xFF) / 255.0;
            c[i] = (float) Math.min(1, ch * (diffuse * 0.85 + 0.15) + spec * 0.9 + rim);
        }
        c[3] = (float) Math.min(1, alpha + spec * 0.4 + rim * 0.5);
        return c;
    }

    private static final double[] L0 = unit(0.2, 1, -0.7), L1 = unit(-0.2, 1, 0.7), KEY = unit(0.5, 0.9, -0.6);

    private static double[] unit(double x, double y, double z) {
        double l = Math.sqrt(x * x + y * y + z * z);
        return new double[]{x / l, y / l, z / l};
    }

    private static double dot(double x, double y, double z, double[] d) {
        return x * d[0] + y * d[1] + z * d[2];
    }
}
