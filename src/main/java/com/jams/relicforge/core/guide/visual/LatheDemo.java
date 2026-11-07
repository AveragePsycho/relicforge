package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;
import com.jams.relicforge.core.workshop.FittingSlot;
import com.jams.relicforge.core.workshop.LatheGame;

/**
 * rf754 (forging rework polish): the Lathe, played on the real game: a grip turned by sweeping the chisel along the
 * blank, each pass taking it a little closer to the ghost profile, never reaching so deep it catches.
 */
public final class LatheDemo extends Anim {
    private LatheGame game = new LatheGame(5, FittingSlot.GRIP, 4, 1.2);
    private int rest, col;

    @Override
    public void tick() {
        super.tick();
        if (game.done() || game.match() > 0.93) {
            if (++rest > 50) {
                game = new LatheGame(5, FittingSlot.GRIP, 4, 1.2);
                rest = 0;
                ticks = 0;
            }
            return;
        }
        col = (ticks / 2) % LatheGame.COLUMNS;
        double want = Math.max(game.target(col), game.radius(col) - 0.12);
        int aim = (int) Math.ceil(want * (LatheGame.AIM_STEPS - 1));
        game.tick(new LatheGame.Input(0, ticks > 8, col, aim));
    }

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        int lx = x + 22, lw = w - 44, cy = y + 56;
        double cw = lw / (double) LatheGame.COLUMNS, scale = 32;
        c.fill(lx - 12, cy - 16, lx - 3, cy + 16, 0xFF5A4028);
        c.fill(lx + lw + 3, cy - 8, lx + lw + 10, cy + 8, 0xFF5A4028);
        double t = time(partial) * 0.8;
        for (int i = 0; i < LatheGame.COLUMNS; i++) {
            int a = lx + (int) Math.round(i * cw), b = lx + (int) Math.round((i + 1) * cw);
            int r = (int) Math.round(game.radius(i) * scale), tg = (int) Math.round(game.target(i) * scale);
            c.fill(a, cy - r, b, cy + r, ((int) Math.floor(t + i * 0.3)) % 2 == 0 ? 0xFFB08850 : 0xFFA07840);
            c.fill(a, cy - tg, b, cy - tg + 1, 0xA0FFFFFF);
            c.fill(a, cy + tg, b, cy + tg + 1, 0xA0FFFFFF);
        }
        int hx = lx + (int) Math.round((col + 0.5) * cw);
        int reach = (int) Math.round(Math.max(game.target(col), game.radius(col)) * scale);
        c.fill(lx - 3, cy + 38, lx + lw + 3, cy + 41, 0xFF6A6E78);
        c.fill(hx - 1, cy + reach, hx + 2, cy + 38, 0xFFD0D4DC);
        if (!game.done() && ticks % 3 == 0) Draw.sparkle(c, hx, cy + reach, 3, 0xFFD8B880);
        c.text("guide.relicforge.ui.profile", x + 10, y + 6, Draw.MUTED);
        Draw.bar(c, x + 10, y + 17, 80, 4, game.match(), Draw.GOOD);
    }
}
