package com.jams.relicforge.core.compose;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * The shapes the {@code set_block} primitive lays blocks out in (rf204), as offsets from the block the
 * power landed in. Pure arithmetic, so a datapack's shape can be checked without a world.
 *
 * <ul>
 *   <li>{@code spot}: the one block</li>
 *   <li>{@code pillar}: a column {@code height} tall</li>
 *   <li>{@code wall}: {@code width} across the caster's aim, {@code height} tall</li>
 *   <li>{@code floor}: a disc of {@code radius} (each column finds its own surface in the world)</li>
 *   <li>{@code ring}: a circle of {@code radius}, {@code height} tall</li>
 *   <li>{@code dome}: a hollow half sphere of {@code radius}</li>
 *   <li>{@code line} (rf282): a path {@code width} long straight ahead along the caster's aim, settling onto the ground
 *   like a floor (the Boiler Rooms' conveyor lays its belt so)</li>
 * </ul>
 */
public final class BlockShapes {
    private BlockShapes() {}

    public static final Set<String> SHAPES = Set.of("spot", "pillar", "wall", "floor", "ring", "dome", "line");

    public static final double MAX_RADIUS = 8;
    public static final int MAX_WIDTH = 15, MAX_HEIGHT = 8;
    /** No shape lays more than this many blocks. */
    public static final int MAX_BLOCKS = 320;

    /** Whether each column of the shape settles onto its own surface (a floor follows the ground or the water). */
    public static boolean follows(String shape) {
        return shape.equals("floor") || shape.equals("line");
    }

    /**
     * The offsets {dx, dy, dz} of a shape, nearest the centre first (so a capped shape keeps its middle).
     *
     * @param fx the caster's aim, flattened (only a wall and a line use it)
     */
    public static List<int[]> offsets(String shape, double radius, int width, int height, double fx, double fz) {
        double r = Math.max(0.5, Math.min(MAX_RADIUS, radius));
        int w = Math.max(1, Math.min(MAX_WIDTH, width));
        int h = Math.max(1, Math.min(MAX_HEIGHT, height));
        Set<Long> seen = new LinkedHashSet<>();
        List<int[]> out = new ArrayList<>();
        switch (shape) {
            case "pillar" -> {
                for (int y = 0; y < h; y++) add(out, seen, 0, y, 0);
            }
            case "wall" -> {
                double len = Math.hypot(fx, fz);
                double rx = len < 1e-6 ? 1 : -fz / len, rz = len < 1e-6 ? 0 : fx / len;
                // Half-block steps keep a diagonal wall closed; the middle comes first.
                List<int[]> line = new ArrayList<>();
                Set<Long> lineSeen = new LinkedHashSet<>();
                for (double t = 0; t <= (w - 1) / 2.0 + 1e-9; t += 0.5) {
                    for (double s : t == 0 ? new double[]{0} : new double[]{t, -t}) {
                        int x = (int) Math.round(s * rx), z = (int) Math.round(s * rz);
                        if (lineSeen.add(key(x, 0, z))) line.add(new int[]{x, 0, z});
                    }
                }
                for (int y = 0; y < h; y++) for (int[] c : line) add(out, seen, c[0], y, c[2]);
            }
            case "line" -> {
                // Half-block steps keep a diagonal path closed; it starts at the origin and runs w blocks ahead.
                double len = Math.hypot(fx, fz);
                double dx = len < 1e-6 ? 0 : fx / len, dz = len < 1e-6 ? 1 : fz / len;
                for (double t = 0; t <= w - 1 + 1e-9; t += 0.5) add(out, seen, (int) Math.round(t * dx), 0, (int) Math.round(t * dz));
            }
            case "floor" -> {
                int n = (int) Math.ceil(r);
                List<int[]> disc = new ArrayList<>();
                for (int x = -n; x <= n; x++) for (int z = -n; z <= n; z++) if (x * x + z * z <= r * r + 0.25) disc.add(new int[]{x, 0, z});
                disc.sort((a, b) -> Integer.compare(a[0] * a[0] + a[2] * a[2], b[0] * b[0] + b[2] * b[2]));
                for (int[] c : disc) add(out, seen, c[0], 0, c[2]);
            }
            case "ring" -> {
                int steps = Math.max(8, (int) Math.ceil(2 * Math.PI * r * 2));
                for (int y = 0; y < h; y++) {
                    for (int i = 0; i < steps; i++) {
                        double a = 2 * Math.PI * i / steps;
                        add(out, seen, (int) Math.round(Math.cos(a) * r), y, (int) Math.round(Math.sin(a) * r));
                    }
                }
            }
            case "dome" -> {
                int n = (int) Math.ceil(r);
                for (int y = 0; y <= n; y++) {
                    for (int x = -n; x <= n; x++) {
                        for (int z = -n; z <= n; z++) {
                            double d = Math.sqrt(x * x + y * y + z * z);
                            if (d <= r + 0.5 && d > r - 0.5) add(out, seen, x, y, z);
                        }
                    }
                }
            }
            default -> add(out, seen, 0, 0, 0); // "spot", and anything unknown
        }
        return out.size() > MAX_BLOCKS ? List.copyOf(out.subList(0, MAX_BLOCKS)) : out;
    }

    private static void add(List<int[]> out, Set<Long> seen, int x, int y, int z) {
        if (seen.add(key(x, y, z))) out.add(new int[]{x, y, z});
    }

    private static long key(int x, int y, int z) {
        return ((long) (x & 0xFFFF) << 32) | ((long) (y & 0xFFFF) << 16) | (z & 0xFFFF);
    }
}
