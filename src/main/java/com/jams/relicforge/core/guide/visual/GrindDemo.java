package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;
import com.jams.relicforge.core.workshop.GrindGame;

/**
 * rf754 (forging rework polish): the Grindstone Mill, played on the real game: the blade held at the bevel's angle and
 * drawn steadily along the wheel, so the edge brightens end to end without lingering long enough to blue.
 */
public final class GrindDemo extends Anim {
    private GrindGame game = new GrindGame(7, 4, 1.2);
    private int rest, x;

    @Override
    public void tick() {
        super.tick();
        if (game.done() || game.mean() > 0.9) {
            if (++rest > 50) {
                game = new GrindGame(7, 4, 1.2);
                rest = 0;
                ticks = 0;
            }
            return;
        }
        int period = 2 * (GrindGame.X_STEPS - 1);
        int p = (ticks / 2) % period;
        x = p < GrindGame.X_STEPS ? p : period - p;
        int angle = (int) Math.round(game.bevel * (GrindGame.ANGLE_STEPS - 1));
        game.tick(new GrindGame.Input(0, false, ticks > 10, x, angle));
    }

    @Override
    public void draw(Canvas c, int x0, int y, int w, int h, float partial) {
        int ex = x0 + 26, ew = w - 52, ey = y + 92;
        double sw = ew / (double) GrindGame.SEGMENTS;
        int wx = ex + (int) Math.round((x + 0.5) * ew / GrindGame.X_STEPS), wy = y + 56, wr = 22;
        Draw.disc(c, wx, wy, wr, 0xFF8C887E);
        Draw.ring(c, wx, wy, wr, 0xFF6E6A62, 3);
        double turn = time(partial) * 0.6;
        for (int k = 0; k < 6; k++) {
            double a = turn + k * Math.PI / 3;
            Draw.line(c, wx, wy, wx + Math.cos(a) * (wr - 4), wy + Math.sin(a) * (wr - 4), 0xFF5A564E, 1);
        }
        for (int i = 0; i < GrindGame.SEGMENTS; i++) {
            int a = ex + (int) Math.round(i * sw), b = ex + (int) Math.round((i + 1) * sw);
            int steel = Draw.lerp(0xFF3C3E44, 0xFFF2F4F8, game.keen(i));
            if (game.blued(i)) steel = Draw.lerp(steel, 0xFF3A5EC8, 0.7);
            else if (game.heat(i) > 0.4) steel = Draw.lerp(steel, 0xFFE0C068, Math.min(1, (game.heat(i) - 0.4) / 0.6));
            c.fill(a, ey, b, ey + 10, steel);
            c.fill(a, ey + 10, b, ey + 16, 0xFF55575E);
        }
        if (!game.done() && ticks > 10) {
            for (int k = 0; k < 8; k++) {
                double a = Math.PI * (0.1 + 0.05 * ((ticks + k * 7) % 8)), len = 8 + (ticks * 3 + k * 5) % 16;
                Draw.line(c, wx + 2, wy + wr, wx + 2 + Math.cos(a) * len, wy + wr + Math.sin(a) * len * 0.5, 0xFFFFE08A, 1);
            }
        }
        c.text("guide.relicforge.ui.edge", x0 + 10, y + 6, Draw.MUTED);
        Draw.bar(c, x0 + 10, y + 17, 80, 4, game.score(), Draw.GOOD);
        Draw.mouse(c, x0 + w - 26, y + 8, true);
    }
}
