package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;
import com.jams.relicforge.core.guide.Icon;

/** Levelling by sacrifice: a relic fed to the altar dissolves into another, whose level bar fills and ticks over. */
public final class SacrificeDemo extends Anim {
    private static final int ROUND = 100;

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        float t = time(partial), r = t % ROUND;
        int level = 3 + (int) (t / ROUND) % 4;
        int kx = x + 150, ky = y + 30;
        // The kept relic on the altar.
        c.fill(kx - 22, ky + 30, kx + 22, ky + 36, Draw.FRAME);
        c.fill(kx - 18, ky + 36, kx + 18, ky + 44, Draw.PAPER);
        Draw.disc(c, kx, ky + 14, 18, Draw.alpha(0xFF8A6ACA, 0.25 + (r > 40 && r < 60 ? 0.3 : 0)));
        c.icon(Icon.relic("rare"), kx - 16, ky - 2, 2);
        // The sacrificed one drifts in and dissolves.
        if (r < 40) {
            float f = r / 40f;
            int sx = (int) (x + 30 + (kx - 8 - x - 30) * f), sy = (int) (ky + 6 - Math.sin(f * Math.PI) * 18);
            c.icon(Icon.relic("uncommon"), sx, sy, 1);
            for (int k = 0; k < 4; k++) c.fill(sx - 4 - k * 5, sy + 8, sx - 2 - k * 5, sy + 10, Draw.alpha(Draw.rank(1), 0.7 - k * 0.15));
        } else if (r < 52) {
            for (int k = 0; k < 8; k++) {
                double a = k * Math.PI / 4 + r * 0.2;
                Draw.sparkle(c, kx + (int) (Math.cos(a) * (r - 30)), ky + 14 + (int) (Math.sin(a) * (r - 30) * 0.6), 1, Draw.rank(1));
            }
        }
        // Its level.
        boolean up = r >= 52;
        float fill = r < 40 ? 0.55f : r < 52 ? 0.55f + 0.45f * (r - 40) / 12f : Math.min(0.15f, (r - 52) / 100f);
        int bw = 90, bx = kx - bw / 2, by = ky + 52;
        Draw.bar(c, bx, by, bw, 5, fill, 0xFF8A6ACA);
        Draw.centred(c, "guide.relicforge.ui.level", kx, by + 9, up ? Draw.GOOD : Draw.TEXT, up ? level + 1 : level);
        if (up && r < 70) Draw.pill(c, "guide.relicforge.ui.level_up", kx, y + 6, Draw.GOOD);
        c.text("guide.relicforge.ui.feed", x + 8, y + h - 14, Draw.MUTED);
    }
}
