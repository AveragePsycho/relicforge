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
        if (stage >= Strain.SALVAGED) return salvage(argb, width, height, stage, seed);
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

    // --- Salvaged (rf217) ----------------------------------------------------------------------------------------

    /** The Works' block set's three tones (dark, mid, light) and the pale nacre of its inlay. */
    static final int[] TONES = {0x1E1826, 0x362C44, 0x584C66};
    static final int NACRE = 0xE6DDCB, CUT = 0x0C0910;

    /**
     * A body part the Blight uses, past Hollowed (the Works design section 6): the skin drained almost to grey, every
     * cell cut free of the next, most cells hardened to bevelled plate in the block set's tones, lit seams round every
     * plate, nacre glyph marks (part numbers) stamped on the largest plates and a nacre rim where the skin is cut (at
     * the edges of its pieces). {@code stage} picks the role: {@link Strain#SALVAGED} a moving part (more of its skin
     * left), {@link Strain#SALVAGED_PLATE} a structural one (mostly plate), {@link Strain#SALVAGED_SPECIMEN} the
     * Index's specimen (cleanest: wider cuts, thinner seams, fewer plates).
     */
    public static Layers salvage(int[] argb, int width, int height, int stage, long seed) {
        double hardShare = stage == Strain.SALVAGED_PLATE ? 0.88 : stage == Strain.SALVAGED_SPECIMEN ? 0.6 : 0.72;
        // Bigger cells than the rot's, so its plates read as plates; cuts and seams a pixel or so wide at any size.
        double cell = cellSize(width) * 1.6, px1 = Math.max(1, width / 64.0);
        double cutWidth = (stage == Strain.SALVAGED_SPECIMEN ? 1.2 : 0.75) * px1, seamWidth = 1.1 * px1;
        int gw = (int) Math.ceil(width / cell) + 2, gh = (int) Math.ceil(height / cell) + 2;
        double[] px = new double[gw * gh], py = new double[gw * gh], hard = new double[gw * gh];
        SeededRandom rng = new SeededRandom(seed ^ 0x5A17A6EDL);
        for (int j = 0; j < gh; j++)
            for (int i = 0; i < gw; i++) {
                int k = j * gw + i;
                px[k] = (i - 1 + rng.nextDouble(0.1, 0.9)) * cell;
                py[k] = (j - 1 + rng.nextDouble(0.1, 0.9)) * cell;
                hard[k] = rng.nextDouble();
            }
        // First pass: each pixel's cell and the gap to the next, and each cell's size.
        int n = width * height;
        int[] near = new int[n], second = new int[n];
        double[] d1s = new double[n], gap = new double[n];
        int[] area = new int[gw * gh];
        for (int y = 0; y < height; y++)
            for (int x = 0; x < width; x++) {
                int i = y * width + x;
                near[i] = -1;
                if ((argb[i] >>> 24) < 16) continue;
                double fx = x + 0.5, fy = y + 0.5;
                int gi = (int) (fx / cell) + 1, gj = (int) (fy / cell) + 1;
                double d1 = Double.MAX_VALUE, d2 = Double.MAX_VALUE;
                int a = -1, b = -1;
                for (int dj = -1; dj <= 1; dj++)
                    for (int di = -1; di <= 1; di++) {
                        int ci = gi + di, cj = gj + dj;
                        if (ci < 0 || cj < 0 || ci >= gw || cj >= gh) continue;
                        int k = cj * gw + ci;
                        double dx = fx - px[k], dy = fy - py[k], d = Math.sqrt(dx * dx + dy * dy);
                        if (d < d1) { d2 = d1; b = a; d1 = d; a = k; } else if (d < d2) { d2 = d; b = k; }
                    }
                near[i] = a;
                second[i] = b;
                d1s[i] = d1;
                gap[i] = d2 - d1;
                area[a]++;
            }
        // The largest plates carry a glyph: about one in ten of them.
        int plates = 0;
        for (int k = 0; k < area.length; k++) if (area[k] > 0 && hard[k] < hardShare) plates++;
        int[] sizes = new int[plates];
        int m = 0;
        for (int k = 0; k < area.length; k++) if (area[k] > 0 && hard[k] < hardShare) sizes[m++] = area[k];
        java.util.Arrays.sort(sizes);
        int glyphMin = plates == 0 ? Integer.MAX_VALUE : sizes[Math.max(0, plates - Math.max(2, plates / 10))];
        int unit = Math.max(1, (int) Math.round(cell / 4));
        int[] rot = new int[n], seams = new int[n];
        for (int y = 0; y < height; y++)
            for (int x = 0; x < width; x++) {
                int i = y * width + x, k = near[i];
                if (k < 0) continue;
                int src = argb[i], alpha = src >>> 24;
                boolean hardened = hard[k] < hardShare;
                boolean otherHard = second[i] >= 0 && hard[second[i]] < hardShare;
                int out;
                if (gap[i] < cutWidth) out = CUT; // every cell cut free of the next
                else if (rim(argb, width, height, x, y)) out = NACRE; // the cut edge of a piece
                else if (hardened) {
                    // A plate: its tone, bevelled light up and left, dark down and right.
                    int tone = (int) Math.floorMod(Double.doubleToLongBits(hard[k]) * 31 + k, 3);
                    double bx = (x + 0.5 - px[k]) / cell, by = (y + 0.5 - py[k]) / cell, bevel = -(bx + by) * 0.707;
                    int t = Math.max(0, Math.min(2, tone + (bevel > 0.3 ? 1 : bevel < -0.3 ? -1 : 0)));
                    out = TONES[t];
                    if (area[k] >= glyphMin && glyph(k, x - (int) Math.floor(px[k]), y - (int) Math.floor(py[k]), unit)) out = NACRE;
                } else {
                    int r = (src >> 16) & 255, g = (src >> 8) & 255, b = src & 255;
                    double grey = (r + g + b) / 3.0 * 0.75;
                    out = mix((clamp(r * 0.1 + grey * 0.9) << 16) | (clamp(g * 0.1 + grey * 0.9) << 8) | clamp(b * 0.1 + grey * 0.9), TONES[0], 0.3);
                }
                rot[i] = (alpha << 24) | (out & 0xFFFFFF);
                // Light where plate meets what's left of the skin, just inside the cut.
                if (out != CUT && hardened != otherHard && gap[i] < cutWidth + seamWidth) seams[i] = 0xFFFFFFFF;
            }
        return new Layers(width, height, rot, seams);
    }

    /** Whether a pixel is at the edge of a piece of skin (a clear pixel, or the image's edge, beside it). */
    private static boolean rim(int[] argb, int w, int h, int x, int y) {
        int[][] ds = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        for (int[] d : ds) {
            int nx = x + d[0], ny = y + d[1];
            if (nx < 0 || ny < 0 || nx >= w || ny >= h) continue;
            if ((argb[ny * w + nx] >>> 24) < 16) return true;
        }
        return false;
    }

    /** A plate's glyph: a 3 by 3 mark of its own (from its cell), {@code unit} pixels a stroke, set round the cell's middle. */
    private static boolean glyph(int cell, int dx, int dy, int unit) {
        int gx = Math.floorDiv(dx, unit) + 1, gy = Math.floorDiv(dy, unit) + 1;
        if (gx < 0 || gy < 0 || gx > 2 || gy > 2) return false;
        int bits = 0x1FF & (int) ((cell * 0x9E3779B1L) >>> 7);
        bits |= 0x10; // the middle stroke, always
        return ((bits >> (gy * 3 + gx)) & 1) != 0;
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
