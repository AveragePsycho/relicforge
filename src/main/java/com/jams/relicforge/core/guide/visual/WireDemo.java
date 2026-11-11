package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;
import com.jams.relicforge.core.workshop.WireGame;

/**
 * The Wire Bench, played on the real game: the hand circles the drum's crank to raise the tension, holds the wire in
 * the sweet band just short of the snap line, and eases off as the wire darkens ahead of a flaw. Every third run the
 * hand gets greedy and the wire snaps, so the page shows what that costs.
 */
public final class WireDemo extends Anim {
    private WireGame game;
    private int run, rest, snapped, snaps;
    private boolean pulling;
    private double crank;

    public WireDemo() {
        restart();
    }

    private void restart() {
        game = new WireGame(0x51E + run * 7919L, 1, 1.2);
        rest = 0;
        snaps = 0;
    }

    @Override
    public void tick() {
        super.tick();
        if (snapped > 0) snapped--;
        if (game.done()) {
            pulling = false;
            if (++rest > 50) {
                run++;
                restart();
            }
            return;
        }
        boolean greedy = run % 3 == 2 && game.die() == 1 && game.drawn() > 0.4 && game.snaps() == 0;
        double top = greedy ? 2 : game.flawNear() > 0.2 ? 0.56 : 0.8;
        pulling = ticks > 10 && game.tension() < top;
        game.tick(pulling ? WireGame.STEADY : 0, false);
        if (pulling) crank += 0.4;
        if (game.snaps() > snaps) {
            snaps = game.snaps();
            snapped = 12;
        }
    }

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        // The tension: slack, the bite, the sweet band and the snap line.
        int gx = x + 10, gy = y + 17, gw = 110, gh = 6;
        c.text("guide.relicforge.ui.wire.tension", gx, y + 6, Draw.MUTED);
        c.fill(gx - 1, gy - 1, gx + gw + 1, gy + gh + 1, Draw.FRAME);
        c.fill(gx, gy, gx + gw, gy + gh, 0xFF2A2018);
        int lo = gx + (int) (WireGame.SWEET_LO * gw), hi = gx + (int) (WireGame.SWEET_HI * gw);
        c.fill(lo, gy, hi, gy + gh, 0xFF24452F);
        c.fill(hi, gy, gx + gw, gy + gh, 0xFF4A2224);
        double t = Math.min(1, game.tension());
        boolean sweet = t >= WireGame.SWEET_LO && t <= WireGame.SWEET_HI;
        c.fill(gx, gy + 2, gx + (int) (t * gw), gy + gh - 2, snapped > 0 ? Draw.BAD : sweet ? Draw.GOOD : t > WireGame.SWEET_HI ? Draw.WARN : Draw.MUTED);
        c.fill(gx + gw - 1, gy - 3, gx + gw, gy + gh + 3, Draw.BAD);
        // The dies done.
        for (int i = 0; i < game.dies; i++) {
            int dx = x + w - 14 - (game.dies - 1 - i) * 10;
            c.fill(dx, y + 8, dx + 7, y + 15, i < game.die() ? Draw.BRASS_LIGHT : 0xFF6A5030);
            c.fill(dx + 2 + i / 2, y + 10 + i / 2, dx + 5 - i / 2, y + 13 - i / 2, 0xFF2A1A10);
        }
        // The bench: the rod's coil, the die plate, the drum.
        int by = y + h - 14, wy = y + 66;
        c.fill(x + 10, by, x + w - 10, by + 4, 0xFF5A4028);
        int coil = x + 34, plate = x + 104, drum = x + w - 58;
        Draw.ring(c, coil, wy + 8, 12, 0xFF8C9098, 3);
        c.fill(coil - 2, wy + 20, coil + 2, by, 0xFF5A4028);
        c.fill(plate - 4, wy - 22, plate + 4, by, 0xFF4A4A52);
        c.fill(plate - 2, wy - 20, plate + 2, by - 2, 0xFF6A6A74);
        c.fill(plate - 1, wy - 1, plate + 1, wy + 2, 0xFF1A1420);
        // The wire: thick going in, fine coming out, taut as the tension climbs, dark ahead of a flaw.
        int wire = snapped > 0 ? Draw.BAD : Draw.lerp(0xFFD8B070, 0xFF4A3A2A, game.flawNear());
        c.fill(coil, wy - 4, plate - 4, wy - 1, wire);
        if (snapped > 0) {
            c.fill(plate + 4, wy - 3, plate + 22, wy - 2, wire);
            Draw.line(c, drum - 16, wy - 2, drum - 34, wy + 14, wire, 1);
        } else {
            int sag = (int) Math.round((1 - t) * 6);
            Draw.line(c, plate + 4, wy - 3, (plate + drum) / 2, wy - 3 + sag, wire, 1);
            Draw.line(c, (plate + drum) / 2, wy - 3 + sag, drum - 14, wy - 3, wire, 1);
        }
        // The drum, wound as far as the draw has come, and its crank with the hand on it.
        c.fill(drum - 3, wy + 14, drum + 3, by, 0xFF5A4028);
        Draw.ring(c, drum, wy, 16, 0xFF6B4A2B, 3);
        Draw.ring(c, drum, wy, 6 + 7 * game.progress(), 0xFFD8B070, 2);
        c.fill(drum - 2, wy - 2, drum + 2, wy + 2, Draw.BRASS);
        double a = crank + (pulling ? partial * 0.4 : 0);
        int hx = drum + (int) Math.round(Math.cos(a) * 22), hy = wy + (int) Math.round(Math.sin(a) * 22);
        Draw.line(c, drum, wy, hx, hy, 0xFF8C9098, 2);
        c.fill(hx - 2, hy - 2, hx + 3, hy + 3, Draw.BRASS_LIGHT);
        Draw.cursor(c, hx + 1, hy + 1, pulling);
        if (game.done()) Draw.pill(c, "guide.relicforge.ui.wire.even", x + 70, y + h - 34, game.snaps() == 0 ? Draw.GOOD : Draw.WARN, Math.round(game.score() * 100) + "%");
    }
}
