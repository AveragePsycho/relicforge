package com.jams.relicforge.core.infected;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * The Bloom's tells in the infected player's own view (mockup approved by Jams 2026-12-16): blocky threads, one pixel a
 * step, creeping in from the screen's edges, and the same on the first-person hand. Exposed shows a few at the corners,
 * only for a moment after a cough; Taking reaches in from every edge; Rooting is dense, with small bracket caps on the
 * edges. A cough pushes them further in for a beat. Pure: the client draws what this lays out.
 */
public final class BloomThreads {
    private BloomThreads() {}

    /** How far a cough pushes the threads in, as a share of their resting reach. */
    public static final float COUGH_REACH = 1.5f;

    /**
     * One pixel of a thread. {@code t}: how far along its thread it lies, as a share of the resting reach (past 1 only a
     * cough shows it). {@code node}: a darker knot. {@code thread}: which thread, for its sway; {@code nx, ny}: the
     * thread's sideways direction.
     */
    public record Px(int x, int y, float t, boolean node, int thread, int nx, int ny) {}

    /** Threads, and their resting lengths (min, max), per level, in a 320 x 180 frame; scaled to the real one. */
    static int[] spec(BloomInfection.Level level) {
        return switch (level) {
            case EXPOSED -> new int[]{8, 6, 14, 1};
            case TAKING -> new int[]{34, 12, 30, 0};
            case ROOTING -> new int[]{64, 18, 50, 0};
            default -> new int[]{0, 0, 0, 0};
        };
    }

    /** The screen threads for {@code level} on a {@code w} x {@code h} frame (GUI pixels), laid out from {@code seed}. */
    public static List<Px> screen(BloomInfection.Level level, int w, int h, long seed) {
        List<Px> out = new ArrayList<>();
        int[] s = spec(level);
        if (s[0] == 0 || w <= 0 || h <= 0) return out;
        Random r = new Random(seed);
        float k = Math.max(0.5f, w / 320f);
        boolean cornersOnly = s[3] == 1;
        for (int i = 0; i < s[0]; i++) {
            int side = r.nextInt(4);
            double t = cornersOnly || r.nextDouble() < 0.55
                    ? (r.nextBoolean() ? r.nextDouble() * 0.18 : 0.82 + r.nextDouble() * 0.18) : r.nextDouble();
            int len = Math.round((s[1] + r.nextInt(s[2] - s[1] + 1)) * k);
            switch (side) {
                case 0 -> walk(out, i, (int) (t * w), 0, 0, 1, len, r, w, h, 0.08);
                case 1 -> walk(out, i, (int) (t * w), h - 1, 0, -1, len, r, w, h, 0.08);
                case 2 -> walk(out, i, 0, (int) (t * h), 1, 0, len, r, w, h, 0.08);
                default -> walk(out, i, w - 1, (int) (t * h), -1, 0, len, r, w, h, 0.08);
            }
        }
        return out;
    }

    /** Where Rooting's bracket caps sit on the screen edge: x, y of each cap's top-left corner. */
    public static int[][] caps(int w, int h) {
        return new int[][]{{3, 3}, {w - 9, 4}, {4, h - 8}, {w - 10, h - 7}, {2, h / 2 - 3}, {w - 8, h / 2 + 2}};
    }

    /**
     * The threads painted on an arm's sleeve layer ({@code w} x {@code h} texels round the arm, hand at the bottom row),
     * plus whether Rooting's two wrist brackets show.
     */
    public static List<Px> hand(BloomInfection.Level level, int w, int h, long seed) {
        List<Px> out = new ArrayList<>();
        Random r = new Random(seed ^ 0x5EEDL);
        switch (level) {
            case EXPOSED -> {
                out.add(new Px(w / 2 - 1, h - 2, 0, false, 0, 0, 0));
                out.add(new Px(w / 2, h - 2, 0, false, 0, 0, 0));
            }
            case TAKING -> {
                walk(out, 0, w / 2, h - 1, 0, -1, h / 3, r, w, h, 0.15);
                walk(out, 1, w / 6, h - 1, 0, -1, h / 5, r, w, h, 0.2);
                walk(out, 2, w - w / 4, h - 1, 0, -1, h / 5, r, w, h, 0.2);
            }
            case ROOTING -> {
                walk(out, 0, w / 2, h - 1, 0, -1, h * 2 / 3, r, w, h, 0.15);
                walk(out, 1, w / 6, h - 1, 0, -1, h / 2, r, w, h, 0.2);
                walk(out, 2, w - w / 4, h - 1, 0, -1, h / 2, r, w, h, 0.2);
                walk(out, 3, 0, h / 2, 1, 0, w, r, w, h, 0.1);
            }
            default -> {
            }
        }
        return out;
    }

    /** A blocky thread: a pixel a step, mostly along (dx, dy), sometimes a step aside, now and then a branch. */
    static void walk(List<Px> out, int id, int x, int y, int dx, int dy, int len, Random r, int w, int h, double branch) {
        int full = Math.round(len * COUGH_REACH);
        for (int i = 0; i < full; i++) {
            if (x >= 0 && y >= 0 && x < w && y < h) out.add(new Px(x, y, i / (float) Math.max(1, len), i % 7 == 6, id, dy, dx));
            if (r.nextDouble() < 0.3) {
                if (dx != 0) y += r.nextBoolean() ? 1 : -1;
                else x += r.nextBoolean() ? 1 : -1;
            } else {
                x += dx;
                y += dy;
            }
            if (r.nextDouble() < branch && full - i > 6) {
                int rest = (len - i) / 2;
                if (rest > 2) {
                    int sx = dx != 0 ? 0 : (r.nextBoolean() ? 1 : -1), sy = dx != 0 ? (r.nextBoolean() ? 1 : -1) : 0;
                    walkBranch(out, id, x, y, sx, sy, rest, i, len, r, w, h);
                }
            }
        }
    }

    private static void walkBranch(List<Px> out, int id, int x, int y, int dx, int dy, int n, int from, int len, Random r, int w, int h) {
        for (int j = 0; j < Math.round(n * COUGH_REACH); j++) {
            if (x >= 0 && y >= 0 && x < w && y < h) out.add(new Px(x, y, (from + j) / (float) Math.max(1, len), false, id, dy, dx));
            if (r.nextDouble() < 0.3) {
                if (dx != 0) y += r.nextBoolean() ? 1 : -1;
                else x += r.nextBoolean() ? 1 : -1;
            } else {
                x += dx;
                y += dy;
            }
        }
    }

    /** A pixel's alpha (0-255) when the threads reach {@code reach} (1 at rest, {@link #COUGH_REACH} at a cough's peak). */
    public static int alpha(Px p, float reach) {
        if (reach <= 0 || p.t() > reach) return 0;
        double a = 220 * Math.pow(1 - p.t() / reach, 0.8);
        return (int) Math.max(0, Math.min(255, a));
    }
}
