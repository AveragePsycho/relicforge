package com.jams.relicforge.core.blight;

import com.jams.relicforge.core.random.SeededRandom;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The Blight's built shapes (Jams, 2026-10-09: its structures after the protomolecule of The Expanse, geometric and
 * fractal, not biological): what a Hive raises in its territory and grows into its Holds' rooms. Each is a set of
 * blocks from an origin, chitin or lit comb; pure and seeded.
 * <ul>
 *   <li>{@link #spire}: a hex prism twisting as it rises and narrows, lit down its six edges.</li>
 *   <li>{@link #frame}: a standing hex ring with smaller rings budding at its corners, and smaller again.</li>
 *   <li>{@link #helix}: three strands winding round an empty middle.</li>
 *   <li>{@link #lattice}: a cube with its middles cut out, and theirs (a sponge), a lit core in the hollow.</li>
 *   <li>{@link #shard}: an inverted spire hanging from a ceiling.</li>
 *   <li>{@link #arch}: a ribbed arc of hex frames between two feet.</li>
 * </ul>
 */
public final class Geometry {
    private Geometry() {}

    public enum Shape { SPIRE, FRAME, HELIX, LATTICE, SHARD, ARCH }

    /** One block: its offset, and whether it's lit comb (else chitin). */
    public record Voxel(int x, int y, int z, boolean lit) {}

    /** Blocks, last write wins (lit beats chitin where both land). */
    private static final class Voxels {
        final Map<Long, Voxel> map = new LinkedHashMap<>();

        void put(int x, int y, int z, boolean lit) {
            long k = (((long) x & 0x1FFFFF) << 42) | (((long) y & 0x1FFFFF) << 21) | ((long) z & 0x1FFFFF);
            Voxel old = map.get(k);
            if (old == null || (lit && !old.lit)) map.put(k, new Voxel(x, y, z, lit));
        }

        List<Voxel> list() {
            return new ArrayList<>(map.values());
        }
    }

    /** The "radius" of (x, z) in a hexagon with corners on the x axis (as {@link ThronePlan#hex}). */
    static double hex(double x, double z) {
        return ThronePlan.hex(x, z);
    }

    /** A twisted hex spire {@code height} tall from a base {@code radius}, turning {@code twist} radians a block. */
    public static List<Voxel> spire(int height, double radius, double twist) {
        Voxels v = new Voxels();
        int span = (int) Math.ceil(radius) + 1;
        for (int y = 0; y < height; y++) {
            double t = y / (double) height;
            double r = Math.max(0.55, radius * Math.pow(1 - t, 0.8));
            double a = y * twist;
            double cos = Math.cos(-a), sin = Math.sin(-a);
            for (int x = -span; x <= span; x++) {
                for (int z = -span; z <= span; z++) {
                    double xr = x * cos - z * sin, zr = x * sin + z * cos;
                    double d = hex(xr, zr);
                    if (d > r) continue;
                    // The six edges are lit: where the turned point lies near a corner direction, at the skin.
                    double corner = Math.abs(frac(Math.atan2(zr, xr) / (Math.PI * 2) * 6 + 0.5) - 0.5);
                    v.put(x, y, z, d > r - 1 && corner < 0.07 && r > 1.2);
                }
            }
        }
        v.put(0, height, 0, true); // a lit tip
        return v.list();
    }

    /** An inverted spire hanging down from 0 (its blocks at y <= 0). */
    public static List<Voxel> shard(int length, double radius, double twist) {
        List<Voxel> out = new ArrayList<>();
        for (Voxel s : spire(length, radius, twist)) out.add(new Voxel(s.x, -s.y, s.z, s.lit));
        return out;
    }

    /**
     * A standing hex ring of {@code radius} in the x-y plane (turned to face along z, or along x if {@code alongX}),
     * smaller rings budding at its corners {@code depth} times over, each a third the size. Corners are lit.
     */
    public static List<Voxel> frame(double radius, int depth, boolean alongX) {
        Voxels v = new Voxels();
        ring(v, 0, radius, radius, depth, alongX);
        return v.list();
    }

    private static void ring(Voxels v, double cu, double cv, double radius, int depth, boolean alongX) {
        int span = (int) Math.ceil(radius) + 1;
        for (int u = -span; u <= span; u++) {
            for (int w = -span; w <= span; w++) {
                double d = hex(u, w);
                if (d > radius || d <= radius - 1) continue;
                double corner = Math.abs(frac(Math.atan2(w, u) / (Math.PI * 2) * 6 + 0.5) - 0.5);
                int x = (int) Math.round(cu + u), y = (int) Math.round(cv + w);
                if (alongX) v.put(0, y, x, corner < 0.06);
                else v.put(x, y, 0, corner < 0.06);
            }
        }
        if (depth <= 0 || radius < 3) return;
        for (int i = 0; i < 6; i++) {
            double a = i * Math.PI / 3;
            ring(v, cu + Math.cos(a) * radius, cv + Math.sin(a) * radius, radius / 3, depth - 1, alongX);
        }
    }

    /** Three strands of comb and chitin winding up round an empty middle, {@code radius} out, {@code height} tall. */
    public static List<Voxel> helix(int height, double radius) {
        Voxels v = new Voxels();
        for (int k = 0; k < 3; k++) {
            for (double y = 0; y < height; y += 0.25) {
                double a = y * 0.4 + k * Math.PI * 2 / 3;
                v.put((int) Math.round(Math.cos(a) * radius), (int) Math.floor(y), (int) Math.round(Math.sin(a) * radius), k == 0);
            }
        }
        return v.list();
    }

    /** A sponge: a cube {@code 3^level} across with the middles of each ninth cut out, a lit core where the middle was. */
    public static List<Voxel> lattice(int level) {
        Voxels v = new Voxels();
        int size = (int) Math.pow(3, level);
        for (int x = 0; x < size; x++) {
            for (int y = 0; y < size; y++) {
                for (int z = 0; z < size; z++) {
                    if (sponge(x, y, z, level)) v.put(x - size / 2, y, z - size / 2, false);
                }
            }
        }
        v.put(0, size / 2, 0, true);
        return v.list();
    }

    private static boolean sponge(int x, int y, int z, int level) {
        for (int i = 0; i < level; i++) {
            int mid = 0;
            if (x % 3 == 1) mid++;
            if (y % 3 == 1) mid++;
            if (z % 3 == 1) mid++;
            if (mid >= 2) return false;
            x /= 3;
            y /= 3;
            z /= 3;
        }
        return true;
    }

    /** An arc of ribs {@code span} wide (feet at x = -span/2 and +span/2) rising {@code rise}, a hex frame every few blocks. */
    public static List<Voxel> arch(int span, int rise) {
        Voxels v = new Voxels();
        double half = span / 2.0;
        for (double t = -1; t <= 1; t += 0.02) {
            int x = (int) Math.round(t * half);
            int y = (int) Math.round(rise * (1 - t * t));
            v.put(x, y, 0, false);
            v.put(x, y + 1, 0, Math.abs(Math.round(t * half)) % 4 == 0);
        }
        for (int x = (int) -half + 2; x <= half - 2; x += 4) {
            int y = (int) Math.round(rise * (1 - Math.pow(x / half, 2)));
            for (Voxel f : frame(1.6, 0, true)) v.put(x + f.x(), y + f.y(), f.z(), f.lit());
        }
        return v.list();
    }

    /** A shape for a Hive's territory, sized by strain: mostly spires, then frames, helices, arches and sponges. */
    public static List<Voxel> roll(Shape shape, int strain, SeededRandom rng) {
        int s = Math.max(0, strain);
        return switch (shape) {
            case SPIRE -> spire(6 + rng.nextInt(5) + Math.min(14, s / 6), 1.6 + rng.nextDouble() * 1.2 + Math.min(2, s / 50.0), 0.08 + rng.nextDouble() * 0.12);
            case FRAME -> frame(3 + rng.nextInt(3) + Math.min(5, s / 20), s >= 40 ? 2 : 1, rng.chance(0.5));
            case HELIX -> helix(6 + rng.nextInt(6) + Math.min(10, s / 8), 1.5 + rng.nextDouble());
            case LATTICE -> lattice(2);
            case SHARD -> shard(3 + rng.nextInt(4) + Math.min(6, s / 15), 1.2 + rng.nextDouble() * 0.8, 0.15);
            case ARCH -> arch(9 + rng.nextInt(6) + Math.min(10, s / 10), 4 + rng.nextInt(3) + Math.min(6, s / 20));
        };
    }

    /** How many shapes a Hive of territory {@code radius} raises: two at first (radius 24), one more every 6 out, up to 8. */
    public static int structures(int radius) {
        return Math.max(0, Math.min(8, (radius - 8) / 6));
    }

    /** Which shape a Hive raises next on open ground. */
    public static Shape pick(SeededRandom rng) {
        double r = rng.nextDouble();
        return r < 0.4 ? Shape.SPIRE : r < 0.6 ? Shape.FRAME : r < 0.75 ? Shape.HELIX : r < 0.88 ? Shape.ARCH : Shape.LATTICE;
    }

    private static double frac(double v) {
        return v - Math.floor(v);
    }
}
