package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;
import com.jams.relicforge.core.workshop.StitchGame;

/**
 * rf754 (forging rework polish): the Stitching Frame, played on the real game: the needle driven on the frame's tick,
 * the thread drawn snug and let go, hole by hole along the seam.
 */
public final class StitchDemo extends Anim {
    private StitchGame game = new StitchGame(1, 1.2);
    private int rest, pullFrom = -1;
    private static final int HELD = (int) Math.round(StitchGame.TAUT * StitchGame.PULL);

    @Override
    public void tick() {
        super.tick();
        if (game.done()) {
            if (++rest > 50) {
                game = new StitchGame(1, 1.2);
                rest = 0;
                ticks = 0;
            }
            return;
        }
        if (!game.driven() && ticks % StitchGame.BEAT == 0 && ticks > 0) {
            game.drive(ticks);
            pullFrom = ticks + 2;
        } else if (game.driven() && pullFrom >= 0 && ticks - pullFrom >= HELD) {
            game.pull(ticks - pullFrom);
            pullFrom = -1;
        }
    }

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        int fx = x + 16, fy = y + 22, fw = w - 32, fh = 80;
        c.fill(fx - 5, fy - 5, fx + fw + 5, fy + fh + 5, 0xFF5A4028);
        c.fill(fx, fy, fx + fw, fy + fh, 0xFF8A5A34);
        int sy = fy + fh / 2;
        double gap = fw / (double) (StitchGame.HOLES + 1);
        for (int i = 0; i < StitchGame.HOLES; i++) {
            int hx = fx + (int) Math.round((i + 1) * gap);
            c.fill(hx - 1, sy - 1, hx + 2, sy + 2, 0xFF2A1A10);
            if (i < game.hole()) Draw.line(c, hx, sy, fx + (int) Math.round((i + 2) * gap), sy, 0xFFE8E0C8, 1);
        }
        if (!game.done()) {
            int hx = fx + (int) Math.round((game.hole() + 1) * gap);
            c.fill(hx, sy - 18, hx + 1, sy - (game.driven() ? 0 : 5), 0xFFD0D4DC);
            if (pullFrom >= 0 && ticks >= pullFrom) {
                double t = Math.min(1.2, (ticks - pullFrom + partial) / StitchGame.PULL);
                Draw.line(c, hx, sy, hx + 24, sy - 30 * t, 0xFFE8E0C8, 1);
            }
        }
        c.fill(x + w - 18, y + 6, x + w - 10, y + 14, game.onBeat(ticks) ? Draw.BRASS_LIGHT : 0xFF6A5030);
        Draw.key(c, "guide.relicforge.ui.space", x + 10, y + 4, game.driven() && pullFrom == ticks - 2);
    }
}
