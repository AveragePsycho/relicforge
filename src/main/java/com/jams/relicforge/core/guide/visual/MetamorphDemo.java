package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;

/**
 * A metamorph relic (rf122): holding cast opens the shape wheel and the pointer picks a shape; the player's arms split
 * into grafted claws; a weakened creature is devoured and the Biomass bar fills; with enough of it (Mythic), the whole
 * body lets go, towering over where the player stood.
 */
public final class MetamorphDemo extends Anim {
    private static final int PERIOD = 300;
    private static final String[] SHAPES = {"claws", "carapace", "bone_shield", "many_eyes"};
    private static final int FLESH = 0xFF2A0C10, SINEW = 0xFF9A1A22, BONE = 0xFFD8CCB0;

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        float t = time(partial) % PERIOD;
        int px = x + 52, py = y + h - 18;
        boolean apex = t >= 220;
        float grown = t < 60 ? 0 : Math.min(1, (t - 60) / 12f);
        double biomass = t < 140 ? 20 : t < 170 ? 20 + (t - 140) / 30.0 * 40 : t < 220 ? 60 : 60 - 50 * Math.min(1, (t - 220) / 10.0);

        if (apex) apexBody(c, px, py, Math.min(1, (t - 220) / 16f), t);
        else {
            Draw.player(c, px, py, 40);
            if (grown > 0) claws(c, px, py, grown, t);
        }
        // A creature beaten low, then devoured.
        if (t >= 90 && t < 170) {
            int zx = px + 34, zy = py;
            float gone = t < 140 ? 0 : Math.min(1, (t - 140) / 14f);
            if (gone < 1) {
                int hgt = (int) (32 * (1 - gone));
                c.fill(zx - 4, zy - hgt, zx + 4, zy, Draw.alpha(0xFF3E7A3A, 1 - gone));
                c.fill(zx - 4, zy - hgt, zx + 4, zy - hgt + 8, Draw.alpha(0xFF2E5A2A, 1 - gone));
                Draw.bar(c, zx - 8, zy - 40, 16, 2, 0.25, Draw.BAD);
            }
            if (t >= 130 && t < 140) Draw.key(c, "guide.relicforge.ui.sneak", zx - 20, y + 4, true);
            if (gone > 0 && gone < 1) {
                for (int k = 0; k < 8; k++) {
                    double f = (gone + k / 8.0) % 1;
                    int bx = (int) (zx - f * 30), by = (int) (zy - 16 - Math.sin(f * Math.PI) * 10 + (k % 3) * 3);
                    c.fill(bx, by, bx + 2, by + 2, SINEW);
                }
            }
        }
        // The Biomass bar.
        int bx = x + 92, by = y + 6;
        c.text("guide.relicforge.ui.biomass", bx, by, 0xFFCC8888);
        Draw.bar(c, bx, by + 11, 70, 3, biomass / 100.0, biomass >= 50 ? 0xFFC02424 : 0xFF7A1414);

        // The wheel, while cast is held.
        int cx = x + w - 60, cy = y + 62, r = 36;
        boolean open = t >= 14 && t < 62 || t >= 196 && t < 222;
        Draw.key(c, "guide.relicforge.ui.cast_key", cx - 40, y + h - 18, open);
        if (open) {
            Draw.disc(c, cx, cy, r + 12, 0x70000000);
            Draw.ring(c, cx, cy, r + 12, 0xFF7A2A30, 1);
            boolean picksApex = t >= 196;
            float aim = Math.min(1, ((picksApex ? t - 196 : t - 14)) / 16f);
            for (int i = 0; i < SHAPES.length; i++) {
                double a = -Math.PI / 2 + i * Math.PI * 2 / SHAPES.length;
                int ix = cx + (int) (Math.cos(a) * r), iy = cy + (int) (Math.sin(a) * r);
                boolean on = !picksApex && i == 0 && aim >= 1;
                c.fill(ix - 17, iy - 6, ix + 17, iy + 6, on ? 0xD0602028 : 0xA0140A0C);
                Draw.outline(c, ix - 17, iy - 6, 34, 12, on ? 0xFFFF5A4A : 0x60FFFFFF);
                Draw.centred(c, "shape.relicforge." + SHAPES[i] + ".short", ix, iy - 4, 0xFFFF8A70);
            }
            c.fill(cx - 14, cy - 6, cx + 14, cy + 6, picksApex && aim >= 1 ? 0xD0801010 : 0xA0200608);
            Draw.centred(c, "shape.relicforge.apex.short", cx, cy - 4, 0xFFFF6A5A);
            int tx = picksApex ? cx : cx, ty = picksApex ? cy : cy - (int) (r * aim);
            Draw.cursor(c, tx + 2, ty + 2, aim >= 1);
        }
    }

    /** Claws grown over both forearms: sinew, then hooked bone. */
    private static void claws(Canvas c, int px, int py, float k, float t) {
        int u = 5;
        int len = (int) (4 * u * k);
        for (int side = -1; side <= 1; side += 2) {
            int ax = px + side * (int) (1.5 * u);
            int x0 = Math.min(ax, ax + side * u), x1 = Math.max(ax, ax + side * u) + 1;
            c.fill(x0 - 1, py - 6 * u, x1 + 1, py - 6 * u + len, FLESH);
            c.fill(x0, py - 6 * u + 2, x0 + 1, py - 6 * u + len, SINEW);
            if (k >= 1) {
                int tip = py - 6 * u + len;
                for (int f = 0; f < 3; f++) c.fill(x0 + f * 2, tip, x0 + f * 2 + 1, tip + 5 + (f == 1 ? 2 : 0), BONE);
            }
        }
    }

    /** The full body: a hunched Facsimile three times the player's height, tendrils and a split chest. */
    private static void apexBody(Canvas c, int px, int py, float k, float t) {
        int hgt = (int) (40 + 44 * k);
        int wdt = hgt / 3;
        c.fill(px - wdt / 3, py - hgt / 2, px - wdt / 6, py, FLESH);
        c.fill(px + wdt / 6, py - hgt / 2, px + wdt / 3, py, FLESH);
        c.fill(px - wdt / 2, py - hgt, px + wdt / 2, py - hgt / 2, FLESH);
        c.fill(px - wdt / 2 + 2, py - hgt + 2, px + wdt / 2 - 2, py - hgt + 4, SINEW);
        c.fill(px - 2, py - hgt * 3 / 4 - 4, px + 2, py - hgt * 3 / 4 + 6, SINEW);
        c.fill(px - wdt / 6, py - hgt - wdt / 3, px + wdt / 6, py - hgt, 0xFFC69680);
        for (int side = -1; side <= 1; side += 2) {
            int ax = px + side * wdt / 2;
            c.fill(Math.min(ax, ax + side * 6), py - hgt + 2, Math.max(ax, ax + side * 6), py - hgt / 3, FLESH);
            int tip = py - hgt / 3;
            for (int f = 0; f < 3; f++) c.fill(ax + side * (f * 2), tip, ax + side * (f * 2) + 1, tip + 6, BONE);
        }
        for (int i = 0; i < 5; i++) {
            double a = Math.sin(t * 0.12 + i) * 0.4 - 0.5 + i * 0.25;
            int sx = px, sy = py - hgt + 6;
            Draw.line(c, sx, sy, sx + Math.sin(a) * 20, sy - Math.cos(a) * 16, SINEW, 1);
        }
    }
}
