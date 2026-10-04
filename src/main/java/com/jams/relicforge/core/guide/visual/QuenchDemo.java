package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;
import com.jams.relicforge.core.workshop.Medium;
import com.jams.relicforge.core.workshop.QuenchGame;

/**
 * The Quench Trough, played on the real game the way par plays it: dip, lift as the gap between
 * skin and core reaches the white line, dip again once it's back in the green. The billet goes in
 * and out of the water with it.
 */
public final class QuenchDemo extends Anim {
    private static final double GAP_SCALE = 0.4;
    private QuenchGame game;
    private int rest;
    private float depth, lastDepth;

    public QuenchDemo() {
        game = new QuenchGame(Medium.WATER, 0.95, 1.2);
    }

    @Override
    public void tick() {
        super.tick();
        lastDepth = depth;
        depth += ((game.dipped() ? 1 : 0) - depth) * 0.45f;
        if (game.done()) {
            if (++rest > 50) {
                game = new QuenchGame(Medium.WATER, 0.95, 1.2);
                rest = 0;
            }
            return;
        }
        if (ticks > 10) game.dip(game.dipped() ? game.gap() < game.line() * 0.97 : game.gap() < game.line() * QuenchGame.EASE);
        game.tick();
    }

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        float d = lastDepth + (depth - lastDepth) * partial;
        // The gap gauge.
        int bx = x + 12, by = y + 16, bw = w - 24, bh = 8;
        c.text("guide.relicforge.ui.gap", bx, by - 11, Draw.MUTED);
        c.fill(bx - 1, by - 1, bx + bw + 1, by + bh + 1, Draw.FRAME);
        int line = bx + (int) Math.min(bw, game.line() / GAP_SCALE * bw);
        int ease = bx + (int) Math.min(bw, game.line() * QuenchGame.EASE / GAP_SCALE * bw);
        c.fill(bx, by, ease, by + bh, 0xFF24452F);
        c.fill(ease, by, line, by + bh, 0xFF4A4424);
        c.fill(line, by, bx + bw, by + bh, 0xFF4A2224);
        c.fill(line, by - 3, line + 1, by + bh + 3, Draw.WHITE);
        double gap = Math.max(0, game.gap());
        boolean over = gap > game.line();
        int fill = bx + (int) Math.min(bw, gap / GAP_SCALE * bw);
        c.fill(bx, by + 2, fill, by + bh - 2, over ? Draw.BAD : gap > game.line() * QuenchGame.EASE ? Draw.WARN : Draw.GOOD);
        String state = game.done() ? "guide.relicforge.ui.quenched" : game.dipped() ? "guide.relicforge.ui.under" : "guide.relicforge.ui.lifted";
        int sw = c.width(state);
        c.text(state, bx + bw - sw, by - 11, game.dipped() ? Draw.ICE : Draw.EMBER);

        // The trough and the billet.
        int tx = x + 60, ty = y + 62, tw = 128, th = 40;
        c.fill(tx, ty, tx + tw, ty + th, 0xFF6B4A2B);
        c.fill(tx, ty, tx + tw, ty + 2, 0xFF8A6238);
        c.fill(tx + 5, ty + 5, tx + tw - 5, ty + th - 5, 0xFF2A5AA0);
        int billetY = (int) (y + 44 + d * 30), bxm = x + w / 2 - 2;
        double heat = Math.max(game.skin(), 0) * 0.5 + game.core() * 0.5;
        int col = Draw.heat(heat);
        if (d < 0.5 && heat > 0.4) c.fill(bxm - 26, billetY - 6, bxm + 26, billetY + 6, Draw.alpha(col, 0.3));
        c.fill(bxm - 22, billetY - 3, bxm + 22, billetY + 3, col);
        c.fill(bxm - 3, billetY - 5, bxm + 3, billetY - 3, 0xFF4A4A52);
        c.fill(bxm - 2, y + 30, bxm - 1, billetY - 5, 0xFF3A3A42);
        c.fill(bxm + 1, y + 30, bxm + 2, billetY - 5, 0xFF3A3A42);
        // The surface over a dipped billet, and steam.
        if (d > 0.4) {
            c.fill(tx + 5, ty + 5, tx + tw - 5, ty + th - 5, 0x702A5AA0);
            for (int i = 0; i < 5; i++) {
                float ph = (time(partial) * 0.8f + i * 7) % 20;
                int sx = bxm - 20 + i * 10;
                c.fill(sx - 2, (int) (ty - ph), sx + 3, (int) (ty - ph) + 4, Draw.alpha(0xFFD8DCE4, 0.6 * (1 - ph / 20)));
            }
        }
        c.fill(tx + 5, ty + 5, tx + tw - 5, ty + 6, 0x80FFFFFF);
        // Hold to dip.
        boolean down = game.dipped() && !game.done();
        Draw.mouse(c, x + 12, y + 70, down);
        c.text("guide.relicforge.ui.hold", x + 10, y + 90, down ? Draw.ICE : Draw.MUTED);
        // Hardness so far.
        int rx = tx + tw + 8;
        c.text("guide.relicforge.ui.hard", rx, y + 66, Draw.MUTED);
        Draw.bar(c, rx, y + 77, w - (rx - x) - 6, 4, game.hardness(), Draw.ICE);
        c.text("guide.relicforge.ui.strain", rx, y + 86, Draw.MUTED);
        Draw.bar(c, rx, y + 97, w - (rx - x) - 6, 4, game.brittleness() * 2, Draw.BAD);
    }
}
