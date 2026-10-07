package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.alchemy.SteepGame;
import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;
import com.jams.relicforge.core.guide.Icon;

import java.util.List;

/**
 * The Crucible's game, played on the real {@link SteepGame} (rf114): the colour wheel turns, each reagent waits at
 * its bloom, and the ghost drops it in as the pointer passes. Between drops the foam climbs; the ghost stirs it down
 * when it gets high.
 */
public final class SteepDemo extends Anim {
    private static final List<Double> BLOOMS = List.of(0.15, 0.48, 0.8);
    private static final List<Icon> REAGENTS = List.of(Icon.of("minecraft:lapis_lazuli"), Icon.of("minecraft:sugar"), Icon.of("facsimile_bile"));
    private SteepGame game;
    private int rest, dropped = -20, run;
    private boolean stirring;
    private double rod;

    public SteepDemo() {
        game = fresh();
    }

    private SteepGame fresh() {
        return new SteepGame(BLOOMS, 0.4, 1, 1.2, 0x57EE9L + run);
    }

    @Override
    public void tick() {
        super.tick();
        if (game.done()) {
            if (++rest > 50) {
                run++;
                game = fresh();
                rest = 0;
            }
            return;
        }
        stirring = game.foam() > 0.55 || stirring && game.foam() > 0.2;
        if (stirring) {
            rod += 0.35;
            game.stir(0.35);
        }
        if (SteepGame.distance(game.hue(), BLOOMS.get(game.index())) < game.tolerance * 0.4 && ticks - dropped > 10) {
            game.drop();
            dropped = ticks;
        }
        game.tick();
    }

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        int cx = x + 58, cy = y + 52;
        // The wheel: a ring of hues, the pointer at the brew's colour now, a mark at each waiting bloom.
        for (int s = 0; s < 72; s++) {
            double a = s / 72.0 * Math.PI * 2 - Math.PI / 2;
            Draw.disc(c, cx + Math.cos(a) * 42, cy + Math.sin(a) * 42, 3.2, AlchemyArt.hue(s / 72.0));
        }
        for (int k = game.index(); k < BLOOMS.size(); k++) {
            double a = BLOOMS.get(k) * Math.PI * 2 - Math.PI / 2;
            int bx = cx + (int) Math.round(Math.cos(a) * 30), by = cy + (int) Math.round(Math.sin(a) * 30);
            c.icon(REAGENTS.get(k), bx - 6, by - 6, 0.75f);
            if (k == game.index()) Draw.ring(c, bx, by, 9, Draw.WHITE, 1);
        }
        double a = game.hue() * Math.PI * 2 - Math.PI / 2;
        Draw.line(c, cx, cy, cx + Math.cos(a) * 46, cy + Math.sin(a) * 46, Draw.WHITE, 2);
        Draw.disc(c, cx, cy, 6, AlchemyArt.hue(game.hue()));
        // The pot: the brew's colour, the foam on it, the rod when stirring.
        int px = x + 150, py = y + 76;
        c.fill(px - 30, py - 26, px + 30, py + 22, 0xFF4A3A2E);
        c.fill(px - 26, py - 24, px + 26, py + 18, 0xFF2A201A);
        int liquid = game.index() == 0 ? 0xFF6A8FB8 : Draw.lerp(0xFF6A8FB8, AlchemyArt.hue(BLOOMS.get(game.index() - 1)), 0.7);
        c.fill(px - 25, py - 14, px + 25, py + 17, liquid);
        int foamH = (int) Math.round(game.foam() * 22);
        for (int f = 0; f < 9; f++) {
            int fx = px - 24 + f * 6;
            Draw.disc(c, fx + 2, py - 14 - foamH / 2.0 + (f % 2), Math.max(1, foamH / 3.0 + 1.5), 0xFFF0EEE6);
        }
        if (stirring && !game.done()) {
            int rx = px + (int) Math.round(Math.cos(rod) * 14);
            Draw.line(c, rx, py - 4, rx + 8, py - 40, 0xFF9A7A50, 2);
            Draw.cursor(c, rx + 8, py - 40, true);
        }
        if (ticks - dropped < 8 && game.index() > 0) {
            float k = (ticks - dropped + partial) / 8f;
            c.icon(REAGENTS.get(game.index() - 1), px - 6, py - 50 + (int) (k * 34), 0.75f);
        }
        // Foam gauge and the drop key.
        Draw.box(c, x + 196, y + 10, 8, 80, Draw.DEEP, Draw.FRAME);
        int fh = (int) Math.round(Math.min(1, game.foam()) * 80);
        c.fill(x + 196, y + 90 - fh, x + 204, y + 90, game.foam() > 0.75 ? Draw.BAD : 0xFFF0EEE6);
        c.scaled("guide.relicforge.ui.alchemy.foam", x + 190, y + 93, 0.5f, Draw.MUTED);
        Draw.key(c, "guide.relicforge.ui.alchemy.drop", x + 4, y + 106, ticks - dropped < 6);
        if (game.done()) Draw.pill(c, "guide.relicforge.ui.alchemy.potency", x + 150, y + 4, Draw.GOOD, Math.round(game.score() * 100) + "%");
        else if (stirring) Draw.pill(c, "guide.relicforge.ui.alchemy.stir", x + 150, y + 4, Draw.WARN);
    }
}
