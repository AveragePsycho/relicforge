package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.artifact.ArtifactKind;
import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;
import com.jams.relicforge.core.workshop.ShapeGame;

/**
 * rf754 (forging rework polish), reworked rf789: the anvil, played on the real game. The ghost finds the stretch of the
 * outline the metal falls furthest short of and strikes on the thick metal just inside it, so the blow spreads the edge
 * out toward it.
 */
public final class ForgeShapeDemo extends Anim {
    private static final double LIFT_TO = 0.85;
    private ShapeGame game = fresh();
    private double aimX = ShapeGame.GX / 2.0, aimY = ShapeGame.GY / 2.0;
    private int liftAt = -1, rest, lastFall = -40;

    private static ShapeGame fresh() {
        return new ShapeGame(ArtifactKind.BLADE, 42, 0.8, 10, 1.2, 1.0);
    }

    /**
     * Where a fair smith strikes next with the hand hammer lifted to {@code meter}: it weighs a blow on each patch of
     * thick metal (as a smith judges where a blow would push it) and takes the one that leaves the best form. Null when
     * no blow would help.
     */
    public static double[] aim(ShapeGame g, double meter) {
        double best = g.form() + 1e-4;
        double[] at = null;
        for (int i = 0; i < ShapeGame.GX; i += 2) {
            for (int j = 0; j < ShapeGame.GY; j += 2) {
                if (g.thickness(i, j) < ShapeGame.FULL + 0.2) continue;
                ShapeGame t = g.copy();
                t.strike(new ShapeGame.Strike(0, i + 1, j + 1, meter));
                double f = t.form();
                if (f > best) {
                    best = f;
                    at = new double[] {i + 1, j + 1};
                }
            }
        }
        return at;
    }

    @Override
    public void tick() {
        super.tick();
        if (game.done()) {
            if (++rest > 60) {
                game = fresh();
                rest = 0;
                ticks = 0;
                lastFall = -40;
            }
            return;
        }
        if (liftAt < 0 && ticks - lastFall > 10) {
            double[] a = aim(game, LIFT_TO);
            if (a != null) {
                aimX = a[0];
                aimY = a[1];
            }
            liftAt = ticks;
        }
        if (liftAt >= 0 && meter(0) >= LIFT_TO) {
            game.strike(new ShapeGame.Strike(ticks, aimX, aimY, meter(0)));
            liftAt = -1;
            lastFall = ticks;
        }
    }

    private double meter(float partial) {
        return liftAt < 0 ? 0 : Math.min(1.2, (ticks - liftAt + partial) / (double) ShapeGame.LIFT);
    }

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        int cell = Math.max(2, Math.min(4, (w - 40) / ShapeGame.GX));
        int ax = x + (w - 30 - cell * ShapeGame.GX) / 2, ay = y + 14;
        int glow = Draw.heat(Math.max(0.3, game.heatAt(ticks)));
        c.fill(ax - 4, ay - 4, ax + cell * ShapeGame.GX + 4, ay + cell * ShapeGame.GY + 4, 0xFF3A3A40);
        for (int i = 0; i < ShapeGame.GX; i++) {
            for (int j = 0; j < ShapeGame.GY; j++) {
                double t = game.thickness(i, j);
                int px = ax + i * cell, py = ay + j * cell;
                if (t >= ShapeGame.COVER) c.fill(px, py, px + cell, py + cell, t > 1.3 ? Draw.heat(Math.max(0.3, game.heatAt(ticks)) * 0.8) : glow);
                if (game.inside(i, j)) {
                    if (j == 0 || !game.inside(i, j - 1)) c.fill(px, py - 1, px + cell, py, 0xE05FD4E0);
                    if (j == ShapeGame.GY - 1 || !game.inside(i, j + 1)) c.fill(px, py + cell, px + cell, py + cell + 1, 0xE05FD4E0);
                    if (i == 0 || !game.inside(i - 1, j)) c.fill(px - 1, py, px, py + cell, 0xE05FD4E0);
                    if (i == ShapeGame.GX - 1 || !game.inside(i + 1, j)) c.fill(px + cell, py, px + cell + 1, py + cell, 0xE05FD4E0);
                }
            }
        }
        int hx = ax + (int) Math.round(aimX * cell), hy = ay + (int) Math.round(aimY * cell);
        int lift = (int) Math.round(meter(partial) * 10);
        int r = (int) Math.round(game.radius(ShapeGame.Hammer.HAND, Math.max(0.3, meter(partial))) * cell);
        c.fill(hx - r, hy, hx + r, hy + 1, 0x80FFFFFF);
        c.fill(hx, hy - r, hx + 1, hy + r, 0x80FFFFFF);
        c.fill(hx - 4, hy - 8 - lift, hx + 5, hy - 2 - lift, 0xFF8A8A92);
        c.fill(hx + 4, hy - 6 - lift, hx + 16, hy - 4 - lift, 0xFF6A4A2E);
        if (ticks - lastFall < 4) Draw.sparkle(c, hx, hy, 6, Draw.WARN);
        // The lift meter.
        int mx = x + w - 22, my = y + 14, mh = 80;
        c.fill(mx - 1, my - 1, mx + 7, my + mh + 1, Draw.FRAME);
        c.fill(mx, my, mx + 6, my + mh, Draw.TRACK);
        int gt = my + mh - mh, gb = my + mh - (int) Math.round(ShapeGame.TAP_BELOW * mh);
        c.fill(mx, gt, mx + 6, gb, Draw.BRASS_LIGHT);
        int lv = my + mh - (int) Math.round(Math.min(1, meter(partial)) * mh);
        c.fill(mx - 2, lv, mx + 8, lv + 1, Draw.WHITE);
        c.text("guide.relicforge.ui.form", x + 10, y + 104, Draw.MUTED);
        Draw.bar(c, x + 50, y + 108, 80, 4, game.form(), Draw.GOOD);
        c.text("guide.relicforge.ui.swings", x + 140, y + 104, Draw.MUTED, game.swingsLeft());
    }
}
