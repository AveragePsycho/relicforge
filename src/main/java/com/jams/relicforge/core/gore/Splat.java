package com.jams.relicforge.core.gore;

import java.util.List;
import java.util.Random;

/**
 * A stain's shape (design: fluids and stains, "face splats"): a 16x16 pixel mask on one block face, a blob where it
 * landed with droplets flung round it, bigger the more there was. Kept as four longs (256 bits); drawn as runs along
 * each row so a splat is a handful of quads, one texel per block pixel like the block under it.
 */
public final class Splat {
    private Splat() {}

    public static final int SIZE = 16;

    public static boolean get(long[] mask, int x, int y) {
        int i = y * SIZE + x;
        return (mask[i >> 6] >>> (i & 63) & 1L) != 0;
    }

    static void set(long[] mask, int x, int y) {
        if (x < 0 || y < 0 || x >= SIZE || y >= SIZE) return;
        int i = y * SIZE + x;
        mask[i >> 6] |= 1L << (i & 63);
    }

    /**
     * A splat centred at pixel (cx, cy) of the face; {@code amount} 0..1 sets its size (a drip's dot to a burst's
     * pool). Same seed, same shape on every client.
     */
    public static long[] mask(long seed, int cx, int cy, double amount) {
        long[] m = new long[4];
        Random r = new Random(seed);
        double rad = 1 + amount * 4.5;
        // The blob: a lumpy disc.
        double[] lump = new double[8];
        for (int i = 0; i < 8; i++) lump[i] = 0.75 + 0.5 * r.nextDouble();
        for (int y = 0; y < SIZE; y++) {
            for (int x = 0; x < SIZE; x++) {
                double dx = x + 0.5 - cx, dy = y + 0.5 - cy, d = Math.sqrt(dx * dx + dy * dy);
                int sector = (int) Math.floor((Math.atan2(dy, dx) + Math.PI) / (2 * Math.PI) * 8) & 7;
                if (d <= rad * lump[sector]) set(m, x, y);
            }
        }
        // Droplets thrown out round it.
        int drops = (int) Math.round(2 + amount * 8);
        for (int i = 0; i < drops; i++) {
            double a = r.nextDouble() * Math.PI * 2, d = rad + 1 + r.nextDouble() * (2 + amount * 4);
            int x = (int) Math.floor(cx + Math.cos(a) * d), y = (int) Math.floor(cy + Math.sin(a) * d);
            set(m, x, y);
            if (r.nextDouble() < amount) set(m, x + 1, y);
        }
        return m;
    }

    /** The mask as runs: {row, from, to (exclusive)} each. */
    public static void runs(long[] mask, List<int[]> out) {
        for (int y = 0; y < SIZE; y++) {
            int x = 0;
            while (x < SIZE) {
                if (!get(mask, x, y)) {
                    x++;
                    continue;
                }
                int s = x;
                while (x < SIZE && get(mask, x, y)) x++;
                out.add(new int[]{y, s, x});
            }
        }
    }

    public static int count(long[] mask) {
        return Long.bitCount(mask[0]) + Long.bitCount(mask[1]) + Long.bitCount(mask[2]) + Long.bitCount(mask[3]);
    }
}
