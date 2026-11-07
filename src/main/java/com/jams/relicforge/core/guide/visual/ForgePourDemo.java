package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.artifact.ArtifactKind;
import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;
import com.jams.relicforge.core.workshop.CastGame;

/**
 * rf754 (forging rework polish): the Casting Forge's pour, played on the real game: the kiln tips as far as the mold
 * wants, the stream runs into the mold and the metal rises in it, bright while the pour stays steady.
 */
public final class ForgePourDemo extends Anim {
    private CastGame game = new CastGame(ArtifactKind.BLADE, 1.2);
    private double tilt;
    private int rest;

    @Override
    public void tick() {
        super.tick();
        if (game.done()) {
            tilt *= 0.8;
            if (++rest > 50) {
                game = new CastGame(ArtifactKind.BLADE, 1.2);
                rest = 0;
            }
            return;
        }
        double want = ticks < 15 ? 0 : Math.pow(game.ideal() / CastGame.MAX_FLOW, 1 / 1.5);
        tilt += (want - tilt) * 0.35;
        game.tick(tilt);
    }

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        // The kiln on the left, tipping toward the mold.
        int kx = x + 30, ky = y + 30;
        double a = tilt * 0.9;
        for (int i = 0; i < 26; i++) {
            int dy = (int) Math.round(i * Math.sin(a) * 0.6);
            c.fill(kx + i, ky + dy, kx + i + 1, ky + dy + 34, i < 3 || i > 22 ? 0xFF6A5E54 : 0xFF8A7A6A);
        }
        c.fill(kx + 3, ky + 4, kx + 23, ky + 14, Draw.heat(0.95));
        // The stream.
        int mx = x + 120, my = y + 58, mw = 96, mh = 40;
        if (game.flow() > 0 && !game.done()) {
            int sw = Math.max(1, (int) Math.round(game.flow() / CastGame.MAX_FLOW * 4));
            int sx = kx + 26;
            c.fill(sx, ky + 12, sx + sw, my + 4, Draw.heat(0.9));
            c.fill(sx, my + 2, mx + 6, my + 4 + sw, Draw.heat(0.85));
        }
        // The mold: a blade's channel filling from the gate.
        Draw.box(c, mx - 4, my - 4, mw + 8, mh + 8, 0xFF5A4630, Draw.FRAME);
        c.fill(mx, my + mh / 2 - 6, mx + mw, my + mh / 2 + 6, 0xFF2A2018);
        int filled = (int) Math.round(game.fill() * mw);
        c.fill(mx, my + mh / 2 - 6, mx + filled, my + mh / 2 + 6, Draw.heat(0.4 + 0.6 * game.front()));
        // How it's going.
        c.text("guide.relicforge.ui.pour", x + 10, y + 8, Draw.MUTED);
        Draw.bar(c, x + 10, y + 19, 90, 4, game.integrity(), Draw.GOOD);
        if (game.shuts() > 0) c.text("guide.relicforge.ui.cold_shut", x + 130, y + 8, Draw.BAD);
        Draw.mouse(c, x + 12, y + 80, game.flow() > 0 && !game.done());
        c.text("guide.relicforge.ui.hold", x + 10, y + 100, Draw.MUTED);
    }
}
