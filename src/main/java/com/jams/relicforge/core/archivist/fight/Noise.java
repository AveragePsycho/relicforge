package com.jams.relicforge.core.archivist.fight;

/** The fight's own small hash and value noise, the same on server and client. */
final class Noise {
    private Noise() {}

    static float hash(int a, int b, int seed) {
        long h = (a * 374761393L + b * 668265263L + seed * 1442695041L + 53 * 2147483647L) & 0xFFFFFFFFL;
        h = ((h ^ (h >> 13)) * 1274126177L) & 0xFFFFFFFFL;
        return ((h ^ (h >> 16)) & 0xFFFF) / 65535f;
    }

    /** Smooth value noise in 0 to 1, cells {@code cell} blocks across. */
    static float value(int x, int y, int cell, int seed) {
        int ix = Math.floorDiv(x, cell), iy = Math.floorDiv(y, cell);
        float fx = (x - ix * cell) / (float) cell, fy = (y - iy * cell) / (float) cell;
        fx = fx * fx * (3 - 2 * fx);
        fy = fy * fy * (3 - 2 * fy);
        float a = hash(ix, iy, seed), b = hash(ix + 1, iy, seed), c = hash(ix, iy + 1, seed), d = hash(ix + 1, iy + 1, seed);
        return (a + (b - a) * fx) * (1 - fy) + (c + (d - c) * fx) * fy;
    }
}
