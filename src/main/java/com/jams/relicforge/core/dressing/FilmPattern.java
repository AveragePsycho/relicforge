package com.jams.relicforge.core.dressing;

import java.util.ArrayList;
import java.util.List;

/**
 * The particulate Bloom film's layout on one face (thread G v3, Jams V1 A, 2026-12-15). Every film face shows its piece
 * of one world-wide speck field (textures tools/gen_bloom_film.py); how much of the field shows is a threshold. A face's
 * threshold is blended from its four corners, each the mean of the four film faces round that corner (a face with no
 * film counts {@link #NONE}), so a patch thins out across a block instead of stopping at its edge. The blend is drawn in
 * 4 px steps, each picking the nearest of {@link #LEVELS} (one texture each); runs of the same level merge into one quad.
 * Client side: client/bloom/FilmModel.
 */
public final class FilmPattern {
    private FilmPattern() {}

    /** Field thresholds the textures are painted at (keep in step with tools/gen_bloom_film.py). */
    public static final float[] LEVELS = {0.16f, 0.26f, 0.36f, 0.47f, 0.60f, 0.76f};
    /** Threshold of each film tier: 0 a patch's loose fringe, 1..3 thin to thick. */
    public static final float[] TIER = {0.20f, 0.33f, 0.53f, 0.76f};
    /** A face beside the film with none of its own. */
    public static final float NONE = 0.08f;
    /** Below this a step draws nothing. */
    public static final float CUT = 0.12f;
    /** Steps across a face (4 px each). */
    public static final int STEPS = 4;

    public static float threshold(int tier) {
        return TIER[Math.max(0, Math.min(3, tier))];
    }

    /** The level index (or -1 for none) nearest {@code t}. */
    public static int level(float t) {
        if (t < CUT) return -1;
        int best = 0;
        for (int i = 1; i < LEVELS.length; i++) if (Math.abs(LEVELS[i] - t) < Math.abs(LEVELS[best] - t)) best = i;
        return best;
    }

    /** One quad: steps {@code u0..u1} x {@code v0..v1} (exclusive ends, 0..STEPS) at a level. */
    public record Rect(int u0, int v0, int u1, int v1, int level) {}

    /**
     * The quads for a face whose corner thresholds are {@code c00} (u0 v0), {@code c10} (u1 v0), {@code c01} (u0 v1) and
     * {@code c11} (u1 v1). A face whose corners agree is one quad.
     */
    public static List<Rect> rects(float c00, float c10, float c01, float c11) {
        List<Rect> out = new ArrayList<>(4);
        int[][] lv = new int[STEPS][STEPS];
        boolean same = true;
        int first = Integer.MIN_VALUE;
        for (int b = 0; b < STEPS; b++) for (int a = 0; a < STEPS; a++) {
            float fa = (a + 0.5f) / STEPS, fb = (b + 0.5f) / STEPS;
            float t = (c00 * (1 - fa) + c10 * fa) * (1 - fb) + (c01 * (1 - fa) + c11 * fa) * fb;
            int l = level(t);
            lv[b][a] = l;
            if (first == Integer.MIN_VALUE) first = l;
            else if (l != first) same = false;
        }
        if (same) {
            if (first >= 0) out.add(new Rect(0, 0, STEPS, STEPS, first));
            return out;
        }
        // greedy: runs along u, then grow down v while the run repeats
        boolean[][] used = new boolean[STEPS][STEPS];
        for (int b = 0; b < STEPS; b++) for (int a = 0; a < STEPS; a++) {
            if (used[b][a]) continue;
            int l = lv[b][a];
            int a1 = a + 1;
            while (a1 < STEPS && !used[b][a1] && lv[b][a1] == l) a1++;
            int b1 = b + 1;
            grow:
            while (b1 < STEPS) {
                for (int k = a; k < a1; k++) if (used[b1][k] || lv[b1][k] != l) break grow;
                b1++;
            }
            for (int bb = b; bb < b1; bb++) for (int k = a; k < a1; k++) used[bb][k] = true;
            if (l >= 0) out.add(new Rect(a, b, a1, b1, l));
        }
        return out;
    }

    /**
     * Corner thresholds of one face from the 3x3 of same-facing film round it: {@code around[db + 1][da + 1]} is the
     * threshold of the face at in-plane offset (da, db) ({@link #NONE} where there is no film). Returns c00, c10, c01, c11.
     */
    public static float[] corners(float[][] around) {
        float[] c = new float[4];
        int i = 0;
        for (int cb = 0; cb < 2; cb++) for (int ca = 0; ca < 2; ca++) {
            float s = 0;
            for (int db = cb - 1; db <= cb; db++) for (int da = ca - 1; da <= ca; da++) s += around[db + 1][da + 1];
            c[i++] = s / 4;
        }
        return c;
    }

    /**
     * The face's place in the world-wide field, in blocks along u and v (the texture tiles every 16), for a film face
     * on {@code face} (Placement.DOWN..EAST, the side its support is on) of the cell at x, y, z. Floors and ceilings run
     * u = x, v = z; north/south walls u = x, v = y; west/east walls u = z, v = y. Walls are offset half a period so a
     * wall never mirrors the floor beside it. Returns {u, v} in 0..15.
     */
    public static int[] cell(int face, int x, int y, int z) {
        int u, v;
        switch (face) {
            case Placement.DOWN, Placement.UP -> { u = x; v = z; }
            case Placement.NORTH, Placement.SOUTH -> { u = x + 8; v = y + 8; }
            default -> { u = z + 8; v = y + 8; }
        }
        return new int[]{Math.floorMod(u, 16), Math.floorMod(v, 16)};
    }

    /** The in-plane axes (world axis index 0 x, 1 y, 2 z) of a face's u and v, matching {@link #cell}. */
    public static int[] axes(int face) {
        return switch (face) {
            case Placement.DOWN, Placement.UP -> new int[]{0, 2};
            case Placement.NORTH, Placement.SOUTH -> new int[]{0, 1};
            default -> new int[]{2, 1};
        };
    }

    // ------------------------------------------------------------------------------------------ near detail

    /** Raised specks only this far inside a patch (threshold minus field value). */
    public static final float TUFT_DEPTH = 0.16f;
    /** Share of texels deep in a patch that raise a speck, and of those two pixels tall. */
    public static final float TUFT_RATE = 0.06f, TUFT_TALL = 0.25f;

    /**
     * Near detail (client/bloom/FilmDetail): the height in pixels (0 none, 1 or 2) of the raised speck at field texel
     * (u, v), where the field reads {@code field} (0..1) and the film's blended threshold there is {@code thr}.
     */
    public static int tuft(float thr, float field, int u, int v) {
        if (thr - field < TUFT_DEPTH) return 0;
        float r = hash01(u & 255, v & 255);
        if (r >= TUFT_RATE) return 0;
        return r < TUFT_RATE * TUFT_TALL ? 2 : 1;
    }

    /** Whether the speck at (u, v) is a pale spot rather than the mould's light green. */
    public static boolean spot(int u, int v) {
        return hash01((u & 255) + 977, (v & 255) + 331) < 0.3f;
    }

    static float hash01(int a, int b) {
        int h = a * 0x27d4eb2d ^ b * 0x165667b1;
        h ^= h >>> 15;
        h *= 0x85ebca6b;
        h ^= h >>> 13;
        h *= 0xc2b2ae35;
        h ^= h >>> 16;
        return (h >>> 8) * 0x1.0p-24f;
    }
}
