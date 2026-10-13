package com.jams.relicforge.dome;

/**
 * The band of the dome's wall above the build limit, up to where the vault starts (rf335). It used to be screens
 * holding the horizon's colour; now it is concrete with a sky painted on it, the way a stage backdrop is: a gradient
 * laid on in a handful of broad strokes, flat hand-painted clouds, the concrete's lifts and panel joints showing
 * through, paint peeling worst near the gantry, rust run down from the joints, and patches touched up in a blue that
 * doesn't quite match. The screens above go through the hours; the paint stays a fine afternoon, lit by the room.
 *
 * <p>One texel is {@link #BLOCKS} blocks along the wall and about as many up it. The picture repeats every
 * {@link #PERIOD} blocks round the wall; every pattern in it divides that, so it tiles. Pure, so it can be tested and
 * previewed off the client.
 */
public final class BandPaint {
    private BandPaint() {}

    /** The picture's repeat along the wall, its size in texels, and the band's height in blocks. */
    public static final int PERIOD = 8192, W = 2048, H = 512, BLOCKS = PERIOD / W;
    public static final float HEIGHT = 2144;
    /** Floodlights on the gantry wash the paint from below after dark, one every this many blocks. */
    public static final int FLOOD_EVERY = 256;

    static final int LOW = 0xB7CDDC, HIGH = 0x5D8DC6, CLOUD = 0xEEEEE6, UNDER = 0xB4BFCB, CONCRETE = 0x8C8E8A,
            RUST = 0x5E5246, CORNICE = 0x2A2C30;

    /** The texel at column x (along the wall) and row y (0 at the top), as 0xRRGGBB. */
    public static int texel(int x, int y) {
        float u = x * BLOCKS + BLOCKS / 2f;
        float g = 1 - (y + 0.5f) / H;
        float h = g * HEIGHT;
        // the cornice the vault rests on
        if (h > HEIGHT - 80 && h < HEIGHT - 46) return shade(CORNICE, 0.9f + 0.2f * noise(u, h, 16, 9));
        // the gradient, in seven broad strokes, their edges ragged with the brush
        float g2 = g + 0.025f * (noise(u, h, 256, 81) - 0.5f) + 0.01f * (noise(u, h * 8, 32, 82) - 0.5f);
        g2 = Math.max(0, Math.min(0.999f, g2));
        float band = (float) Math.floor(g2 * 7) / 6;
        float[] c = mix(rgb(LOW), rgb(HIGH), band);
        c = scale(c, 0.965f + 0.06f * noise(u, h * 9, 64, 83));
        int cloud = cloud(u, h);
        if (cloud == 1) c = rgb(CLOUD);
        else if (cloud == 2) c = rgb(UNDER);
        // touch-ups in a blue that doesn't quite match
        if (cloud == 0 && hash((int) Math.floorMod((long) Math.floor(u / 128), PERIOD / 128), (int) Math.floor(h / 110), 85) < 0.07f) {
            c = new float[] {c[0] * 0.94f, c[1], Math.min(1, c[2] * 1.07f)};
        }
        // the concrete under it, where the paint has come away: worst low down and along the joints
        float lift = h % 64, nearJoint = Math.min(lift, 64 - lift);
        float peel = noise(u, h, 64, 87) * 0.6f + noise(u, h, 16, 88) * 0.4f
                + 0.3f * (float) Math.exp(-h / 120) + 0.08f * (float) Math.exp(-nearJoint / 4);
        if (peel > 0.84f) c = scale(rgb(CONCRETE), 0.9f + 0.15f * noise(u, h, 16, 86));
        // rust and rain run down from every lift joint
        int col = (int) Math.floorMod((long) Math.floor(u / BLOCKS), W), liftN = (int) Math.floor(h / 64);
        float start = 64 * (liftN + 1), run = (start - h) / (8 + 50 * hash(col, liftN, 89));
        if (hash(col, liftN, 90) < 0.05f && run < 1) c = mix(c, rgb(RUST), 0.45f * (1 - run));
        // the lifts and the panels, every 64 up and 128 along
        if (lift < BLOCKS || Math.floorMod((int) Math.floor(u), 128) < BLOCKS) c = scale(c, 0.72f);
        return pack(c);
    }

    /** 0 sky, 1 a cloud, 2 a cloud's shaded underside. */
    static int cloud(float u, float h) {
        final float cell = 1024;
        int c0 = (int) Math.floor(u / cell), cells = (int) (PERIOD / cell);
        for (int dc = -1; dc <= 1; dc++) {
            int c = c0 + dc, k = Math.floorMod(c, cells);
            if (hash(k, 3, 61) >= 0.75f) continue;
            float w = 460 + 560 * hash(k, 0, 62);
            float hb = 220 + (HEIGHT - 1300) * hash(k, 0, 63);
            float cu = c * cell + cell / 2 + (cell - w) * 0.4f * (hash(k, 0, 64) - 0.5f);
            float du = u - cu, dh = h - hb;
            if (dh < 0 || Math.abs(du) > w) continue;
            boolean inside = false;
            for (int b = 0; b < 5 && !inside; b++) {
                float rk = w * (0.16f + 0.14f * hash(k, b, 70));
                float xk = w * (b / 4f - 0.5f) * 0.78f, yk = rk * (0.35f + 0.5f * hash(k, b, 71));
                inside = (du - xk) * (du - xk) + (dh - yk) * (dh - yk) < rk * rk;
            }
            if (inside) return dh < w * 0.11f + 10 * (float) Math.sin(du / w * 9) ? 2 : 1;
        }
        return 0;
    }

    /** Smooth value noise with {@code cell}-block cells, wrapping along the wall every {@link #PERIOD}. */
    static float noise(float u, float h, int cell, int seed) {
        int cells = PERIOD / cell;
        float fx = u / cell, fy = h / cell;
        int ix = (int) Math.floor(fx), iy = (int) Math.floor(fy);
        float tx = fx - ix, ty = fy - iy;
        tx = tx * tx * (3 - 2 * tx);
        ty = ty * ty * (3 - 2 * ty);
        int x0 = Math.floorMod(ix, cells), x1 = Math.floorMod(ix + 1, cells);
        float a = hash(x0, iy, seed), b = hash(x1, iy, seed), c = hash(x0, iy + 1, seed), d = hash(x1, iy + 1, seed);
        return (a + (b - a) * tx) * (1 - ty) + (c + (d - c) * tx) * ty;
    }

    static float hash(int a, int b, int seed) {
        long h = (a * 374761393L + b * 668265263L + seed * 1442695041L + 7 * 2147483647L) & 0xFFFFFFFFL;
        h = ((h ^ (h >> 13)) * 1274126177L) & 0xFFFFFFFFL;
        return ((h ^ (h >> 16)) & 0xFFFF) / 65535f;
    }

    static float[] rgb(int c) {
        return new float[] {((c >> 16) & 255) / 255f, ((c >> 8) & 255) / 255f, (c & 255) / 255f};
    }

    static float[] mix(float[] a, float[] b, float t) {
        return new float[] {a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t, a[2] + (b[2] - a[2]) * t};
    }

    static float[] scale(float[] c, float k) {
        return new float[] {c[0] * k, c[1] * k, c[2] * k};
    }

    static int shade(int c, float k) {
        return pack(scale(rgb(c), k));
    }

    static int pack(float[] c) {
        int r = Math.round(Math.max(0, Math.min(1, c[0])) * 255), g = Math.round(Math.max(0, Math.min(1, c[1])) * 255),
                b = Math.round(Math.max(0, Math.min(1, c[2])) * 255);
        return (r << 16) | (g << 8) | b;
    }
}
