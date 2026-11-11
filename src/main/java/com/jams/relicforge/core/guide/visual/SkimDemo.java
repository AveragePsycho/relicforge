package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;
import com.jams.relicforge.core.workshop.CastGame;

/**
 * The skim before a pour: dross floats on the melt as dark flecks. The skimmer lifts one, carries it out over the slag
 * bucket and tips it in, then goes back for the next. The purity the melt carries into the pour climbs with each.
 */
public final class SkimDemo extends Anim {
    private static final int FLECKS = 5;
    private static final double[][] AT = {{0.22, 0.35}, {0.7, 0.25}, {0.45, 0.6}, {0.82, 0.7}, {0.2, 0.78}};
    private final boolean[] gone = new boolean[FLECKS];
    private int skimmed, carrying = -1, rest, drop;
    private double hx = 0.5, hy = -0.3, lastX = hx, lastY = hy;

    @Override
    public void tick() {
        super.tick();
        lastX = hx;
        lastY = hy;
        if (drop > 0) drop--;
        if (skimmed == FLECKS) {
            if (++rest > 50) {
                java.util.Arrays.fill(gone, false);
                skimmed = 0;
                rest = 0;
                ticks = 0;
            }
            return;
        }
        if (ticks < 12 || drop > 4) return;
        // Pool coordinates: the bucket stands at x 1.45.
        double tx = carrying >= 0 ? 1.45 : AT[skimmed][0], ty = carrying >= 0 ? 0.1 : AT[skimmed][1] + bob(skimmed);
        double dx = tx - hx, dy = ty - hy, d = Math.sqrt(dx * dx + dy * dy), speed = 0.07;
        if (d > speed) {
            hx += dx / d * speed;
            hy += dy / d * speed;
            return;
        }
        hx = tx;
        hy = ty;
        if (carrying >= 0) {
            carrying = -1;
            skimmed++;
            drop = 10;
        } else {
            carrying = skimmed;
            gone[skimmed] = true;
        }
    }

    private double bob(int i) {
        return Math.sin(ticks * 0.08 + i * 1.7) * 0.03;
    }

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        // The melt in its pot.
        int px = x + 18, py = y + 34, pw = 120, ph = h - 50;
        c.fill(px - 5, py - 5, px + pw + 5, py + ph + 5, 0xFF6A5E54);
        c.fill(px, py, px + pw, py + ph, Draw.heat(0.85));
        for (int i = 0; i < 6; i++) {
            double s = Math.sin(time(partial) * 0.07 + i * 2.1);
            int gx = px + 8 + i * 18, gy = py + 6 + (int) ((i * 37 % ph) * 0.8);
            c.fill(gx, gy + (int) (s * 2), gx + 10, gy + 1 + (int) (s * 2), Draw.heat(1));
        }
        for (int i = 0; i < FLECKS; i++) {
            if (gone[i]) continue;
            int fx = px + (int) (AT[i][0] * pw), fy = py + (int) ((AT[i][1] + bob(i)) * ph);
            c.fill(fx - 3, fy - 2, fx + 4, fy + 2, 0xFF2A2018);
            c.fill(fx - 2, fy - 3, fx + 2, fy + 3, 0xFF3A2E24);
        }
        // The slag bucket.
        int bx = px + (int) (1.45 * pw) - 14, bw = 28, bTop = py + ph - 26;
        c.fill(bx, bTop, bx + bw, py + ph + 5, 0xFF4A4A52);
        c.fill(bx + 2, bTop + 2, bx + bw - 2, py + ph + 3, 0xFF1A1420);
        int heap = skimmed * 3;
        if (heap > 0) c.fill(bx + 2, py + ph + 3 - heap, bx + bw - 2, py + ph + 3, 0xFF3A2E24);
        c.text("guide.relicforge.ui.skim.slag", bx + bw / 2 - c.width("guide.relicforge.ui.skim.slag") / 2, py + ph + 7, Draw.MUTED);
        // The skimmer and the hand on it.
        double sxp = lastX + (hx - lastX) * partial, syp = lastY + (hy - lastY) * partial;
        int sx = px + (int) (sxp * pw), sy = py + (int) (syp * ph);
        c.fill(sx - 5, sy - 1, sx + 6, sy + 2, 0xFFB8BCC4);
        Draw.line(c, sx + 5, sy, sx + 16, sy - 12, 0xFF8C9098, 1);
        if (carrying >= 0) c.fill(sx - 3, sy - 3, sx + 4, sy - 1, 0xFF2A2018);
        if (drop > 4) c.fill(bx + bw / 2 - 2, bTop - 8 + (10 - drop) * 3, bx + bw / 2 + 3, bTop - 5 + (10 - drop) * 3, 0xFF2A2018);
        Draw.cursor(c, sx + 16, sy - 12, carrying >= 0);
        // The purity the melt will carry into the pour.
        double purity = CastGame.purity(0.92, skimmed, FLECKS);
        c.text("guide.relicforge.ui.purity", x + 10, y + 6, Draw.MUTED);
        Draw.bar(c, x + 10, y + 17, 90, 4, purity, Draw.GOOD);
        c.text("=" + Math.round(purity * 100) + "%", x + 106, y + 13, Draw.TEXT);
    }
}
