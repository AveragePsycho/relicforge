package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;
import com.jams.relicforge.core.workshop.BalanceGame;

/**
 * rf754 (forging rework polish): the Balance Beam, played on the real game: the heavy side filed down in strokes until
 * the head hangs level, then one dressing sweep that bears down only on the casting flash.
 */
public final class BalanceDemo extends Anim {
    private BalanceGame game = new BalanceGame(3, 1.2);
    private double tilt = game.imbalance();
    private int rest, sweep = -1, filing;
    private final StringBuilder presses = new StringBuilder();

    @Override
    public void tick() {
        super.tick();
        tilt += (game.imbalance() - tilt) * 0.15;
        if (game.dressed()) {
            if (++rest > 50) {
                game = new BalanceGame(3, 1.2);
                tilt = game.imbalance();
                rest = 0;
                sweep = -1;
                presses.setLength(0);
                ticks = 0;
            }
            return;
        }
        if (sweep >= 0) {
            int cell = sweep * BalanceGame.CELLS / BalanceGame.DRESS_TICKS;
            presses.append(game.flash(cell) ? '1' : '0');
            if (++sweep >= BalanceGame.DRESS_TICKS) game.dress(presses.toString());
            return;
        }
        if (ticks % 30 != 0 || ticks == 0) return;
        double imb = game.imbalance();
        if (Math.abs(imb) < 0.02) {
            sweep = 0;
            return;
        }
        int held = (int) Math.min(BalanceGame.MAX_FILE, Math.max(1, Math.round(Math.abs(imb) / BalanceGame.FILE_RATE * 0.6)));
        game.file(imb > 0 ? 1 : -1, held);
        filing = imb > 0 ? 1 : -1;
    }

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        int cx = x + w / 2, by = y + 40;
        c.fill(cx - 2, by, cx + 2, y + h - 10, 0xFF5A4028);
        c.fill(cx - 24, y + h - 12, cx + 24, y + h - 8, 0xFF4A3420);
        if (sweep < 0) {
            double a = Math.max(-0.5, Math.min(0.5, tilt * 0.6));
            int half = 70;
            for (int k = -half; k <= half; k += 2) {
                int hx = cx + (int) Math.round(k * Math.cos(a)), hy = by + (int) Math.round(k * Math.sin(a));
                boolean head = Math.abs(k) > half - 22;
                c.fill(hx - 1, hy - (head ? 6 : 2), hx + 2, hy + (head ? 6 : 2), head ? 0xFF8C9098 : 0xFF6A4A2E);
            }
            c.fill(cx - 3, by - 3, cx + 3, by + 3, Draw.BRASS);
            c.fill(cx - half - 10, by, cx - half - 5, by + 1, Draw.MUTED);
            c.fill(cx + half + 5, by, cx + half + 10, by + 1, Draw.MUTED);
            if (ticks % 30 < 14 && filing != 0) {
                // The file laid on the heavy head and scrubbed back and forth, the hand on it.
                int fx = cx + filing * (half - 10) + (int) Math.round(Math.sin((ticks % 30 + partial) * 1.4) * 7);
                int fy = by + (int) Math.round(filing * (half - 10) * Math.sin(a)) - 9;
                c.fill(fx - 9, fy, fx + 9, fy + 2, 0xFFD0D4DC);
                c.fill(fx + 9, fy - 1, fx + 14, fy + 3, 0xFF6A4A2E);
                Draw.cursor(c, fx + 10, fy + 2, true);
            }
        } else {
            int x0 = x + 14, ww = w - 28, y0 = y + 70;
            double cw = ww / (double) BalanceGame.CELLS;
            for (int k = 0; k < BalanceGame.CELLS; k++) {
                int a = x0 + (int) Math.round(k * cw), b = x0 + (int) Math.round((k + 1) * cw);
                c.fill(a, y0, b, y0 + 14, 0xFF8C9098);
                boolean cut = k * BalanceGame.DRESS_TICKS / BalanceGame.CELLS < presses.length();
                if (game.flash(k) && !cut) c.fill(a, y0 - 4, b, y0, 0xFFB8BCC4);
            }
            int fx = x0 + (int) Math.round(Math.min(sweep, BalanceGame.DRESS_TICKS) / (double) BalanceGame.DRESS_TICKS * ww);
            boolean bear = presses.length() > 0 && presses.charAt(presses.length() - 1) == '1';
            c.fill(fx - 1, y0 - 16, fx + 2, y0 - (bear ? 1 : 6), bear ? Draw.WHITE : Draw.MUTED);
            Draw.cursor(c, fx + 3, y0 - 20, bear);
        }
        c.text("guide.relicforge.ui.hang", x + 10, y + 6, Draw.MUTED);
        Draw.bar(c, x + 10, y + 17, 80, 4, game.balance(), Draw.GOOD);
    }
}
