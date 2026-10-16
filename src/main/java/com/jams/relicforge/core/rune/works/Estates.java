package com.jams.relicforge.core.rune.works;

import java.util.List;

/**
 * Where Demesnes lie and what their land looks like (grand works step 6, rf412; design 2.8, Jams G10A): the demesne
 * dimension holds one estate per player, each on its own square of {@link #SPACING} chunks, laid out in rows of
 * {@link #ROW}. An estate starts as its middle chunk and grows a chunk at a time round it in a square spiral, up to
 * {@link #MOST} (9 by 9). Its land is one of {@link Land}, chosen by the focus relic's element; heights come from a
 * seeded value noise so they're the same every time a chunk is grown or regrown.
 */
public final class Estates {
    private Estates() {}

    /** Chunks from one estate's middle to the next, and estates in a row. */
    public static final int SPACING = 32, ROW = 64;
    /** The most chunks an estate grows to: 9 by 9. */
    public static final int MOST = 81;
    /** Bedrock floor and the top of the land's world. */
    public static final int FLOOR = 0, TOP = 255;

    // --- where -------------------------------------------------------------------------------------------

    /** The middle chunk of estate {@code index}: {x, z}. */
    public static int[] centre(int index) {
        return new int[] {(index % ROW) * SPACING, (index / ROW) * SPACING};
    }

    /** The estate whose square chunk ({@code cx}, {@code cz}) lies in, or -1. */
    public static int indexAt(int cx, int cz) {
        int ix = Math.floorDiv(cx + SPACING / 2, SPACING), iz = Math.floorDiv(cz + SPACING / 2, SPACING);
        if (ix < 0 || ix >= ROW || iz < 0) return -1;
        long i = (long) iz * ROW + ix;
        return i > Integer.MAX_VALUE ? -1 : (int) i;
    }

    /** The {@code i}th chunk an estate grows, from its middle: {dx, dz}. The 0th is the middle, then a ring at a time. */
    public static int[] spiral(int i) {
        if (i <= 0) return new int[] {0, 0};
        int r = 1;
        while ((2 * r + 1) * (2 * r + 1) <= i) r++;
        int p = i - (2 * r - 1) * (2 * r - 1);
        int side = p / (2 * r), t = p % (2 * r);
        return switch (side) {
            case 0 -> new int[] {r, -r + 1 + t};
            case 1 -> new int[] {r - 1 - t, r};
            case 2 -> new int[] {-r, r - 1 - t};
            default -> new int[] {-r + 1 + t, -r};
        };
    }

    /** Which chunk in the spiral ({@code dx}, {@code dz}) from the middle is: the inverse of {@link #spiral}. */
    public static int spiralIndex(int dx, int dz) {
        int r = Math.max(Math.abs(dx), Math.abs(dz));
        if (r == 0) return 0;
        int base = (2 * r - 1) * (2 * r - 1), side = 2 * r;
        if (dx == r && dz > -r) return base + dz + r - 1;
        if (dz == r) return base + side + (r - 1 - dx);
        if (dx == -r) return base + 2 * side + (r - 1 - dz);
        return base + 3 * side + (dx + r - 1);
    }

    /** Whether the chunk ({@code dx}, {@code dz}) from the middle is one of an estate's first {@code chunks}. */
    public static boolean grown(int chunks, int dx, int dz) {
        return spiralIndex(dx, dz) < chunks;
    }

    // --- the land ----------------------------------------------------------------------------------------

    /** The kinds of land, each its own biome ("demesne_" + id): its middle height, how far it rolls, and how broad. */
    public enum Land {
        MEADOW("meadow", 64, 3, 40),
        FOREST("forest", 64, 4, 40),
        TUNDRA("tundra", 64, 5, 48),
        BASALT("basalt", 62, 3, 24),
        SHALLOWS("shallows", 58, 7, 36),
        HILLS("hills", 66, 14, 56);

        public final String id;
        public final int base, roll, breadth;

        Land(String id, int base, int roll, int breadth) {
            this.id = id;
            this.base = base;
            this.roll = roll;
            this.breadth = breadth;
        }

        public static Land byId(String id) {
            for (Land l : values()) if (l.id.equals(id)) return l;
            return MEADOW;
        }

        /** The land a focus relic's elements call for (its first that names one): meadow with none. */
        public static Land of(List<String> elements) {
            if (elements != null) {
                for (String e : elements) {
                    switch (e) {
                        case "verdant": return FOREST;
                        case "ice": return TUNDRA;
                        case "fire": return BASALT;
                        case "water": return SHALLOWS;
                        case "earth": return HILLS;
                        default: break;
                    }
                }
            }
            return MEADOW;
        }
    }

    /** The shallows' water line. */
    public static final int SEA = 62;

    /**
     * The top solid block of an estate's land at (x, z), {@code mx}, {@code mz} its middle block. The shallows rise to an
     * island round the middle so there's always ground to come in on.
     */
    public static int height(Land land, long seed, int x, int z, int mx, int mz) {
        double n = noise(seed, x / (double) land.breadth, z / (double) land.breadth) * 0.7
                + noise(seed ^ 0x5DEECE66DL, x / (land.breadth / 3.0), z / (land.breadth / 3.0)) * 0.3;
        double h = land.base + (n * 2 - 1) * land.roll;
        if (land == Land.SHALLOWS) {
            double d = Math.sqrt((double) (x - mx) * (x - mx) + (double) (z - mz) * (z - mz));
            h += Math.max(0, 9 - d / 2.5);
            if (d <= 3) h = Math.max(h, SEA + 2);
        }
        return Math.max(FLOOR + 8, Math.min(TOP - 32, (int) Math.round(h)));
    }

    /** Smooth value noise in [0, 1). */
    static double noise(long seed, double x, double z) {
        int x0 = (int) Math.floor(x), z0 = (int) Math.floor(z);
        double fx = smooth(x - x0), fz = smooth(z - z0);
        double a = hash(seed, x0, z0), b = hash(seed, x0 + 1, z0), c = hash(seed, x0, z0 + 1), d = hash(seed, x0 + 1, z0 + 1);
        double top = a + (b - a) * fx, bottom = c + (d - c) * fx;
        return top + (bottom - top) * fz;
    }

    private static double smooth(double t) {
        return t * t * (3 - 2 * t);
    }

    /** A number in [0, 1) for a lattice point. */
    public static double hash(long seed, int x, int z) {
        long h = seed ^ (x * 0x9E3779B97F4A7C15L) ^ (z * 0xC2B2AE3D27D4EB4FL);
        h ^= h >>> 33;
        h *= 0xFF51AFD7ED558CCDL;
        h ^= h >>> 33;
        h *= 0xC4CEB9FE1A85EC53L;
        h ^= h >>> 33;
        return (h >>> 11) / (double) (1L << 53);
    }
}
