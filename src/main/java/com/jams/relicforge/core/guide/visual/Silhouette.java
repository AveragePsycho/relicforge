package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;
import com.jams.relicforge.core.random.SeededRandom;

/**
 * Flat stand-ins for creatures where the real one can't be drawn: a Facsimile from a seed (a lumpy
 * torso, a head or two, a random number of mismatched arms and legs, maybe wings), and fish of any
 * length for the sunken ones.
 */
public final class Silhouette {
    private Silhouette() {}

    /** A Facsimile standing on (x, y), about {@code size} tall. */
    public static void facsimile(Canvas c, long seed, int x, int y, int size, boolean wings, float time) {
        SeededRandom r = new SeededRandom(seed);
        int u = Math.max(1, size / 24);
        int skin = Draw.lerp(0xFF8A7A90, 0xFFB09080, r.nextDouble()), dark = Draw.lerp(skin, 0xFF000000, 0.35);
        int legs = 2 + r.nextInt(3) * (r.chance(0.3) ? 2 : 1), torsoW = (6 + r.nextInt(5)) * u, torsoH = (8 + r.nextInt(6)) * u;
        int hip = y - (6 + r.nextInt(5)) * u;
        for (int i = 0; i < legs; i++) {
            int lx = x - torsoW / 2 + (legs == 1 ? torsoW / 2 : i * torsoW / Math.max(1, legs - 1));
            int len = hip - y;
            int step = (int) Math.round(Math.sin(time * 0.3 + i * 2.1) * u);
            c.fill(lx - u, hip, lx + u, y, i % 2 == 0 ? dark : skin);
            c.fill(lx - u + step, y - u, lx + 2 * u + step, y, dark);
            if (len < 0) break;
        }
        int top = hip - torsoH;
        if (wings) {
            float flap = (float) Math.sin(time * 0.25) * 4 * u;
            for (int s = -1; s <= 1; s += 2) {
                for (int k = 0; k < 4; k++) {
                    int wx = x + s * (torsoW / 2 + k * 4 * u);
                    c.fill(Math.min(wx, wx + s * 4 * u), (int) (top - k * 2 * u - flap * k / 3), Math.max(wx, wx + s * 4 * u), top + (8 - k * 2) * u, 0xC04A3A50);
                }
            }
        }
        c.fill(x - torsoW / 2, top, x + torsoW / 2, hip, skin);
        c.fill(x - torsoW / 2, top, x + torsoW / 2, top + u, Draw.lerp(skin, Draw.WHITE, 0.3));
        int arms = 1 + r.nextInt(4);
        for (int i = 0; i < arms; i++) {
            int side = i % 2 == 0 ? -1 : 1, ay = top + u + (i / 2) * 3 * u, len = (6 + r.nextInt(8)) * u;
            int ax = x + side * torsoW / 2;
            double sway = Math.sin(time * 0.2 + i) * 2 * u;
            c.fill(Math.min(ax, ax + side * 2 * u), ay, Math.max(ax, ax + side * 2 * u), (int) (ay + len + sway), i % 2 == 0 ? skin : dark);
            if (r.chance(0.4)) c.fill(Math.min(ax, ax + side * 5 * u), (int) (ay + len + sway), Math.max(ax, ax + side * 5 * u), (int) (ay + len + sway) + u, 0xFFD8D0C0);
        }
        int heads = r.chance(0.2) ? 2 : 1;
        for (int i = 0; i < heads; i++) {
            int hx = x + (heads == 1 ? r.nextInt(3) - 1 : i * 2 - 1) * 3 * u, hs = (3 + r.nextInt(3)) * u;
            int neck = r.chance(0.25) ? 6 * u : u;
            c.fill(hx - u / 2 - 1, top - neck, hx + u / 2 + 1, top, dark);
            c.fill(hx - hs, top - neck - hs * 2, hx + hs, top - neck, skin);
            c.fill(hx - hs + u, top - neck - hs - u, hx - hs + 2 * u, top - neck - hs, 0xFF101010);
            c.fill(hx + hs - 2 * u, top - neck - hs - u, hx + hs - u, top - neck - hs, 0xFF101010);
        }
    }

    /** A fish {@code len} long, facing left, centred on (cx, cy); the tail beats with time. */
    public static void fish(Canvas c, int cx, int cy, int len, int colour, float time, long seed) {
        int ht = Math.max(3, len / 4), beat = (int) Math.round(Math.sin(time * (0.5 - Math.min(0.35, len / 600.0))) * ht / 4);
        int x0 = cx - len / 2;
        for (int i = 0; i < len * 3 / 4; i++) {
            double f = i / (len * 0.75);
            int half = (int) Math.round(ht * Math.sin(Math.min(1, f * 1.4 + 0.15) * Math.PI) * 0.55 + 1);
            c.fill(x0 + i, cy - half, x0 + i + 1, cy + half, colour);
        }
        int tx = x0 + len * 3 / 4;
        for (int i = 0; i < len / 4; i++) {
            int spread = 1 + i * ht / 2 / Math.max(1, len / 4);
            c.fill(tx + i, cy - spread + beat * i / Math.max(1, len / 4), tx + i + 1, cy + spread + beat * i / Math.max(1, len / 4), colour);
        }
        c.fill(cx - len / 8, cy - ht * 3 / 4, cx + len / 12, cy - ht / 3, colour);
        c.fill(x0 + Math.max(2, len / 12), cy - ht / 6 - 1, x0 + Math.max(3, len / 12) + 1, cy - ht / 6, 0xFFFFE08A);
        if ((seed & 1) == 1 && len > 30) c.fill(x0 + len / 6, cy - 1, x0 + len / 6 + 3, cy + 2, 0xFFC69680);
    }
}
