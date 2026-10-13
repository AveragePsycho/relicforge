package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;

/**
 * The sky over the overworld (rf295, of the rf163 vault): a ribbed dome tiled with screens that show the sky a little
 * wrong, an oculus where the sun crosses, lamp rings that light at dusk, and a wall of lit windows over the fog on the
 * horizon. Day turns to night and back; now and then a screen drops out and repairs itself.
 */
public final class IndoorSkyArt extends Anim {
    private static final int DAY = 300;

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        float t = time(partial), d = (t % DAY) / DAY;
        double light = Math.max(0, Math.sin(d * Math.PI * 2));
        int sky = Draw.lerp(0xFF101830, 0xFF6FA8E0, light);
        int cx = x + w / 2, horizon = y + h - 22;
        // Screens: a grid of tiles, each a shade off its neighbours.
        int tile = 16;
        int dead = (int) (t / 90) % 40;
        for (int ty = y + 2, row = 0; ty < horizon; ty += tile, row++) {
            for (int tx = x + 2, col = 0; tx < x + w - 2; tx += tile, col++) {
                int idx = row * 16 + col;
                double off = ((idx * 37) % 7 - 3) * 0.02;
                int colour = Draw.lerp(sky, 0xFFFFFFFF, Math.max(0, off) + (row == 0 ? 0 : 0.02 * (horizon - ty) / 40.0));
                if (off < 0) colour = Draw.lerp(colour, 0xFF000000, -off);
                if (idx == dead && (t % 90) < 40) colour = (t % 90) < 20 ? 0xFF0A0A0C : 0xFF7A7A80;
                c.fill(tx, ty, Math.min(x + w - 2, tx + tile), Math.min(horizon, ty + tile), colour);
                c.fill(tx, ty, Math.min(x + w - 2, tx + tile), ty + 1, Draw.alpha(0xFF000000, 0.35));
                c.fill(tx, ty, tx + 1, Math.min(horizon, ty + tile), Draw.alpha(0xFF000000, 0.35));
            }
        }
        // The ribs of the dome.
        for (int i = -3; i <= 3; i++) {
            Draw.line(c, cx + i * 8, y + 2, cx + i * 38, horizon, Draw.alpha(0xFF1A1410, 0.8), 2);
        }
        // The oculus and the sun crossing it by day.
        double sunX = x + 20 + (w - 40) * d * 2;
        if (d < 0.5) Draw.disc(c, sunX, y + 24 + Math.abs(sunX - cx) * 0.25, 6, 0xFFFFE8A0);
        Draw.ring(c, cx, y + 24, 12, 0xFF2A2018, 3);
        // Lamp rings: lit from dusk to dawn.
        boolean lamps = light < 0.45;
        for (int i = 0; i < 9; i++) {
            double a = Math.PI * (0.1 + 0.8 * i / 8.0);
            int lx = (int) (cx - Math.cos(a) * 100), ly = (int) (horizon - Math.sin(a) * 70);
            c.fill(lx - 1, ly - 1, lx + 2, ly + 2, lamps ? 0xFFFFD27A : 0xFF4A3A28);
        }
        // The window wall over the fog.
        c.fill(x + 2, horizon, x + w - 2, y + h - 2, 0xFF1A1622);
        for (int wx = x + 4; wx < x + w - 6; wx += 6) {
            for (int wy = horizon + 3; wy < y + h - 5; wy += 5) {
                boolean on = ((wx * 13 + wy * 7) % 5) < (lamps ? 3 : 1);
                c.fill(wx, wy, wx + 3, wy + 2, on ? 0xFFFFD27A : 0xFF2A2430);
            }
        }
        c.fill(x + 2, horizon - 4, x + w - 2, horizon + 6, Draw.alpha(0xFFB0B0C0, 0.25 + 0.15 * light));
        c.tip(x, y, w, h, "guide.relicforge.ui.sky.tip");
    }
}
