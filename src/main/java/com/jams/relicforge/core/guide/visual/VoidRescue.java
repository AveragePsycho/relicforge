package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;
import com.jams.relicforge.core.guide.Icon;

/**
 * Keepsakes can't be lost. Left: a relic bobs in lava, unharmed, where a stick burns away. Right: an
 * artifact slides off the edge of the world, falls into the void, and is set back on the last
 * ground it lay on.
 */
public final class VoidRescue extends Anim {
    private static final int ROUND = 120;

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        float t = time(partial), r = t % ROUND;
        // Lava.
        int lx = x + 6, ly = y + 72, lw = 100;
        c.fill(lx, ly, lx + lw, ly + 30, 0xFFCF4A10);
        for (int i = 0; i < lw; i += 4) {
            int dy = (int) Math.round(Math.sin(t * 0.15 + i * 0.3) * 1.5);
            c.fill(lx + i, ly + dy, lx + i + 4, ly + 3 + dy, 0xFFFF9A30);
        }
        c.fill(lx - 4, ly + 30, lx + lw + 4, ly + 36, 0xFF3A3A3A);
        int bob = (int) Math.round(Math.sin(t * 0.12) * 2);
        c.icon(Icon.relic("rare"), lx + 24, ly - 14 + bob, 1);
        Draw.check(c, lx + 29, ly - 24 + bob, Draw.GOOD);
        // The stick: burns up and comes back each round.
        float burn = Math.min(1, r / 40f);
        if (burn < 1) {
            c.icon(Icon.of("minecraft:stick"), lx + 64, ly - 12 + bob, 1);
            for (int k = 0; k < 4; k++) c.fill(lx + 66 + k * 3, (int) (ly - 14 - burn * 10 - k), lx + 68 + k * 3, (int) (ly - 12 - burn * 10 - k), Draw.alpha(Draw.EMBER, 1 - burn));
        } else {
            Draw.cross(c, lx + 70, ly - 14, Draw.BAD);
        }
        c.text("guide.relicforge.ui.no_burn", lx, y + 4, Draw.MUTED);
        // The ledge over the void.
        int vx = x + 132, vy = y + 50, vw = w - (vx - x) - 6;
        for (int i = 0; vy + 16 + i * 2 <= y + h; i++) c.fill(vx, vy + 14 + i * 2, vx + vw, vy + 16 + i * 2, Draw.lerp(0xFF1A1424, 0xFF000000, i / 30.0));
        c.fill(vx, vy, vx + 54, vy + 14, 0xFF5A4A3A);
        c.fill(vx, vy, vx + 54, vy + 3, 0xFF4A7A3A);
        int ix, iy;
        boolean shimmer = false;
        if (r < 30) {
            ix = vx + 10 + (int) (r * 1.6f);
            iy = vy - 16;
        } else if (r < 70) {
            float f = (r - 30) / 40f;
            ix = vx + 58 + (int) (f * 20);
            iy = vy - 16 + (int) (f * f * 90);
        } else {
            ix = vx + 34;
            iy = vy - 16;
            shimmer = r < 84;
        }
        if (iy < y + h - 16) c.icon(Icon.artifact("blade", "iron", "fabled"), ix, iy, 1);
        if (shimmer) {
            for (int k = 0; k < 6; k++) Draw.sparkle(c, ix + 8 + (int) (Math.cos(k + r * 0.3) * 12), iy + 8 + (int) (Math.sin(k + r * 0.3) * 10), 2, Draw.WHITE);
            Draw.pill(c, "guide.relicforge.ui.caught", vx + vw / 2, y + 4, Draw.GOOD);
        } else {
            Draw.centred(c, "guide.relicforge.ui.void", vx + vw / 2, y + 4, Draw.MUTED);
        }
    }
}
