package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.artifact.ArtifactKind;
import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;
import com.jams.relicforge.core.workshop.CastGame;

/**
 * The Casting Table's pour, played on the real game by a steady hand: the crucible is carried along the bench until
 * its lip stands over the mold's cup, then tipped as far as the mold wants. The stream arcs into the cup and the metal
 * rises in the flask, bright while the pour stays steady. The pointer rides the shank: across to carry, down to tip.
 */
public final class ForgePourDemo extends Anim {
    private static final double START = 0.75;
    private CastGame game = new CastGame(ArtifactKind.BLADE, 1.2);
    private double tilt, hand = START;
    private int rest;

    @Override
    public void tick() {
        super.tick();
        if (game.done()) {
            tilt *= 0.8;
            hand += (START - hand) * 0.08;
            if (++rest > 60) {
                game = new CastGame(ArtifactKind.BLADE, 1.2);
                rest = 0;
                ticks = 0;
            }
            return;
        }
        // Carried over first, then tipped.
        boolean over = Math.abs(game.x() - game.steady(tilt)) < 0.03;
        double want = ticks < 12 || tilt == 0 && !over ? 0 : game.tiltFor(game.ideal());
        tilt += (want - tilt) * 0.35;
        if (ticks >= 12) hand += (game.steady(tilt) - hand) * 0.3;
        game.tick(tilt, hand);
    }

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        int tx = x + 16, tw = w - 32, bench = y + h - 12;
        // The bench, and the flask standing on it with its cup on top.
        c.fill(tx - 6, bench, tx + tw + 6, bench + 4, 0xFF5A4028);
        int cup = tx + (int) Math.round(CastGame.CUP * tw), half = Math.max(4, (int) Math.round(game.cupHalf() * tw));
        int fw = 84, fh = 30, fx = cup - fw / 2, fy = bench - fh;
        Draw.box(c, fx, fy, fw, fh, 0xFF5A4630, Draw.FRAME);
        c.fill(fx + 6, fy + fh / 2 - 4, fx + fw - 6, fy + fh / 2 + 4, 0xFF2A2018);
        // The cup: a funnel whose mouth is as wide as the game's cup.
        for (int i = 0; i < 6; i++) {
            int in = half - i;
            c.fill(cup - in - 2, fy - 6 + i, cup + in + 2, fy - 5 + i, 0xFF6A5E54);
            c.fill(cup - in, fy - 6 + i, cup + in, fy - 5 + i, 0xFF2A2018);
        }
        // The metal: down the sprue, then along the blade's channel both ways.
        int run = (int) Math.round(game.fill() * (fw - 12) / 2.0);
        int hot = Draw.heat(0.4 + 0.6 * game.front());
        if (game.fill() > 0) {
            c.fill(cup - 2, fy - 2, cup + 2, fy + fh / 2 + 4, hot);
            c.fill(cup - run, fy + fh / 2 - 4, cup + run, fy + fh / 2 + 4, hot);
        }
        // The crucible on its shank, leaning as it's tipped.
        int px = tx + (int) Math.round(game.x() * tw), py = y + 34;
        double a = game.tilt() * 0.95;
        int lipX = tx + (int) Math.round((game.x() + CastGame.LIP * game.tilt()) * tw), lipY = py + (int) Math.round(Math.sin(a) * 12);
        c.fill(tx - 4, py + 4, px - 9, py + 6, 0xFF4A4A52);
        for (int i = -9; i <= 9; i++) {
            int dy = (int) Math.round(i * Math.sin(a) * 0.7);
            boolean wall = Math.abs(i) > 6;
            c.fill(px + i, py - 8 + dy, px + i + 1, py + 8 + dy, wall ? 0xFF6A5E54 : 0xFF8A7A6A);
            if (!wall && game.metal() > 0.02) c.fill(px + i, py - 6 + dy, px + i + 1, py - 2 + dy, Draw.heat(0.95));
        }
        // The stream: an arc from the lip to where it lands.
        boolean in = Math.abs(game.landing() - CastGame.CUP) <= game.cupHalf();
        if (game.flow() > 0 && !game.done()) {
            int sw = Math.max(1, (int) Math.round(game.flow() / CastGame.MAX_FLOW * 3));
            int land = tx + (int) Math.round(game.landing() * tw), bottom = in ? fy - 2 : fy;
            for (int sy = lipY; sy < bottom; sy++) {
                double f = (sy - lipY) / (double) Math.max(1, bottom - lipY);
                int sx = lipX + (int) Math.round((land - lipX) * Math.sqrt(f));
                c.fill(sx, sy, sx + sw, sy + 1, Draw.heat(0.9));
            }
            if (!in) Draw.sparkle(c, land, fy - 1, 3, Draw.EMBER);
        }
        // The hand on the shank: across carries, down tips.
        Draw.cursor(c, px - 20, py + 5 + (int) Math.round(game.tilt() * 16), !game.done());
        // How it's going.
        c.text("guide.relicforge.ui.pour", x + 10, y + 6, Draw.MUTED);
        Draw.bar(c, x + 10, y + 17, 90, 4, game.integrity(), Draw.GOOD);
        if (game.shuts() > 0) c.text("guide.relicforge.ui.cold_shut", x + 130, y + 6, Draw.BAD);
    }
}
