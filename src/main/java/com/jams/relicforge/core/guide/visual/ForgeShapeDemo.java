package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.artifact.ArtifactKind;
import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;
import com.jams.relicforge.core.workshop.Mold;
import com.jams.relicforge.core.workshop.ShapeGame;

/**
 * rf754 (forging rework polish): the anvil, played on the real game. The ghost strikes where the cast stands proudest of
 * the mold's outline, releasing the lift on the gold.
 */
public final class ForgeShapeDemo extends Anim {
    private ShapeGame game = fresh();
    private int column = Mold.COLUMNS / 2, liftAt = -1, rest, lastFall = -40;

    private static ShapeGame fresh() {
        return new ShapeGame(ArtifactKind.BLADE, 42, 0.8, 10, 1.2, 1.0);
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
            double worst = 0;
            for (int i = 0; i < Mold.COLUMNS; i++) {
                double d = game.width(i) - game.target(i);
                if (d > worst) {
                    worst = d;
                    column = i;
                }
            }
            liftAt = ticks;
        }
        if (liftAt >= 0 && meter(0) >= (ShapeGame.GOLD + game.goldTop()) / 2) {
            game.strike(new ShapeGame.Strike(ticks, column, meter(0)));
            liftAt = -1;
            lastFall = ticks;
        }
    }

    private double meter(float partial) {
        return liftAt < 0 ? 0 : Math.min(1.2, (ticks - liftAt + partial) / (double) ShapeGame.LIFT);
    }

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        int ax = x + 14, aw = w - 50, cy = y + 60;
        double cw = aw / (double) Mold.COLUMNS, scale = 26;
        int glow = Draw.heat(Math.max(0.3, game.heatAt(ticks)));
        c.fill(ax - 4, cy + 30, ax + aw + 4, cy + 38, 0xFF3A3A40);
        for (int i = 0; i < Mold.COLUMNS; i++) {
            int x0 = ax + (int) Math.round(i * cw), x1 = ax + (int) Math.round((i + 1) * cw);
            int hh = (int) Math.round(game.width(i) * scale), t = (int) Math.round(game.target(i) * scale);
            c.fill(x0, cy - hh, x1, cy + hh, glow);
            c.fill(x0, cy - t - 1, x1, cy - t + 1, 0xE05FD4E0);
            c.fill(x0, cy + t, x1, cy + t + 2, 0xE05FD4E0);
        }
        int hx = ax + (int) Math.round((column + 0.5) * cw);
        int lift = (int) Math.round(meter(partial) * 14);
        c.fill(hx - 4, cy - 46 - lift, hx + 5, cy - 40 - lift, 0xFF8A8A92);
        c.fill(hx, cy - 40 - lift, hx + 1, cy - 30 - lift, 0xFF6A4A2E);
        if (ticks - lastFall < 4) Draw.sparkle(c, hx, cy - 20, 6, Draw.WARN);
        // The lift meter with its gold band.
        int mx = x + w - 22, my = y + 14, mh = 80;
        c.fill(mx - 1, my - 1, mx + 7, my + mh + 1, Draw.FRAME);
        c.fill(mx, my, mx + 6, my + mh, Draw.TRACK);
        int gt = my + mh - (int) Math.round(game.goldTop() * mh), gb = my + mh - (int) Math.round(ShapeGame.GOLD * mh);
        c.fill(mx, gt, mx + 6, gb, Draw.BRASS_LIGHT);
        int lv = my + mh - (int) Math.round(Math.min(1, meter(partial)) * mh);
        c.fill(mx - 2, lv, mx + 8, lv + 1, Draw.WHITE);
        c.text("guide.relicforge.ui.form", x + 10, y + 104, Draw.MUTED);
        Draw.bar(c, x + 50, y + 108, 80, 4, game.form(), Draw.GOOD);
        c.text("guide.relicforge.ui.swings", x + 140, y + 104, Draw.MUTED, game.swingsLeft());
    }
}
