package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;
import com.jams.relicforge.core.workshop.PlanishGame;

/**
 * rf754 (forging rework polish): the Armourer's Stand, played on the real game: a tap on each dent on the metronome's
 * tick (one early tap, off the tick, leaves a new dent), then three strikes on each rivet.
 */
public final class PlanishDemo extends Anim {
    private PlanishGame game = new PlanishGame(11, 0.6, 1.2);
    private int rest, flashAt = -10, flashTarget = -1;

    @Override
    public void tick() {
        super.tick();
        if (game.done()) {
            if (++rest > 50) {
                game = new PlanishGame(11, 0.6, 1.2);
                rest = 0;
                ticks = 0;
            }
            return;
        }
        boolean beat = ticks % PlanishGame.BEAT == 0 && ticks > 0;
        boolean early = ticks == PlanishGame.BEAT * 2 + 7; // the one miss, to show what it costs
        if (!beat && !early) return;
        int target = -1;
        for (int i = 0; i < game.dents().size(); i++) {
            if (!game.dents().get(i).flat()) {
                target = i;
                break;
            }
        }
        if (target < 0) {
            for (int r = 0; r < PlanishGame.RIVETS; r++) {
                if (game.strikes(r) < PlanishGame.STRIKES) {
                    target = PlanishGame.RIVET + r;
                    break;
                }
            }
        }
        if (target < 0) return;
        game.tap(ticks, target);
        flashAt = ticks;
        flashTarget = target;
    }

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        int px = x + 40, py = y + 10, pw = w - 90, ph = 96;
        c.fill(px + pw / 2 - 3, py + ph, px + pw / 2 + 3, y + h - 4, 0xFF5A4028);
        c.fill(px - 2, py - 2, px + pw + 2, py + ph + 2, 0xFF3E4048);
        c.fill(px, py, px + pw, py + ph, 0xFF9AA0AA);
        for (int i = 0; i < game.dents().size(); i++) {
            PlanishGame.Dent d = game.dents().get(i);
            int dx = px + (int) Math.round(d.x * pw), dy = py + (int) Math.round(d.y * ph);
            if (d.flat()) continue;
            c.fill(dx - 3, dy - 2, dx + 3, dy + 3, 0xFF5C626C);
            c.fill(dx - 3, dy - 3, dx + 3, dy - 2, 0xFFE6EAF0);
        }
        for (int r = 0; r < PlanishGame.RIVETS; r++) {
            int rx = px + (r % 2 == 0 ? 8 : pw - 8), ry = py + (r < 2 ? 8 : ph - 8), s = 4 - game.strikes(r);
            c.fill(rx - s, ry - s, rx + s + 1, ry + s + 1, 0xFF6A6E78);
        }
        if (ticks - flashAt < 5 && flashTarget >= 0) {
            int fx, fy;
            if (flashTarget >= PlanishGame.RIVET) {
                int r = flashTarget - PlanishGame.RIVET;
                fx = px + (r % 2 == 0 ? 8 : pw - 8);
                fy = py + (r < 2 ? 8 : ph - 8);
            } else {
                PlanishGame.Dent d = game.dents().get(Math.min(flashTarget, game.dents().size() - 1));
                fx = px + (int) Math.round(d.x * pw);
                fy = py + (int) Math.round(d.y * ph);
            }
            Draw.ring(c, fx, fy, 5 + ticks - flashAt, game.onBeat(flashAt) ? Draw.WARN : Draw.BAD, 1);
        }
        // The metronome.
        double sw = Math.sin(time(partial) / PlanishGame.BEAT * Math.PI);
        int mx = x + w - 26, my = y + 14;
        Draw.line(c, mx, my, mx + sw * 9, my + 36, Draw.BRASS, 1);
        c.fill((int) (mx + sw * 9) - 3, my + 34, (int) (mx + sw * 9) + 3, my + 40, game.onBeat(ticks) ? Draw.BRASS_LIGHT : 0xFF6A5030);
        Draw.cursor(c, x + 12, y + 50, ticks - flashAt < 3);
    }
}
