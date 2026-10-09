package com.jams.relicforge.core.blight;

import com.jams.relicforge.core.random.SeededRandom;

/**
 * The Blight's rot, painted over a creature's own skin (layer 1 of project files blight/blight-design.md, in the look
 * of blight-visual-identity.md). The texture is cut into a lattice of cells (a jittered-grid Voronoi, so it costs the
 * same on a 64 or a 512 pixel skin); cells harden into black chitin and the seams round hardened cells carry the hive's
 * light. No eyes, no mouths: cells and light.
 *
 * <p>Pure: pixels in, two layers out. {@link Layers#rot} is drawn over the creature's skin (alpha 0 where the skin
 * shows through); {@link Layers#seams} is white where the hive's light shows and is drawn emissive, tinted the hive's
 * colour.
 */
public final class Rot {
    private Rot() {}

    public record Layers(int width, int height, int[] rot, int[] seams) {}

    /** Chitin: near-black violet, with a lighter sheen at a cell's centre. */
    static final int CHITIN = 0x1A1222, CHITIN_SHEEN = 0x4E3E68;

    /** Share of cells hardened to chitin, by stage (none, infected, blighted, deep, hollowed). */
    static final double[] HARD = {0, 0.15, 0.4, 0.6, 0.85};
    /** How far colour is drained from the skin that's left, by stage. */
    static final double[] DRAIN = {0, 0.35, 0.55, 0.7, 0.85};
    /** Seam width as a share of a cell, by stage. */
    static final double[] SEAM = {0, 0.16, 0.16, 0.16, 0.2};

    /** Cell size for a skin this wide: about 20 cells across. */
    static double cellSize(int width) {
        return Math.max(2.5, width / 20.0);
    }

    /**
     * @param argb the skin, row-major, 0xAARRGGBB
     * @param stage {@link Strain#INFECTED} to {@link Strain#HOLLOWED}
     * @param seed the lattice's seed (per creature kind, so every cow of a Hive cracks alike)
     */
    public static Layers paint(int[] argb, int width, int height, int stage, long seed) {
        int st = Math.max(0, Math.min(Strain.HOLLOWED, stage));
        double cell = cellSize(width);
        int gw = (int) Math.ceil(width / cell) + 2, gh = (int) Math.ceil(height / cell) + 2;
        double[] px = new double[gw * gh], py = new double[gw * gh], hard = new double[gw * gh];
        SeededRandom rng = new SeededRandom(seed ^ 0x3C6EF372FE94F82BL);
        for (int j = 0; j < gh; j++) {
            for (int i = 0; i < gw; i++) {
                int k = j * gw + i;
                px[k] = (i - 1 + rng.nextDouble(0.1, 0.9)) * cell;
                py[k] = (j - 1 + rng.nextDouble(0.1, 0.9)) * cell;
                hard[k] = rng.nextDouble();
            }
        }
        int[] rot = new int[width * height], seams = new int[width * height];
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int src = argb[y * width + x];
                if ((src >>> 24) < 16) continue;
                double fx = x + 0.5, fy = y + 0.5;
                int gi = (int) (fx / cell) + 1, gj = (int) (fy / cell) + 1;
                double d1 = Double.MAX_VALUE, d2 = Double.MAX_VALUE;
                int near = -1, second = -1;
                for (int dj = -1; dj <= 1; dj++) {
                    for (int di = -1; di <= 1; di++) {
                        int ci = gi + di, cj = gj + dj;
                        if (ci < 0 || cj < 0 || ci >= gw || cj >= gh) continue;
                        int k = cj * gw + ci;
                        double dx = fx - px[k], dy = fy - py[k], d = Math.sqrt(dx * dx + dy * dy);
                        if (d < d1) { d2 = d1; second = near; d1 = d; near = k; } else if (d < d2) { d2 = d; second = k; }
                    }
                }
                boolean hardened = hard[near] < HARD[st];
                // Light runs where chitin meets skin: the edge of each hardened plate.
                boolean seam = second >= 0 && (d2 - d1) < SEAM[st] * cell && hardened != (hard[second] < HARD[st]);
                int a = src >>> 24;
                int out;
                if (hardened) {
                    double t = Math.min(1, d1 / cell);
                    out = mix(CHITIN_SHEEN, CHITIN, t);
                } else {
                    int r = (src >> 16) & 255, g = (src >> 8) & 255, b = src & 255;
                    double grey = (r + g + b) / 3.0, dr = DRAIN[st];
                    int cr = (CHITIN >> 16) & 255, cg = (CHITIN >> 8) & 255, cb = CHITIN & 255;
                    r = clamp(r * (1 - dr) + (grey * 0.55 + cr * 0.45) * dr);
                    g = clamp(g * (1 - dr) + (grey * 0.55 + cg * 0.45) * dr);
                    b = clamp(b * (1 - dr) + (grey * 0.55 + cb * 0.45) * dr);
                    out = (r << 16) | (g << 8) | b;
                }
                rot[y * width + x] = (a << 24) | (out & 0xFFFFFF);
                if (seam) seams[y * width + x] = 0xFFFFFFFF;
            }
        }
        return new Layers(width, height, rot, seams);
    }

    static int mix(int a, int b, double t) {
        int r = clamp(((a >> 16) & 255) * (1 - t) + ((b >> 16) & 255) * t);
        int g = clamp(((a >> 8) & 255) * (1 - t) + ((b >> 8) & 255) * t);
        int bl = clamp((a & 255) * (1 - t) + (b & 255) * t);
        return (r << 16) | (g << 8) | bl;
    }

    static int clamp(double v) {
        return (int) Math.max(0, Math.min(255, Math.round(v)));
    }

    /**
     * The hive's beat: 0 to 1, the same for every creature of a Hive at the same moment (it moves in unison).
     * A quick swell and a slow fall, once every {@code period} ticks.
     */
    public static double beat(long gameTime, float partial, long hiveSeed, int period) {
        double phase = ((gameTime + partial + Math.floorMod(hiveSeed, period)) % period) / period;
        double swell = phase < 0.18 ? phase / 0.18 : 1 - (phase - 0.18) / 0.82;
        return swell * swell;
    }

    /** Ticks per beat of a Hive's heart, and counts (steps) to a beat. */
    public static final int BEAT = 40, COUNTS = 10;

    /**
     * The Hive's counts, {@code counts} to a beat: on a count, which of two groups steps (0, 1, 0, 1...); between counts
     * -1. The same for every creature of a Hive at the same tick, like {@link #beat}.
     */
    public static int count(long gameTime, long hiveSeed, int period, int counts) {
        long t = gameTime + Math.floorMod(hiveSeed, period);
        int step = Math.max(1, period / counts);
        return t % step == 0 ? (int) ((t / step) % 2) : -1;
    }
}
