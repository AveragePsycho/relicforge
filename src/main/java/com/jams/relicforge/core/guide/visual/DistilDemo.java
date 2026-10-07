package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.alchemy.DistilGame;
import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;

/**
 * The Alembic's game, played on the real {@link DistilGame} (rf114): the ghost sets the flame, lets the cloudy heads
 * run into the waste jar, swaps to the flask as the drip runs clear, and swaps again as it turns brown. For a moment
 * it turns the flame too high and the still bumps.
 */
public final class DistilDemo extends Anim {
    private DistilGame game;
    private int rest, run, swapped = -20;

    public DistilDemo() {
        game = fresh();
    }

    private DistilGame fresh() {
        return new DistilGame(0.3, 1.2, 0xD157L + run);
    }

    @Override
    public void tick() {
        super.tick();
        for (int step = 0; step < 2; step++) { // the guide runs it at double speed
            if (game.done()) {
                if (++rest > 60) {
                    run++;
                    game = fresh();
                    rest = 0;
                }
                return;
            }
            double v = game.volume();
            boolean showOff = v > game.heads + 0.12 && v < game.heads + 0.2;
            game.flame(showOff ? 1 : 0.75);
            if (game.receiver() == 0 && v >= game.heads + game.tolerance * 0.5 || game.receiver() == 1 && v >= game.tails - game.tolerance * 0.5) {
                game.swap();
                swapped = ticks;
            }
            game.tick();
        }
    }

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        // The run so far: heads, heart, tails, and where it's got to.
        int bx = x + 8, bw = 232, by = y + 4;
        c.fill(bx, by, bx + (int) (game.heads * bw), by + 6, 0xFFB8B8C8);
        c.fill(bx + (int) (game.heads * bw), by, bx + (int) (game.tails * bw), by + 6, 0xFF6BE08A);
        c.fill(bx + (int) (game.tails * bw), by, bx + bw, by + 6, 0xFF9A6A3A);
        int vx = bx + (int) Math.round(Math.min(1, game.volume()) * bw);
        c.fill(vx - 1, by - 2, vx + 1, by + 8, Draw.WHITE);
        c.scaled("guide.relicforge.ui.alchemy.heads", bx, by + 8, 0.5f, Draw.MUTED);
        c.scaled("guide.relicforge.ui.alchemy.heart", bx + (int) ((game.heads + game.tails) / 2 * bw) - 8, by + 8, 0.5f, Draw.GOOD);
        c.scaled("guide.relicforge.ui.alchemy.tails", bx + bw - 16, by + 8, 0.5f, Draw.MUTED);
        // The still over its flame.
        int sx = x + 50, sy = y + 72;
        boolean bump = game.bumping();
        int shake = bump ? (ticks % 2 == 0 ? 1 : -1) : 0;
        Draw.disc(c, sx + shake, sy, 20, 0xFFB87333);
        Draw.disc(c, sx + shake, sy, 17, 0xFF5A3A6A);
        c.fill(sx - 4 + shake, sy - 30, sx + 4 + shake, sy - 16, 0xFFB87333);
        int dx = x + 112 + Math.min(2, game.receiver()) * 44, dy = sy - 32;
        Draw.line(c, sx + shake, sy - 28, dx, sy - 34, 0xFFB87333, 3);
        int fh = (int) Math.round(game.flame() * 14);
        for (int f = -2; f <= 2; f++) {
            int fl = Math.max(2, fh - Math.abs(f) * 3 + (ticks + f) % 3);
            c.fill(sx + f * 4 - 1, sy + 26 - fl, sx + f * 4 + 2, sy + 26, f == 0 ? 0xFFFFE08A : 0xFFE89A3C);
        }
        if (bump) {
            Draw.pill(c, "guide.relicforge.ui.alchemy.bumping", sx, sy - 44, Draw.BAD);
            for (int s = 0; s < 4; s++) c.fill(sx - 10 + s * 6, sy - 22 - (ticks + s * 3) % 8, sx - 8 + s * 6, sy - 20 - (ticks + s * 3) % 8, 0xFFE8D2FF);
        }
        // The drip, cloudy white in the heads, clear in the heart, brown in the tails.
        int drip = game.late() ? Draw.lerp(0xFFB0E8FF, 0xFF9A6A3A, game.cloud()) : Draw.lerp(0xFFB0E8FF, 0xFFE8E8F0, game.cloud());
        c.fill(dx - 1, dy - 3, dx + 2, dy + 4, 0xFFB87333);
        if (!game.done()) {
            int fall = y + 84 - (dy + 4);
            for (int k = 0; k < 2; k++) {
                int d = (ticks * 3 + k * fall / 2) % Math.max(1, fall);
                c.fill(dx, dy + 4 + d, dx + 2, dy + 7 + d, drip);
            }
        }
        // The three receivers; the one under the spout now is lit.
        String[] names = {"waste", "flask", "tails"};
        for (int r = 0; r < 3; r++) {
            int rx = x + 112 + r * 44, ry = y + 96;
            boolean under = r == Math.min(2, game.receiver());
            int jx = rx;
            if (r == 1) AlchemyArt.flask(c, jx, ry + 12, 0xFF8FE0FF, Math.min(1, game.caught() * 1.6), false);
            else {
                c.fill(jx - 8, ry - 10, jx + 8, ry + 12, 0xFF9FC4E0);
                c.fill(jx - 7, ry - 9, jx + 7, ry + 11, 0xFF1C2630);
            }
            AlchemyArt.small(c, "guide.relicforge.ui.alchemy.jar." + names[r], jx, ry + 14, 0.5f, under ? Draw.WHITE : Draw.MUTED);
        }
        Draw.key(c, "guide.relicforge.ui.alchemy.swap", x + 4, y + 104, ticks - swapped < 6);
        if (game.done()) Draw.pill(c, "guide.relicforge.ui.alchemy.clarity", x + 200, y + 26, Draw.GOOD, Math.round(game.score() * 100) + "%");
    }
}
