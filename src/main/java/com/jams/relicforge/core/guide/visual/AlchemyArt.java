package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;

/** Drawing the alchemy chapter's pictures share (rf114): flasks, liquid colours, the colour wheel's hues. */
final class AlchemyArt {
    private AlchemyArt() {}

    /** The sample brews' liquid colours, by SampleBrews index (as the game tints them). */
    static final int MANA = 0xFF3E7BFF, HEALTH = 0xFFE0304E, LIGHTNING = 0xFFF0E050, ROT = 0xFF7A4A8A, VERDANT = 0xFF4CAF50, WAX = 0xFFB0302C;
    /** Sample indexes used on the pages. */
    static final int SAMPLE_MANA = 0, SAMPLE_HEALTH = 2, SAMPLE_QUICK = 4, SAMPLE_ROT = 10, SAMPLE_HEAL_SPLASH = 11, SAMPLE_BLEED = 12;

    /** A hue on the colour wheel (0..1) as a colour. */
    static int hue(double h) {
        h = ((h % 1) + 1) % 1;
        double r = Math.abs(h * 6 - 3) - 1, g = 2 - Math.abs(h * 6 - 2), b = 2 - Math.abs(h * 6 - 4);
        int ri = (int) (255 * (0.25 + 0.7 * clamp(r))), gi = (int) (255 * (0.25 + 0.7 * clamp(g))), bi = (int) (255 * (0.25 + 0.7 * clamp(b)));
        return 0xFF000000 | ri << 16 | gi << 8 | bi;
    }

    private static double clamp(double v) {
        return Math.max(0, Math.min(1, v));
    }

    /** A round flask, its bottom centre at (cx, by), filled {@code fill} (0..1) with {@code liquid}. */
    static void flask(Canvas c, int cx, int by, int liquid, double fill, boolean sealed) {
        int r = 7;
        int top = by - 2 * r;
        Draw.disc(c, cx, by - r, r + 1, 0xFF9FC4E0);
        Draw.disc(c, cx, by - r, r, 0xFF1C2630);
        int level = (int) Math.round(by - 1 - fill * (2 * r - 2));
        for (int y = level; y < by; y++) {
            double dy = y + 0.5 - (by - r);
            double half = Math.sqrt(Math.max(0, r * r - dy * dy)) - 0.5;
            if (half > 0) c.fill((int) Math.round(cx - half), y, (int) Math.round(cx + half), y + 1, liquid);
        }
        c.fill(cx - 3, level, cx - 1, level + 1, Draw.alpha(Draw.WHITE, 0.5));
        c.fill(cx - 2, top - 6, cx + 3, top + 1, 0xFF9FC4E0);
        c.fill(cx - 1, top - 5, cx + 2, top + 1, 0xFF1C2630);
        c.fill(cx - 3, top - 9, cx + 4, top - 6, sealed ? WAX : 0xFF96643C);
        if (sealed) {
            c.fill(cx + 2, top - 6, cx + 3, top - 3, WAX);
            Draw.disc(c, cx - 4, by - r, 2.6, 0xFF8A1E1E);
            Draw.disc(c, cx - 4, by - r, 1.6, WAX);
        }
        c.fill(cx - 5, by - r - 4, cx - 4, by - r, Draw.alpha(Draw.WHITE, 0.6));
    }

    /** A creature (a zombie-ish figure) with its feet at (x, y); {@code tint} flashes it. */
    static void creature(Canvas c, int x, int y, int tint, double tintAmount) {
        int body = Draw.lerp(0xFF4E7A44, tint, tintAmount), head = Draw.lerp(0xFF6A9A5A, tint, tintAmount);
        c.fill(x - 4, y - 26, x + 4, y - 10, body);
        c.fill(x - 3, y - 32, x + 3, y - 26, head);
        c.fill(x - 4, y - 10, x - 1, y, 0xFF3A4E7A);
        c.fill(x + 1, y - 10, x + 4, y, 0xFF3A4E7A);
        c.fill(x - 10, y - 24, x - 4, y - 21, head);
    }

    /** Text {@code scale} times normal, centred on cx. */
    static void small(Canvas c, String key, int cx, int y, float scale, int colour, Object... args) {
        c.scaled(key, cx - c.width(key, args) * scale / 2f, y, scale, colour, args);
    }

    /** Mist puffs in {@code colour} round (cx, cy), {@code k} (0..1) through their life. */
    static void mist(Canvas c, int cx, int cy, int colour, float k, int count) {
        for (int i = 0; i < count; i++) {
            double a = i * 2.39996 + k * 1.5;
            double r = 3 + k * (8 + (i % 3) * 3);
            int px = (int) Math.round(cx + Math.cos(a) * r), py = (int) Math.round(cy + Math.sin(a) * r * 0.7 - k * 4);
            c.fill(px, py, px + 2, py + 2, Draw.alpha(colour, 1 - k));
        }
    }
}
