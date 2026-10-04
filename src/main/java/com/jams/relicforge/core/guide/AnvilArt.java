package com.jams.relicforge.core.guide;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * The workshop's emblem: a blocky anvil in forge orange, with heat streaks trailing off its horn
 * that flicker and slide away, a glow that breathes, and sparks that fly when it's struck. Drawn
 * in "art pixels" of {@code scale} screen pixels; the anvil is {@link #W} by {@link #H} of them.
 * Used big on the anvil's minigame and the guide's cover, small as a mark on the Hearth and the guide.
 * The game draws it through {@code client.workshop.AnvilArt}.
 * Call {@link #tick} twenty times a second and {@link #strike} on a hit.
 */
public final class AnvilArt {
    public static final int W = 26, H = 12;

    /** Each row of the anvil, as [from, to) in art pixels; the horn points left. */
    private static final int[][] ROWS = {
            {7, 25}, {2, 25}, {4, 25}, {7, 24},
            {10, 19}, {11, 18}, {11, 18}, {10, 19},
            {8, 21}, {7, 22}, {6, 23}, {6, 23},
    };
    private static final int BODY = 0xFFE8862E, DARK = 0xFFB0541C, LIGHT = 0xFFFFC46A, EDGE = 0xFF5A2A10;

    private record Spark(float x, float y, float vx, float vy, int life, int max) {}

    private final List<Spark> sparks = new ArrayList<>();
    private final Random random = new Random();
    private float bounce, flash, swing;

    public void tick() {
        List<Spark> next = new ArrayList<>(sparks.size());
        for (Spark s : sparks) {
            if (s.life <= 1) continue;
            next.add(new Spark(s.x + s.vx, s.y + s.vy, s.vx * 0.96f, s.vy + 0.18f, s.life - 1, s.max));
        }
        sparks.clear();
        sparks.addAll(next);
        bounce *= 0.55f;
        flash *= 0.7f;
        swing = Math.max(0, swing - 1);
    }

    /** A hammer blow: sparks (more for a harder hit), the anvil jolts and flashes, the hammer falls. */
    public void strike(float power) {
        bounce = 2.5f * power;
        flash = power;
        swing = 8;
        int n = (int) (8 + 26 * power);
        for (int i = 0; i < n; i++) {
            float a = (float) (Math.PI + random.nextFloat() * Math.PI);
            float v = 0.6f + random.nextFloat() * 1.8f * (0.5f + power);
            sparks.add(new Spark(16, 0, (float) Math.cos(a) * v, (float) Math.sin(a) * v * 1.3f, 8 + random.nextInt(10), 18));
        }
    }

    /**
     * @param time   ticks plus the partial tick, for the animation
     * @param billet the hot work's colour on the face (0xRRGGBB), or -1 for none
     * @param hammer whether to draw the hammer that falls on a strike
     */
    public void draw(Canvas g, int x, int y, int scale, float time, int billet, boolean hammer) {
        int oy = y + Math.round(bounce * scale / 2f);
        // Heat streaks off the horn, sliding away and flickering, like a fast-moving brand mark.
        for (int i = 0; i < 4; i++) {
            float phase = (time * 0.9f + i * 7.3f) % 24f;
            int row = 1 + i * 2;
            int len = 4 + (int) (3 * Math.sin(time * 0.35 + i * 1.7)) + (int) (phase / 6);
            int start = 2 - (int) phase / 3 - 2 * i;
            int alpha = Math.max(0, 230 - (int) (phase * 9));
            int colour = (alpha << 24) | (i % 2 == 0 ? 0xE8862E : 0xFFC46A);
            g.fill(x + (start - len) * scale, oy + row * scale, x + start * scale, oy + (row + 1) * scale - Math.max(0, scale / 3), colour);
        }
        // A breathing glow hugging the anvil's outline: two soft rings, one and two art pixels out
        // from each row (not a box, so nothing shows past the anvil's own shape).
        float breathe = 0.5f + 0.5f * (float) Math.sin(time * 0.15);
        int glowA = Math.min(160, (int) (25 + 35 * breathe + 100 * flash));
        for (int ring = 2; ring >= 1; ring--) {
            int a = (ring == 2 ? glowA / 2 : glowA) << 24 | 0xE8862E;
            for (int r = -ring; r < ROWS.length + ring; r++) {
                int[] span = ROWS[Math.max(0, Math.min(ROWS.length - 1, r))];
                int grow = ring - Math.max(0, Math.max(-r, r - (ROWS.length - 1)));
                g.fill(x + (span[0] - 1 - grow) * scale, oy + r * scale, x + (span[1] + 1 + grow) * scale, oy + (r + 1) * scale, a);
            }
        }
        // The anvil: outline, body, a lit top edge, a shaded underside.
        for (int r = 0; r < ROWS.length; r++) {
            int a = ROWS[r][0], b = ROWS[r][1];
            g.fill(x + (a - 1) * scale, oy + r * scale, x + (b + 1) * scale, oy + (r + 1) * scale, EDGE);
        }
        g.fill(x + 6 * scale, oy - scale, x + 26 * scale, oy, EDGE);
        g.fill(x + 5 * scale, oy + H * scale, x + 24 * scale, oy + (H + 1) * scale, EDGE);
        for (int r = 0; r < ROWS.length; r++) {
            int a = ROWS[r][0], b = ROWS[r][1];
            int c = r == 0 ? LIGHT : r <= 2 ? BODY : r <= 7 ? DARK : BODY;
            if (flash > 0.05f) c = lerp(c, 0xFFFFFFFF, flash * 0.6f);
            g.fill(x + a * scale, oy + r * scale, x + b * scale, oy + (r + 1) * scale, c);
        }
        // A highlight running along the face, and one on the foot.
        int sweep = (int) ((time * 0.6f) % 40f) - 8;
        if (sweep >= 7 && sweep < 24) g.fill(x + sweep * scale, oy, x + (sweep + 2) * scale, oy + scale, 0xFFFFF4D0);
        g.fill(x + 7 * scale, oy + 9 * scale, x + 22 * scale, oy + 9 * scale + Math.max(1, scale / 2), 0x60FFFFFF);
        // The work on the face.
        if (billet >= 0) {
            int glow = (int) (150 + 100 * breathe);
            g.fill(x + 11 * scale, oy - 3 * scale, x + 21 * scale, oy - scale, 0xFF000000 | billet);
            g.fill(x + 10 * scale, oy - 4 * scale, x + 22 * scale, oy - 3 * scale, (glow << 24) | billet);
        }
        // The hammer: raised, then down on the face for a moment after a strike.
        if (hammer) {
            float lift = swing > 5 ? 0 : swing > 0 ? (5 - swing) / 5f : 1;
            int hx = x + 13 * scale, hy = oy - (int) ((4 + 10 * lift) * scale);
            g.fill(hx + 3 * scale, hy - 2 * scale, hx + 5 * scale, hy - 10 * scale, 0xFF6B4A2B);
            g.fill(hx, hy - 3 * scale, hx + 8 * scale, hy, 0xFF8C8C96);
            g.fill(hx, hy - 3 * scale, hx + 8 * scale, hy - 2 * scale, 0xFFC8C8D2);
        }
        // Sparks.
        for (Spark s : sparks) {
            float t = s.life / (float) s.max;
            int c = lerp(0xFFFF8A20, 0xFFFFF8C0, t);
            int sx = x + (int) (s.x * scale), sy = oy - 4 * scale + (int) (s.y * scale);
            int size = Math.max(1, scale / 2 + (t > 0.6f ? 1 : 0));
            g.fill(sx, sy, sx + size, sy + size, c);
        }
    }

    private static int lerp(int a, int b, float t) {
        t = Math.max(0, Math.min(1, t));
        int ar = a >> 16 & 255, ag = a >> 8 & 255, ab = a & 255, br = b >> 16 & 255, bg = b >> 8 & 255, bb = b & 255;
        return 0xFF000000 | (int) (ar + (br - ar) * t) << 16 | (int) (ag + (bg - ag) * t) << 8 | (int) (ab + (bb - ab) * t);
    }
}
