package com.jams.relicforge.core.horde;

/**
 * Where the far crowd's figures stand (L1, L5), worked out the same way on the server and the client from the cell key,
 * the ground heights and the clock, so a body that leaves a cell's count becomes a walking agent on the very spot its
 * far figure stood, and a marching column hands out its last figure where the player saw it.
 */
public final class FarFigures {
    private FarFigures() {}

    /** Most figures one cell shows. */
    public static final int CELL_CAP = 40;
    /** Most figures one marching column shows. */
    public static final int MARCH_CAP = 80;
    /**
     * Ground heights: the street height at (x, z) ({@link #street}), {@link #UNLOADED} when it can't be read now, or
     * {@link #NO_STAND} when nothing there is a stand the walking crowd could take.
     */
    public interface Heights {
        /** Street height at (x, z) as {@link #street} reads it, its scan starting no higher than {@code top}. */
        int at(int x, int z, int top);
    }

    public static final int UNLOADED = Integer.MIN_VALUE, NO_STAND = Integer.MIN_VALUE + 1;

    /** What a block is to a standing body (server and client read it the same way: blocksMotion, fluids). */
    public interface Blocks {
        int AIR = 0, SOLID = 1, WET = 2;

        int at(int x, int y, int z);
    }

    /** Most rows {@link #street} looks down past the top block. */
    public static final int STREET_SCAN = 48;

    /**
     * Street height at (x, z) (R1): from the top of the column ({@code heightmap}, the first free y over the top
     * motion-blocking block), or the nav band's top if that is lower, down to the first spot a body can stand (solid
     * below, two free above, no water), at most {@link #STREET_SCAN} rows and never under the band. That is where the
     * walking crowd's nav has its node, so a far figure stands where its walking body will. {@link #NO_STAND} if none
     * (a platform in the sky over the band, open water). Band rows as the nav's: stands in [bandMin + 1, bandMax].
     */
    public static int street(int x, int z, int heightmap, int bandMin, int bandMax, Blocks b) {
        return street(x, z, heightmap, bandMin, bandMax, Integer.MAX_VALUE, b);
    }

    /**
     * As above, the scan starting no higher than {@code top}: under a roof, canopy or deck the heightmap's top is the
     * roof, and the street under it is the highest floor at or below the cell's street with headroom (R1, covered streets).
     */
    public static int street(int x, int z, int heightmap, int bandMin, int bandMax, int top, Blocks b) {
        int from = Math.min(Math.min(heightmap, bandMax), top), to = Math.max(bandMin + 1, from - STREET_SCAN);
        if (from < to) return NO_STAND;
        int above = b.at(x, from + 1, z), here = b.at(x, from, z);
        for (int y = from; y >= to; y--) {
            int below = b.at(x, y - 1, z);
            if (below == Blocks.SOLID && here == Blocks.AIR && above == Blocks.AIR) return y;
            above = here;
            here = below;
        }
        return NO_STAND;
    }

    /**
     * A cell's street spots: hashed points whose ground is near the lowest found (not roofs), as x, y, z triples.
     * {@code whole[0]} says whether every point could be read.
     */
    public static int[] spots(long key, Heights h, boolean[] whole) {
        int x0 = CityField.cellX(key) * CityField.CELL, z0 = CityField.cellZ(key) * CityField.CELL;
        int[] xs = new int[64], zs = new int[64], hs = new int[64];
        int n = 0;
        whole[0] = true;
        for (int i = 0; i < 64; i++) {
            long r = IdleLife.mix(key * 31 + i);
            int x = x0 + (int) (r & 31), z = z0 + (int) (r >>> 5 & 31);
            int y = h.at(x, z, Integer.MAX_VALUE);
            if (y == UNLOADED) { whole[0] = false; continue; }
            if (y == NO_STAND) continue;
            xs[n] = x; zs[n] = z; hs[n] = y;
            n++;
        }
        if (n == 0) return new int[0];
        int[] sorted = java.util.Arrays.copyOf(hs, n);
        java.util.Arrays.sort(sorted);
        int street = sorted[n / 4] + 1;
        int[] out = new int[n * 3];
        int m = 0;
        for (int i = 0; i < n; i++) {
            // A roof over the street (a canopy, a deck, an arcade): the street under it, if there is one with headroom.
            // It used to drop the column, or (read alone, as the probe does) stand on the roof.
            if (hs[i] > street) {
                int under = h.at(xs[i], zs[i], street);
                if (under == UNLOADED || under == NO_STAND || under > street) continue;
                hs[i] = under;
            }
            out[m * 3] = xs[i]; out[m * 3 + 1] = hs[i]; out[m * 3 + 2] = zs[i];
            m++;
        }
        return java.util.Arrays.copyOf(out, m * 3);
    }

    /** Figures shown for a count (all of them up to the cap at night; a tenth, the ones out on the street, by day). */
    public static int shown(int count, boolean night) {
        int n = Math.min(count, CELL_CAP);
        return night ? n : (n + 9) / 10;
    }

    /** The hash of figure i of a cell (its spot, jitter, facing and dress). */
    public static long hash(long key, int i) {
        return IdleLife.mix(key * 977 + i * 0x9E3779B97F4A7C15L);
    }

    /** The body seed's random part for a figure (dress hashes only bits 0-47), so its walking body dresses the same. */
    public static long rawSeed(long h) {
        return IdleLife.mix(0x5EED_F00DL + (h >>> 24 & 255)) & 0x0000_FFFF_FFFF_FFFFL;
    }

    /**
     * Figure i of a cell at a time: {x, y, z, yaw (radians, atan2 convention)}, or null with no spots. At night each
     * mills slowly round its spot.
     */
    public static double[] place(long key, int i, int[] spots, boolean night, long time) {
        int ns = spots.length / 3;
        if (ns == 0) return null;
        long h = hash(key, i);
        int s = (int) ((h >>> 16) % ns) * 3;
        double x = spots[s] + 0.5 + ((h & 15) / 15.0 - 0.5) * 1.4, z = spots[s + 2] + 0.5 + ((h >>> 4 & 15) / 15.0 - 0.5) * 1.4;
        double yaw = (h >>> 8 & 255) / 256.0 * Math.PI * 2;
        if (night) {
            double w = 0.0035 + (h >>> 40 & 15) * 0.0002, a = time * w + (h >>> 32 & 255) / 40.0, r = 0.8 + (h >>> 48 & 7) * 0.25;
            x += Math.cos(a) * r;
            z += Math.sin(a) * r;
            yaw = a + Math.PI / 2;
        }
        return new double[]{x, spots[s + 1], z, yaw};
    }

    /** Figure j of a marching column led from (gx, gz) along heading: {x, z}. */
    public static double[] marchPlace(int id, int j, double gx, double gz, double heading) {
        long h = IdleLife.mix(id * 7919L + j);
        int row = j / 5, col = j % 5;
        double back = row * 1.4 + (h & 15) / 15.0 * 0.8, side = (col - 2) * 1.1 + (h >>> 4 & 15) / 15.0 * 0.6 - 0.3;
        double hx = Math.cos(heading), hz = Math.sin(heading);
        return new double[]{gx - hx * back - hz * side, gz - hz * back + hx * side};
    }

    /** The hash of figure j of a marching column (dress). */
    public static long marchHash(int id, int j) {
        return IdleLife.mix(id * 7919L + j);
    }
}
