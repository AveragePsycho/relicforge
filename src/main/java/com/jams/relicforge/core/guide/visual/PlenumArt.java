package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;

/**
 * The Plenum's look for its pages (guide pass 2026-10-27, Q5 A): a Main's riveted steel over a dark red haze, brass
 * gauges and the heat seams' glow. Shared shapes: the backdrop, a length of Main, a gauge.
 */
final class PlenumArt {
    private PlenumArt() {}

    static final int STEEL = 0xFF3C3A3E, STEEL_LIGHT = 0xFF5E5A60, STEEL_DARK = 0xFF222024, RIVET = 0xFF7A7470,
            HEAT = 0xFFFF7A2E, STEAM = 0xFFE8E2DA, HAZE_TOP = 0xFF2A1210, HAZE_LOW = 0xFF4A1C12;

    static void backdrop(Canvas c, int x, int y, int w, int h) {
        for (int i = 0; i < 6; i++) {
            int y0 = y + h * i / 6, y1 = y + h * (i + 1) / 6;
            c.fill(x, y0, x + w, y1, Draw.lerp(HAZE_TOP, HAZE_LOW, i / 5.0));
        }
    }

    /** A length of Main from x0 to x1, {@code h} tall from y, its heat seam glowing on the beat {@code t}. */
    static void main(Canvas c, int x0, int x1, int y, int h, float t) {
        c.fill(x0, y, x1, y + h, STEEL);
        c.fill(x0, y, x1, y + 2, STEEL_LIGHT);
        c.fill(x0, y + h - 2, x1, y + h, STEEL_DARK);
        for (int rx = x0 + 6; rx < x1 - 2; rx += 12) {
            c.fill(rx, y + 3, rx + 1, y + 4, RIVET);
            c.fill(rx, y + h - 4, rx + 1, y + h - 3, RIVET);
        }
        double glow = 0.55 + 0.25 * Math.sin(t * 0.08);
        c.fill(x0, y + h / 2, x1, y + h / 2 + 1, Draw.alpha(HEAT, glow));
    }

    /** A round brass gauge centred on (cx, cy), its needle at {@code share} (0..1) round from the left. */
    static void gauge(Canvas c, int cx, int cy, int r, double share, int needle) {
        Draw.disc(c, cx, cy, r + 1, Draw.BRASS_DARK);
        Draw.disc(c, cx, cy, r, 0xFFE9DFC8);
        // Green past half, red at the top end.
        for (int i = 0; i <= 10; i++) {
            double a = Math.PI + Math.PI * i / 10;
            int col = i >= 9 ? Draw.BAD : i >= 5 ? Draw.GOOD : Draw.MUTED;
            Draw.disc(c, cx + Math.cos(a) * (r - 2), cy + Math.sin(a) * (r - 2), 0.8, col);
        }
        double a = Math.PI + Math.PI * Math.max(0, Math.min(1, share));
        Draw.line(c, cx, cy, cx + Math.cos(a) * (r - 2), cy + Math.sin(a) * (r - 2), needle, 1);
        Draw.disc(c, cx, cy, 1.2, Draw.DEEP);
    }

    /** A puff of steam at (x, y), {@code age} 0..1 as it rises and fades. */
    static void puff(Canvas c, double x, double y, double age) {
        double r = 1.5 + age * 4;
        Draw.disc(c, x, y - age * 14, r, Draw.alpha(STEAM, 0.7 * (1 - age)));
    }
}
